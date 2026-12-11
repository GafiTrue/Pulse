"""Check the live Alertmanager-to-API lifecycle on the disposable CI Compose stack."""
import json
import os
import subprocess
import time
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import Request, urlopen

BASE = "http://127.0.0.1:8000"
COMPOSE = ["docker", "compose", "-f", "infrastructure/compose.yaml", "--profile", "incidents"]


def get(path):
    with urlopen(BASE + path, timeout=5) as response:
        return json.load(response)


def target_down():
    return [row for row in get("/v1/incidents?server_id=demo-node") if row["alert_name"] == "TargetDown"]


def wait_for(check, timeout=160):
    until = time.monotonic() + timeout
    while time.monotonic() < until:
        value = check()
        if value:
            return value
        time.sleep(3)
    raise RuntimeError("Timed out waiting for incident lifecycle transition")


def compose(*args):
    subprocess.run(COMPOSE + list(args), check=True)


def verify_restore(incident_id):
    diagnosis_path = f"/v1/incidents/{incident_id}/diagnosis"
    request = Request(BASE + diagnosis_path, method="POST",
                      headers={"Authorization": "Bearer " + os.environ["PULSE_DIAGNOSTIC_TOKEN"]})
    with urlopen(request, timeout=45) as response:
        original = json.load(response)
    assert original["mode"] == "fixture"

    # Separate project and loopback port. Only the isolated CI stack reaches this code.
    project = f"pulse-ci-restore-{os.environ['GITHUB_RUN_ID']}-{os.environ.get('GITHUB_RUN_ATTEMPT', '1')}"
    restore_compose = COMPOSE + ["-p", project]
    env = dict(os.environ, PULSE_PORT="18081")

    def restore(*args, **kwargs):
        return subprocess.run(restore_compose + list(args), check=True, env=env, **kwargs)

    with TemporaryDirectory(prefix="pulse-fixture-snapshot-") as temp:
        folder = Path(temp)
        for db in ("registry", "incidents"):
            container_path = f"/tmp/pulse-ci-{db}.sqlite"
            compose("exec", "-T", "backend", "python", "-m", "app.core.sqlite_snapshot",
                    f"/var/lib/pulse/{db}.sqlite", container_path)
            compose("cp", f"backend:{container_path}", str(folder / f"{db}.sqlite"))
            compose("exec", "-T", "backend", "rm", "--", container_path)
        # These files contain synthetic CI data and are shared only with the restore container.
        folder.chmod(0o755)
        for file in folder.glob("*.sqlite"):
            file.chmod(0o644)
        try:
            for db in ("registry", "incidents"):
                restore("run", "--rm", "--no-deps", "-v", f"{folder}:/restore:ro",
                        "--entrypoint", "python", "backend", "-m", "app.core.sqlite_snapshot",
                        f"/restore/{db}.sqlite", f"/var/lib/pulse/{db}.sqlite")
            restore("up", "-d", "--wait", "backend", "node-exporter", "alertmanager")
            target = "http://127.0.0.1:18081"
            with urlopen(target + f"/v1/incidents/{incident_id}", timeout=5) as response:
                restored_incident = json.load(response)
            assert restored_incident["id"] == incident_id and restored_incident["acknowledged"]
            assert restored_incident["status"] == "resolved"
            with urlopen(target + diagnosis_path, timeout=5) as response:
                assert json.load(response) == original
            count = restore(
                "exec", "-T", "backend", "python", "-c",
                "import sqlite3; print(sqlite3.connect('/var/lib/pulse/incidents.sqlite').execute('SELECT COUNT(*) FROM diagnostic_budget').fetchone()[0])",
                capture_output=True, text=True,
            ).stdout.strip()
            assert count == "1"
            print("Isolated Compose restore: original ID, ack/resolved, fixture diagnosis and budget retained.")
        finally:
            restore("down", "--volumes")


if __name__ == "__main__":
    wait_for(lambda: any(node["status"] == "up" for node in get("/v1/servers")))
    started = time.perf_counter()
    get("/v1/servers/demo-node/metrics?window=15m")
    os.makedirs("backend-evidence", exist_ok=True)
    with open("backend-evidence/performance.json", "w", encoding="utf-8") as evidence:
        json.dump({"live_metrics_http_ms": round((time.perf_counter() - started) * 1000, 2)}, evidence)
    assert target_down() == []
    compose("stop", "node-exporter")
    try:
        rows = wait_for(lambda: target_down())
        assert len(rows) == 1 and rows[0]["status"] == "active" and rows[0]["severity"] == "critical"
        incident = rows[0]["id"]
        request = Request(BASE + f"/v1/incidents/{incident}/ack", method="POST",
                          headers={"Authorization": "Bearer " + os.environ["PULSE_ACK_TOKEN"]})
        with urlopen(request, timeout=5) as response:
            assert json.load(response)["acknowledged"]
        compose("restart", "backend")
        compose("up", "-d", "--wait", "backend")
        assert get(f"/v1/incidents/{incident}")["acknowledged"]
    finally:
        compose("up", "-d", "--wait", "node-exporter")
    resolved = wait_for(lambda: next((row for row in target_down() if row["status"] == "resolved"), None))
    assert resolved["id"] == incident and resolved["acknowledged"] and resolved["ends_at"]
    assert len(target_down()) == 1
    print("Real TargetDown: firing, acknowledged, persisted across backend restart, resolved; one occurrence.")
    if os.environ.get("GITHUB_RUN_ID") and os.environ.get("PULSE_DIAGNOSTIC_TOKEN"):
        verify_restore(incident)


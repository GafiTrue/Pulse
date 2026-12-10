"""Check the live Alertmanager-to-API lifecycle on the disposable CI Compose stack."""
import json
import os
import subprocess
import time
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


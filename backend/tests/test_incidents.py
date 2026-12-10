import base64
from datetime import datetime
from uuid import UUID
from time import perf_counter

import pytest
from fastapi.testclient import TestClient

from app.main import app


@pytest.fixture
def service(tmp_path, monkeypatch):
    token = base64.urlsafe_b64encode(b"local webhook test credentials" * 2).decode()
    ack = base64.urlsafe_b64encode(b"local ack test credentials" * 2).decode()
    monkeypatch.setenv("PULSE_INCIDENT_DB", str(tmp_path / "incidents.sqlite"))
    monkeypatch.setenv("PULSE_WEBHOOK_TOKEN", token)
    monkeypatch.setenv("PULSE_ACK_TOKEN", ack)
    return TestClient(app), {"Authorization": "Bearer " + token}, {"Authorization": "Bearer " + ack}


def alert(status="firing", start="2026-11-30T10:00:00.123456789Z", fingerprint="0000000000000001",
          severity="critical", target="demo-node"):
    return dict(
        status=status, fingerprint=fingerprint, startsAt=start,
        endsAt="2026-11-30T10:01:00Z" if status == "resolved" else "0001-01-01T00:00:00Z",
        labels=dict(target_id=target, severity=severity, alertname="TargetDown"),
        annotations=dict(summary="Test target", description="Test alert"),
    )


def test_group_dedup_lifecycle_and_ack(service, record_property):
    client, webhook, ack = service
    path = "/internal/alertmanager"
    other = alert(fingerprint="0000000000000002", severity="warning", target="other")
    for index, entries in enumerate(([alert(), other], [alert()], [alert("resolved")], [alert()])):
        started = perf_counter()
        assert client.post(path, headers=webhook, json={"alerts": entries}).status_code == 204
        record_property(f"webhook_testclient_ms_{index}", round((perf_counter() - started) * 1000, 2))
    active = client.get("/v1/incidents", params={"status": "active", "severity": "warning", "server_id": "other"})
    assert [x["server_id"] for x in active.json()] == ["other"]
    resolved, = client.get("/v1/incidents", params={"status": "resolved"}).json()
    assert resolved["ends_at"] == "2026-11-30T10:01:00Z"
    ap = f"/v1/incidents/{resolved['id']}/ack"
    assert client.post(ap, headers=webhook).status_code == 401
    saved = client.post(ap, headers=ack).json()
    assert saved["status"] == "resolved" and saved["acknowledged"]
    assert client.post(ap, headers=ack).json() == saved
    assert TestClient(app).get(ap.rsplit("/", 1)[0]).json() == saved
    new = alert(start="2026-11-30T10:05:00Z")
    assert client.post(path, headers=webhook, json={"alerts": [new]}).status_code == 204
    rows = client.get("/v1/incidents?limit=2").json()
    assert len(rows) == 2 and rows[0]["id"] != saved["id"]
    assert rows[0]["status"] == "active" and not rows[0]["acknowledged"]
    limited = client.get("/v1/incidents?limit=1")
    assert limited.json() == rows[:1]
    assert limited.headers["X-Incident-History-Complete"] == "false"
    assert client.get("/v1/incidents?limit=100").headers["X-Incident-History-Complete"] == "true"
    assert client.get("/v1/incidents?limit=1&offset=1").status_code == 422


def test_resolved_first_and_invalid_group(service):
    client, webhook, _ = service
    path = "/internal/alertmanager"
    for data in (alert("resolved"), alert()):
        assert client.post(path, headers=webhook, json={"alerts": [data]}).status_code == 204
    assert client.get("/v1/incidents").json()[0]["status"] == "resolved"
    assert client.post(path, headers=webhook, json={"alerts": [alert(), {}]}).status_code == 422
    assert client.post(path, headers=webhook, json={"alerts": [alert()], "truncatedAlerts": 1}).status_code == 422
    assert client.post(path, headers=webhook, content=b"x" * (128*1024+1)).status_code == 413
    denied = client.post(path, json={"alerts": [alert()]})
    assert denied.status_code == 401
    assert str(UUID(denied.json()["request_id"])) == denied.headers["X-Request-ID"]
    assert client.get("/v1/incidents?limit=101").status_code == 422
    assert len(client.get("/v1/incidents").json()) == 1


from fastapi.testclient import TestClient

from app.main import app


def test_protected_api_roles_and_separate_receiver(monkeypatch):
    monkeypatch.setenv("PULSE_REQUIRE_AUTH", "1")
    values = {}
    for name in ("READ", "REGISTER", "ACK", "WEBHOOK"):
        value = name.lower() * 32
        monkeypatch.setenv(f"PULSE_{name}_TOKEN", value)
        values[name] = {"Authorization": "Bearer " + value}
    client = TestClient(app)
    for path in ("/health", "/v1/servers", "/v1/servers/demo-node/metrics", "/v1/incidents",
                 "/v1/incidents/00000000-0000-0000-0000-000000000000"):
        missing = client.get(path)
        assert missing.status_code == 401
        assert missing.json()["request_id"] == missing.headers["X-Request-ID"]
        assert client.get(path, headers=values["WEBHOOK"]).status_code == 401
    for role in ("READ", "ACK", "REGISTER"):
        assert client.get("/health", headers=values[role]).status_code == 200
    assert client.get("/internal/health").status_code == 200
    assert client.post("/v1/servers", headers=values["READ"], json={}).status_code == 403
    assert client.post("/v1/servers", headers=values["REGISTER"], json={}).status_code == 422
    ack = "/v1/incidents/00000000-0000-0000-0000-000000000000/ack"
    assert client.post(ack, headers=values["READ"]).status_code == 403
    assert client.post(ack, headers=values["REGISTER"]).status_code == 403
    assert client.post("/internal/alertmanager", headers=values["ACK"], json={}).status_code == 401
    assert client.post("/internal/alertmanager", headers=values["WEBHOOK"], json={}).status_code == 422


def test_auth_enabled_without_keys_fails_closed(monkeypatch):
    monkeypatch.setenv("PULSE_REQUIRE_AUTH", "1")
    for key in ("READ", "ACK", "REGISTER"):
        monkeypatch.delenv(f"PULSE_{key}_TOKEN", raising=False)
    assert TestClient(app).get("/health").status_code == 401

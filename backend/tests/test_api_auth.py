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


def test_cloud_mutation_permissions_and_malformed_credentials(monkeypatch, tmp_path):
    monkeypatch.setenv("PULSE_REQUIRE_AUTH", "1")
    monkeypatch.setenv("PULSE_INCIDENT_DB", str(tmp_path / "empty.sqlite"))
    roles = {name: chr(97 + i) * 32 for i, name in enumerate(
        ("READ", "ACK", "REGISTER", "DIAGNOSTIC", "WEBHOOK")
    )}
    for name, token in roles.items():
        monkeypatch.setenv(f"PULSE_{name}_TOKEN", token)
    client = TestClient(app)
    base = "/v1/incidents/00000000-0000-0000-0000-000000000000"
    for path, permission, allowed in [
        ("/v1/servers", "REGISTER", 422),
        (base + "/ack", "ACK", 404),
        (base + "/diagnosis", "DIAGNOSTIC", 404),
    ]:
        for supplied in ({}, {"Authorization": "Basic placeholder"}, {"Authorization": "Bearer invalid"}):
            assert client.post(path, json={}, headers=supplied).status_code == 401
        for role, token in roles.items():
            expected = allowed if role == permission else 401 if role == "WEBHOOK" else 403
            result = client.post(path, json={}, headers={"Authorization": "Bearer " + token})
            assert result.status_code == expected
            assert result.json()["request_id"] == result.headers["X-Request-ID"]
    primary = "Bearer " + roles["READ"]
    assert client.get("/health", headers=[("Authorization", primary), ("Authorization", primary)]).status_code == 401
    monkeypatch.setenv("PULSE_REQUIRE_AUTH", "enabled")
    assert client.get("/health").status_code == 401


def test_input_limits_and_public_error_shape():
    client = TestClient(app)
    for body in ({"target_id": "Bad Target"}, {"target_id": "a" * 65},
                 {"target_id": "demo-node", "unexpected": True}):
        error = client.post("/v1/servers", json=body)
        assert error.status_code == 422
        assert set(error.json()) == {"code", "message", "request_id"}
    assert client.get("/v1/incidents/invalid-id").status_code == 422
    assert client.get("/v1/servers/demo-node/metrics?window=24h").status_code == 422
    malformed = client.post("/v1/servers", content="{", headers={"Content-Type": "application/json"})
    assert malformed.status_code == 422

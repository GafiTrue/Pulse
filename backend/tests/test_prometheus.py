from urllib.error import URLError

import pytest
from fastapi import HTTPException
from fastapi.testclient import TestClient

from app.main import app
from app.services import prometheus as prom
from app.api.routes import client
from app.repositories.targets import targets


def test_range_gaps_and_invalid_values():
    points = prom.series("cpu", [{"values": [[0, "0"], [60, "NaN"], [90, "+Inf"],
                                             [120, "invalid"], [150, "101"]]}], 0, 150).points
    assert [p.value for p in points] == [0, None, None, None, None, None]
    assert prom.series("uptime", [], 0, 0).points[0].value is None


def test_status_and_registration(monkeypatch, tmp_path):
    monkeypatch.setenv("PULSE_REGISTRY_DB", str(tmp_path / "registry.sqlite"))
    monkeypatch.setenv("PULSE_INITIAL_TARGETS", "a")
    monkeypatch.setattr(prom.Prometheus, "query", lambda *a: [{"metric": {"target_id": "a"}, "value": [0, "0"]}])
    app.dependency_overrides[targets] = lambda: ("a", "b")
    try:
        api = TestClient(app)
        assert api.get("/v1/servers").json() == [{"id": "a", "status": "down"}]
        assert api.post("/v1/servers", json={"target_id": "b"}).json()["id"] == "b"
        assert [s["status"] for s in api.get("/v1/servers").json()] == ["down", "unknown"]
        assert api.get("/v1/servers/other/metrics").status_code == 404
    finally:
        app.dependency_overrides.pop(targets)


def test_prometheus_failure(monkeypatch):
    def offline(*args, **kwargs):
        raise URLError("offline")
    monkeypatch.setattr(prom, "urlopen", offline)
    with pytest.raises(HTTPException) as error:
        client().query("up")
    assert error.value.status_code == 503


def test_api_timeout_has_request_id(monkeypatch):
    def timeout(*args, **kwargs):
        raise TimeoutError("private upstream detail")
    monkeypatch.setattr(prom, "urlopen", timeout)
    response = TestClient(app).get("/v1/servers")
    assert response.status_code == 503
    assert response.json()["code"] == "prometheus_unavailable"
    assert response.json()["request_id"] == response.headers["X-Request-ID"]
    assert "private" not in response.text

import httpx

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
    async def offline(*args, **kwargs):
        raise httpx.ConnectError("offline")
    monkeypatch.setattr(prom.Prometheus, "fetch", offline)
    with pytest.raises(HTTPException) as error:
        client().query("up")
    assert error.value.status_code == 503


def test_api_timeout_has_request_id(monkeypatch):
    async def timeout(*args, **kwargs):
        raise TimeoutError("private upstream detail")
    monkeypatch.setattr(prom.Prometheus, "fetch", timeout)
    response = TestClient(app).get("/v1/servers")
    assert response.status_code == 503
    assert response.json()["code"] == "prometheus_unavailable"
    assert response.json()["request_id"] == response.headers["X-Request-ID"]
    assert "private" not in response.text


@pytest.mark.parametrize("row", [
    None, {}, {"metric": [], "value": [1, "0"]},
    {"metric": {"target_id": "a"}, "value": []},
    {"metric": {"target_id": "a"}, "value": [True, "0"]},
    {"metric": {"target_id": "a"}, "value": [1, {}]},
])
def test_malformed_vector_returns_controlled_error(monkeypatch, row):
    async def malformed(*args):
        return {"status": "success", "data": {"resultType": "vector", "result": [row]}}
    monkeypatch.setattr(prom.Prometheus, "fetch", malformed)
    response = TestClient(app).get("/v1/servers")
    assert response.status_code == 503
    assert response.json()["request_id"] == response.headers["X-Request-ID"]


@pytest.mark.parametrize("values", [None, {}, [None], [[0]], [["bad", "1"]]])
def test_malformed_matrix(monkeypatch, values):
    async def malformed(*args):
        row = {"metric": {"target_id": "a", "__name__": "pulse:cpu"}, "values": values}
        return {"status": "success", "data": {"resultType": "matrix", "result": [row]}}
    monkeypatch.setattr(prom.Prometheus, "fetch", malformed)
    with pytest.raises(HTTPException) as error:
        client().metrics("a", "15m")
    assert error.value.status_code == 503


def test_one_query_for_all_series_when_target_down(monkeypatch):
    calls = []
    async def down(self, endpoint, params):
        calls.append(endpoint)
        row = {"metric": {"target_id": "a", "__name__": "pulse:availability"},
               "values": [[params["end"], "0"]]}
        return {"status": "success", "data": {"resultType": "matrix", "result": [row]}}
    monkeypatch.setattr(prom.Prometheus, "fetch", down)
    response = client().metrics("a", "1h")
    rows = response.series
    assert calls == ["query_range"]
    assert all(len(row.points) == 121 for row in rows)
    assert all(row.points[-1].timestamp == response.window_end for row in rows)
    assert all((response.window_end - row.points[0].timestamp).total_seconds() == 3600 for row in rows)
    assert rows[-1].points[-1].value == 0
    assert all(p.value is None for row in rows[:-1] for p in row.points)


def test_percentage_boundaries():
    points = prom.series("ram", [{"values": [[0, "0"], [30, "100"], [60, "100.01"]]}], 0, 60).points
    assert [point.value for point in points] == [0, 100, None]

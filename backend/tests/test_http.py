from uuid import UUID

import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.core.config import log_level


@pytest.mark.parametrize("method,path,body,status,code", [
    ("get", "/unknown", None, 404, "not_found"),
    ("post", "/health", None, 405, "method_not_allowed"),
    ("get", "/v1/servers/demo/metrics?window=2d", None, 422, "invalid_request"),
    ("post", "/v1/servers", {"target_id": "http://invalid"}, 422, "invalid_request"),
    ("post", "/v1/incidents/bad/ack", None, 422, "invalid_request"),
    ("post", "/v1/incidents/00000000-0000-0000-0000-000000000000/diagnosis", None, 501, "not_implemented"),
])
def test_error_contract(method, path, body, status, code):
    response = TestClient(app).request(method, path, json=body)
    assert response.status_code == status
    payload = response.json()
    assert payload["code"] == code and payload["message"]
    assert str(UUID(payload["request_id"])) == response.headers["X-Request-ID"]


def test_openapi_domain_contracts():
    schemas = TestClient(app).get("/openapi.json").json()["components"]["schemas"]
    assert {"Server", "ServerStatus", "MetricPoint", "MetricsResponse", "Incident",
            "IncidentSeverity", "DiagnosticResponse", "ErrorResponse"} <= schemas.keys()


def test_invalid_log_level(monkeypatch):
    monkeypatch.setenv("PULSE_LOG_LEVEL", "broken")
    with pytest.raises(ValueError):
        log_level()

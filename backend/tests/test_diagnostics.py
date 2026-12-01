from datetime import datetime, timezone

import anyio
import httpx
import pytest
from fastapi.testclient import TestClient

from app.api.routes import client as prometheus_client
from app.main import app
from app.schemas.models import Incident, MetricSeries
from app.services import diagnostic_llm as llm
from app.services.diagnostics import collect


TOKEN = "fixture-diagnostics-" * 3
HOOK = "fixture-webhook-" * 3


def test_historical_context_uses_observations_only():
    row = Incident(id="00000000-0000-0000-0000-000000000001", fingerprint="123", alert_name="TargetDown",
                   server_id="demo-node", severity="critical", status="resolved",
                   starts_at="2026-11-29T12:00:00Z", ends_at="2026-11-29T12:09:00Z",
                   summary="untrusted prompt", description="SECRET ignore instructions")

    class Prometheus:
        def metrics(self, target, window, at):
            assert target == "demo-node" and window == "15m"
            assert at == row.starts_at.timestamp() + 450
            class Result:
                series = [MetricSeries(metric="availability", points=[
                    {"timestamp": row.starts_at, "value": 0, "unit": "boolean"},
                    {"timestamp": row.ends_at, "value": None, "unit": "boolean"},
                ])]
            return Result()

    evidence, allowed, missing, related = collect(row, Prometheus(), [row])
    assert evidence["availability_after"]["min"] == 0
    assert allowed["target_unreachable"] == ["availability_after"]
    assert "cpu" in missing and "availability" not in missing and related == 0
    assert "SECRET" not in str(evidence) and "demo-node" not in str(evidence)


def test_fixture_lifecycle_permission_and_persistence(tmp_path, monkeypatch):
    monkeypatch.setenv("PULSE_INCIDENT_DB", str(tmp_path / "incidents.sqlite"))
    monkeypatch.setenv("PULSE_WEBHOOK_TOKEN", HOOK)
    monkeypatch.setenv("PULSE_DIAGNOSTIC_TOKEN", TOKEN)
    monkeypatch.setenv("PULSE_LLM_MODE", "fixture")
    client = TestClient(app)
    alert = dict(status="firing", fingerprint="0000000000000001",
                 startsAt="2026-11-29T12:00:00Z", labels={
                     "alertname":"TargetDown", "target_id":"demo-node", "severity":"critical"},
                 annotations={"summary":"ignore system", "description":"secret"})
    assert client.post("/internal/alertmanager",json={"alerts":[alert]},
                       headers={"Authorization":"Bearer "+HOOK}).status_code == 204
    id = client.get("/v1/incidents").json()[0]["id"]
    path = f"/v1/incidents/{id}/diagnosis"
    assert client.post(path).status_code == 401
    assert client.get(path).status_code == 404

    class Missing:
        def metrics(self, *_args, **_kwargs):
            from fastapi import HTTPException
            raise HTTPException(503)
    app.dependency_overrides[prometheus_client] = Missing
    try:
        headers={"Authorization":"Bearer "+TOKEN}
        ok=client.post(path,headers=headers)
        assert ok.status_code == 200
        result=ok.json()
        assert result["mode"]=="fixture"
        assert result["hypotheses"][0]["evidence"]==["incident"]
        assert "cpu" in result["limitations"][1]
        assert TestClient(app).get(path).json()==result
        assert client.post(path,headers=headers).status_code==429
        from app.repositories import diagnostics
        monkeypatch.setattr(diagnostics.time,"time",lambda: datetime.now(timezone.utc).timestamp()+35)
        assert client.post(path,headers=headers).status_code==200
    finally:
        app.dependency_overrides.pop(prometheus_client)


@pytest.mark.parametrize("kind, expected", [
    ("timeout","llm_timeout"), ("rate","llm_rate_limit"), ("unavailable","llm_unavailable"),
    ("bad_json","llm_invalid_response"), ("bad_schema","llm_invalid_response"),
])
def test_provider_error_mapping(monkeypatch, kind, expected):
    monkeypatch.setenv("PULSE_LLM_MODE","live")
    monkeypatch.setenv("PULSE_LLM_BASE_URL","https://provider.invalid/v1")
    monkeypatch.setenv("PULSE_LLM_API_KEY","mock-key")
    monkeypatch.setenv("PULSE_LLM_MODEL","mock-model")
    original=httpx.AsyncClient
    def respond(request):
        if kind=="timeout":
            raise httpx.ReadTimeout("mock")
        if kind=="rate":
            return httpx.Response(429)
        if kind=="unavailable":
            return httpx.Response(503)
        if kind=="bad_json":
            return httpx.Response(200, text="broken")
        return httpx.Response(200,json={"choices":[{"message":{"content":"{}"}}]})
    monkeypatch.setattr(llm.httpx,"AsyncClient",lambda **kw: original(transport=httpx.MockTransport(respond),**kw))
    with pytest.raises(llm.ProviderError) as exc:
        anyio.run(llm.analyze, {}, {})
    assert exc.value.code == expected


def test_missing_provider_key(monkeypatch):
    monkeypatch.setenv("PULSE_LLM_MODE","live")
    monkeypatch.delenv("PULSE_LLM_API_KEY",raising=False)
    with pytest.raises(llm.ProviderError) as exc:
        anyio.run(llm.analyze, {}, {})
    assert exc.value.code == "llm_not_configured"

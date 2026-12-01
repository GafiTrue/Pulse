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

    evidence, allowed, missing, related, coverage, telemetry, truncated = collect(row, Prometheus(), [row])
    assert coverage["availability"] == {"expected": 31, "received": 1}
    assert coverage["cpu"] == {"expected": 31, "received": 0}
    assert telemetry == "partial" and not truncated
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
        assert result["telemetry"]=="unavailable"
        assert all(row["received"] == 0 for row in result["coverage"].values())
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

@pytest.fixture
def pipeline(tmp_path, monkeypatch):
    from uuid import UUID

    monkeypatch.setenv("PULSE_INCIDENT_DB", str(tmp_path / "incidents.sqlite"))
    monkeypatch.setenv("PULSE_WEBHOOK_TOKEN", HOOK)
    monkeypatch.setenv("PULSE_DIAGNOSTIC_TOKEN", TOKEN)
    monkeypatch.setenv("PULSE_ACK_TOKEN", HOOK + "operator")
    monkeypatch.setenv("PULSE_REQUIRE_AUTH", "1")
    monkeypatch.setenv("PULSE_LLM_MODE", "live")
    monkeypatch.setenv("PULSE_LLM_BASE_URL", "https://provider.invalid/v1")
    monkeypatch.setenv("PULSE_LLM_API_KEY", "mock-key")
    monkeypatch.setenv("PULSE_LLM_MODEL", "mock-model")
    headers = {"Authorization": "Bearer " + TOKEN}
    operator = {"Authorization": "Bearer " + HOOK + "operator"}
    client = TestClient(app)
    alert = dict(status="firing", fingerprint="0000000000000001",
                 startsAt="2026-11-29T12:00:00Z", annotations={}, labels={
                     "alertname": "TargetDown", "target_id": "demo-node", "severity": "critical"})
    assert client.post("/internal/alertmanager", json={"alerts": [alert]},
                       headers={"Authorization": "Bearer " + HOOK}).status_code == 204
    id = UUID(client.get("/v1/incidents", headers=operator).json()[0]["id"])
    class NoSamples:
        def metrics(self, *_args, **_kwargs):
            return type("Result", (), {"series": []})()
    app.dependency_overrides[prometheus_client] = NoSamples
    try:
        yield client, id, f"/v1/incidents/{id}/diagnosis", headers, operator
    finally:
        app.dependency_overrides.pop(prometheus_client)


def mock_provider(monkeypatch, responder):
    original = httpx.AsyncClient
    transport = httpx.MockTransport(responder)
    monkeypatch.setattr(llm.httpx, "AsyncClient", lambda **kw: original(transport=transport, **kw))


def provider_answer(cause="insufficient_data", evidence="incident"):
    import json
    response = {"hypotheses": [{"cause": cause, "uncertainty": "high", "evidence": [evidence]}]}
    return httpx.Response(200, json={"choices": [{"message": {"content": json.dumps(response)}}]})


def test_mock_live_pipeline_permissions_and_preserves_result(pipeline, monkeypatch):
    from app.repositories import diagnostics
    import time

    client, id, path, headers, operator = pipeline
    now = time.time()
    clock = [now]
    monkeypatch.setattr(diagnostics, "time", type("Clock", (), {"time": staticmethod(lambda: clock[0])}))
    calls = []

    async def respond(request):
        assert request.url.path == "/v1/chat/completions"
        assert b"related_truncated" in request.content and b"no_history" in request.content
        calls.append(request)
        await anyio.sleep(0.15)
        if len(calls) == 2:
            raise httpx.ReadTimeout("provider timeout")
        return provider_answer()

    mock_provider(monkeypatch, respond)
    assert client.post(path).status_code == 401
    assert client.post(path, headers=operator).status_code == 403
    assert not calls
    assert client.post(f"/v1/incidents/{id}/ack", headers=headers).status_code == 403
    assert client.post(f"/v1/incidents/{id}/ack", headers=operator).json()["acknowledged"]
    result = client.post(path, headers=headers)
    assert result.status_code == 200
    assert result.json()["mode"] == "live" and result.json()["telemetry"] == "no_history"
    clock[0] += 61
    failed = client.post(path, headers=headers)
    assert failed.status_code == 504 and failed.json()["code"] == "llm_timeout"
    assert client.get(path, headers=operator).json() == result.json()
    monkeypatch.setenv("PULSE_LLM_DAILY_LIMIT", "2")
    clock[0] += 61
    limited = client.post(path, headers=headers)
    assert limited.status_code == 429 and limited.json()["code"] == "diagnosis_daily_limit"
    assert len(calls) == 2


@pytest.mark.parametrize(("cause", "evidence", "code"), [
    ("unknown_cause", "incident", "llm_invalid_response"),
    ("insufficient_data", "invented_id", "llm_invalid_evidence"),
])
def test_pipeline_rejects_unsupported_claim(pipeline, monkeypatch, cause, evidence, code):
    client, _, path, headers, _ = pipeline
    mock_provider(monkeypatch, lambda _: provider_answer(cause, evidence))
    response = client.post(path, headers=headers)
    assert response.status_code == 502 and response.json()["code"] == code
    assert client.get(path, headers=headers).status_code == 404


def test_parallel_diagnosis_and_global_limit(pipeline, monkeypatch):
    from concurrent.futures import ThreadPoolExecutor
    from threading import Event
    from uuid import uuid4
    from app.repositories import diagnostics

    client, _, path, headers, _ = pipeline
    entered, release = Event(), Event()
    calls = []
    def respond(_request):
        calls.append(1)
        entered.set()
        assert release.wait(10)
        return provider_answer()

    mock_provider(monkeypatch, respond)
    with ThreadPoolExecutor(max_workers=2) as pool:
        first = pool.submit(client.post, path, headers=headers)
        try:
            assert entered.wait(10)
            conflict = pool.submit(client.post, path, headers=headers).result(timeout=10)
            assert conflict.status_code == 409 and conflict.json()["code"] == "diagnosis_in_progress"
        finally:
            release.set()
        assert first.result(timeout=10).status_code == 200
    for _ in range(4):
        id = uuid4()
        lease, conflict = diagnostics.acquire(id)
        assert conflict is None
        diagnostics.finish(id, lease)
    assert diagnostics.acquire(uuid4()) == (None, "diagnosis_rate_limit")
    assert calls == [1]


def test_related_query_uses_historical_incident_window(pipeline):
    from app.repositories import incidents

    client, id, _, _, _ = pipeline
    target = incidents.incident(id)
    alerts = [
        dict(status="firing", fingerprint=f"{i + 2:016x}", startsAt=stamp, annotations={},
             labels={"alertname": "TargetDown", "target_id": "demo-node", "severity": "critical"})
        for i, stamp in enumerate(["2026-11-29T12:05:00Z"] * 22 + ["2026-12-01T12:00:00Z"])
    ]
    assert client.post("/internal/alertmanager", json={"alerts": alerts},
                       headers={"Authorization": "Bearer " + HOOK}).status_code == 204
    related = incidents.related(target)
    assert len(related) == 21
    assert all(row.starts_at.minute == 5 for row in related)
    result = collect(target, app.dependency_overrides[prometheus_client](), related)
    assert result[3] == 20 and result[-1]


def test_diagnosis_work_deadline_blocks_provider(pipeline, monkeypatch):
    from time import sleep
    from app.api import diagnostics as routes

    client, _, path, headers, _ = pipeline
    real_collect = routes.collect
    monkeypatch.setattr(routes, "DIAGNOSIS_WORK_TIMEOUT", 0.05)

    def delayed(*args):
        sleep(0.2)
        return real_collect(*args)

    def unexpected(_request):
        pytest.fail("Provider must not run after the context deadline")

    monkeypatch.setattr(routes, "collect", delayed)
    mock_provider(monkeypatch, unexpected)
    response = client.post(path, headers=headers)
    assert response.status_code == 504 and response.json()["code"] == "diagnosis_timeout"
    assert client.get(path, headers=headers).status_code == 404


def test_daily_budget_survives_backend_process_restart(pipeline, monkeypatch):
    import subprocess
    import sys
    from uuid import uuid4
    from app.repositories import diagnostics

    monkeypatch.setenv("PULSE_LLM_DAILY_LIMIT", "1")
    id = uuid4()
    lease, conflict = diagnostics.acquire(id)
    assert conflict is None
    diagnostics.finish(id, lease)
    restarted = subprocess.run(
        [sys.executable, "-c",
         "from app.repositories.diagnostics import acquire; from uuid import uuid4; print(acquire(uuid4())[1])"],
        capture_output=True, text=True, timeout=10, check=True,
    )
    assert restarted.stdout.strip() == "diagnosis_daily_limit"

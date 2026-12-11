from uuid import uuid4

import pytest
from pydantic import ValidationError

from app.schemas.models import DiagnosticResponse, Incident, MetricPoint, MetricSeries, Server


def point(value=None, unit="%"):
    return dict(timestamp="2026-11-29T10:00:00+03:00", value=value, unit=unit)


def test_nullable_measurement_and_utc():
    actual = MetricPoint(**point()).model_dump(mode="json")
    assert actual == dict(timestamp="2026-11-29T07:00:00Z", value=None, unit="%")
    assert MetricPoint(**point(0)).value == 0


@pytest.mark.parametrize("metric,sample", [
    ("cpu", point(101)), ("ram", point(1, "seconds")), ("uptime", point(-1, "seconds")),
    ("disk", dict(point(), timestamp="2026-11-29")), ("network", point(float("nan"), "bytes/s")),
])
def test_invalid_samples(metric, sample):
    with pytest.raises(ValidationError):
        MetricSeries(metric=metric, points=[sample])


def test_identifiers_and_status():
    with pytest.raises(ValidationError):
        Server(id="https://example.org", status="up")
    with pytest.raises(ValidationError):
        Server(id="demo", status="healthy")


def test_resolved_incident_requires_time():
    with pytest.raises(ValidationError):
        Incident(id=uuid4(), server_id="demo", status="resolved", severity="critical",
                 fingerprint="0123456789abcdef", alert_name="TargetDown", summary="", description="", starts_at=point()["timestamp"])


def test_hypothesis_requires_evidence():
    with pytest.raises(ValidationError):
        DiagnosticResponse(mode="live", generated_at=point()["timestamp"], checks=[], limitations=[],
                           hypotheses=[dict(summary="x", uncertainty="high", evidence=[])])

import re
from datetime import datetime, timezone
from enum import StrEnum
from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, BeforeValidator, ConfigDict, Field, model_validator

TargetId = Annotated[str, Field(pattern=r"^[a-z][a-z0-9_-]{0,63}$")]
Window = Literal["15m", "1h"]
IncidentStatus = Literal["active", "resolved"]


def utc_timestamp(value):
    if isinstance(value, str) and re.fullmatch(
        r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,9})?(?:Z|[+-]\d{2}:\d{2})", value
    ):
        value = datetime.fromisoformat(value)
    if not isinstance(value, datetime) or value.utcoffset() is None:
        raise ValueError("Expected ISO 8601 timestamp with timezone")
    return value.astimezone(timezone.utc)


Timestamp = Annotated[datetime, BeforeValidator(utc_timestamp)]


class Contract(BaseModel):
    model_config = ConfigDict(extra="forbid", allow_inf_nan=False)


class Health(Contract):
    status: Literal["ok"]


class ServerStatus(StrEnum):
    up = "up"
    down = "down"
    unknown = "unknown"


class ServerInput(Contract):
    target_id: TargetId


class Server(Contract):
    id: TargetId
    status: ServerStatus


class MetricPoint(Contract):
    timestamp: Timestamp
    value: Annotated[float, Field(strict=True, ge=0)] | None
    unit: Literal["%", "bytes/s", "seconds", "boolean"]


class MetricSeries(Contract):
    metric: Literal["cpu", "ram", "disk", "network", "uptime", "availability"]
    points: list[MetricPoint]

    @model_validator(mode="after")
    def check_units(self):
        unit = {"network": "bytes/s", "uptime": "seconds", "availability": "boolean"}.get(self.metric, "%")
        for point in self.points:
            if point.unit != unit or (unit == "%" and point.value is not None and point.value > 100):
                raise ValueError("Invalid unit or measurement for metric")
        return self


class MetricsResponse(Contract):
    server_id: TargetId
    window: Window
    window_end: Timestamp
    series: list[MetricSeries]


class IncidentSeverity(StrEnum):
    info = "info"
    warning = "warning"
    critical = "critical"


class Incident(Contract):
    id: UUID
    fingerprint: str
    alert_name: str
    server_id: TargetId
    severity: IncidentSeverity
    status: IncidentStatus
    summary: str
    description: str
    starts_at: Timestamp
    ends_at: Timestamp | None = None
    acknowledged: bool = False
    acknowledged_at: Timestamp | None = None

    @model_validator(mode="after")
    def check_lifecycle(self):
        if (self.status == "resolved") != (self.ends_at is not None):
            raise ValueError("Resolution time must match status")
        if self.ends_at is not None and self.ends_at < self.starts_at:
            raise ValueError("Resolution precedes start")
        if self.acknowledged != (self.acknowledged_at is not None):
            raise ValueError("Acknowledgement must have a timestamp")
        return self

class Hypothesis(Contract):
    summary: str
    evidence: Annotated[list[str], Field(min_length=1)]
    uncertainty: str


class MetricCoverage(Contract):
    expected: int
    received: int


class DiagnosticResponse(Contract):
    mode: Literal["live", "fixture"]
    provider: Literal["gigachat-3-ultra", "openai-compatible"] | None = None
    incident_server: TargetId | None = None
    generated_at: Timestamp
    summary: str = ""
    telemetry: Literal["complete", "partial", "no_history", "unavailable", "unknown"] = "unknown"
    coverage: dict[str, MetricCoverage] = Field(default_factory=dict)
    observations: dict[str, dict[str, str | int | float | None]] = Field(default_factory=dict)
    hypotheses: list[Hypothesis]
    manual_commands: list[str] = Field(default_factory=list)
    checks: list[str]
    limitations: list[str]


class ErrorResponse(Contract):
    code: str
    message: str
    request_id: UUID

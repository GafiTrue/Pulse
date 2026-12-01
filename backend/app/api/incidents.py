from typing import Annotated, Literal
from uuid import UUID

from fastapi import APIRouter, Header, HTTPException, Query, Request, Response
from pydantic import BaseModel, Field, ValidationError, model_validator
from starlette.concurrency import run_in_threadpool

from app.core.auth import matches_token
from app.repositories import incidents as store
from app.schemas.models import Incident, IncidentSeverity, IncidentStatus, TargetId, Timestamp

router = APIRouter()
MAX_BODY = 128 * 1024


class Labels(BaseModel):
    alertname: Annotated[str, Field(min_length=1, max_length=128)]
    target_id: TargetId
    severity: IncidentSeverity


class Annotations(BaseModel):
    summary: Annotated[str, Field(max_length=512)] = ""
    description: Annotated[str, Field(max_length=4096)] = ""


class Alert(BaseModel):
    fingerprint: Annotated[str, Field(pattern=r"^[a-f0-9]{16}$")]
    status: Literal["firing", "resolved"]
    labels: Labels
    annotations: Annotations
    startsAt: Timestamp
    endsAt: Timestamp | None = None

    @model_validator(mode="after")
    def validate_end(self):
        if self.status == "resolved" and (self.endsAt is None or self.endsAt < self.startsAt):
            raise ValueError("Invalid resolved event")
        return self


class Group(BaseModel):
    alerts: Annotated[list[Alert], Field(min_length=1, max_length=100)]
    truncatedAlerts: Literal[0] = 0


def authorize(value, name):
    if not matches_token(value, name):
        raise HTTPException(401, "Valid bearer token required", headers={"WWW-Authenticate": "Bearer"})


@router.post("/internal/alertmanager", status_code=204, include_in_schema=False)
async def webhook(request: Request, authorization: Annotated[str | None, Header()] = None):
    authorize(authorization, "PULSE_WEBHOOK_TOKEN")
    body = bytearray()
    async for chunk in request.stream():
        if len(body) + len(chunk) > MAX_BODY:
            raise HTTPException(413, "Webhook body too large")
        body.extend(chunk)
    try:
        group = Group.model_validate_json(body)
    except ValidationError as exc:
        raise HTTPException(422, "Invalid Alertmanager webhook") from exc
    await run_in_threadpool(store.ingest, group.alerts)


@router.get("/v1/incidents", response_model=list[Incident])
def incidents(response: Response, status: IncidentStatus | None = None, severity: IncidentSeverity | None = None,
              server_id: TargetId | None = None, limit: Annotated[int, Query(ge=1, le=100)] = 50,
              offset: Annotated[int, Query(ge=0, le=0)] = 0):
    rows = store.list_incidents(status, severity, server_id, limit + 1, 0)
    response.headers["X-Incident-History-Complete"] = str(len(rows) <= limit).lower()
    return rows[:limit]


@router.get("/v1/incidents/{id}", response_model=Incident)
def detail(id: UUID):
    result = store.incident(id)
    if result is None:
        raise HTTPException(404, "Unknown incident")
    return result


@router.post("/v1/incidents/{id}/ack", response_model=Incident)
def acknowledge(id: UUID, authorization: Annotated[str | None, Header()] = None):
    authorize(authorization, "PULSE_ACK_TOKEN")
    result = store.incident(id, acknowledge=True)
    if result is None:
        raise HTTPException(404, "Unknown incident")
    return result


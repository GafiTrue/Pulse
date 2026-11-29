from uuid import UUID

from fastapi import APIRouter, HTTPException

from app.schemas.models import (
    DiagnosticResponse, Health, Incident, IncidentStatus, MetricsResponse,
    Server, ServerInput, TargetId, Window,
)

router = APIRouter()


def unavailable():
    raise HTTPException(501, "Integration is not implemented")


@router.get("/health", response_model=Health)
def health():
    return Health(status="ok")


@router.get("/v1/servers", response_model=list[Server])
def servers():
    unavailable()


@router.post("/v1/servers", response_model=Server, status_code=201)
def add_server(server: ServerInput):
    unavailable()


@router.get("/v1/servers/{id}/metrics", response_model=MetricsResponse)
def metrics(id: TargetId, window: Window = "15m"):
    unavailable()


@router.get("/v1/incidents", response_model=list[Incident])
def incidents(status: IncidentStatus | None = None):
    unavailable()


@router.post("/v1/incidents/{id}/ack", response_model=Incident)
def acknowledge(id: UUID):
    unavailable()


@router.post("/v1/incidents/{id}/diagnosis", response_model=DiagnosticResponse)
def diagnosis(id: UUID):
    unavailable()

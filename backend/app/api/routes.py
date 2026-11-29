import os
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException

from app.schemas.models import (
    DiagnosticResponse, Health, Incident, IncidentStatus, MetricsResponse,
    Server, ServerInput, TargetId, Window,
)



from app.repositories.targets import register, registered, targets
from app.services.prometheus import Prometheus

router = APIRouter()


def client():
    return Prometheus(os.getenv("PULSE_PROMETHEUS_URL", "http://prometheus:9090"), 3)


def require_target(target, allowed):
    if target not in allowed:
        raise HTTPException(404, "Unknown target")


def unavailable():
    raise HTTPException(501, "Integration is not implemented")


@router.get("/health", response_model=Health)
def health():
    return Health(status="ok")


@router.get("/v1/servers", response_model=list[Server])
def servers(allowed=Depends(targets), prom=Depends(client)):
    return prom.servers(registered(allowed))


@router.post("/v1/servers", response_model=Server, status_code=200)
def add_server(server: ServerInput, allowed=Depends(targets), prom=Depends(client)):
    require_target(server.target_id, allowed)
    result = prom.servers([server.target_id])[0]
    register(server.target_id)
    return result


@router.get("/v1/servers/{id}/metrics", response_model=MetricsResponse)
def metrics(id: TargetId, window: Window = "15m", allowed=Depends(targets), prom=Depends(client)):
    require_target(id, registered(allowed))
    return prom.metrics(id, window)


@router.get("/v1/incidents", response_model=list[Incident])
def incidents(status: IncidentStatus | None = None):
    unavailable()


@router.post("/v1/incidents/{id}/ack", response_model=Incident)
def acknowledge(id: UUID):
    unavailable()


@router.post("/v1/incidents/{id}/diagnosis", response_model=DiagnosticResponse)
def diagnosis(id: UUID):
    unavailable()

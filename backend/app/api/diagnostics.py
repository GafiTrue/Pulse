import anyio
from fastapi import APIRouter, Depends, HTTPException, Request
from starlette.concurrency import run_in_threadpool
from uuid import UUID

from app.api.routes import client
from app.core.errors import error
from app.api.incidents import authorize
from app.repositories import diagnostics, incidents
from app.schemas.models import DiagnosticResponse
from app.services.diagnostic_llm import ProviderError
from app.services.diagnostics import build, collect

router = APIRouter(prefix="/v1/incidents/{id}/diagnosis")


@router.get("", response_model=DiagnosticResponse)
def previous(id: UUID):
    result = diagnostics.latest(id)
    if result is None:
        raise HTTPException(404, "No saved diagnosis")
    return result


@router.post("", response_model=DiagnosticResponse)
async def diagnose(id: UUID, request: Request, prom=Depends(client)):
    authorize(request.headers.get("authorization"), "PULSE_DIAGNOSTIC_TOKEN")
    incident = await run_in_threadpool(incidents.incident, id)
    if incident is None:
        raise HTTPException(404, "Unknown incident")
    lease, conflict = await run_in_threadpool(diagnostics.acquire, id)
    if conflict:
        return error(request, 409 if conflict == "diagnosis_in_progress" else 429, conflict,
                     "Diagnosis already running or temporarily limited")
    result = None
    try:
        related = await run_in_threadpool(incidents.list_incidents, None, None, incident.server_id, 20, 0)
        context = await run_in_threadpool(collect, incident, prom, related)
        result = await build(incident, *context)
        return result
    except ProviderError as exc:
        return error(request, exc.status, exc.code, "Diagnosis could not be generated")
    finally:
        with anyio.CancelScope(shield=True):
            await run_in_threadpool(diagnostics.finish, id, lease, result)

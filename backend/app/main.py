import json
import logging
from uuid import uuid4

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from starlette.exceptions import HTTPException

from app.api.diagnostics import router as diagnostics_router
from app.api.incidents import router as incidents_router
from app.api.routes import router
from app.core.auth import protect
from app.core.config import log_level
from app.core.errors import error, http_error, validation_error
from app.schemas.models import ErrorResponse

logger = logging.getLogger("pulse.http")
logger.setLevel(log_level())
logger.addHandler(logging.StreamHandler())
logger.propagate = False
app = FastAPI(title="Pulse API", version="0.2.0")
app.add_exception_handler(HTTPException, http_error)
app.add_exception_handler(RequestValidationError, validation_error)
app.include_router(router, responses={code: {"model": ErrorResponse} for code in (404, 422, 500, 501, 503)})


@app.middleware("http")
async def log_request(request: Request, call_next):
    request.state.request_id = str(uuid4())
    try:
        response = protect(request)
        if response is None:
            response = await call_next(request)
    except Exception as exc:
        logger.error(json.dumps({"event": "unexpected_exception", "request_id": request.state.request_id,
                                 "exception_type": type(exc).__name__}))
        response = error(request, 500, "internal_error", "Internal server error")
    response.headers["X-Request-ID"] = request.state.request_id
    route = request.scope.get("route")
    logger.log(logging.ERROR if response.status_code >= 500 else logging.INFO, json.dumps({
        "event": "http_request", "method": request.method,
        "route": getattr(route, "path", None), "status": response.status_code,
        "request_id": request.state.request_id,
    }))
    return response

app.include_router(incidents_router, responses={code: {"model": ErrorResponse} for code in (401, 404, 422, 500)})
app.include_router(diagnostics_router, responses={code: {"model": ErrorResponse} for code in (401, 403, 404, 409, 429, 502, 503, 504)})

from fastapi import Request
from fastapi.responses import JSONResponse
from fastapi.exceptions import RequestValidationError
from starlette.exceptions import HTTPException

from app.schemas.models import ErrorResponse


def error(request, status, code, message, headers=None):
    body = ErrorResponse(code=code, message=message, request_id=request.state.request_id)
    return JSONResponse(body.model_dump(mode="json"), status_code=status, headers=headers)


async def http_error(request: Request, exc: HTTPException):
    codes = {404: "not_found", 405: "method_not_allowed", 501: "not_implemented", 503: "prometheus_unavailable"}
    return error(request, exc.status_code, codes.get(exc.status_code, "http_error"), str(exc.detail), exc.headers)


async def validation_error(request: Request, exc: RequestValidationError):
    return error(request, 422, "invalid_request", "Request failed validation")

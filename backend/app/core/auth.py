import hmac
import os

from fastapi import Request

from app.core.errors import error


def matches_token(value: str | None, variable: str) -> bool:
    secret = os.getenv(variable, "")
    return len(secret) >= 32 and hmac.compare_digest(
        (value or "").encode(), ("Bearer " + secret).encode()
    )


def protect(request: Request):
    # Use the same ASGI path the router matches, independent of URL reconstruction.
    path = request.scope["path"]
    headers = request.headers.getlist("authorization")
    if len(headers) > 1:
        return unauthorized(request)
    if (request.method, path) in {("GET", "/internal/health"), ("POST", "/internal/alertmanager")}:
        return None
    if os.getenv("PULSE_REQUIRE_AUTH", "0") == "0":
        return None
    credentials = headers[0] if headers else None
    read = request.method in {"GET", "HEAD"}
    if read:
        roles = ("PULSE_READ_TOKEN", "PULSE_ACK_TOKEN", "PULSE_REGISTER_TOKEN", "PULSE_DIAGNOSTIC_TOKEN")
    elif path == "/v1/servers" and request.method == "POST":
        roles = ("PULSE_REGISTER_TOKEN",)
    elif path.startswith("/v1/incidents/") and path.endswith("/diagnosis") and request.method == "POST":
        roles = ("PULSE_DIAGNOSTIC_TOKEN",)
    elif path.startswith("/v1/incidents/") and path.endswith("/ack") and request.method == "POST":
        roles = ("PULSE_ACK_TOKEN",)
    else:
        roles = ()
    if any(matches_token(credentials, role) for role in roles):
        return None
    if any(matches_token(credentials, role) for role in
           ("PULSE_READ_TOKEN", "PULSE_ACK_TOKEN", "PULSE_REGISTER_TOKEN", "PULSE_DIAGNOSTIC_TOKEN")):
        return error(request, 403, "forbidden", "Insufficient permission")
    return unauthorized(request)


def unauthorized(request):
    return error(request, 401, "unauthorized", "Valid bearer token required",
                 {"WWW-Authenticate": "Bearer"})

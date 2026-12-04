"""OAuth and native v1 request handling for GigaChat."""
import re
import ssl
from functools import lru_cache
from time import monotonic, time
from uuid import uuid4

import anyio
import httpx

from app.services.llm_http import ProviderError, post_json

OAUTH_URL = "https://ngw.devices.sberbank.ru:9443/api/v2/oauth"
CHAT_URL = "https://api.giga.chat/v1/chat/completions"
MODEL = "GigaChat-3-Ultra"


def tls_context(ca_file):
    try:
        context = ssl.create_default_context()
        context.load_verify_locations(cafile=ca_file)
        return context
    except (OSError, ValueError) as exc:
        raise ProviderError("llm_invalid_config", 503) from exc


class GigaChat:
    def __init__(self, authorization_key, scope, context):
        self._key = authorization_key
        self._scope = scope
        self._tls = context
        self._token = None
        self._refresh_at = 0.0
        self._lock = anyio.Lock()

    async def _access_token(self, client):
        async with self._lock:
            if self._token and monotonic() < self._refresh_at:
                return self._token
            self._token = None
            payload = await post_json(
                client, OAUTH_URL, data={"scope": self._scope},
                headers={
                    "Authorization": "Basic " + self._key,
                    "Accept": "application/json",
                    "RqUID": str(uuid4()),
                },
            )
            token, expires = payload["access_token"], payload["expires_at"]
            if (not isinstance(token, str) or not token or
                    not all(33 <= ord(char) <= 126 for char in token) or type(expires) is not int):
                raise ProviderError("llm_invalid_response")
            # The REST examples use both seconds and milliseconds since the epoch.
            expiry = expires / 1000 if expires >= 10**12 else expires
            remaining = min(1800, expiry - time())
            if remaining <= 0:
                raise ProviderError("llm_invalid_response")
            self._token = token
            self._refresh_at = monotonic() + max(0, remaining - 60)
            return token

    async def complete(self, messages, schema, timeout):
        async with httpx.AsyncClient(timeout=timeout, verify=self._tls, trust_env=False,
                                     follow_redirects=False) as client:
            token = await self._access_token(client)
            try:
                result = await post_json(
                    client, CHAT_URL,
                    headers={"Authorization": "Bearer " + token, "Accept": "application/json"},
                    json={"model": MODEL, "max_tokens": 400, "temperature": 0.01,
                          "messages": messages, "stream": False,
                          "response_format": {"type": "json_schema", "schema": schema, "strict": True}},
                )
            except ProviderError as exc:
                if exc.code == "llm_provider_auth":
                    async with self._lock:
                        if self._token == token:
                            self._token = None
                # A new diagnosis can acquire a fresh token. Never replay a chat request.
                raise
        choice = result["choices"][0]
        if choice["finish_reason"] != "stop":
            raise ProviderError("llm_invalid_response")
        return choice["message"]["content"]


@lru_cache(maxsize=1)
def adapter(authorization_key, scope, ca_file):
    if not authorization_key or not ca_file:
        raise ProviderError("llm_not_configured", 503)
    if not re.fullmatch(r"[A-Za-z0-9+/]+={0,2}", authorization_key) or scope != "GIGACHAT_API_PERS":
        raise ProviderError("llm_invalid_config", 503)
    return GigaChat(authorization_key, scope, tls_context(ca_file))

import json
import os
from urllib.parse import urlsplit

import anyio
import httpx
from pydantic import BaseModel, ConfigDict, Field, ValidationError
from typing import Literal

Cause = Literal["target_unreachable", "cpu_pressure", "memory_pressure", "disk_pressure", "insufficient_data"]
Confidence = Literal["low", "medium", "high"]


class Candidate(BaseModel):
    model_config = ConfigDict(extra="forbid")
    cause: Cause
    uncertainty: Confidence
    evidence: list[str] = Field(min_length=1, max_length=6)


class ModelAnswer(BaseModel):
    model_config = ConfigDict(extra="forbid")
    hypotheses: list[Candidate] = Field(min_length=1, max_length=4)


class ProviderError(Exception):
    def __init__(self, code, status=502):
        super().__init__(code)
        self.code = code
        self.status = status


async def analyze(context, allowed):
    mode = os.getenv("PULSE_LLM_MODE", "live")
    if mode == "fixture":
        cause = next((code for code in allowed if code != "insufficient_data"), "insufficient_data")
        return "fixture", ModelAnswer(hypotheses=[
            Candidate(cause=cause, uncertainty="high", evidence=allowed[cause][:1])
        ])
    base = os.getenv("PULSE_LLM_BASE_URL", "")
    key = os.getenv("PULSE_LLM_API_KEY", "")
    model = os.getenv("PULSE_LLM_MODEL", "")
    if not key or not model or not base:
        raise ProviderError("llm_not_configured", 503)
    uri = urlsplit(base)
    if uri.scheme != "https" or not uri.hostname or uri.username or uri.password or uri.query or uri.fragment:
        raise ProviderError("llm_invalid_config", 503)
    try:
        timeout = min(30.0, max(1.0, float(os.getenv("PULSE_LLM_TIMEOUT", "15"))))
    except ValueError as exc:
        raise ProviderError("llm_invalid_config", 503) from exc

    instruction = (
        "Select plausible incident hypotheses using only these structured observations. "
        "Return JSON only: {\"hypotheses\":[{\"cause\": code, \"uncertainty\": \"low|medium|high\", "
        "\"evidence\": [observation IDs]}]}. Use only the provided cause and evidence mappings. "
        "Uncertainty refers to the cause, not the observation. Do not return prose, amounts, logs, or commands."
    )
    body = {
        "model": model, "max_tokens": 400, "temperature": 0,
        "response_format": {"type": "json_object"},
        "messages": [{"role": "system", "content": instruction}, {
            "role": "user", "content": json.dumps({"observations": context, "allowed": allowed})
        }],
    }
    try:
        with anyio.fail_after(timeout):
            async with httpx.AsyncClient(timeout=timeout, trust_env=False) as client:
                async with client.stream("POST", base.rstrip("/") + "/chat/completions",
                                         headers={"Authorization": "Bearer " + key}, json=body) as response:
                    if response.status_code == 429:
                        raise ProviderError("llm_rate_limit", 429)
                    response.raise_for_status()
                    data = bytearray()
                    async for chunk in response.aiter_bytes():
                        if len(data) + len(chunk) > 32768:
                            raise ProviderError("llm_invalid_response")
                        data.extend(chunk)
        envelope = json.loads(data)
        return "live", ModelAnswer.model_validate_json(envelope["choices"][0]["message"]["content"])
    except (TimeoutError, httpx.TimeoutException) as exc:
        raise ProviderError("llm_timeout", 504) from exc
    except httpx.HTTPError as exc:
        raise ProviderError("llm_unavailable", 503) from exc
    except (ValueError, KeyError, TypeError, IndexError, ValidationError) as exc:
        raise ProviderError("llm_invalid_response") from exc

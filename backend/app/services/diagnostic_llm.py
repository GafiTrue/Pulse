import json
import math
import os
from typing import Literal
from urllib.parse import urlsplit

import anyio
import httpx
from pydantic import BaseModel, ConfigDict, Field, ValidationError

from app.services import gigachat
from app.services.llm_http import ProviderError, post_json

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


def gigachat_schema():
    schema = ModelAnswer.model_json_schema()
    # Inline the only reference for the v1 structured response request.
    schema["properties"]["hypotheses"]["items"] = schema.pop("$defs")["Candidate"]
    return schema


async def openai_completion(messages, timeout):
    base = os.getenv("PULSE_LLM_BASE_URL", "")
    key = os.getenv("PULSE_LLM_API_KEY", "")
    model = os.getenv("PULSE_LLM_MODEL", "")
    if not key or not model or not base:
        raise ProviderError("llm_not_configured", 503)
    try:
        uri = urlsplit(base)
        if uri.scheme != "https" or not uri.hostname or uri.username or uri.password or uri.query or uri.fragment:
            raise ValueError
    except ValueError as exc:
        raise ProviderError("llm_invalid_config", 503) from exc
    async with httpx.AsyncClient(timeout=timeout, trust_env=False) as client:
        envelope = await post_json(
            client, base.rstrip("/") + "/chat/completions",
            headers={"Authorization": "Bearer " + key},
            json={"model": model, "max_tokens": 400, "temperature": 0,
                  "response_format": {"type": "json_object"}, "messages": messages},
        )
    return envelope["choices"][0]["message"]["content"]


async def analyze(context, allowed):
    if os.getenv("PULSE_LLM_MODE", "live") == "fixture":
        cause = next((code for code in allowed if code != "insufficient_data"), "insufficient_data")
        return "fixture", ModelAnswer(hypotheses=[
            Candidate(cause=cause, uncertainty="high", evidence=allowed[cause][:1])
        ])
    provider = os.getenv("PULSE_LLM_PROVIDER", "openai")
    try:
        configured_timeout = float(os.getenv("PULSE_LLM_TIMEOUT", "15"))
        if not math.isfinite(configured_timeout):
            raise ValueError
        timeout = min(30.0, max(1.0, configured_timeout))
    except ValueError as exc:
        raise ProviderError("llm_invalid_config", 503) from exc

    instruction = (
        "Select plausible incident hypotheses using only these structured observations. "
        "Return JSON only: {\"hypotheses\":[{\"cause\": code, \"uncertainty\": \"low|medium|high\", "
        "\"evidence\": [observation IDs]}]}. Use only the provided cause and evidence mappings. "
        "Uncertainty refers to the cause, not the observation. Do not return prose, amounts, logs, or commands."
    )
    messages = [
        {"role": "system", "content": instruction},
        {"role": "user", "content": json.dumps({"observations": context, "allowed": allowed})},
    ]
    try:
        with anyio.fail_after(timeout):
            if provider == "openai":
                content = await openai_completion(messages, timeout)
            elif provider == "gigachat":
                client = gigachat.adapter(
                    os.getenv("PULSE_GIGACHAT_AUTHORIZATION_KEY", ""),
                    os.getenv("PULSE_GIGACHAT_SCOPE", "GIGACHAT_API_PERS"),
                    os.getenv("PULSE_GIGACHAT_CA_FILE", ""),
                )
                content = await client.complete(messages, gigachat_schema(), timeout)
            else:
                raise ProviderError("llm_invalid_config", 503)
        return "live", ModelAnswer.model_validate_json(content)
    except (TimeoutError, httpx.TimeoutException) as exc:
        raise ProviderError("llm_timeout", 504) from exc
    except httpx.HTTPError as exc:
        raise ProviderError("llm_unavailable", 503) from exc
    except (ValueError, KeyError, TypeError, IndexError, ValidationError) as exc:
        raise ProviderError("llm_invalid_response") from exc

import json


class ProviderError(Exception):
    def __init__(self, code, status=502):
        super().__init__(code)
        self.code = code
        self.status = status


async def post_json(client, url, **kwargs):
    async with client.stream("POST", url, **kwargs) as response:
        if response.status_code in {401, 403}:
            raise ProviderError("llm_provider_auth", 503)
        if response.status_code == 429:
            raise ProviderError("llm_rate_limit", 429)
        response.raise_for_status()
        data = bytearray()
        async for chunk in response.aiter_bytes():
            if len(data) + len(chunk) > 32768:
                raise ProviderError("llm_invalid_response")
            data.extend(chunk)
    return json.loads(data)

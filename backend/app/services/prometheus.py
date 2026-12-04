import math
from datetime import datetime, timezone
from time import time
import anyio
import httpx


from fastapi import HTTPException

from app.schemas.models import MetricPoint, MetricSeries, MetricsResponse, Server

UNITS = {"cpu": "%", "ram": "%", "disk": "%", "network": "bytes/s",
         "uptime": "seconds", "availability": "boolean"}
STEP = 30


def number(value):
    if isinstance(value, bool):
        return None
    try:
        parsed = float(value)
    except (ValueError, TypeError, OverflowError):
        return None
    return parsed if math.isfinite(parsed) and parsed >= 0 else None


def series(metric, rows, start, end):
    values = {}
    for timestamp, raw in (rows[0]["values"] if rows else []):
        value = number(raw)
        if value is not None and ((UNITS[metric] == "%" and value > 100) or
                                  (metric == "availability" and value not in (0, 1))):
            value = None
        values[timestamp] = value
    return MetricSeries(metric=metric, points=[
        MetricPoint(timestamp=datetime.fromtimestamp(t, timezone.utc),
                    value=values.get(t), unit=UNITS[metric])
        for t in range(start, end + 1, STEP)
    ])


class Prometheus:
    def __init__(self, base_url, timeout):
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout

    async def fetch(self, endpoint, params):
        with anyio.fail_after(self.timeout):
            async with httpx.AsyncClient(timeout=self.timeout, trust_env=False) as client:
                response = await client.get(f"{self.base_url}/api/v1/{endpoint}", params=params)
                response.raise_for_status()
                return response.json()

    def query(self, expression, **interval):
        endpoint = "query_range" if interval else "query"
        try:
            payload = anyio.run(self.fetch, endpoint, {"query": expression, **interval})
            data = payload["data"]
            expected = "matrix" if interval else "vector"
            if payload["status"] != "success" or data["resultType"] != expected:
                raise ValueError("Unexpected result")
            rows = data["result"]
            if not isinstance(rows, list):
                raise ValueError("Expected rows")
            seen = set()
            for row in rows:
                labels = row["metric"]
                target = labels["target_id"]
                if not isinstance(target, str) or not target:
                    raise ValueError("Invalid target label")
                name = labels["__name__"] if interval else ""
                if interval and name not in {f"pulse:{metric}" for metric in UNITS}:
                    raise ValueError("Unexpected series")
                key = (target, name)
                if key in seen:
                    raise ValueError("Duplicate series")
                seen.add(key)
                samples = row["values"] if interval else [row["value"]]
                if not isinstance(samples, list):
                    raise ValueError("Expected samples")
                for pair in samples:
                    if not isinstance(pair, list) or len(pair) != 2:
                        raise ValueError("Expected timestamp and sample")
                    stamp, raw = pair
                    if type(stamp) not in (int, float) or not math.isfinite(stamp) or not isinstance(raw, str):
                        raise ValueError("Invalid sample encoding")
            return rows
        except (httpx.HTTPError, TimeoutError, ValueError, KeyError, TypeError, OverflowError) as exc:
            raise HTTPException(503, "Prometheus unavailable") from exc

    def servers(self, targets):
        rows = self.query("min by (target_id) (up{job=\"nodes\"})")
        statuses = {row["metric"].get("target_id"): number(row["value"][1]) for row in rows}
        return [Server(id=target, status={1: "up", 0: "down"}.get(statuses.get(target), "unknown"))
                for target in targets]

    def metrics(self, target, window, at=None):
        end = int(time() if at is None else at) // STEP * STEP
        start = end - (900 if window == "15m" else 3600)
        resources = "|".join(f"pulse:{name}" for name in UNITS if name != "availability")
        selector = f'target_id="{target}"'
        availability = f"pulse:availability{{{selector}}}"
        expression = (f'({{__name__=~"{resources}",{selector}}} and on(target_id) '
                      f'({availability} == 1)) or on(__name__, target_id) {availability}')
        rows = self.query(expression, start=start, end=end, step=STEP)
        if any(row["metric"]["target_id"] != target for row in rows):
            raise HTTPException(503, "Prometheus unavailable")
        by_name = {row["metric"]["__name__"]: [row] for row in rows}
        result = [series(name, by_name.get(f"pulse:{name}", []), start, end) for name in UNITS]
        return MetricsResponse(server_id=target, window=window, window_end=datetime.fromtimestamp(end, timezone.utc), series=result)

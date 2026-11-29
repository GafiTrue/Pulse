import json
import math
from datetime import datetime, timezone
from time import time
from urllib.error import URLError
from urllib.parse import urlencode
from urllib.request import urlopen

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

    def query(self, expression, **interval):
        endpoint = "query_range" if interval else "query"
        url = f"{self.base_url}/api/v1/{endpoint}?" + urlencode({"query": expression, **interval})
        try:
            with urlopen(url, timeout=self.timeout) as response:
                payload = json.load(response)
            data = payload["data"]
            expected = "matrix" if interval else "vector"
            if payload["status"] != "success" or data["resultType"] != expected or not isinstance(data["result"], list):
                raise ValueError("Unexpected result")
            return data["result"]
        except (URLError, OSError, ValueError, KeyError, TypeError) as exc:
            raise HTTPException(503, "Prometheus unavailable") from exc

    def servers(self, targets):
        rows = self.query("min by (target_id) (up{job=\"nodes\"})")
        statuses = {row["metric"].get("target_id"): number(row["value"][1]) for row in rows}
        return [Server(id=target, status={1: "up", 0: "down"}.get(statuses.get(target), "unknown"))
                for target in targets]

    def metrics(self, target, window):
        end = int(time()) // STEP * STEP
        start = end - (900 if window == "15m" else 3600)
        result = []
        for metric in UNITS:
            selector = f'{{target_id="{target}"}}'
            expr = f"pulse:{metric}{selector}"
            if metric != "availability":
                expr += f" and on(target_id) (pulse:availability{selector} == 1)"
            rows = self.query(expr, start=start, end=end, step=STEP)
            result.append(series(metric, rows, start, end))
        return MetricsResponse(server_id=target, window=window, series=result)

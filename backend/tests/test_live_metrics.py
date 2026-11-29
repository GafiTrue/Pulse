import json
import os
import time
from urllib.request import urlopen

import pytest


@pytest.mark.skipif("PULSE_TEST_URL" not in os.environ, reason="requires Compose stand")
def test_live_exporter():
    base = os.environ["PULSE_TEST_URL"]
    deadline = time.monotonic() + 150
    while True:
        with urlopen(base + "/v1/servers", timeout=10) as response:
            servers = json.load(response)
        with urlopen(base + "/v1/servers/demo-node/metrics?window=15m", timeout=30) as response:
            series = json.load(response)["series"]
        latest = {row["metric"]: [p["value"] for p in row["points"] if p["value"] is not None]
                  for row in series}
        if servers == [{"id": "demo-node", "status": "up"}] and all(latest.values()):
            break
        assert time.monotonic() < deadline, {key: len(values) for key, values in latest.items()}
        time.sleep(5)
    assert set(latest) == {"cpu", "ram", "disk", "network", "uptime", "availability"}
    with urlopen(base + "/v1/servers/demo-node/metrics?window=1h", timeout=30) as response:
        assert all(len(row["points"]) == 121 for row in json.load(response)["series"])

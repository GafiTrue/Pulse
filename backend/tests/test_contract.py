import json
import os
import unittest
from urllib.request import urlopen


class ContractTest(unittest.TestCase):
    def get_json(self, path):
        port = os.environ.get("PULSE_PORT", "8000")
        base_url = os.environ.get("PULSE_TEST_URL", f"http://127.0.0.1:{port}")
        with urlopen(f"{base_url}{path}", timeout=5) as response:
            self.assertEqual(response.status, 200)
            return json.load(response)

    def test_health(self):
        self.assertEqual(self.get_json("/health"), {"status": "ok"})

    def test_openapi_describes_health(self):
        spec = self.get_json("/openapi.json")
        response = spec["paths"]["/health"]["get"]["responses"]["200"]
        schema = response["content"]["application/json"]["schema"]
        model = spec["components"]["schemas"][schema["$ref"].split("/")[-1]]
        self.assertIn("status", model["required"])
        self.assertEqual(model["properties"]["status"]["const"], "ok")

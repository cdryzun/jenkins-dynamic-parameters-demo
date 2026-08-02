import json
import threading
import unittest
from urllib.error import HTTPError
from urllib.request import urlopen

from server import create_server


class VersionApiTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = create_server("127.0.0.1", 0)
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()
        cls.base_url = f"http://127.0.0.1:{cls.server.server_port}"

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        cls.thread.join(timeout=5)

    def get_json(self, path):
        with urlopen(f"{self.base_url}{path}", timeout=2) as response:
            return response.status, dict(response.headers), json.load(response)

    def test_health_endpoint(self):
        status, headers, body = self.get_json("/healthz")

        self.assertEqual(status, 200)
        self.assertEqual(body, {"status": "ok"})
        self.assertEqual(headers["Cache-Control"], "no-store")

    def test_versions_are_filtered_by_module(self):
        status, _, body = self.get_json("/versions?module=core")

        self.assertEqual(status, 200)
        self.assertEqual(body["module"], "core")
        self.assertEqual(
            {item["type"] for item in body["versions"]},
            {"release", "commit"},
        )
        self.assertTrue(all(item["version"] for item in body["versions"]))

    def test_missing_module_is_rejected(self):
        with self.assertRaises(HTTPError) as context:
            self.get_json("/versions")

        self.assertEqual(context.exception.code, 400)
        self.assertEqual(
            json.load(context.exception),
            {"error": "module query parameter is required"},
        )

    def test_unknown_module_is_rejected(self):
        with self.assertRaises(HTTPError) as context:
            self.get_json("/versions?module=unknown")

        self.assertEqual(context.exception.code, 404)
        self.assertEqual(json.load(context.exception), {"error": "unknown module"})

    def test_unknown_path_is_rejected(self):
        with self.assertRaises(HTTPError) as context:
            self.get_json("/missing")

        self.assertEqual(context.exception.code, 404)


if __name__ == "__main__":
    unittest.main()

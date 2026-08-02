#!/usr/bin/env python3
import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse


VERSION_CATALOG = {
    "core": [
        {"version": "v2.3.1", "type": "release"},
        {"version": "v2.2.0", "type": "release"},
        {"version": "8f2c4a1", "type": "commit"},
    ],
    "media": [
        {"version": "v1.8.0", "type": "release"},
        {"version": "v1.7.4", "type": "release"},
        {"version": "4bd39e7", "type": "commit"},
    ],
    "utils": [
        {"version": "v3.1.0", "type": "release"},
        {"version": "v3.0.2", "type": "release"},
        {"version": "c731d5b", "type": "commit"},
    ],
}


class VersionApiHandler(BaseHTTPRequestHandler):
    server_version = "VersionApiDemo/1.0"

    def do_GET(self):
        request = urlparse(self.path)
        if request.path == "/healthz":
            self.write_json(200, {"status": "ok"})
            return
        if request.path != "/versions":
            self.write_json(404, {"error": "not found"})
            return

        modules = parse_qs(request.query, keep_blank_values=True).get("module", [])
        if len(modules) != 1 or not modules[0]:
            self.write_json(400, {"error": "module query parameter is required"})
            return

        module = modules[0]
        versions = VERSION_CATALOG.get(module)
        if versions is None:
            self.write_json(404, {"error": "unknown module"})
            return

        self.write_json(200, {"module": module, "versions": versions})

    def write_json(self, status, payload):
        body = json.dumps(payload, separators=(",", ":")).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, format_string, *args):
        print(f"{self.client_address[0]} - {format_string % args}")


def create_server(host="0.0.0.0", port=8000):
    if not 0 <= port <= 65535:
        raise ValueError("port must be between 0 and 65535")
    return ThreadingHTTPServer((host, port), VersionApiHandler)


def main():
    host = os.environ.get("HOST", "0.0.0.0")
    port = int(os.environ.get("PORT", "8000"))
    server = create_server(host, port)
    print(f"Version API listening on http://{host}:{server.server_port}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()

import json
import threading
import urllib.error
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

import pytest

from rci.reporting.diagnostics import SupabaseRestClient

REPO_ROOT = Path(__file__).resolve().parents[2]


def test_packaged_schema_matches_canonical_schema() -> None:
    canonical = (REPO_ROOT / "schemas" / "telemetry_event.schema.json").read_text(encoding="utf-8")
    packaged = (
        REPO_ROOT / "analytics" / "src" / "rci" / "schemas" / "telemetry_event.schema.json"
    ).read_text(encoding="utf-8")
    assert packaged == canonical


def test_supabase_rest_client_retries_5xx_and_paginates(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    monkeypatch.setenv("NO_PROXY", "127.0.0.1,localhost")
    monkeypatch.delenv("HTTP_PROXY", raising=False)
    monkeypatch.delenv("http_proxy", raising=False)
    state = {"get_calls": 0, "post_calls": 0, "paths": []}

    class _Handler(BaseHTTPRequestHandler):
        def log_message(self, format: str, *args: object) -> None:
            return

        def do_GET(self) -> None:
            state["get_calls"] += 1
            state["paths"].append(self.path)
            if state["get_calls"] == 1:
                self.send_response(503)
                self.end_headers()
                return
            if "id=gt.0" in self.path:
                body = json.dumps([{"id": 1, "event_id": "e1"}]).encode("utf-8")
            else:
                body = json.dumps([]).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(body)

        def do_POST(self) -> None:
            length = int(self.headers.get("Content-Length", "0"))
            if length > 0:
                self.rfile.read(length)
            state["post_calls"] += 1
            state["paths"].append(self.path)
            self.send_response(201)
            self.end_headers()

    server = HTTPServer(("127.0.0.1", 0), _Handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        client = SupabaseRestClient(
            f"http://127.0.0.1:{server.server_port}",
            "test-service-role",
            max_retries=2,
            base_backoff_seconds=0.01,
        )
        rows = client.fetch_telemetry_events(since_iso="2026-10-03T10:00:00Z", page_size=1)
        assert len(rows) == 1
        assert state["get_calls"] == 3  # 1x 503 + page 1 + empty page 2

        count = client.upsert_public_cell_stats([{"coarse_cell_id": "tv2nz4y"}])
        assert count == 1
        assert any("on_conflict=coarse_cell_id" in p for p in state["paths"])
    finally:
        server.shutdown()
        server.server_close()


def test_supabase_rest_client_raises_after_exhausted_retries(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    monkeypatch.setenv("NO_PROXY", "127.0.0.1,localhost")
    monkeypatch.delenv("HTTP_PROXY", raising=False)
    monkeypatch.delenv("http_proxy", raising=False)
    class _Always503Handler(BaseHTTPRequestHandler):
        def log_message(self, format: str, *args: object) -> None:
            return

        def do_GET(self) -> None:
            self.send_response(503)
            self.end_headers()

    server = HTTPServer(("127.0.0.1", 0), _Always503Handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        client = SupabaseRestClient(
            f"http://127.0.0.1:{server.server_port}",
            "test-service-role",
            max_retries=1,
            base_backoff_seconds=0.01,
        )
        with pytest.raises(urllib.error.HTTPError):
            client.fetch_telemetry_events()
    finally:
        server.shutdown()
        server.server_close()

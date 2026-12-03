"""Analytics-to-Supabase diagnostic and public_cell_stats sync runner."""

from __future__ import annotations

import argparse
import json
import os
import urllib.error
import urllib.request
from pathlib import Path

from rci.config.loader import load_thresholds
from rci.evidence.pipeline import _window_bounds, run_diagnostic_pipeline
from rci.features.engineering import extract_cell_features
from rci.preprocessing.aggregation import CellGroup, rollup_cells_for_privacy
from rci.preprocessing.cleaning import deduplicate_events, filter_cellular_events
from rci.preprocessing.validation import validate_events
from rci.spatial.neighbors import decode_geohash_bounds


def load_env_file(env_path: Path) -> dict[str, str]:
    """Load KEY=VALUE pairs from a .env file without overwriting existing env vars."""
    loaded: dict[str, str] = {}
    if not env_path.exists():
        return loaded
    for raw_line in env_path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, val = line.split("=", 1)
        loaded[key.strip()] = val.strip()
    return loaded


def geohash_to_wkt_polygon(geohash: str) -> str:
    """Build an EWKT SRID=4326 polygon strictly from geohash bounds (never raw GPS)."""
    b = decode_geohash_bounds(geohash)
    lon_min, lon_max = b["lon_min"], b["lon_max"]
    lat_min, lat_max = b["lat_min"], b["lat_max"]
    return (
        f"SRID=4326;POLYGON(("
        f"{lon_min} {lat_min}, {lon_max} {lat_min}, "
        f"{lon_max} {lat_max}, {lon_min} {lat_max}, {lon_min} {lat_min}))"
    )


def build_public_cell_stat_row(group: CellGroup, features: dict) -> dict:
    """Build a public_cell_stats record for a threshold-eligible cell group."""
    win_start, win_end = _window_bounds(group.events)
    return {
        "coarse_cell_id": group.coarse_cell_id,
        "geohash_precision": group.geohash_precision,
        "window_start": win_start,
        "window_end": win_end,
        "network_type": group.network_type,
        "operator_class": None,
        "cell_geom": geohash_to_wkt_polygon(group.coarse_cell_id),
        "observation_count": group.observation_count,
        "distinct_session_count": group.distinct_session_count,
        "rsrp_median": features["rsrp_median"],
        "sinr_median": features["sinr_median"],
        "signal_failure_ratio": features["signal_failure_ratio"],
        "download_speed_median_mbps": features["download_speed_median_mbps"],
        "latency_median_ms": features["latency_median_ms"],
    }


class SupabaseRestClient:
    """Minimal PostgREST client using service_role for backend analytics sync."""

    def __init__(self, supabase_url: str, service_role_key: str) -> None:
        self.base_url = supabase_url.rstrip("/")
        self.service_role_key = service_role_key

    def _request(
        self,
        method: str,
        path: str,
        payload: object | None = None,
        extra_headers: dict[str, str] | None = None,
    ) -> object:
        headers = {
            "apikey": self.service_role_key,
            "Authorization": f"Bearer {self.service_role_key}",
            "Content-Type": "application/json",
        }
        if extra_headers:
            headers.update(extra_headers)
        data = None if payload is None else json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(
            f"{self.base_url}{path}", data=data, headers=headers, method=method
        )
        with urllib.request.urlopen(req, timeout=20) as resp:
            raw = resp.read().decode("utf-8")
            return json.loads(raw) if raw else {}

    def fetch_telemetry_events(self, limit: int = 5000) -> list[dict]:
        path = f"/rest/v1/telemetry_events?select=*&order=event_time_bucket.desc&limit={limit}"
        return list(self._request("GET", path))  # type: ignore[arg-type]

    def upsert_diagnostics(self, rows: list[dict]) -> int:
        if not rows:
            return 0
        self._request(
            "POST",
            "/rest/v1/cell_diagnostics?on_conflict=diagnostic_id",
            payload=rows,
            extra_headers={"Prefer": "resolution=merge-duplicates,return=minimal"},
        )
        return len(rows)

    def insert_public_cell_stats(self, rows: list[dict]) -> int:
        inserted = 0
        for row in rows:
            try:
                self._request(
                    "POST",
                    "/rest/v1/public_cell_stats",
                    payload=row,
                    extra_headers={"Prefer": "return=minimal"},
                )
                inserted += 1
            except urllib.error.HTTPError as exc:
                if exc.code == 409:
                    continue
                raise
        return inserted


def sync_diagnostics(
    events: list[dict],
    client: SupabaseRestClient | None = None,
    dry_run: bool = False,
) -> dict:
    """Compute public_cell_stats and cell_diagnostics from telemetry events."""
    thresholds = load_thresholds()
    privacy_cfg = thresholds["privacy"]
    features_cfg = thresholds["features"]

    valid_events, rejected = validate_events(events)
    deduped = deduplicate_events(valid_events)
    cellular = filter_cellular_events(deduped)
    groups = rollup_cells_for_privacy(
        cellular,
        min_sessions=int(privacy_cfg["min_distinct_sessions"]),
        min_observations=int(privacy_cfg["min_observations"]),
        precisions=tuple(int(p) for p in privacy_cfg["geohash_rollup_precisions"]),
    )

    public_stats_rows = [
        build_public_cell_stat_row(
            g,
            extract_cell_features(
                g.events,
                local_utc_offset_hours=float(features_cfg["local_utc_offset_hours"]),
            ),
        )
        for g in groups
        if g.privacy_threshold_met
    ]
    diagnostic_rows = run_diagnostic_pipeline(valid_events)

    persisted_stats = 0
    persisted_diags = 0
    if not dry_run and client is not None:
        persisted_stats = client.insert_public_cell_stats(public_stats_rows)
        persisted_diags = client.upsert_diagnostics(diagnostic_rows)

    return {
        "input_events": len(events),
        "rejected_events": len(rejected),
        "public_cell_stats_count": len(public_stats_rows),
        "diagnostics_count": len(diagnostic_rows),
        "persisted_stats": persisted_stats,
        "persisted_diagnostics": persisted_diags,
        "public_cell_stats": public_stats_rows,
        "diagnostics": diagnostic_rows,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Sync NetSense analytics diagnostics to Supabase.")
    parser.add_argument(
        "--dry-run", action="store_true", help="Compute without writing to Supabase."
    )
    parser.add_argument("--limit", type=int, default=5000, help="Max telemetry_events to fetch.")
    args = parser.parse_args()

    repo_root = Path(__file__).resolve().parents[4]
    env_file = load_env_file(repo_root / ".env")
    url = os.environ.get("SUPABASE_URL") or env_file.get("SUPABASE_URL")
    key = os.environ.get("SUPABASE_SERVICE_ROLE_KEY") or env_file.get("SUPABASE_SERVICE_ROLE_KEY")
    if not url or not key:
        raise SystemExit("SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY must be set in env or .env")

    client = SupabaseRestClient(url, key)
    events = client.fetch_telemetry_events(limit=args.limit)
    summary = sync_diagnostics(events, client=client, dry_run=args.dry_run)
    print(
        json.dumps(
            {
                "input_events": summary["input_events"],
                "rejected_events": summary["rejected_events"],
                "public_cell_stats_count": summary["public_cell_stats_count"],
                "diagnostics_count": summary["diagnostics_count"],
                "persisted_stats": summary["persisted_stats"],
                "persisted_diagnostics": summary["persisted_diagnostics"],
            },
            indent=2,
        )
    )


if __name__ == "__main__":
    main()

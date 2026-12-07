"""Analytics-to-Supabase diagnostic and public_cell_stats sync runner."""

from __future__ import annotations

import argparse
import json
import os
import random
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import UTC, datetime, timedelta
from pathlib import Path

from rci.config.loader import load_thresholds
from rci.evidence.connectivity_levels import (
    compute_connectivity_levels_from_stats,
    reconcile_connectivity_levels,
)
from rci.evidence.pipeline import run_diagnostic_pipeline
from rci.features.engineering import extract_cell_features
from rci.preprocessing.aggregation import (
    CellGroup,
    allowed_rollup_precisions,
    rollup_cells_for_privacy,
)
from rci.preprocessing.cleaning import deduplicate_events, filter_cellular_events
from rci.preprocessing.validation import validate_events
from rci.reporting.observability import emit_count_metric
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
    return {
        "coarse_cell_id": group.coarse_cell_id,
        "geohash_precision": group.geohash_precision,
        "window_start": group.window_start,
        "window_end": group.window_end,
        "network_type": group.network_type,
        "operator_class": "",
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
    """PostgREST client using service_role with keyset pagination, batch upserts, and retries."""

    def __init__(
        self,
        supabase_url: str,
        service_role_key: str,
        max_retries: int = 3,
        base_backoff_seconds: float = 0.25,
    ) -> None:
        self.base_url = supabase_url.rstrip("/")
        self.service_role_key = service_role_key
        self.max_retries = max_retries
        self.base_backoff_seconds = base_backoff_seconds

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

        last_exc: Exception | None = None
        for attempt in range(self.max_retries + 1):
            req = urllib.request.Request(
                f"{self.base_url}{path}", data=data, headers=headers, method=method
            )
            try:
                with urllib.request.urlopen(req, timeout=20) as resp:
                    raw = resp.read().decode("utf-8")
                    return json.loads(raw) if raw else {}
            except urllib.error.HTTPError as exc:
                last_exc = exc
                if exc.code < 500 and exc.code != 429:
                    raise
            except (urllib.error.URLError, TimeoutError) as exc:
                last_exc = exc

            if attempt < self.max_retries:
                delay = self.base_backoff_seconds * (2**attempt) + random.uniform(0, 0.1)
                time.sleep(delay)

        assert last_exc is not None
        raise last_exc

    def fetch_telemetry_events(
        self, since_iso: str | None = None, page_size: int = 1000
    ) -> list[dict]:
        """Fetch telemetry events using keyset pagination on id."""
        all_rows: list[dict] = []
        last_id = 0
        while True:
            params = [
                ("select", "*"),
                ("id", f"gt.{last_id}"),
                ("order", "id.asc"),
                ("limit", str(page_size)),
            ]
            if since_iso:
                params.append(("event_time_bucket", f"gte.{since_iso}"))
            query = urllib.parse.urlencode(params)
            batch = list(self._request("GET", f"/rest/v1/telemetry_events?{query}"))  # type: ignore[arg-type]
            if not batch:
                break
            all_rows.extend(batch)
            last_id = int(batch[-1]["id"])
            if len(batch) < page_size:
                break
        return all_rows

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

    def upsert_public_cell_stats(self, rows: list[dict]) -> int:
        if not rows:
            return 0
        on_conflict = "coarse_cell_id,window_start,window_end,network_type,operator_class"
        self._request(
            "POST",
            f"/rest/v1/public_cell_stats?on_conflict={on_conflict}",
            payload=rows,
            extra_headers={"Prefer": "resolution=merge-duplicates,return=minimal"},
        )
        return len(rows)

    def fetch_public_cell_stats_window(
        self,
        since_iso: str,
        page_size: int = 1000,
    ) -> list[dict]:
        """Fetch threshold-eligible public_cell_stats over the evaluation window."""
        all_rows: list[dict] = []
        last_id = 0
        while True:
            query = urllib.parse.urlencode(
                [
                    (
                        "select",
                        "id,coarse_cell_id,geohash_precision,window_start,window_end,"
                        "network_type,operator_class,observation_count,distinct_session_count,"
                        "rsrp_median,sinr_median,signal_failure_ratio",
                    ),
                    ("window_end", f"gte.{since_iso}"),
                    ("distinct_session_count", "gte.10"),
                    ("id", f"gt.{last_id}"),
                    ("order", "id.asc"),
                    ("limit", str(page_size)),
                ]
            )
            batch = self._request("GET", f"/rest/v1/public_cell_stats?{query}")
            if not isinstance(batch, list) or not batch:
                break
            all_rows.extend(batch)
            last_id = int(batch[-1]["id"])
            if len(batch) < page_size:
                break
        return all_rows

    def fetch_existing_connectivity_levels(self, page_size: int = 1000) -> list[dict]:
        """Fetch existing published connectivity_cell_levels slices for lifecycle reconciliation."""
        all_rows: list[dict] = []
        last_id = 0
        while True:
            query = urllib.parse.urlencode(
                [
                    ("select", "id,cell_id,precision,network_type,operator_class,level"),
                    ("id", f"gt.{last_id}"),
                    ("order", "id.asc"),
                    ("limit", str(page_size)),
                ]
            )
            batch = self._request("GET", f"/rest/v1/connectivity_cell_levels?{query}")
            if not isinstance(batch, list) or not batch:
                break
            all_rows.extend(batch)
            last_id = int(batch[-1]["id"])
            if len(batch) < page_size:
                break
        return all_rows

    def upsert_connectivity_levels(self, rows: list[dict]) -> int:
        if not rows:
            return 0
        on_conflict = "cell_id,precision,network_type,operator_class"
        payload = [{k: v for k, v in r.items() if k != "explanation"} for r in rows]
        self._request(
            "POST",
            f"/rest/v1/connectivity_cell_levels?on_conflict={on_conflict}",
            payload=payload,
            extra_headers={"Prefer": "resolution=merge-duplicates,return=minimal"},
        )
        return len(rows)

    def publish_atomic(
        self,
        stats_rows: list[dict],
        diagnostic_rows: list[dict],
        method: str,
        model_version: str,
        input_events: int,
        levels_rows: list[dict] | None = None,
    ) -> tuple[int, int]:
        """Publish stats, diagnostics, levels/history, and analytics_runs atomically."""
        payload_levels = [
            {k: v for k, v in r.items() if k != "explanation"} for r in (levels_rows or [])
        ]
        res = self._request(
            "POST",
            "/rest/v1/rpc/publish_analytics_run",
            payload={
                "p_stats": stats_rows,
                "p_diagnostics": diagnostic_rows,
                "p_method": method,
                "p_model_version": model_version,
                "p_input_events": input_events,
                "p_levels": payload_levels,
            },
        )
        if isinstance(res, dict):
            return int(res.get("published_stats", len(stats_rows))), int(
                res.get("published_diagnostics", len(diagnostic_rows))
            )
        return len(stats_rows), len(diagnostic_rows)

    def record_analytics_run(self, row: dict) -> None:
        self._request("POST", "/rest/v1/analytics_runs", payload=row)

    def retract_stale_slices(
        self,
        window_start_min: str,
        active_diag_ids: set[str],
        active_stat_keys: set[tuple[str, str, str, str]],
        method: str = "rules",
        max_retract_fraction: float = 0.5,
        dry_run: bool = False,
    ) -> int:
        """Delete stale published slices in the recomputed window."""
        diag_q = urllib.parse.urlencode(
            [
                ("select", "diagnostic_id"),
                ("analysis_window_start", f"gte.{window_start_min}"),
                ("classification_method", f"eq.{method}"),
            ]
        )
        existing_diags = list(self._request("GET", f"/rest/v1/cell_diagnostics?{diag_q}"))  # type: ignore[arg-type]
        stale_diag_ids = [
            str(row["diagnostic_id"])
            for row in existing_diags
            if str(row["diagnostic_id"]) not in active_diag_ids
        ]

        stat_q = urllib.parse.urlencode(
            [
                ("select", "id,coarse_cell_id,window_start,window_end,network_type"),
                ("window_start", f"gte.{window_start_min}"),
            ]
        )
        existing_stats = list(self._request("GET", f"/rest/v1/public_cell_stats?{stat_q}"))  # type: ignore[arg-type]
        stale_stat_ids = [
            int(row["id"])
            for row in existing_stats
            if (
                str(row["coarse_cell_id"]),
                str(row["window_start"]),
                str(row["window_end"]),
                str(row["network_type"]),
            )
            not in active_stat_keys
        ]

        if existing_diags and (len(stale_diag_ids) / len(existing_diags)) > max_retract_fraction:
            raise RuntimeError(
                f"Aborting retraction: diag fraction {len(stale_diag_ids)}/"
                f"{len(existing_diags)} exceeds {max_retract_fraction}"
            )
        if existing_stats and (len(stale_stat_ids) / len(existing_stats)) > max_retract_fraction:
            raise RuntimeError(
                f"Aborting retraction: stats fraction {len(stale_stat_ids)}/"
                f"{len(existing_stats)} exceeds {max_retract_fraction}"
            )

        if dry_run:
            return len(stale_diag_ids) + len(stale_stat_ids)

        retracted = 0
        for did in stale_diag_ids:
            self._request(
                "DELETE",
                f"/rest/v1/cell_diagnostics?diagnostic_id=eq.{urllib.parse.quote(did)}",
            )
            retracted += 1
        for sid in stale_stat_ids:
            self._request("DELETE", f"/rest/v1/public_cell_stats?id=eq.{sid}")
            retracted += 1
        return retracted


def sync_diagnostics(
    events: list[dict],
    client: SupabaseRestClient | None = None,
    dry_run: bool = False,
    retract_from_iso: str | None = None,
    method: str = "rules",
    no_retract: bool = False,
    model_bundle: dict | None = None,
) -> dict:
    """Compute and atomically publish threshold-eligible stats and diagnostics."""
    thresholds = load_thresholds()
    privacy_cfg = thresholds["privacy"]
    features_cfg = thresholds["features"]
    effective_method = "ml_model" if method in ("ml", "ml_model") else "rules"

    valid_events, rejected = validate_events(events)
    deduped = deduplicate_events(valid_events)
    duplicate_count = len(valid_events) - len(deduped)
    cellular = filter_cellular_events(deduped)
    groups = rollup_cells_for_privacy(
        cellular,
        min_sessions=int(privacy_cfg["min_distinct_sessions"]),
        min_observations=int(privacy_cfg["min_observations"]),
        precisions=allowed_rollup_precisions(privacy_cfg),
        window_minutes=int(privacy_cfg.get("window_minutes", 60)),
        max_obs_per_session=int(privacy_cfg.get("max_observations_per_session_per_window", 4)),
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
    if effective_method == "ml_model":
        if model_bundle is None:
            raise ValueError("method='ml_model' requires a verified model_bundle")
        from rci.classification.predict import run_ml_diagnostic_pipeline

        diagnostic_rows = run_ml_diagnostic_pipeline(
            valid_events,
            model=model_bundle["model"],
            label_encoder=model_bundle["label_encoder"],
            model_version=str(model_bundle.get("model_version", "root-cause-xgb-v1")),
        )
    else:
        diagnostic_rows = run_diagnostic_pipeline(valid_events)

    # WP6.0: Evaluate 30-day connectivity levels by merging current batch stats with
    # historical public_cell_stats; never downgrade/publish levels on an incomplete history fetch.
    history_incomplete = False
    merged_stats_map: dict[tuple[str, str, str, str, str], dict] = {}
    if client is not None and hasattr(client, "fetch_public_cell_stats_window"):
        from rci.config.loader import load_connectivity_rules

        rules_cfg = load_connectivity_rules()
        eval_days = int(rules_cfg["evidence"]["evaluation_period_days"])
        history_since_iso = (
            (datetime.now(UTC) - timedelta(days=eval_days))
            .replace(minute=0, second=0, microsecond=0)
            .strftime("%Y-%m-%dT%H:%M:%SZ")
        )
        try:
            hist_rows = client.fetch_public_cell_stats_window(history_since_iso)
            if not isinstance(hist_rows, list):
                history_incomplete = True
            else:
                for row in hist_rows:
                    key = (
                        str(row["coarse_cell_id"]),
                        str(row["window_start"]),
                        str(row["window_end"]),
                        str(row["network_type"]),
                        str(row.get("operator_class") or ""),
                    )
                    merged_stats_map[key] = row
        except Exception as exc:
            history_incomplete = True
            emit_count_metric(
                "analytics_history_fetch_incomplete",
                {"status": "incomplete", "error_type": type(exc).__name__},
            )

    for row in public_stats_rows:
        key = (
            str(row["coarse_cell_id"]),
            str(row["window_start"]),
            str(row["window_end"]),
            str(row["network_type"]),
            str(row.get("operator_class") or ""),
        )
        merged_stats_map[key] = row

    existing_levels: list[dict] = []
    if client is not None and hasattr(client, "fetch_existing_connectivity_levels"):
        try:
            existing_levels = list(client.fetch_existing_connectivity_levels())
        except Exception:
            existing_levels = []

    if history_incomplete:
        connectivity_levels = []
    elif existing_levels:
        connectivity_levels = reconcile_connectivity_levels(
            existing_levels,
            list(merged_stats_map.values()),
            history_incomplete=history_incomplete,
            max_retract_fraction=float(privacy_cfg.get("max_retract_fraction", 0.5)),
        )
    else:
        connectivity_levels = compute_connectivity_levels_from_stats(
            list(merged_stats_map.values())
        )

    min_retract_events = int(privacy_cfg.get("min_events_for_retraction", 15))
    max_retract_fraction = float(privacy_cfg.get("max_retract_fraction", 0.5))
    active_diag_ids = {r["diagnostic_id"] for r in diagnostic_rows}
    active_stat_keys = {
        (r["coarse_cell_id"], r["window_start"], r["window_end"], r["network_type"])
        for r in public_stats_rows
    }

    if retract_from_iso is not None and not no_retract and not dry_run and client is not None:
        if len(valid_events) < min_retract_events:
            emit_count_metric(
                "analytics_retraction_aborted",
                {
                    "status": "aborted",
                    "method": method,
                    "input_events": len(events),
                    "error_type": "min_events_for_retraction",
                },
            )
            raise RuntimeError(
                f"Aborting retraction: {len(valid_events)} valid events < "
                f"min_events_for_retraction ({min_retract_events})"
            )

    persisted_stats = 0
    persisted_diags = 0
    retracted_count = 0
    would_retract_count = 0

    if dry_run and retract_from_iso is not None and not no_retract and client is not None:
        if len(valid_events) >= min_retract_events:
            try:
                would_retract_count = client.retract_stale_slices(
                    retract_from_iso,
                    active_diag_ids,
                    active_stat_keys,
                    method=method,
                    max_retract_fraction=max_retract_fraction,
                    dry_run=True,
                )
            except TypeError:
                would_retract_count = 0

    if not dry_run and client is not None:
        model_version = (
            str(diagnostic_rows[0].get("model_version") or method)
            if diagnostic_rows
            else method
        )
        try:
            levels_payload = [
                {k: v for k, v in r.items() if k != "explanation"} for r in connectivity_levels
            ]
            if hasattr(client, "publish_atomic"):
                try:
                    persisted_stats, persisted_diags = client.publish_atomic(
                        public_stats_rows,
                        diagnostic_rows,
                        method=method,
                        model_version=model_version,
                        input_events=len(events),
                        levels_rows=levels_payload,
                    )
                except TypeError:
                    persisted_stats, persisted_diags = client.publish_atomic(
                        public_stats_rows,
                        diagnostic_rows,
                        method=method,
                        model_version=model_version,
                        input_events=len(events),
                    )
                    if levels_payload and hasattr(client, "upsert_connectivity_levels"):
                        client.upsert_connectivity_levels(levels_payload)
            else:
                persisted_stats = client.upsert_public_cell_stats(public_stats_rows)
                persisted_diags = client.upsert_diagnostics(diagnostic_rows)
                if levels_payload and hasattr(client, "upsert_connectivity_levels"):
                    client.upsert_connectivity_levels(levels_payload)
                if hasattr(client, "record_analytics_run"):
                    client.record_analytics_run(
                        {
                            "status": "succeeded",
                            "method": method,
                            "model_version": model_version,
                            "input_events": len(events),
                            "published_stats": persisted_stats,
                            "published_diagnostics": persisted_diags,
                            "retracted_slices": 0,
                        }
                    )
            if retract_from_iso is not None and not no_retract:
                try:
                    retracted_count = client.retract_stale_slices(
                        retract_from_iso,
                        active_diag_ids,
                        active_stat_keys,
                        method=method,
                        max_retract_fraction=max_retract_fraction,
                    )
                except TypeError:
                    retracted_count = client.retract_stale_slices(
                        retract_from_iso,
                        active_diag_ids,
                        active_stat_keys,
                    )
        except Exception as exc:
            if hasattr(client, "record_analytics_run"):
                try:
                    client.record_analytics_run(
                        {
                            "status": "failed",
                            "method": method,
                            "model_version": model_version,
                            "input_events": len(events),
                            "published_stats": 0,
                            "published_diagnostics": 0,
                            "retracted_slices": 0,
                            "error_type": type(exc).__name__,
                        }
                    )
                except Exception:
                    pass
            emit_count_metric(
                "analytics_sync_failed",
                {
                    "status": "failed",
                    "method": method,
                    "input_events": len(events),
                    "error_type": type(exc).__name__,
                },
            )
            raise

    emit_count_metric(
        "analytics_sync_complete",
        {
            "status": "dry_run" if dry_run else "succeeded",
            "method": method,
            "input_events": len(events),
            "rejected_events": len(rejected),
            "duplicate_events": duplicate_count,
            "public_cell_stats_count": len(public_stats_rows),
            "diagnostics_count": len(diagnostic_rows),
            "retracted_count": retracted_count,
        },
    )

    return {
        "input_events": len(events),
        "rejected_events": len(rejected),
        "duplicate_events": duplicate_count,
        "public_cell_stats_count": len(public_stats_rows),
        "diagnostics_count": len(diagnostic_rows),
        "persisted_stats": persisted_stats,
        "persisted_diagnostics": persisted_diags,
        "retracted_count": retracted_count,
        "would_retract_count": would_retract_count,
        "history_incomplete": history_incomplete,
        "public_cell_stats": public_stats_rows,
        "diagnostics": diagnostic_rows,
        "connectivity_levels": connectivity_levels,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Sync NetSense analytics diagnostics to Supabase.")
    parser.add_argument(
        "--dry-run", action="store_true", help="Compute without writing to Supabase."
    )
    parser.add_argument("--lookback-hours", type=int, default=None, help="Lookback window hours.")
    parser.add_argument(
        "--method",
        choices=("rules", "ml"),
        default="rules",
        help="Classification method (defaults to deterministic rules).",
    )
    parser.add_argument(
        "--no-retract", action="store_true", help="Disable retraction of stale slices."
    )
    parser.add_argument("--model-path", type=Path, default=None, help="Path to .joblib model.")
    parser.add_argument("--model-sha256", type=str, default=None, help="Expected SHA-256 hex.")
    args = parser.parse_args()

    model_bundle: dict | None = None
    if args.method == "ml":
        if not args.model_path or not args.model_sha256:
            raise SystemExit("--method ml requires --model-path and --model-sha256")
        from rci.classification.predict import load_verified_model

        model_bundle = load_verified_model(args.model_path, args.model_sha256)

    env_file = load_env_file(Path.cwd() / ".env")
    url = os.environ.get("SUPABASE_URL") or env_file.get("SUPABASE_URL")
    key = os.environ.get("SUPABASE_SERVICE_ROLE_KEY") or env_file.get("SUPABASE_SERVICE_ROLE_KEY")
    if not url or not key:
        raise SystemExit("SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY must be set in env or .env")

    thresholds = load_thresholds()
    lookback_h = args.lookback_hours or int(thresholds["privacy"].get("lookback_hours", 48))
    since_dt = datetime.now(UTC) - timedelta(hours=lookback_h)
    since_iso = since_dt.replace(minute=0, second=0, microsecond=0).strftime("%Y-%m-%dT%H:%M:%SZ")

    client = SupabaseRestClient(url, key)
    try:
        events = client.fetch_telemetry_events(since_iso=since_iso)
        summary = sync_diagnostics(
            events,
            client=client,
            dry_run=args.dry_run,
            retract_from_iso=since_iso,
            method="ml_model" if args.method == "ml" else "rules",
            no_retract=args.no_retract,
            model_bundle=model_bundle,
        )
    except Exception as exc:
        raise SystemExit(f"Analytics sync failed: {type(exc).__name__}") from exc
    print(
        json.dumps(
            {
                "input_events": summary["input_events"],
                "rejected_events": summary["rejected_events"],
                "public_cell_stats_count": summary["public_cell_stats_count"],
                "diagnostics_count": summary["diagnostics_count"],
                "persisted_stats": summary["persisted_stats"],
                "persisted_diagnostics": summary["persisted_diagnostics"],
                "retracted_count": summary["retracted_count"],
            },
            indent=2,
        )
    )


if __name__ == "__main__":
    main()

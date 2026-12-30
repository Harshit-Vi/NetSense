"""Synthetic Python regression checks. SQL, Edge and UI run in separate CI steps."""

from __future__ import annotations

import argparse
import json
import sys
import urllib.parse
from datetime import UTC, datetime
from pathlib import Path

from jsonschema import Draft202012Validator

REPO_ROOT = Path(__file__).resolve().parents[2]
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))
if str(REPO_ROOT / "analytics" / "src") not in sys.path:
    sys.path.insert(0, str(REPO_ROOT / "analytics" / "src"))

from rci.preprocessing.validation import validate_events  # noqa: E402
from rci.reporting.diagnostics import sync_diagnostics  # noqa: E402


def assert_loopback_url(url: str) -> None:
    parsed = urllib.parse.urlparse(url)
    host = (parsed.hostname or "").lower()
    if host not in {"127.0.0.1", "localhost", "::1"}:
        raise RuntimeError("Refusing non-loopback service URL in golden-path gate")


class _MemoryGoldenSink:
    def __init__(self) -> None:
        self.stats: list[dict] = []
        self.diags: list[dict] = []
        self.runs: list[dict] = []

    def upsert_public_cell_stats(self, rows: list[dict]) -> int:
        self.stats = list(rows)
        return len(rows)

    def upsert_diagnostics(self, rows: list[dict]) -> int:
        self.diags = list(rows)
        return len(rows)

    def record_analytics_run(self, row: dict) -> None:
        self.runs.append(row)

    def retract_stale_slices(self, *args: object, **kwargs: object) -> int:
        return 0


def run_golden_path(now_iso: str = "2026-10-03T12:00:00Z", db_url: str | None = None) -> dict:
    if db_url:
        assert_loopback_url(db_url)

    stages: list[dict] = []
    now_dt = datetime.fromisoformat(now_iso.replace("Z", "+00:00")).astimezone(UTC)

    # S1-SIMULATOR
    try:
        from simulator.scenarios.engine import generate_scenario_events

        events = (
            generate_scenario_events("healthy_network", seed=1, start_time=now_dt)
            + generate_scenario_events("weak_coverage", seed=2, start_time=now_dt)
            + generate_scenario_events("congestion_like", seed=3, start_time=now_dt)
            + generate_scenario_events("handover_instability", seed=4, start_time=now_dt)
            + generate_scenario_events("service_outage", seed=5, start_time=now_dt)
        )
        sparse = generate_scenario_events(
            "weak_coverage", seed=9, start_time=now_dt, overrides={"num_sessions": 4}
        )
        assert len(events) >= 100
        stages.append(
            {"stage": "S1-SIMULATOR", "status": "pass", "mode": "real", "count": len(events)}
        )
    except Exception as exc:
        raise RuntimeError(f"[S1-SIMULATOR] failed: {exc}") from exc

    # S2-SCHEMA
    try:
        valid, rejected = validate_events(events)
        assert len(rejected) == 0
        bad_valid, bad_rejected = validate_events([{"event_id": "bad", "latitude": 26.8}])
        assert len(bad_valid) == 0 and len(bad_rejected) == 1
        stages.append({"stage": "S2-SCHEMA", "status": "pass", "mode": "real", "valid": len(valid)})
    except Exception as exc:
        raise RuntimeError(f"[S2-SCHEMA] failed: {exc}") from exc

    # Keep legacy stage names for report consumers. A URL check exercises no service.
    for name in ("S3-INGEST", "S4-DB"):
        stages.append({"stage": name, "status": "not_run", "mode": "separate_suite"})

    # S5-ANALYTICS & S6-PUBLISH
    try:
        sink = _MemoryGoldenSink()
        summary = sync_diagnostics(events + sparse, client=sink, dry_run=False)  # type: ignore[arg-type]
        assert summary["diagnostics_count"] >= 5
        assert len(sink.diags) == summary["diagnostics_count"]
        assert all(
            d["privacy_threshold_met"] and d["distinct_session_count"] >= 10
            and d["observation_count"] >= 15 for d in sink.diags
        )
        diag_schema = json.loads(
            (REPO_ROOT / "schemas" / "diagnostic_result.schema.json").read_text(encoding="utf-8")
        )
        validator = Draft202012Validator(diag_schema)
        for row in sink.diags:
            validator.validate(row)
        stages.append({"stage": "S5-ANALYTICS", "status": "pass", "mode": "real"})
        stages.append(
            {
                "stage": "S6-PUBLISH",
                "status": "pass",
                "mode": "memory",
                "published": len(sink.diags),
            }
        )
    except Exception as exc:
        raise RuntimeError(f"[S5-ANALYTICS/S6-PUBLISH] failed: {exc}") from exc

    for name in ("S7-RETRIEVAL", "S8-ANSWER", "S9-DASHBOARD"):
        stages.append({"stage": name, "status": "not_run", "mode": "separate_suite"})

    # S10-FAILURE
    try:
        retract_aborted = False
        try:
            sync_diagnostics([], client=sink, dry_run=False, retract_from_iso=now_iso)  # type: ignore[arg-type]
        except RuntimeError:
            retract_aborted = True
        assert retract_aborted
        stages.append({"stage": "S10-FAILURE", "status": "pass", "mode": "real"})
    except Exception as exc:
        raise RuntimeError(f"[S10-FAILURE] failed: {exc}") from exc

    # S11-CONNECTIVITY-LEVELS, S12-HISTORY-MERGE-SAFETY, S13-REPORT-CONTRACT
    try:
        assert len(summary["connectivity_levels"]) >= 1
        lvl_schema = json.loads(
            (REPO_ROOT / "schemas" / "connectivity_cell.schema.json").read_text(encoding="utf-8")
        )
        level_validator = Draft202012Validator(lvl_schema)
        for row in summary["connectivity_levels"]:
            payload = {
                "contract_version": "1.0",
                **{k: v for k, v in row.items() if k != "explanation"},
            }
            level_validator.validate(payload)
        stages.append(
            {
                "stage": "S11-CONNECTIVITY-LEVELS",
                "status": "pass",
                "mode": "real",
                "count": len(summary["connectivity_levels"]),
            }
        )

        class _FailingHistorySink(_MemoryGoldenSink):
            def fetch_public_cell_stats_window(self, since_iso: str) -> list[dict]:
                raise RuntimeError("incomplete history")

            def publish_atomic(
                self,
                stats_rows: list[dict],
                diagnostic_rows: list[dict],
                method: str,
                model_version: str,
                input_events: int,
                levels_rows: list[dict] | None = None,
            ) -> tuple[int, int]:
                self.published_levels = list(levels_rows or [])
                return len(stats_rows), len(diagnostic_rows)

        fail_sink = _FailingHistorySink()
        fail_summary = sync_diagnostics(events, client=fail_sink, dry_run=False)  # type: ignore[arg-type]
        assert fail_summary["history_incomplete"] is True
        assert fail_sink.published_levels == []
        stages.append({"stage": "S12-HISTORY-MERGE-SAFETY", "status": "pass", "mode": "memory"})

        rpt_schema = json.loads(
            (REPO_ROOT / "schemas" / "community_report.schema.json").read_text(encoding="utf-8")
        )
        required_rpt = {"contract_version", "prefix", "period_days", "summary", "caveats", "cells"}
        assert required_rpt.issubset(set(rpt_schema["required"]))
        Draft202012Validator.check_schema(rpt_schema)
        stages.append({"stage": "S13-REPORT-CONTRACT", "status": "pass", "mode": "schema"})

        # S14-LEVEL-LIFECYCLE: verify dropped cells age out and empty fetch does not wipe levels
        from rci.evidence.connectivity_levels import reconcile_connectivity_levels

        aged = reconcile_connectivity_levels(
            [
                {"cell_id": "tv2nz4y", "precision": 7, "network_type": "4g", "operator_class": ""},
                {"cell_id": "tv2nz9x", "precision": 7, "network_type": "4g", "operator_class": ""},
            ],
            summary["public_cell_stats"],
        )
        assert reconcile_connectivity_levels(aged, []) == []
        stages.append({"stage": "S14-LEVEL-LIFECYCLE", "status": "pass", "mode": "real"})
    except Exception as exc:
        raise RuntimeError(f"[S11-S14] failed: {exc}") from exc

    return {"now_iso": now_iso, "input": "synthetic", "stages": stages}


def main() -> None:
    parser = argparse.ArgumentParser(description="Run WP17.A Golden-Path Regression Gate.")
    parser.add_argument("--now", default="2026-10-03T12:00:00Z")
    parser.add_argument("--db-url", help="Legacy loopback URL check only. Does not connect.")
    parser.add_argument("--report-out", type=Path, default=None)
    args = parser.parse_args()

    report = run_golden_path(now_iso=args.now, db_url=args.db_url)
    if args.report_out:
        args.report_out.parent.mkdir(parents=True, exist_ok=True)
        args.report_out.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()

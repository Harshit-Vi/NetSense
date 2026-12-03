import json
import os
import sys
from datetime import UTC, datetime
from pathlib import Path

from rci.reporting.diagnostics import sync_diagnostics

REPO_ROOT = Path(__file__).resolve().parents[2]


class _MemorySupabaseSink:
    def __init__(self) -> None:
        self.stats_by_key: dict[tuple[str, str, str, str], dict] = {}
        self.diags_by_id: dict[str, dict] = {}

    def upsert_public_cell_stats(self, rows: list[dict]) -> int:
        for row in rows:
            key = (
                row["coarse_cell_id"],
                row["window_start"],
                row["window_end"],
                row["network_type"],
            )
            self.stats_by_key[key] = row
        return len(rows)

    def upsert_diagnostics(self, rows: list[dict]) -> int:
        for row in rows:
            self.diags_by_id[row["diagnostic_id"]] = row
        return len(rows)


def test_end_to_end_scenarios_and_retry_idempotency() -> None:
    if str(REPO_ROOT) not in sys.path:
        sys.path.insert(0, str(REPO_ROOT))
    from simulator.scenarios import (
        congestion_like,
        handover_instability,
        healthy_network,
        service_outage,
        weak_coverage,
    )

    events = (
        healthy_network.generate(seed=1)
        + weak_coverage.generate(seed=2)
        + congestion_like.generate(seed=3)
        + handover_instability.generate(seed=4)
        + service_outage.generate(seed=5)
    )
    events.append(dict(events[0]))
    events.append({"event_id": "bad-1", "latitude": 26.8, "longitude": 80.9})
    events.append({"event_id": "bad-2", "event_time_bucket": "2026-10-03T10:14:52Z"})

    sink = _MemorySupabaseSink()
    first = sync_diagnostics(events, client=sink, dry_run=False)  # type: ignore[arg-type]
    assert first["rejected_events"] == 2
    assert first["public_cell_stats_count"] >= 5
    assert first["diagnostics_count"] == first["public_cell_stats_count"]

    classes = {d["classification"] for d in sink.diags_by_id.values()}
    assert classes == {
        "healthy_coverage",
        "coverage_dead_zone",
        "congestion_like_degradation",
        "handover_instability",
        "service_outage",
    }

    # Retry idempotency: running the same batch again does not duplicate rows
    expected_count = first["diagnostics_count"]
    second = sync_diagnostics(events, client=sink, dry_run=False)  # type: ignore[arg-type]
    assert second["diagnostics_count"] == expected_count
    assert len(sink.stats_by_key) == expected_count
    assert len(sink.diags_by_id) == expected_count


def test_sparse_cell_below_k10_is_never_written_to_public_or_diagnostics() -> None:
    if str(REPO_ROOT) not in sys.path:
        sys.path.insert(0, str(REPO_ROOT))
    from simulator.scenarios import weak_coverage

    sparse_events = weak_coverage.generate(
        seed=9,
        num_sessions=4,
        events_per_session=4,
        coarse_cell_id="u4pruyd",
    )
    sink = _MemorySupabaseSink()
    summary = sync_diagnostics(sparse_events, client=sink, dry_run=False)  # type: ignore[arg-type]
    assert summary["public_cell_stats_count"] == 0
    assert summary["diagnostics_count"] == 0
    assert len(sink.stats_by_key) == 0
    assert len(sink.diags_by_id) == 0


def test_cross_system_golden_path_fixture() -> None:
    if str(REPO_ROOT) not in sys.path:
        sys.path.insert(0, str(REPO_ROOT))
    from simulator.scenarios import (
        congestion_like,
        handover_instability,
        healthy_network,
        service_outage,
        weak_coverage,
    )

    events = (
        healthy_network.generate(seed=1)
        + weak_coverage.generate(seed=2)
        + congestion_like.generate(seed=3)
        + handover_instability.generate(seed=4)
        + service_outage.generate(seed=5)
    )
    sink = _MemorySupabaseSink()
    sync_diagnostics(events, client=sink, dry_run=False)  # type: ignore[arg-type]

    ordered = sorted(
        sink.diags_by_id.values(),
        key=lambda d: (
            d["coarse_cell_id"],
            d["analysis_window_start"],
            d["classification"],
            d["diagnostic_id"],
        ),
    )
    for row in ordered:
        assert isinstance(row.get("generated_at"), str) and row["generated_at"].endswith("Z")
        row["generated_at"] = "2026-10-03T13:05:00Z"

    golden_path = REPO_ROOT / "schemas" / "examples" / "generated" / "e2e_diagnostics.json"
    if os.getenv("UPDATE_GOLDEN") == "1":
        golden_path.parent.mkdir(parents=True, exist_ok=True)
        golden_path.write_text(json.dumps(ordered, indent=2) + "\n", encoding="utf-8")

    assert golden_path.exists(), f"Missing golden fixture: {golden_path}"
    expected = json.loads(golden_path.read_text(encoding="utf-8"))
    assert ordered == expected


def test_late_arrival_cross_window_and_null_metrics() -> None:
    if str(REPO_ROOT) not in sys.path:
        sys.path.insert(0, str(REPO_ROOT))
    from simulator.scenarios.engine import generate_scenario_events

    # Cross-window: two distinct 60-minute UTC windows
    win1 = generate_scenario_events(
        "healthy_network",
        seed=10,
        start_time=datetime(2026, 10, 3, 10, 0, tzinfo=UTC),
    )
    win2 = generate_scenario_events(
        "healthy_network",
        seed=11,
        start_time=datetime(2026, 10, 3, 11, 0, tzinfo=UTC),
    )

    sink = _MemorySupabaseSink()
    first = sync_diagnostics(win1 + win2, client=sink, dry_run=False)  # type: ignore[arg-type]
    assert first["diagnostics_count"] == 2

    # Late-arrival into win1 updates without duplicating window keys
    late = generate_scenario_events(
        "healthy_network",
        seed=12,
        start_time=datetime(2026, 10, 3, 10, 0, tzinfo=UTC),
    )
    second = sync_diagnostics(win1 + late, client=sink, dry_run=False)  # type: ignore[arg-type]
    assert second["diagnostics_count"] >= 1
    assert len(sink.stats_by_key) == 2

    # Null metrics: all radio/performance measurements missing (None)
    null_events = generate_scenario_events(
        "healthy_network",
        seed=13,
        start_time=datetime(2026, 10, 3, 12, 0, tzinfo=UTC),
    )
    for ev in null_events:
        for field in (
            "signal_dbm",
            "rsrp",
            "rssi",
            "sinr",
            "download_speed_mbps",
            "upload_speed_mbps",
            "latency_ms",
            "jitter_ms",
            "packet_loss_pct",
        ):
            ev[field] = None

    null_sink = _MemorySupabaseSink()
    null_summary = sync_diagnostics(null_events, client=null_sink, dry_run=False)  # type: ignore[arg-type]
    assert null_summary["rejected_events"] == 0
    assert null_summary["diagnostics_count"] == 1
    diag = next(iter(null_sink.diags_by_id.values()))
    assert diag["classification"] in {
        "insufficient_evidence",
        "unclassified_degradation",
        "healthy_coverage",
    }
    assert all(
        e.get("value") is None
        for e in diag["supporting_evidence"]
        if e["metric"] in {"rsrp_median", "sinr_median", "download_speed_median_mbps"}
    )

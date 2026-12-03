import sys
from pathlib import Path

from rci.reporting.diagnostics import sync_diagnostics

REPO_ROOT = Path(__file__).resolve().parents[2]


class _MemorySupabaseSink:
    def __init__(self) -> None:
        self.stats_by_key: dict[tuple[str, str, str], dict] = {}
        self.diags_by_id: dict[str, dict] = {}

    def insert_public_cell_stats(self, rows: list[dict]) -> int:
        inserted = 0
        for row in rows:
            key = (row["coarse_cell_id"], row["window_start"], row["network_type"])
            if key not in self.stats_by_key:
                self.stats_by_key[key] = row
                inserted += 1
        return inserted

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
    # Inject duplicates + invalid raw coordinates + invalid timestamp
    events.append(dict(events[0]))
    events.append({"event_id": "bad-1", "latitude": 26.8, "longitude": 80.9})
    events.append({"event_id": "bad-2", "event_time_bucket": "2026-10-03T10:14:52Z"})

    sink = _MemorySupabaseSink()
    first = sync_diagnostics(events, client=sink, dry_run=False)  # type: ignore[arg-type]
    assert first["rejected_events"] == 2
    assert first["public_cell_stats_count"] == 5
    assert first["diagnostics_count"] == 5

    classes = {d["classification"] for d in sink.diags_by_id.values()}
    assert classes == {
        "healthy_coverage",
        "coverage_dead_zone",
        "congestion_like_degradation",
        "handover_instability",
        "service_outage",
    }

    # Retry idempotency: running the same batch again does not duplicate rows
    second = sync_diagnostics(events, client=sink, dry_run=False)  # type: ignore[arg-type]
    assert second["persisted_stats"] == 0
    assert len(sink.diags_by_id) == 5


def test_sparse_cell_below_k10_is_suppressed_from_public_stats() -> None:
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
    assert summary["diagnostics_count"] == 1
    diag = next(iter(sink.diags_by_id.values()))
    assert diag["privacy_threshold_met"] is False
    assert diag["distinct_session_count"] < 10

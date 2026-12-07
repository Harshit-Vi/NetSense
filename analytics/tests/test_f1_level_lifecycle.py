from __future__ import annotations

from datetime import UTC, datetime, timedelta
from pathlib import Path

from rci.evidence.connectivity_levels import reconcile_connectivity_levels
from rci.reporting.diagnostics import sync_diagnostics

ROOT = Path(__file__).resolve().parents[2]


def _stat(
    cell_id: str,
    window_end: datetime,
    rsrp: float = -85.0,
    obs: int = 20,
    sessions: int = 12,
) -> dict:
    ws = window_end - timedelta(hours=1)
    return {
        "coarse_cell_id": cell_id,
        "geohash_precision": 7,
        "window_start": ws.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "window_end": window_end.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "network_type": "4g",
        "operator_class": "",
        "observation_count": obs,
        "distinct_session_count": sessions,
        "rsrp_median": rsrp,
        "sinr_median": 14.0,
        "signal_failure_ratio": 0.01,
    }


def test_stale_level_becomes_unknown() -> None:
    now = datetime(2026, 12, 7, 12, 0, tzinfo=UTC)
    existing = [
        {"cell_id": "tv2nz4y", "precision": 7, "network_type": "4g", "operator_class": ""}
    ]
    # Fresh stats exist for another cell, while tv2nz4y only has an ancient (>30d) window
    ancient = _stat("tv2nz4y", now - timedelta(days=45))
    other = _stat("tv2nz4z", now - timedelta(hours=2))
    out = reconcile_connectivity_levels(existing, [ancient, other], now_dt=now)
    by_cell = {r["cell_id"]: r for r in out}
    assert by_cell["tv2nz4y"]["level"] == "unknown"
    assert by_cell["tv2nz4y"]["level_reason"] == "insufficient_windows"


def test_cell_dropped_from_fetch_is_aged_not_kept_forever() -> None:
    now = datetime(2026, 12, 7, 12, 0, tzinfo=UTC)
    existing = [
        {"cell_id": "tv2nz4y", "precision": 7, "network_type": "4g", "operator_class": ""},
        {"cell_id": "tv2nz4z", "precision": 7, "network_type": "4g", "operator_class": ""},
        {"cell_id": "tv2nz5b", "precision": 7, "network_type": "4g", "operator_class": ""},
    ]
    # Only 1 of 3 existing cells dropped out (<= 0.5 max_retract_fraction) -> aged to unknown
    current_stats = [
        _stat("tv2nz4y", now - timedelta(hours=i + 1)) for i in range(3)
    ] + [_stat("tv2nz4z", now - timedelta(hours=i + 1)) for i in range(3)]
    out = reconcile_connectivity_levels(existing, current_stats, now_dt=now)
    by_cell = {r["cell_id"]: r for r in out}
    assert by_cell["tv2nz4y"]["level"] == "strong"
    assert by_cell["tv2nz5b"]["level"] == "unknown"


def test_empty_fetch_never_deletes_levels() -> None:
    now = datetime(2026, 12, 7, 12, 0, tzinfo=UTC)
    existing = [
        {"cell_id": "tv2nz4y", "precision": 7, "network_type": "4g", "operator_class": ""}
    ]
    assert reconcile_connectivity_levels(existing, [], now_dt=now) == []
    assert reconcile_connectivity_levels(
        existing, [_stat("tv2nz4y", now)], now_dt=now, history_incomplete=True
    ) == []


def test_retracted_window_recomputes_level() -> None:
    now = datetime.now(UTC).replace(minute=0, second=0, microsecond=0)
    recent_bucket = (now - timedelta(hours=2)).strftime("%Y-%m-%dT%H:%M:%SZ")

    class _RetractedSink:
        def __init__(self) -> None:
            self.levels: list[dict] = []

        def fetch_public_cell_stats_window(self, since_iso: str) -> list[dict]:
            # Only 1 remaining non-retracted historical window (total 2 < 3 windows)
            return [_stat("tv2nz4y", now - timedelta(days=2))]

        def fetch_existing_connectivity_levels(self) -> list[dict]:
            return [
                {"cell_id": "tv2nz4y", "precision": 7, "network_type": "4g", "operator_class": ""}
            ]

        def publish_atomic(
            self,
            stats_rows: list[dict],
            diagnostic_rows: list[dict],
            method: str,
            model_version: str,
            input_events: int,
            levels_rows: list[dict] | None = None,
        ) -> tuple[int, int]:
            self.levels = list(levels_rows or [])
            return len(stats_rows), len(diagnostic_rows)

        def retract_stale_slices(self, *args: object, **kwargs: object) -> int:
            return 0

    events = [
        {
            "event_id": f"00003003-0000-4000-8000-{i:012d}",
            "event_time_bucket": recent_bucket,
            "coarse_cell_id": "tv2nz4y",
            "event_type": "signal_sample",
            "network_type": "4g",
            "device_session_id": f"sess_retract_{i % 10:04d}",
            "rsrp": -86,
            "sinr": 14,
            "measurement_method": "passive",
        }
        for i in range(15)
    ]
    sink = _RetractedSink()
    sync_diagnostics(events, client=sink, dry_run=False)  # type: ignore[arg-type]
    assert len(sink.levels) == 1
    assert sink.levels[0]["level"] == "unknown"


F1_SQL = (
    ROOT / "supabase" / "migrations" / "20261207000000_f1_level_lifecycle_and_trends.sql"
)


def test_history_rejects_strong_with_zero_windows() -> None:
    sql = F1_SQL.read_text(encoding="utf-8")
    assert "chk_connectivity_history_non_unknown_requires_evidence" in sql
    assert "level = 'unknown' or (window_count >= 3 and observation_count >= 45)" in sql


def test_purge_covers_levels_and_history() -> None:
    sql = F1_SQL.read_text(encoding="utf-8")
    assert "delete from public.connectivity_cell_levels" in sql
    assert "delete from public.connectivity_level_history" in sql

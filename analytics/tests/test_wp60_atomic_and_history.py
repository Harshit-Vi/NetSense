from __future__ import annotations

from datetime import UTC, datetime, timedelta

from rci.reporting.diagnostics import sync_diagnostics


def _make_valid_event(
    event_id: str,
    cell_id: str,
    session_id: str,
    bucket_iso: str,
    rsrp: int = -86,
) -> dict:
    return {
        "event_id": event_id,
        "event_time_bucket": bucket_iso,
        "coarse_cell_id": cell_id,
        "event_type": "signal_sample",
        "network_type": "4g",
        "device_session_id": session_id,
        "rsrp": rsrp,
        "sinr": 14,
        "measurement_method": "passive",
    }


def _make_batch(cell_id: str, bucket_iso: str, prefix: str, rsrp: int = -86) -> list[dict]:
    events = []
    for i in range(15):
        sess = f"sess_{prefix}_{i % 10:04d}"
        eid = f"{prefix[:4]:0>8}-0000-4000-8000-{i:012d}"
        events.append(_make_valid_event(eid, cell_id, sess, bucket_iso, rsrp=rsrp))
    return events


class _AtomicSink:
    def __init__(self, historical_stats: list[dict] | None = None, fail_history: bool = False):
        self.historical_stats = historical_stats or []
        self.fail_history = fail_history
        self.published_levels: list[dict] = []
        self.atomic_calls: list[dict] = []

    def fetch_public_cell_stats_window(self, since_iso: str) -> list[dict]:
        if self.fail_history:
            raise RuntimeError("simulated incomplete history fetch")
        return list(self.historical_stats)

    def publish_atomic(
        self,
        stats_rows: list[dict],
        diagnostic_rows: list[dict],
        method: str,
        model_version: str,
        input_events: int,
        levels_rows: list[dict] | None = None,
    ) -> tuple[int, int]:
        self.atomic_calls.append(
            {
                "stats": len(stats_rows),
                "diags": len(diagnostic_rows),
                "levels": len(levels_rows or []),
            }
        )
        self.published_levels = list(levels_rows or [])
        return len(stats_rows), len(diagnostic_rows)

    def retract_stale_slices(self, *args: object, **kwargs: object) -> int:
        return 0


def test_wp60_merges_30_day_history_and_publishes_levels_atomically() -> None:
    now = datetime.now(UTC).replace(minute=0, second=0, microsecond=0)
    recent_bucket = (now - timedelta(hours=2)).strftime("%Y-%m-%dT%H:%M:%SZ")
    old_win_1 = (now - timedelta(days=10)).strftime("%Y-%m-%dT%H:%M:%SZ")
    old_win_1_end = (now - timedelta(days=10) + timedelta(hours=1)).strftime("%Y-%m-%dT%H:%M:%SZ")
    old_win_2 = (now - timedelta(days=5)).strftime("%Y-%m-%dT%H:%M:%SZ")
    old_win_2_end = (now - timedelta(days=5) + timedelta(hours=1)).strftime("%Y-%m-%dT%H:%M:%SZ")

    historical_stats = [
        {
            "coarse_cell_id": "tv2nz4y",
            "geohash_precision": 7,
            "window_start": old_win_1,
            "window_end": old_win_1_end,
            "network_type": "4g",
            "operator_class": "",
            "observation_count": 20,
            "distinct_session_count": 12,
            "rsrp_median": -85.0,
            "sinr_median": 15.0,
            "signal_failure_ratio": 0.0,
        },
        {
            "coarse_cell_id": "tv2nz4y",
            "geohash_precision": 7,
            "window_start": old_win_2,
            "window_end": old_win_2_end,
            "network_type": "4g",
            "operator_class": "",
            "observation_count": 20,
            "distinct_session_count": 11,
            "rsrp_median": -87.0,
            "sinr_median": 14.0,
            "signal_failure_ratio": 0.0,
        },
    ]

    sink = _AtomicSink(historical_stats=historical_stats)
    events = _make_batch("tv2nz4y", recent_bucket, "1001")
    summary = sync_diagnostics(events, client=sink, dry_run=False)  # type: ignore[arg-type]

    assert len(sink.atomic_calls) == 1
    assert sink.atomic_calls[0]["levels"] == 1
    assert len(sink.published_levels) == 1
    lvl = sink.published_levels[0]
    assert lvl["cell_id"] == "tv2nz4y"
    assert lvl["window_count"] == 3
    assert lvl["observation_count"] == 55
    assert lvl["level"] == "strong"
    assert "explanation" not in lvl
    assert summary["history_incomplete"] is False


def test_wp60_incomplete_history_fetch_skips_level_overwrite() -> None:
    now = datetime.now(UTC).replace(minute=0, second=0, microsecond=0)
    recent_bucket = (now - timedelta(hours=2)).strftime("%Y-%m-%dT%H:%M:%SZ")
    sink = _AtomicSink(fail_history=True)
    events = _make_batch("tv2nz4y", recent_bucket, "2002")

    summary = sync_diagnostics(events, client=sink, dry_run=False)  # type: ignore[arg-type]
    assert summary["history_incomplete"] is True
    assert sink.atomic_calls[0]["levels"] == 0
    assert sink.published_levels == []

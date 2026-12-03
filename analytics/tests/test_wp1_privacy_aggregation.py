import uuid
from datetime import UTC, datetime, timedelta

from rci.evidence.pipeline import run_diagnostic_pipeline
from rci.preprocessing.aggregation import rollup_cells_for_privacy
from rci.reporting.diagnostics import sync_diagnostics


def _make_single_device_12h_events() -> list[dict]:
    """Appendix B.1 reproduction: one device rotating hourly sessions over 12h."""
    base = datetime(2026, 10, 3, 0, 0, tzinfo=UTC)
    events = []
    for h in range(12):
        for q in range(4):
            t = base + timedelta(hours=h, minutes=15 * q)
            events.append(
                {
                    "event_id": str(uuid.uuid4()),
                    "event_time_bucket": t.strftime("%Y-%m-%dT%H:%M:%SZ"),
                    "coarse_cell_id": "tv2nz4y",
                    "event_type": "signal_sample",
                    "network_type": "4g",
                    "device_session_id": f"sess_one{h:02d}xxxx",
                    "rsrp": -90,
                }
            )
    return events


def _make_multi_session_window_events(
    cell: str = "tv2nz4y",
    num_sessions: int = 10,
    events_per_session: int = 10,
    hour: int = 10,
) -> list[dict]:
    base = datetime(2026, 10, 3, hour, 0, tzinfo=UTC)
    events = []
    for s in range(num_sessions):
        for e in range(events_per_session):
            t = base + timedelta(minutes=15 * (e % 4))
            events.append(
                {
                    "event_id": str(uuid.uuid4()),
                    "event_time_bucket": t.strftime("%Y-%m-%dT%H:%M:%SZ"),
                    "coarse_cell_id": cell,
                    "event_type": "signal_sample",
                    "network_type": "4g",
                    "device_session_id": f"sess_m{s:02d}_xxxxxx",
                    "rsrp": -92,
                }
            )
    return events


class _FakeSyncClient:
    def __init__(self) -> None:
        self.stats: dict[tuple[str, str, str, str], dict] = {}
        self.diags: dict[str, dict] = {}

    def upsert_public_cell_stats(self, rows: list[dict]) -> int:
        for r in rows:
            k = (r["coarse_cell_id"], r["window_start"], r["window_end"], r["network_type"])
            self.stats[k] = r
        return len(rows)

    def upsert_diagnostics(self, rows: list[dict]) -> int:
        for r in rows:
            self.diags[r["diagnostic_id"]] = r
        return len(rows)

    def retract_stale_slices(
        self,
        window_start_min: str,
        active_diag_ids: set[str],
        active_stat_keys: set[tuple[str, str, str, str]],
    ) -> int:
        retracted = 0
        for did in list(self.diags):
            win_start = self.diags[did]["analysis_window_start"]
            if win_start >= window_start_min and did not in active_diag_ids:
                del self.diags[did]
                retracted += 1
        for k in list(self.stats):
            if k[1] >= window_start_min and k not in active_stat_keys:
                del self.stats[k]
                retracted += 1
        return retracted


def test_single_device_many_sessions_does_not_meet_k() -> None:
    events = _make_single_device_12h_events()
    groups = rollup_cells_for_privacy(events, window_minutes=60)
    assert all(not g.privacy_threshold_met for g in groups)
    assert run_diagnostic_pipeline(events) == []


def test_per_session_cap_applied_before_threshold() -> None:
    # 10 sessions * 10 events = 100 raw events, but capped at 1 event/session = 10 < min_obs(15)
    events = _make_multi_session_window_events(num_sessions=10, events_per_session=10)
    groups = rollup_cells_for_privacy(
        events,
        min_sessions=10,
        min_observations=15,
        window_minutes=60,
        max_obs_per_session=1,
    )
    assert len(groups) == 1
    assert groups[0].observation_count == 10
    assert groups[0].privacy_threshold_met is False


def test_diagnostic_id_stable_across_runs() -> None:
    e1 = _make_multi_session_window_events(
        cell="tv2nz4y", num_sessions=10, events_per_session=2, hour=10
    )
    e2 = _make_multi_session_window_events(
        cell="tv2nz4z", num_sessions=10, events_per_session=2, hour=10
    )
    d_only_z = run_diagnostic_pipeline(e2)
    d_both = run_diagnostic_pipeline(e1 + e2)
    z_id_single = d_only_z[0]["diagnostic_id"]
    z_id_both = next(d["diagnostic_id"] for d in d_both if d["coarse_cell_id"] == "tv2nz4z")
    assert z_id_single == z_id_both


def test_below_threshold_never_written_and_retracted_after_purge() -> None:
    events = _make_multi_session_window_events(
        cell="tv2nz4y", num_sessions=10, events_per_session=2, hour=10
    )
    client = _FakeSyncClient()
    first = sync_diagnostics(events, client=client, dry_run=False)  # type: ignore[arg-type]
    assert first["diagnostics_count"] == 1
    assert len(client.diags) == 1
    assert len(client.stats) == 1

    # Simulate purge dropping events below k = 10 -> slice must be retracted
    purged_events = [e for e in events if e["device_session_id"] != "sess_m00_xxxxxx"]
    second = sync_diagnostics(
        purged_events,
        client=client,  # type: ignore[arg-type]
        dry_run=False,
        retract_from_iso="2026-10-03T10:00:00Z",
    )
    assert second["diagnostics_count"] == 0
    assert second["retracted_count"] == 2
    assert len(client.diags) == 0
    assert len(client.stats) == 0

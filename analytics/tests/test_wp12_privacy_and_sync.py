"""WP12 / WP12.A / WP12.B tests: retraction safety, precision, privacy matrix & observability."""

from __future__ import annotations

import random
import re
import sys
from pathlib import Path

import pytest

import rci.reporting.diagnostics as diag_mod
from rci.preprocessing.aggregation import rollup_cells_for_privacy
from rci.reporting.diagnostics import SupabaseRestClient, sync_diagnostics
from rci.reporting.observability import emit_count_metric

REPO_ROOT = Path(__file__).resolve().parents[2]
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))


class _FakeRetractClient:
    def __init__(self) -> None:
        self.retract_called = False
        self.runs: list[dict] = []

    def upsert_public_cell_stats(self, rows: list[dict]) -> int:
        return len(rows)

    def upsert_diagnostics(self, rows: list[dict]) -> int:
        return len(rows)

    def record_analytics_run(self, row: dict) -> None:
        self.runs.append(row)

    def retract_stale_slices(
        self,
        window_start_min: str,
        active_diag_ids: set[str],
        active_stat_keys: set[tuple[str, str, str, str]],
        method: str = "rules",
        max_retract_fraction: float = 0.5,
        dry_run: bool = False,
    ) -> int:
        self.retract_called = True
        return 0


def test_empty_fetch_does_not_retract() -> None:
    """Appendix B.1: empty fetch must abort retraction rather than mass-deleting slices."""
    client = _FakeRetractClient()
    with pytest.raises(RuntimeError, match="Aborting retraction"):
        sync_diagnostics(
            [],
            client=client,  # type: ignore[arg-type]
            dry_run=False,
            retract_from_iso="2026-12-02T00:00:00Z",
        )
    assert client.retract_called is False


def test_retract_fraction_ceiling() -> None:
    client = SupabaseRestClient("https://example.supabase.co", "fake-service-role")
    calls: list[tuple[str, str]] = []

    def fake_request(
        method: str,
        path: str,
        payload: object | None = None,
        extra_headers: dict | None = None,
    ):
        calls.append((method, path))
        if "cell_diagnostics" in path:
            return [{"diagnostic_id": f"diag_{i}"} for i in range(4)]
        return []

    client._request = fake_request  # type: ignore[method-assign]
    with pytest.raises(RuntimeError, match="exceeds 0.5"):
        client.retract_stale_slices(
            "2026-10-03T00:00:00Z",
            active_diag_ids={"diag_0"},
            active_stat_keys=set(),
            method="rules",
            max_retract_fraction=0.5,
        )
    assert all(m == "GET" for m, _ in calls)


def test_methods_do_not_cross_retract() -> None:
    client = SupabaseRestClient("https://example.supabase.co", "fake-service-role")
    requested_paths: list[str] = []

    def fake_request(
        method: str,
        path: str,
        payload: object | None = None,
        extra_headers: dict | None = None,
    ):
        requested_paths.append(f"{method} {path}")
        if method == "GET" and "cell_diagnostics" in path:
            return [{"diagnostic_id": "diag_rules_old"}, {"diagnostic_id": "diag_rules_keep"}]
        return []

    client._request = fake_request  # type: ignore[method-assign]
    retracted = client.retract_stale_slices(
        "2026-10-03T00:00:00Z",
        active_diag_ids={"diag_rules_keep"},
        active_stat_keys=set(),
        method="rules",
        max_retract_fraction=0.6,
    )
    assert retracted == 1
    assert any("classification_method=eq.rules" in p for p in requested_paths)
    assert any(
        "DELETE /rest/v1/cell_diagnostics?diagnostic_id=eq.diag_rules_old" in p
        for p in requested_paths
    )


def test_public_min_precision_6_never_publishes_7(monkeypatch: pytest.MonkeyPatch) -> None:
    from simulator.scenarios import healthy_network

    events = healthy_network.generate(seed=1)
    monkeypatch.setattr(
        diag_mod,
        "load_thresholds",
        lambda: {
            "privacy": {
                "min_distinct_sessions": 10,
                "min_observations": 15,
                "window_minutes": 60,
                "max_observations_per_session_per_window": 4,
                "geohash_rollup_precisions": [7, 6, 5],
                "public_min_precision": 6,
                "lookback_hours": 48,
                "min_events_for_retraction": 15,
                "max_retract_fraction": 0.5,
            },
            "evidence": {
                "wilson_z": 1.96,
                "high_confidence_sessions": 20,
                "high_confidence_observations": 50,
            },
            "features": {"local_utc_offset_hours": 5.5},
        },
    )
    summary = diag_mod.sync_diagnostics(events, dry_run=True)
    assert summary["public_cell_stats_count"] >= 1
    for row in summary["public_cell_stats"]:
        assert row["geohash_precision"] <= 6
        assert len(row["coarse_cell_id"]) <= 6


def test_disjoint_groups_property_and_no_sub_k_remainder() -> None:
    rng = random.Random(42)
    synthetic: list[dict] = []
    cells = ["tv2nz4y", "tv2nz4z", "tv2nz5a", "tv2nz5b"]
    for idx in range(260):
        sess = f"sess_prop_{idx % 24:03d}"
        synthetic.append(
            {
                "event_id": f"00000000-0000-4000-8000-{idx:012d}",
                "event_time_bucket": f"2026-10-03T1{(idx % 2)}:00:00Z",
                "coarse_cell_id": cells[rng.randrange(len(cells))],
                "event_type": "signal_sample",
                "network_type": "4g",
                "device_session_id": sess,
            }
        )
    groups = rollup_cells_for_privacy(synthetic, min_sessions=10, min_observations=15)
    seen_event_ids: set[str] = set()
    for g in groups:
        assert g.privacy_threshold_met is True
        assert g.distinct_session_count >= 10
        assert g.observation_count >= 15
        ids = {e["event_id"] for e in g.events}
        assert seen_event_ids.isdisjoint(ids)
        seen_event_ids.update(ids)


def test_cross_system_privacy_matrix_and_copy_lint() -> None:
    """WP12.A: copy-lint ensures UI/Copilot/docs say sessions, not unique users/people."""
    forbidden_copy = re.compile(
        r"\b(unique\s+(users|people|contributors)|10\s+unique\s+people)\b",
        re.IGNORECASE,
    )
    files_to_check = [
        REPO_ROOT / "supabase" / "functions" / "evidence-copilot" / "index.ts",
        REPO_ROOT / "dashboard" / "src" / "components" / "EvidenceCopilot.tsx",
        REPO_ROOT / "dashboard" / "src" / "map" / "CellMap.tsx",
        REPO_ROOT / "docs" / "privacy" / "consent-and-opt-out.md",
    ]
    for path in files_to_check:
        text = path.read_text(encoding="utf-8")
        assert not forbidden_copy.search(text), f"Copy-lint failed in {path}"

    # Threshold-manipulation characterization (D-3): 10 client-chosen session IDs satisfy k
    from simulator.scenarios import healthy_network

    forged_events = healthy_network.generate(seed=7, num_sessions=10, events_per_session=2)
    groups = rollup_cells_for_privacy(forged_events, min_sessions=10, min_observations=15)
    assert len(groups) == 1
    assert groups[0].distinct_session_count == 10


def test_atomic_failure_recovery_and_observability_allowlist() -> None:
    from simulator.scenarios import healthy_network

    class _FailingClient(_FakeRetractClient):
        def upsert_diagnostics(self, rows: list[dict]) -> int:
            raise RuntimeError("Simulated DB outage")

    client = _FailingClient()
    events = healthy_network.generate(seed=1)
    with pytest.raises(RuntimeError, match="Simulated DB outage"):
        sync_diagnostics(events, client=client, dry_run=False)  # type: ignore[arg-type]

    assert len(client.runs) == 1
    assert client.runs[0]["status"] == "failed"
    assert client.runs[0]["error_type"] == "RuntimeError"

    # Observability allowlist rejects coordinates, IDs, or payloads
    ok = emit_count_metric("test_ok", {"input_events": 10, "status": "succeeded"})
    assert ok["input_events"] == 10
    with pytest.raises(ValueError, match="Disallowed observability field"):
        emit_count_metric("test_bad", {"latitude": 26.8})  # type: ignore[arg-type]

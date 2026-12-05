"""Phase P3 (ANA-04, ANA-10..22) unit tests for connectivity levels & density feasibility."""

from __future__ import annotations

import sys
from datetime import UTC, datetime, timedelta
from pathlib import Path

from rci.evidence.connectivity_levels import (
    classify_cell_connectivity_level,
    compute_connectivity_levels_from_stats,
)

REPO_ROOT = Path(__file__).resolve().parents[2]
SCRIPTS_DIR = REPO_ROOT / "analytics" / "scripts"
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))


def _win(
    idx: int,
    rsrp: float | None = -85.0,
    sinr: float | None = 12.0,
    fail_ratio: float | None = 0.02,
    obs: int = 20,
    sessions: int = 12,
    network: str = "4g",
    cell: str = "tv2nz4y",
    prec: int = 7,
    base_dt: datetime | None = None,
) -> dict:
    start = (base_dt or datetime(2026, 10, 1, 0, 0, tzinfo=UTC)) + timedelta(hours=idx)
    end = start + timedelta(hours=1)
    return {
        "coarse_cell_id": cell,
        "geohash_precision": prec,
        "window_start": start.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "window_end": end.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "network_type": network,
        "operator_class": "",
        "observation_count": obs,
        "distinct_session_count": sessions,
        "rsrp_median": rsrp,
        "sinr_median": sinr,
        "signal_failure_ratio": fail_ratio,
    }


def test_connectivity_levels_strong_moderate_weak_and_drops() -> None:
    now = datetime(2026, 10, 5, 12, 0, tzinfo=UTC)
    strong = classify_cell_connectivity_level(
        [_win(i, rsrp=-84.0, sinr=14.0) for i in range(3)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert strong["level"] == "strong"
    assert strong["level_reason"] == "strong_signal"

    moderate = classify_cell_connectivity_level(
        [_win(i, rsrp=-95.0, sinr=5.0) for i in range(3)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert moderate["level"] == "moderate"

    weak = classify_cell_connectivity_level(
        [_win(i, rsrp=-112.0, sinr=-3.0) for i in range(3)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert weak["level"] == "weak"
    assert weak["level_reason"] == "weak_signal"

    # Repeated drops override strong RSRP -> weak(repeated_drops)
    drops = classify_cell_connectivity_level(
        [_win(i, rsrp=-82.0, sinr=14.0, fail_ratio=0.50, obs=30) for i in range(3)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert drops["level"] == "weak"
    assert drops["level_reason"] == "repeated_drops"


def test_connectivity_levels_unknown_cases_ana22() -> None:
    now = datetime(2026, 10, 5, 12, 0, tzinfo=UTC)

    # Conflicting (>= 30% weak and >= 30% strong) -> unknown(conflicting)
    conflicting = classify_cell_connectivity_level(
        [
            _win(0, rsrp=-82.0, sinr=15.0),
            _win(1, rsrp=-83.0, sinr=15.0),
            _win(2, rsrp=-112.0, sinr=-2.0),
            _win(3, rsrp=-114.0, sinr=-4.0),
        ],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert conflicting["level"] == "unknown"
    assert conflicting["level_reason"] == "conflicting"

    # Stale (> 14 days old)
    stale = classify_cell_connectivity_level(
        [_win(i, base_dt=datetime(2026, 9, 10, 0, 0, tzinfo=UTC)) for i in range(3)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert stale["level"] == "unknown"
    assert stale["level_reason"] == "stale"

    # Low windows (< 3) & low observations (< 45)
    low_win = classify_cell_connectivity_level(
        [_win(0, obs=30), _win(1, obs=30)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert low_win["level"] == "unknown"
    assert low_win["level_reason"] == "insufficient_windows"

    low_obs = classify_cell_connectivity_level(
        [_win(0, obs=15), _win(1, obs=15), _win(2, obs=14)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert low_obs["level"] == "unknown"
    assert low_obs["level_reason"] == "insufficient_windows"  # 14 < 15 filtered as ineligible

    low_obs_valid = classify_cell_connectivity_level(
        [_win(0, obs=15), _win(1, obs=15), _win(2, obs=14 + 1)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert low_obs_valid["level"] == "strong"

    # Missing RSRP -> unknown(missing_metrics)
    no_rsrp = classify_cell_connectivity_level(
        [_win(i, rsrp=None, sinr=12.0) for i in range(3)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert no_rsrp["level"] == "unknown"
    assert no_rsrp["level_reason"] == "missing_metrics"

    # Unsupported network type -> unknown(no_thresholds_for_network)
    wifi = classify_cell_connectivity_level(
        [_win(i, network="wifi") for i in range(3)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="wifi",
        now_dt=now,
    )
    assert wifi["level"] == "unknown"
    assert wifi["level_reason"] == "no_thresholds_for_network"

    # k boundary: sessions=9 rejected -> insufficient_windows
    k9 = classify_cell_connectivity_level(
        [_win(i, sessions=9) for i in range(3)],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    assert k9["level"] == "unknown"
    assert k9["observation_count"] == 0


def test_mixed_precisions_and_density_feasibility_tool() -> None:
    from density_feasibility import simulate_density

    now = datetime(2026, 10, 5, 12, 0, tzinfo=UTC)
    mixed = compute_connectivity_levels_from_stats(
        [_win(i, cell="tv2nz4y", prec=7) for i in range(3)]
        + [_win(i, cell="tv2nz4", prec=6, rsrp=-108.0) for i in range(3)],
        now_dt=now,
    )
    assert len(mixed) == 2
    by_cell = {r["cell_id"]: r for r in mixed}
    assert by_cell["tv2nz4y"]["precision"] == 7 and by_cell["tv2nz4y"]["level"] == "strong"
    assert by_cell["tv2nz4"]["precision"] == 6 and by_cell["tv2nz4"]["level"] == "weak"

    sim = simulate_density(devices=50, hours=4, seed=42)
    assert sim["simulated"] is True
    assert sim["finest_published_precision"] in (5, 6, None)

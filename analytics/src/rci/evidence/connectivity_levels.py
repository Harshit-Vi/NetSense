"""Derived connectivity_level classification over published k-eligible cell stats (ANA-10..15)."""

from __future__ import annotations

from collections import defaultdict
from datetime import UTC, datetime, timedelta
from statistics import median

from rci.config.loader import load_connectivity_rules
from rci.evidence.stats import compute_evidence_strength
from rci.evidence.wilson import wilson_lower_bound

LEVEL_ORDER = {"weak": 0, "moderate": 1, "strong": 2}


def _parse_iso(ts: str) -> datetime:
    return datetime.fromisoformat(ts.replace("Z", "+00:00")).astimezone(UTC)


def _bin_metric(value: float, strong_min: float, moderate_min: float) -> str:
    if value >= strong_min:
        return "strong"
    if value >= moderate_min:
        return "moderate"
    return "weak"


def explain_connectivity_level(record: dict) -> str:
    """Generate a single plain-language sentence from stored connectivity fields."""
    cell = record["cell_id"]
    level = record["level"]
    reason = record["level_reason"]
    obs = record["observation_count"]
    wins = record["window_count"]
    if level == "unknown":
        return (
            f"Cell {cell} is unknown ({reason}) based on {obs} observations "
            f"across {wins} window(s)."
        )
    if reason == "repeated_drops":
        return (
            f"Cell {cell} is {level} due to repeated observed connection drops "
            f"(lower bound {record['drop_ratio_lower_bound']}) across {wins} windows ({obs} obs)."
        )
    return (
        f"Cell {cell} is {level} ({reason}) with median RSRP {record['rsrp_median']} dBm "
        f"across {wins} windows ({obs} observations)."
    )


def classify_cell_connectivity_level(
    window_stats: list[dict],
    cell_id: str,
    precision: int,
    network_type: str,
    operator_class: str = "",
    now_dt: datetime | None = None,
    rules_cfg: dict | None = None,
) -> dict:
    """Classify a single (cell, precision, network_type, operator_class) from published stats."""
    cfg = rules_cfg or load_connectivity_rules()
    ev_cfg = cfg["evidence"]
    net_cfg = cfg.get("networks", {}).get(network_type)
    now = (now_dt or datetime.now(UTC)).astimezone(UTC)

    period_days = int(ev_cfg["evaluation_period_days"])
    period_start = now - timedelta(days=period_days)
    eligible = [
        w
        for w in window_stats
        if int(w.get("distinct_session_count", 0)) >= 10
        and int(w.get("observation_count", 0)) >= 15
        and _parse_iso(w["window_end"]) >= period_start
    ]

    def _result(
        level: str,
        reason: str,
        rsrp_med: float | None = None,
        rsrq_med: float | None = None,
        sinr_med: float | None = None,
        drop_ratio: float | None = None,
        drop_lb: float | None = None,
        last_win_end: str | None = None,
        obs_total: int = 0,
        win_count: int = 0,
        strength: str = "low",
    ) -> dict:
        rec = {
            "cell_id": cell_id,
            "precision": precision,
            "network_type": network_type,
            "operator_class": operator_class,
            "level": level,
            "level_reason": reason,
            "evidence_strength": strength,
            "observation_count": obs_total,
            "window_count": win_count,
            "period_start": period_start.strftime("%Y-%m-%dT%H:%M:%SZ"),
            "period_end": now.strftime("%Y-%m-%dT%H:%M:%SZ"),
            "last_window_end": last_win_end or now.strftime("%Y-%m-%dT%H:%M:%SZ"),
            "rsrp_median": rsrp_med,
            "rsrq_median": rsrq_med,
            "sinr_median": sinr_med,
            "drop_ratio": drop_ratio,
            "drop_ratio_lower_bound": drop_lb,
            "rules_version": cfg["rules_version"],
            "generated_at": now.strftime("%Y-%m-%dT%H:%M:%SZ"),
        }
        rec["explanation"] = explain_connectivity_level(rec)
        return rec

    obs_total = sum(int(w["observation_count"]) for w in eligible)
    win_count = len({(w["window_start"], w["window_end"]) for w in eligible})
    last_win_end = (
        max(eligible, key=lambda w: _parse_iso(w["window_end"]))["window_end"]
        if eligible
        else None
    )
    min_sessions_seen = min((int(w["distinct_session_count"]) for w in eligible), default=0)
    strength = compute_evidence_strength(
        observation_count=obs_total,
        distinct_session_count=min_sessions_seen,
        privacy_threshold_met=bool(eligible),
    )

    rsrp_vals = [float(w["rsrp_median"]) for w in eligible if w.get("rsrp_median") is not None]
    sinr_vals = [float(w["sinr_median"]) for w in eligible if w.get("sinr_median") is not None]
    rsrq_vals = [float(w["rsrq_median"]) for w in eligible if w.get("rsrq_median") is not None]
    drop_ratios = [
        float(w["signal_failure_ratio"])
        for w in eligible
        if w.get("signal_failure_ratio") is not None
    ]

    rsrp_med = round(median(rsrp_vals), 2) if rsrp_vals else None
    sinr_med = round(median(sinr_vals), 2) if sinr_vals else None
    rsrq_med = round(median(rsrq_vals), 2) if rsrq_vals else None
    drop_med = round(median(drop_ratios), 4) if drop_ratios else None

    total_fail = sum(
        round(float(w["signal_failure_ratio"]) * int(w["observation_count"]))
        for w in eligible
        if w.get("signal_failure_ratio") is not None
    )
    drop_obs = sum(
        int(w["observation_count"])
        for w in eligible
        if w.get("signal_failure_ratio") is not None
    )
    drop_lb = (
        round(wilson_lower_bound(total_fail, drop_obs, z=float(ev_cfg["wilson_z"])), 4)
        if drop_obs > 0
        else None
    )

    if net_cfg is None:
        return _result(
            "unknown",
            "no_thresholds_for_network",
            rsrp_med,
            rsrq_med,
            sinr_med,
            drop_med,
            drop_lb,
            last_win_end,
            obs_total,
            win_count,
            strength,
        )
    if win_count < int(ev_cfg["min_windows"]):
        return _result(
            "unknown",
            "insufficient_windows",
            rsrp_med,
            rsrq_med,
            sinr_med,
            drop_med,
            drop_lb,
            last_win_end,
            obs_total,
            win_count,
            strength,
        )
    if obs_total < int(ev_cfg["min_observations"]):
        return _result(
            "unknown",
            "insufficient_observations",
            rsrp_med,
            rsrq_med,
            sinr_med,
            drop_med,
            drop_lb,
            last_win_end,
            obs_total,
            win_count,
            strength,
        )
    assert last_win_end is not None
    if (now - _parse_iso(last_win_end)) > timedelta(days=int(ev_cfg["max_age_days"])):
        return _result(
            "unknown",
            "stale",
            rsrp_med,
            rsrq_med,
            sinr_med,
            drop_med,
            drop_lb,
            last_win_end,
            obs_total,
            win_count,
            strength,
        )
    if not rsrp_vals:
        return _result(
            "unknown",
            "missing_metrics",
            rsrp_med,
            rsrq_med,
            sinr_med,
            drop_med,
            drop_lb,
            last_win_end,
            obs_total,
            win_count,
            strength,
        )

    # Evaluate window-level primary levels (RSRP required; SINR when present; take lowest)
    win_levels: list[str] = []
    drop_flag_windows = 0
    for w in eligible:
        if w.get("rsrp_median") is None:
            continue
        rsrp_lvl = _bin_metric(
            float(w["rsrp_median"]),
            float(net_cfg["rsrp_dbm"]["strong_min"]),
            float(net_cfg["rsrp_dbm"]["moderate_min"]),
        )
        lvl = rsrp_lvl
        if w.get("sinr_median") is not None:
            sinr_lvl = _bin_metric(
                float(w["sinr_median"]),
                float(net_cfg["sinr_db"]["strong_min"]),
                float(net_cfg["sinr_db"]["moderate_min"]),
            )
            if LEVEL_ORDER[sinr_lvl] < LEVEL_ORDER[lvl]:
                lvl = sinr_lvl
        win_levels.append(lvl)

        if w.get("signal_failure_ratio") is not None:
            w_obs = int(w["observation_count"])
            w_fail = round(float(w["signal_failure_ratio"]) * w_obs)
            w_lb = wilson_lower_bound(w_fail, w_obs, z=float(ev_cfg["wilson_z"]))
            if w_lb >= float(ev_cfg["drop_lower_bound_threshold"]):
                drop_flag_windows += 1

    if not win_levels:
        return _result(
            "unknown",
            "missing_metrics",
            rsrp_med,
            rsrq_med,
            sinr_med,
            drop_med,
            drop_lb,
            last_win_end,
            obs_total,
            win_count,
            strength,
        )

    weak_frac = win_levels.count("weak") / len(win_levels)
    strong_frac = win_levels.count("strong") / len(win_levels)
    conflict_thresh = float(ev_cfg["conflict_fraction_threshold"])
    if weak_frac >= conflict_thresh and strong_frac >= conflict_thresh:
        return _result(
            "unknown",
            "conflicting",
            rsrp_med,
            rsrq_med,
            sinr_med,
            drop_med,
            drop_lb,
            last_win_end,
            obs_total,
            win_count,
            strength,
        )

    if drop_flag_windows >= int(ev_cfg["drop_min_windows"]):
        return _result(
            "weak",
            "repeated_drops",
            rsrp_med,
            rsrq_med,
            sinr_med,
            drop_med,
            drop_lb,
            last_win_end,
            obs_total,
            win_count,
            strength,
        )

    if weak_frac > 0.5:
        final_lvl, reason = "weak", "weak_signal"
    elif (win_levels.count("moderate") + win_levels.count("weak")) / len(win_levels) >= 0.5:
        final_lvl, reason = "moderate", "moderate_signal"
    else:
        final_lvl, reason = "strong", "strong_signal"

    return _result(
        final_lvl,
        reason,
        rsrp_med,
        rsrq_med,
        sinr_med,
        drop_med,
        drop_lb,
        last_win_end,
        obs_total,
        win_count,
        strength,
    )


def compute_connectivity_levels_from_stats(
    stats_rows: list[dict],
    now_dt: datetime | None = None,
) -> list[dict]:
    """Group published public_cell_stats rows by cell slice and compute connectivity levels."""
    rules_cfg = load_connectivity_rules()
    buckets: dict[tuple[str, int, str, str], list[dict]] = defaultdict(list)
    for row in stats_rows:
        key = (
            str(row["coarse_cell_id"]),
            int(row["geohash_precision"]),
            str(row["network_type"]),
            str(row.get("operator_class") or ""),
        )
        buckets[key].append(row)

    return [
        classify_cell_connectivity_level(
            rows,
            cell_id=cell_id,
            precision=prec,
            network_type=net,
            operator_class=op,
            now_dt=now_dt,
            rules_cfg=rules_cfg,
        )
        for (cell_id, prec, net, op), rows in sorted(buckets.items())
    ]


def reconcile_connectivity_levels(
    existing_levels: list[dict],
    stats_rows: list[dict],
    *,
    now_dt: datetime | None = None,
    history_incomplete: bool = False,
    max_retract_fraction: float = 0.5,
) -> list[dict]:
    """Recompute all active and previously published level slices (F1.2-F1.3).

    - Existing slices with no remaining qualifying windows in `stats_rows` are aged
      to `unknown` (`stale_evidence`) instead of staying `strong` forever.
    - Incomplete or empty-fetch ceiling guards prevent mass-downgrading valid levels.
    """
    if history_incomplete:
        return []

    rules_cfg = load_connectivity_rules()
    buckets: dict[tuple[str, int, str, str], list[dict]] = defaultdict(list)
    for row in stats_rows:
        key = (
            str(row["coarse_cell_id"]),
            int(row["geohash_precision"]),
            str(row["network_type"]),
            str(row.get("operator_class") or ""),
        )
        buckets[key].append(row)

    existing_keys: dict[tuple[str, int, str, str], dict] = {}
    for lvl in existing_levels:
        key = (
            str(lvl["cell_id"]),
            int(lvl["precision"]),
            str(lvl["network_type"]),
            str(lvl.get("operator_class") or ""),
        )
        existing_keys[key] = lvl

    all_keys = sorted(set(buckets.keys()) | set(existing_keys.keys()))
    if not stats_rows and existing_keys:
        # Empty fetch must never wipe or downgrade existing published levels.
        return []

    stale_only_keys = [k for k in existing_keys if k not in buckets]
    if existing_keys and (len(stale_only_keys) / len(existing_keys)) > max_retract_fraction:
        # Ceiling guard: only publish slices backed by current stats; do not mass-age.
        all_keys = sorted(buckets.keys())

    return [
        classify_cell_connectivity_level(
            buckets.get(key, []),
            cell_id=key[0],
            precision=key[1],
            network_type=key[2],
            operator_class=key[3],
            now_dt=now_dt,
            rules_cfg=rules_cfg,
        )
        for key in all_keys
    ]

"""Privacy-preserving aggregation, fixed UTC windowing, per-session capping, and roll-up."""

from __future__ import annotations

from collections import defaultdict
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta

from rci.evidence.k_anonymity import meets_k_anonymity


@dataclass(frozen=True)
class CellGroup:
    """Aggregated telemetry slice for a geohash cell, network type, and fixed UTC window."""

    coarse_cell_id: str
    geohash_precision: int
    network_type: str
    window_start: str
    window_end: str
    events: list[dict]
    observation_count: int
    distinct_session_count: int
    privacy_threshold_met: bool


def fixed_utc_window_bounds(utc_iso: str, window_minutes: int = 60) -> tuple[str, str]:
    """Map a 15-min UTC bucket to a fixed UTC-aligned aggregation window."""
    if window_minutes < 15 or 1440 % window_minutes != 0:
        raise ValueError(
            f"window_minutes must evenly divide 1440 and be >= 15, got {window_minutes}"
        )
    dt = datetime.fromisoformat(utc_iso.replace("Z", "+00:00")).astimezone(UTC)
    minutes_since_midnight = dt.hour * 60 + dt.minute
    floored_min = (minutes_since_midnight // window_minutes) * window_minutes
    start_dt = dt.replace(hour=0, minute=0, second=0, microsecond=0) + timedelta(
        minutes=floored_min
    )
    end_dt = start_dt + timedelta(minutes=window_minutes)
    return start_dt.strftime("%Y-%m-%dT%H:%M:%SZ"), end_dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def apply_per_session_cap(events: list[dict], max_obs_per_session: int = 4) -> list[dict]:
    """Cap observations contributed by a single device_session_id within one slice."""
    if max_obs_per_session < 1:
        raise ValueError("max_obs_per_session must be >= 1")
    ordered = sorted(events, key=lambda e: (e["event_time_bucket"], e.get("event_id", "")))
    counts: dict[str, int] = defaultdict(int)
    capped: list[dict] = []
    for event in ordered:
        sess = event.get("device_session_id")
        if not sess:
            continue
        if counts[sess] < max_obs_per_session:
            counts[sess] += 1
            capped.append(event)
    return capped


def _distinct_sessions(events: list[dict]) -> int:
    return len({e["device_session_id"] for e in events if e.get("device_session_id")})


def allowed_rollup_precisions(privacy_cfg: dict) -> tuple[int, ...]:
    """Filter configured rollup precisions by public_min_precision (D-2)."""
    max_precision = int(privacy_cfg.get("public_min_precision", 7))
    precisions = tuple(
        int(p) for p in privacy_cfg["geohash_rollup_precisions"] if int(p) <= max_precision
    )
    if not precisions:
        raise ValueError(
            f"No geohash_rollup_precisions <= public_min_precision ({max_precision})"
        )
    return precisions


def rollup_cells_for_privacy(
    events: list[dict],
    min_sessions: int = 10,
    min_observations: int = 15,
    precisions: tuple[int, ...] = (7, 6, 5),
    window_minutes: int = 60,
    max_obs_per_session: int = 4,
) -> list[CellGroup]:
    """Group events by fixed UTC window and geohash cell, rolling up sparse cells."""
    remaining = list(events)
    accepted_groups: list[CellGroup] = []

    for precision in precisions:
        buckets: dict[tuple[str, str, str, str], list[dict]] = defaultdict(list)
        for event in remaining:
            cell_prefix = event["coarse_cell_id"][:precision]
            win_start, win_end = fixed_utc_window_bounds(
                event["event_time_bucket"], window_minutes=window_minutes
            )
            buckets[(cell_prefix, event["network_type"], win_start, win_end)].append(event)

        next_remaining: list[dict] = []
        for (cell_prefix, network_type, win_start, win_end), raw_slice in sorted(buckets.items()):
            capped_slice = apply_per_session_cap(raw_slice, max_obs_per_session=max_obs_per_session)
            obs_count = len(capped_slice)
            sess_count = _distinct_sessions(capped_slice)
            meets_threshold = (
                meets_k_anonymity(sess_count, k=min_sessions) and obs_count >= min_observations
            )
            if meets_threshold or precision == precisions[-1]:
                accepted_groups.append(
                    CellGroup(
                        coarse_cell_id=cell_prefix,
                        geohash_precision=precision,
                        network_type=network_type,
                        window_start=win_start,
                        window_end=win_end,
                        events=capped_slice,
                        observation_count=obs_count,
                        distinct_session_count=sess_count,
                        privacy_threshold_met=meets_threshold,
                    )
                )
            else:
                next_remaining.extend(raw_slice)

        remaining = next_remaining
        if not remaining:
            break

    return accepted_groups

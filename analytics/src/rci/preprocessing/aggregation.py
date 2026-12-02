"""Privacy-preserving aggregation and geohash roll-up."""

from __future__ import annotations

from collections import defaultdict
from dataclasses import dataclass

from rci.evidence.k_anonymity import meets_k_anonymity


@dataclass(frozen=True)
class CellGroup:
    """Aggregated telemetry slice for a geohash cell and network type."""

    coarse_cell_id: str
    geohash_precision: int
    network_type: str
    events: list[dict]
    observation_count: int
    distinct_session_count: int
    privacy_threshold_met: bool


def _distinct_sessions(events: list[dict]) -> int:
    return len({e["device_session_id"] for e in events if e.get("device_session_id")})


def rollup_cells_for_privacy(
    events: list[dict],
    min_sessions: int = 10,
    min_observations: int = 15,
    precisions: tuple[int, ...] = (7, 6, 5),
) -> list[CellGroup]:
    """Group events by geohash cell, rolling under-threshold cells up to coarser prefixes."""
    remaining = list(events)
    accepted_groups: list[CellGroup] = []

    for precision in precisions:
        buckets: dict[tuple[str, str], list[dict]] = defaultdict(list)
        for event in remaining:
            cell_prefix = event["coarse_cell_id"][:precision]
            buckets[(cell_prefix, event["network_type"])].append(event)

        next_remaining: list[dict] = []
        for (cell_prefix, network_type), group_events in sorted(buckets.items()):
            obs_count = len(group_events)
            sess_count = _distinct_sessions(group_events)
            meets_threshold = (
                meets_k_anonymity(sess_count, k=min_sessions) and obs_count >= min_observations
            )
            if meets_threshold or precision == precisions[-1]:
                accepted_groups.append(
                    CellGroup(
                        coarse_cell_id=cell_prefix,
                        geohash_precision=precision,
                        network_type=network_type,
                        events=group_events,
                        observation_count=obs_count,
                        distinct_session_count=sess_count,
                        privacy_threshold_met=meets_threshold,
                    )
                )
            else:
                next_remaining.extend(group_events)

        remaining = next_remaining
        if not remaining:
            break

    return accepted_groups

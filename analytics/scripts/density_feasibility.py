"""Simulated publication-density feasibility tool using real rollup_cells_for_privacy (ANA-04)."""

from __future__ import annotations

import argparse
import json
import random
import sys
from datetime import UTC, datetime, timedelta
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
if str(REPO_ROOT / "analytics" / "src") not in sys.path:
    sys.path.insert(0, str(REPO_ROOT / "analytics" / "src"))

from rci.config.loader import load_thresholds  # noqa: E402
from rci.preprocessing.aggregation import rollup_cells_for_privacy  # noqa: E402

GEOHASH_ALPHABET = "0123456789bcdefghjkmnpqrstuvwxyz"


def simulate_density(
    devices: int = 100,
    hours: int = 24,
    activity_prob: float = 1.0,
    samples_per_active_hour: int = 4,
    seed: int = 42,
) -> dict:
    """Simulate which geohash precisions publish under current k=10 rules (labelled simulated)."""
    thresholds = load_thresholds()
    privacy = thresholds["privacy"]
    rng = random.Random(seed)

    # 32 six-char parents in ~25 km^2, each with 32 seven-char children (1,024 seven-char cells)
    parents = [f"tv2nz{ch}" for ch in GEOHASH_ALPHABET]
    device_homes = [parents[i % len(parents)] for i in range(devices)]

    base_dt = datetime(2026, 10, 3, 0, 0, tzinfo=UTC)
    events: list[dict] = []
    idx = 0
    for h in range(hours):
        win_dt = base_dt + timedelta(hours=h)
        for d_idx, home_parent in enumerate(device_homes):
            if rng.random() > activity_prob:
                continue
            sess_id = f"sess_sim_{d_idx:04d}_{h:02d}"
            for s in range(samples_per_active_hour):
                child = f"{home_parent}{GEOHASH_ALPHABET[rng.randrange(len(GEOHASH_ALPHABET))]}"
                bucket = (win_dt + timedelta(minutes=15 * (s % 4))).strftime("%Y-%m-%dT%H:%M:%SZ")
                events.append(
                    {
                        "event_id": f"00000000-0000-4000-8000-{idx:012d}",
                        "event_time_bucket": bucket,
                        "coarse_cell_id": child,
                        "event_type": "signal_sample",
                        "network_type": "4g",
                        "device_session_id": sess_id,
                    }
                )
                idx += 1

    groups = rollup_cells_for_privacy(
        events,
        min_sessions=int(privacy["min_distinct_sessions"]),
        min_observations=int(privacy["min_observations"]),
        precisions=tuple(int(p) for p in privacy["geohash_rollup_precisions"]),
        window_minutes=int(privacy.get("window_minutes", 60)),
        max_obs_per_session=int(privacy.get("max_observations_per_session_per_window", 4)),
    )

    by_precision: dict[int, int] = {7: 0, 6: 0, 5: 0}
    for g in groups:
        if g.privacy_threshold_met:
            by_precision[g.geohash_precision] = by_precision.get(g.geohash_precision, 0) + 1

    published_precisions = sorted([p for p, cnt in by_precision.items() if cnt > 0], reverse=True)
    return {
        "simulated": True,
        "note": (
            "Simulated sizing estimate using rollup_cells_for_privacy; not a field measurement."
        ),
        "inputs": {
            "devices": devices,
            "hours": hours,
            "activity_prob": activity_prob,
            "samples_per_active_hour": samples_per_active_hour,
            "min_distinct_sessions": int(privacy["min_distinct_sessions"]),
            "min_observations": int(privacy["min_observations"]),
        },
        "generated_events": len(events),
        "published_slices_by_precision": by_precision,
        "finest_published_precision": published_precisions[0] if published_precisions else None,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Simulate rural publication density (ANA-04).")
    parser.add_argument("--devices", type=int, default=100)
    parser.add_argument("--hours", type=int, default=24)
    parser.add_argument("--activity-prob", type=float, default=1.0)
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()
    print(
        json.dumps(
            simulate_density(
                devices=args.devices,
                hours=args.hours,
                activity_prob=args.activity_prob,
                seed=args.seed,
            ),
            indent=2,
        )
    )


if __name__ == "__main__":
    main()

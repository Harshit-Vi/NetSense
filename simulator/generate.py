"""Synthetic telemetry generator placeholder."""

from __future__ import annotations

import json
from datetime import datetime, timezone


def generate_sample_event() -> dict:
    """Generate one coarse, anonymized sample event."""
    return {
        "event_time_bucket": datetime.now(timezone.utc).replace(minute=0, second=0, microsecond=0).isoformat(),
        "coarse_cell_id": "cell-demo-1",
        "network_type": "4g",
        "signal_dbm": -95,
    }


if __name__ == "__main__":
    print(json.dumps(generate_sample_event(), indent=2))

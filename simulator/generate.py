"""Synthetic telemetry generator aligned with schemas/telemetry_event.schema.json."""

from __future__ import annotations

import json
import uuid
from datetime import UTC, datetime


def floor_to_15m_utc(dt: datetime) -> str:
    """Floor a datetime to a 15-minute UTC boundary formatted with trailing Z."""
    utc_dt = dt.astimezone(UTC)
    floored_minute = (utc_dt.minute // 15) * 15
    floored = utc_dt.replace(minute=floored_minute, second=0, microsecond=0)
    return floored.strftime("%Y-%m-%dT%H:%M:%SZ")


def generate_sample_event() -> dict:
    """Generate one coarse, anonymized sample event conforming to the canonical schema."""
    return {
        "event_id": str(uuid.uuid4()),
        "event_time_bucket": floor_to_15m_utc(datetime.now(UTC)),
        "coarse_cell_id": "tv2nz4y",
        "event_type": "signal_sample",
        "network_type": "4g",
        "operator_class": "operator_a",
        "device_session_id": "sess_demo0001",
        "signal_dbm": -95,
        "rsrp": -95,
        "rssi": -85,
        "sinr": 8,
        "measurement_method": "passive",
        "measurement_quality": "medium",
    }


if __name__ == "__main__":
    print(json.dumps(generate_sample_event(), indent=2))

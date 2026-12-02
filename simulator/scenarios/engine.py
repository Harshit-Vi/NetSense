"""Deterministic synthetic telemetry scenario engine."""

from __future__ import annotations

import random
import uuid
from datetime import UTC, datetime, timedelta
from pathlib import Path

import yaml

PRESETS_PATH = Path(__file__).resolve().parent / "presets.yaml"


def load_presets() -> dict[str, dict]:
    """Load scenario presets from presets.yaml."""
    raw = yaml.safe_load(PRESETS_PATH.read_text(encoding="utf-8"))
    return raw["scenarios"]


def _uuid4_from_rng(rng: random.Random) -> str:
    return str(uuid.UUID(int=rng.getrandbits(128), version=4))


def _floor_15m_utc(dt: datetime) -> str:
    utc_dt = dt.astimezone(UTC)
    floored_min = (utc_dt.minute // 15) * 15
    return utc_dt.replace(minute=floored_min, second=0, microsecond=0).strftime("%Y-%m-%dT%H:%M:%SZ")


def generate_scenario_events(
    scenario_name: str,
    seed: int = 42,
    start_time: datetime | None = None,
    overrides: dict | None = None,
) -> list[dict]:
    """Generate a list of schema-valid synthetic TelemetryEvent dicts for a scenario."""
    presets = load_presets()
    if scenario_name not in presets:
        raise ValueError(f"Unknown scenario '{scenario_name}'. Expected one of {sorted(presets)}")

    cfg = {**presets[scenario_name], **(overrides or {})}
    rng = random.Random(seed)
    base_time = start_time or datetime(2026, 10, 3, 12, 0, tzinfo=UTC)

    num_sessions = int(cfg["num_sessions"])
    events_per_session = int(cfg["events_per_session"])
    no_service_p = float(cfg["no_service_prob"])
    net_loss_p = float(cfg["network_loss_prob"])
    transition_p = float(cfg["transition_prob"])

    events: list[dict] = []
    for s_idx in range(num_sessions):
        session_id = f"sess_{scenario_name[:6]}_{s_idx:03d}"
        for e_idx in range(events_per_session):
            bucket_dt = base_time + timedelta(minutes=15 * (e_idx % 8))
            roll = rng.random()
            if roll < no_service_p:
                event_type = "no_service"
            elif roll < no_service_p + net_loss_p:
                event_type = "network_loss"
            elif roll < no_service_p + net_loss_p + transition_p:
                event_type = "network_transition"
            elif e_idx % 2 == 0:
                event_type = "performance_sample"
            else:
                event_type = "signal_sample"

            rsrp = None if event_type == "no_service" else rng.randint(*cfg["rsrp_range"])
            rssi = None if event_type == "no_service" else rng.randint(*cfg["rssi_range"])
            sinr = None if event_type == "no_service" else rng.randint(*cfg["sinr_range"])
            signal_dbm = rsrp

            event: dict = {
                "event_id": _uuid4_from_rng(rng),
                "event_time_bucket": _floor_15m_utc(bucket_dt),
                "coarse_cell_id": cfg["coarse_cell_id"],
                "event_type": event_type,
                "network_type": cfg["network_type"],
                "operator_class": cfg["operator_class"],
                "device_session_id": session_id,
                "signal_dbm": signal_dbm,
                "rsrp": rsrp,
                "rssi": rssi,
                "sinr": sinr,
                "measurement_method": "passive" if event_type != "performance_sample" else "active",
                "measurement_quality": "medium",
            }

            if event_type == "performance_sample":
                event.update(
                    {
                        "download_speed_mbps": round(rng.uniform(*cfg["download_range"]), 2),
                        "upload_speed_mbps": round(rng.uniform(*cfg["upload_range"]), 2),
                        "latency_ms": round(rng.uniform(*cfg["latency_range"]), 1),
                        "packet_loss_pct": round(rng.uniform(*cfg["packet_loss_range"]), 2),
                        "jitter_ms": round(rng.uniform(*cfg["jitter_range"]), 1),
                        "measurement_duration_ms": 5000,
                    }
                )

            events.append(event)

    return events

"""Feature engineering for cell-level connectivity diagnostics."""

from __future__ import annotations

from collections import Counter
from datetime import datetime, timedelta, timezone
from math import floor

from rci.preprocessing.cleaning import filter_cellular_events


def _numeric_values(events: list[dict], key: str) -> list[float]:
    return [float(e[key]) for e in events if e.get(key) is not None]


def _median(values: list[float]) -> float | None:
    if not values:
        return None
    s = sorted(values)
    n = len(s)
    mid = n // 2
    if n % 2 == 1:
        return round(s[mid], 4)
    return round((s[mid - 1] + s[mid]) / 2.0, 4)


def _percentile(values: list[float], pct: float) -> float | None:
    if not values:
        return None
    s = sorted(values)
    if len(s) == 1:
        return round(s[0], 4)
    idx = (len(s) - 1) * (pct / 100.0)
    lo = floor(idx)
    hi = min(lo + 1, len(s) - 1)
    frac = idx - lo
    return round(s[lo] * (1.0 - frac) + s[hi] * frac, 4)


def _local_time_of_day_bucket(utc_iso: str, utc_offset_hours: float) -> str:
    dt = datetime.fromisoformat(utc_iso.replace("Z", "+00:00")).astimezone(timezone.utc)
    local_dt = dt + timedelta(hours=utc_offset_hours)
    hour = local_dt.hour
    if 5 <= hour < 12:
        return "morning"
    if 12 <= hour < 17:
        return "afternoon"
    if 17 <= hour < 22:
        return "evening"
    return "night"


def extract_cell_features(
    events: list[dict],
    local_utc_offset_hours: float = 5.5,
) -> dict:
    """Compute cell/window features while preserving missing values as None."""
    cellular = filter_cellular_events(events)
    obs_count = len(cellular)
    distinct_sessions = len(
        {e["device_session_id"] for e in cellular if e.get("device_session_id")}
    )

    if obs_count == 0:
        return {
            "rsrp_median": None,
            "rsrp_p10": None,
            "sinr_median": None,
            "rssi_median": None,
            "signal_failure_ratio": 0.0,
            "no_service_ratio": 0.0,
            "network_loss_ratio": 0.0,
            "transition_rate": 0.0,
            "download_speed_median_mbps": None,
            "upload_speed_median_mbps": None,
            "latency_median_ms": None,
            "packet_loss_median_pct": None,
            "jitter_median_ms": None,
            "performance_observation_count": 0,
            "time_of_day_bucket": None,
            "observation_count": 0,
            "distinct_session_count": 0,
        }

    no_service_count = sum(1 for e in cellular if e.get("event_type") == "no_service")
    net_loss_count = sum(1 for e in cellular if e.get("event_type") == "network_loss")
    transition_count = sum(1 for e in cellular if e.get("event_type") == "network_transition")
    failure_count = no_service_count + net_loss_count
    perf_obs_count = sum(
        1
        for e in cellular
        if any(
            e.get(k) is not None
            for k in (
                "download_speed_mbps",
                "upload_speed_mbps",
                "latency_ms",
                "packet_loss_pct",
                "jitter_ms",
            )
        )
    )

    tod_counts = Counter(
        _local_time_of_day_bucket(e["event_time_bucket"], local_utc_offset_hours)
        for e in cellular
    )
    dominant_tod = tod_counts.most_common(1)[0][0]

    return {
        "rsrp_median": _median(_numeric_values(cellular, "rsrp")),
        "rsrp_p10": _percentile(_numeric_values(cellular, "rsrp"), 10.0),
        "sinr_median": _median(_numeric_values(cellular, "sinr")),
        "rssi_median": _median(_numeric_values(cellular, "rssi")),
        "signal_failure_ratio": round(failure_count / obs_count, 4),
        "no_service_ratio": round(no_service_count / obs_count, 4),
        "network_loss_ratio": round(net_loss_count / obs_count, 4),
        "transition_rate": round(transition_count / obs_count, 4),
        "download_speed_median_mbps": _median(_numeric_values(cellular, "download_speed_mbps")),
        "upload_speed_median_mbps": _median(_numeric_values(cellular, "upload_speed_mbps")),
        "latency_median_ms": _median(_numeric_values(cellular, "latency_ms")),
        "packet_loss_median_pct": _median(_numeric_values(cellular, "packet_loss_pct")),
        "jitter_median_ms": _median(_numeric_values(cellular, "jitter_ms")),
        "performance_observation_count": perf_obs_count,
        "time_of_day_bucket": dominant_tod,
        "observation_count": obs_count,
        "distinct_session_count": distinct_sessions,
    }

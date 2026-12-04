"""Vetted count-only structured observability helper (WP12.B / D-15)."""

from __future__ import annotations

import json
import logging

LOGGER = logging.getLogger("netsense.observability")

ALLOWED_METRIC_KEYS = frozenset(
    {
        "event",
        "status",
        "method",
        "input_events",
        "rejected_events",
        "duplicate_events",
        "public_cell_stats_count",
        "diagnostics_count",
        "retracted_count",
        "publication_delay_seconds",
        "duration_ms",
        "error_type",
    }
)


def emit_count_metric(
    event_name: str, metrics: dict[str, int | float | str]
) -> dict[str, int | float | str]:
    """Emit a count-only structured log record without coordinates, IDs, or payloads."""
    payload: dict[str, int | float | str] = {"event": event_name}
    for key, val in metrics.items():
        if key not in ALLOWED_METRIC_KEYS:
            raise ValueError(f"Disallowed observability field: {key}")
        payload[key] = val
    LOGGER.info(json.dumps(payload, sort_keys=True))
    return payload

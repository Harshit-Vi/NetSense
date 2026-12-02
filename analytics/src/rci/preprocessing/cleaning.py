"""Telemetry cleaning, deduplication, and cellular filtering."""

from __future__ import annotations


def deduplicate_events(events: list[dict]) -> list[dict]:
    """Deduplicate telemetry events by event_id while preserving order."""
    seen: set[str] = set()
    unique: list[dict] = []
    for event in events:
        event_id = event.get("event_id")
        if event_id is None or event_id in seen:
            continue
        seen.add(event_id)
        unique.append(event)
    return unique


def filter_cellular_events(events: list[dict]) -> list[dict]:
    """Exclude wifi observations from cellular coverage and handover analytics."""
    return [e for e in events if e.get("network_type") != "wifi"]

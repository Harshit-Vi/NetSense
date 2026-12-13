"""Tests for B2 alert definitions as code."""

from __future__ import annotations

from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]


def _evaluate_alert(alert: dict, value: float) -> bool:
    op = alert["operator"]
    thr = float(alert["threshold"])
    if op == "gt":
        return value > thr
    if op == "gte":
        return value >= thr
    raise ValueError(f"Unsupported operator: {op}")


def test_alerts_definitions_evaluate_against_fixtures() -> None:
    cfg = yaml.safe_load((ROOT / "docs" / "operations" / "alerts.yml").read_text(encoding="utf-8"))
    alerts = {a["id"]: a for a in cfg["alerts"]}
    assert set(alerts) == {"analytics_staleness", "ingest_rejection_spike", "rate_limit_429_spike"}

    assert _evaluate_alert(alerts["analytics_staleness"], 181.0) is True
    assert _evaluate_alert(alerts["analytics_staleness"], 120.0) is False
    assert _evaluate_alert(alerts["ingest_rejection_spike"], 0.30) is True
    assert _evaluate_alert(alerts["ingest_rejection_spike"], 0.05) is False
    assert _evaluate_alert(alerts["rate_limit_429_spike"], 45.0) is True
    assert _evaluate_alert(alerts["rate_limit_429_spike"], 5.0) is False

from rci.config.loader import load_rules, load_thresholds


def test_thresholds_enforce_k10() -> None:
    thresholds = load_thresholds()
    assert thresholds["privacy"]["min_distinct_sessions"] == 10
    assert thresholds["privacy"]["geohash_rollup_precisions"] == [7, 6, 5]


def test_rules_config_loads_expected_classes() -> None:
    rules_cfg = load_rules()
    assert rules_cfg["model_version"] == "rules-v1"
    for key in (
        "service_outage",
        "coverage_dead_zone",
        "handover_instability",
        "congestion_like_degradation",
        "interference_suspected",
        "healthy_coverage",
    ):
        assert key in rules_cfg["rules"]

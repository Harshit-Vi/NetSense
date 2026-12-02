"""Deterministic rule-based root-cause classification baseline."""

from __future__ import annotations

from rci.config.loader import load_rules


def _evidence_item(metric: str, value: float | None, unit: str, observation: str) -> dict:
    return {
        "metric": metric,
        "value": value,
        "unit": unit,
        "observation": observation,
    }


def classify_features(features: dict, rules_config: dict | None = None) -> dict:
    """Classify aggregated cell features using deterministic, auditable rules."""
    cfg = rules_config or load_rules()
    rules = cfg["rules"]
    model_version = cfg.get("model_version", "rules-v1")

    obs_count = int(features.get("observation_count", 0))
    rsrp = features.get("rsrp_median")
    sinr = features.get("sinr_median")
    failure_ratio = float(features.get("signal_failure_ratio", 0.0))
    no_service_ratio = float(features.get("no_service_ratio", 0.0))
    net_loss_ratio = float(features.get("network_loss_ratio", 0.0))
    transition_rate = float(features.get("transition_rate", 0.0))
    dl_mbps = features.get("download_speed_median_mbps")
    latency_ms = features.get("latency_median_ms")
    pkt_loss_pct = features.get("packet_loss_median_pct")

    if obs_count == 0:
        return {
            "classification": "unclassified_degradation",
            "model_version": model_version,
            "prediction_confidence": 0.25,
            "supporting_evidence": [
                _evidence_item(
                    "observation_count", 0, "count", "No cellular observations available"
                )
            ],
            "alternative_explanations": ["Insufficient cellular observations"],
            "requires_verification": True,
        }

    so = rules["service_outage"]
    if no_service_ratio >= so["min_no_service_ratio"] or (
        failure_ratio >= so["alt_min_failure_ratio"]
        and no_service_ratio >= so["alt_min_no_service_ratio"]
    ):
        conf = min(0.95, round(0.65 + 0.5 * no_service_ratio, 2))
        return {
            "classification": "service_outage",
            "model_version": model_version,
            "prediction_confidence": conf,
            "supporting_evidence": [
                _evidence_item(
                    "no_service_ratio",
                    no_service_ratio,
                    "ratio",
                    "High proportion of no-service events",
                ),
                _evidence_item(
                    "signal_failure_ratio", failure_ratio, "ratio", "Elevated overall failure ratio"
                ),
            ],
            "alternative_explanations": [
                "Planned operator maintenance",
                "Localized power outage or backhaul disruption",
            ],
            "requires_verification": True,
        }

    dz = rules["coverage_dead_zone"]
    if (
        rsrp is not None
        and rsrp <= dz["max_rsrp_median"]
        and failure_ratio >= dz["min_failure_ratio"]
    ):
        conf = min(0.95, round(0.60 + 0.4 * failure_ratio, 2))
        return {
            "classification": "coverage_dead_zone",
            "model_version": model_version,
            "prediction_confidence": conf,
            "supporting_evidence": [
                _evidence_item("rsrp_median", rsrp, "dBm", "Persistently weak median RSRP"),
                _evidence_item(
                    "no_service_ratio",
                    no_service_ratio,
                    "ratio",
                    "Recurring no-service observations",
                ),
                _evidence_item(
                    "network_loss_ratio", net_loss_ratio, "ratio", "Elevated network-loss ratio"
                ),
            ],
            "alternative_explanations": [
                "Indoor attenuation or terrain shadowing",
                "Temporary service degradation",
            ],
            "requires_verification": True,
        }

    ho = rules["handover_instability"]
    if transition_rate >= ho["min_transition_rate"]:
        conf = min(0.92, round(0.55 + 0.6 * transition_rate, 2))
        return {
            "classification": "handover_instability",
            "model_version": model_version,
            "prediction_confidence": conf,
            "supporting_evidence": [
                _evidence_item(
                    "transition_rate",
                    transition_rate,
                    "ratio",
                    "Repeated cellular technology or cell transitions",
                ),
                _evidence_item(
                    "rsrp_median", rsrp, "dBm", "Observed median RSRP during transitions"
                ),
            ],
            "alternative_explanations": [
                "Contributors moving rapidly along a highway or rail corridor",
                "Cell-edge coverage overlap",
            ],
            "requires_verification": True,
        }

    cg = rules["congestion_like_degradation"]
    poor_perf = (
        (dl_mbps is not None and dl_mbps <= cg["max_download_speed_median_mbps"])
        or (latency_ms is not None and latency_ms >= cg["min_latency_median_ms"])
        or (pkt_loss_pct is not None and pkt_loss_pct >= cg["min_packet_loss_median_pct"])
    )
    if rsrp is not None and rsrp >= cg["min_rsrp_median"] and poor_perf:
        evidence = [
            _evidence_item("rsrp_median", rsrp, "dBm", "Signal strength is adequate"),
        ]
        if dl_mbps is not None:
            evidence.append(
                _evidence_item(
                    "download_speed_median_mbps",
                    dl_mbps,
                    "Mbps",
                    "Low median download throughput despite adequate signal",
                )
            )
        if latency_ms is not None:
            evidence.append(
                _evidence_item("latency_median_ms", latency_ms, "ms", "Elevated median latency")
            )
        return {
            "classification": "congestion_like_degradation",
            "model_version": model_version,
            "prediction_confidence": 0.78,
            "supporting_evidence": evidence,
            "alternative_explanations": [
                "Backhaul bottleneck or local server throttling",
                "Unobserved interference outside RSRP",
            ],
            "requires_verification": True,
        }

    inf = rules["interference_suspected"]
    if (
        rsrp is not None
        and rsrp >= inf["min_rsrp_median"]
        and sinr is not None
        and sinr <= inf["max_sinr_median"]
    ):
        return {
            "classification": "interference_suspected",
            "model_version": model_version,
            "prediction_confidence": 0.72,
            "supporting_evidence": [
                _evidence_item("rsrp_median", rsrp, "dBm", "Adequate received reference power"),
                _evidence_item("sinr_median", sinr, "dB", "Low SINR despite adequate RSRP"),
            ],
            "alternative_explanations": [
                "Neighboring-cell co-channel interference",
                "Device-specific RF front-end limitations",
            ],
            "requires_verification": True,
        }

    hc = rules["healthy_coverage"]
    perf_ok = (dl_mbps is None or dl_mbps >= hc["min_download_speed_median_mbps"]) and (
        latency_ms is None or latency_ms <= hc["max_latency_median_ms"]
    )
    if (
        rsrp is not None
        and rsrp >= hc["min_rsrp_median"]
        and failure_ratio <= hc["max_failure_ratio"]
        and transition_rate <= hc["max_transition_rate"]
        and perf_ok
    ):
        return {
            "classification": "healthy_coverage",
            "model_version": model_version,
            "prediction_confidence": 0.85,
            "supporting_evidence": [
                _evidence_item("rsrp_median", rsrp, "dBm", "Adequate median RSRP"),
                _evidence_item("signal_failure_ratio", failure_ratio, "ratio", "Low failure ratio"),
            ],
            "alternative_explanations": [
                "Localized indoor dead spots not captured in aggregate",
            ],
            "requires_verification": False,
        }

    return {
        "classification": "unclassified_degradation",
        "model_version": model_version,
        "prediction_confidence": 0.45,
        "supporting_evidence": [
            _evidence_item("rsrp_median", rsrp, "dBm", "Observed median RSRP"),
            _evidence_item(
                "signal_failure_ratio", failure_ratio, "ratio", "Observed failure ratio"
            ),
        ],
        "alternative_explanations": [
            "Conflicting radio and performance indicators",
            "Insufficient sample diversity",
        ],
        "requires_verification": True,
    }

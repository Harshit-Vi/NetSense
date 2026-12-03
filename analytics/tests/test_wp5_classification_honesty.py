import hashlib
from pathlib import Path

import numpy as np
import pytest
import shap

from rci.classification.predict import load_verified_model
from rci.classification.rules import classify_features
from rci.classification.train import (
    FEATURE_COLUMNS,
    build_synthetic_training_dataset,
    features_to_array,
    train_classifier,
)


def test_latency_only_is_not_congestion_like() -> None:
    """Appendix B.3 reproduction: single-metric latency must not trigger congestion-like."""
    r = classify_features(
        {
            "observation_count": 40,
            "performance_observation_count": 10,
            "rsrp_median": -90,
            "latency_median_ms": 150,
            "download_speed_median_mbps": None,
            "packet_loss_median_pct": None,
            "signal_failure_ratio": 0.0,
        },
        evidence_strength="medium",
    )
    assert r["classification"] != "congestion_like_degradation"
    assert r["classification"] == "unclassified_degradation"


def test_low_evidence_abstains_and_caps_confidence() -> None:
    r_low = classify_features(
        {
            "observation_count": 40,
            "rsrp_median": -115,
            "signal_failure_ratio": 0.4,
            "no_service_ratio": 0.2,
            "network_loss_ratio": 0.2,
        },
        evidence_strength="low",
    )
    assert r_low["classification"] == "unclassified_degradation"
    assert r_low["prediction_confidence"] <= 0.50

    r_med = classify_features(
        {
            "observation_count": 40,
            "rsrp_median": -85,
            "signal_failure_ratio": 0.02,
            "transition_rate": 0.02,
            "download_speed_median_mbps": 25.0,
            "latency_median_ms": 35.0,
        },
        evidence_strength="medium",
    )
    assert r_med["classification"] == "healthy_coverage"
    assert r_med["prediction_confidence"] <= 0.80


def test_shap_additivity_and_no_count_shortcut_features() -> None:
    assert "observation_count" not in FEATURE_COLUMNS
    assert "distinct_session_count" not in FEATURE_COLUMNS

    samples = build_synthetic_training_dataset(samples_per_scenario=8, base_seed=300)
    model, _, _ = train_classifier(samples, random_state=42)
    X = features_to_array([samples[0]["features"]])

    explainer = shap.TreeExplainer(model)
    shap_vals = explainer.shap_values(X)
    raw_margins = model.predict(X, output_margin=True)[0]
    expected = explainer.expected_value

    for cls_idx in range(len(raw_margins)):
        cls_shap = (
            shap_vals[cls_idx][0] if isinstance(shap_vals, list) else shap_vals[0, :, cls_idx]
        )
        reconstructed = float(expected[cls_idx]) + float(np.sum(cls_shap))
        assert np.isclose(reconstructed, float(raw_margins[cls_idx]), atol=1e-2)


def test_missing_or_corrupt_model_artifact_rejected(tmp_path: Path) -> None:
    samples = build_synthetic_training_dataset(samples_per_scenario=4, base_seed=400)
    model_dir = tmp_path / "models"
    meta_dir = tmp_path / "meta"
    _, _, metadata = train_classifier(
        samples,
        model_version="xgb-check-v1",
        save_model_dir=model_dir,
        save_metadata_dir=meta_dir,
    )
    artifact = model_dir / "xgb-check-v1.joblib"
    expected_sha = metadata["artifact_sha256"]
    assert hashlib.sha256(artifact.read_bytes()).hexdigest() == expected_sha

    load_verified_model(artifact, expected_sha)

    with pytest.raises(ValueError):
        load_verified_model(artifact, "0" * 64)

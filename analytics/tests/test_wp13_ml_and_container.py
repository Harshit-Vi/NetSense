"""WP13 red->green tests for --method ml wiring, calibration, and container reproducibility."""

from __future__ import annotations

import sys
from pathlib import Path

import numpy as np
import pytest

from rci.classification.predict import load_verified_model
from rci.classification.train import build_synthetic_training_dataset, train_classifier
from rci.reporting.diagnostics import sync_diagnostics

REPO_ROOT = Path(__file__).resolve().parents[2]
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))


def test_sync_diagnostics_method_ml_invokes_ml_pipeline() -> None:
    from simulator.scenarios import healthy_network

    samples = build_synthetic_training_dataset(samples_per_scenario=12, base_seed=51)
    model, encoder, _ = train_classifier(samples, calibrate=True)

    class _SpyModel:
        def __init__(self, inner: object) -> None:
            self.inner = inner
            self.calls = 0

        @property
        def calibrated_classifiers_(self) -> object:
            return getattr(self.inner, "calibrated_classifiers_", [])

        def predict_proba(self, X: np.ndarray) -> np.ndarray:
            self.calls += len(X)
            return self.inner.predict_proba(X)  # type: ignore[attr-defined]

    spy_model = _SpyModel(model)
    events = healthy_network.generate(seed=1)
    summary = sync_diagnostics(
        events,
        dry_run=True,
        method="ml_model",
        model_bundle={
            "model": spy_model,
            "label_encoder": encoder,
            "model_version": "root-cause-xgb-test",
        },
    )
    assert spy_model.calls >= 1
    assert summary["diagnostics_count"] >= 1
    assert all(d["classification_method"] == "ml_model" for d in summary["diagnostics"])
    assert all(d["model_version"] == "root-cause-xgb-test" for d in summary["diagnostics"])


def test_calibrated_classifier_records_calibration_method(tmp_path: Path) -> None:
    samples = build_synthetic_training_dataset(samples_per_scenario=12, base_seed=50)
    model, encoder, metadata = train_classifier(
        samples,
        calibrate=True,
        save_model_dir=tmp_path / "models",
        save_metadata_dir=tmp_path / "meta",
    )
    assert metadata["calibration_method"] == "sigmoid"
    assert "artifact_sha256" in metadata
    model_path = tmp_path / "models" / f"{metadata['model_version']}.joblib"
    assert model_path.exists()
    assert (tmp_path / "meta" / f"{metadata['model_version']}.json").exists()

    # Round-trip hash verification succeeds with exact SHA-256 and refuses mismatch
    loaded = load_verified_model(model_path, metadata["artifact_sha256"])
    assert loaded["calibration_method"] == "sigmoid"
    with pytest.raises(ValueError, match="SHA-256 mismatch"):
        load_verified_model(model_path, "0" * 64)

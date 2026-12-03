import json
import sys
from pathlib import Path

import jsonschema

from rci.classification.evaluation import evaluate_holdouts_and_baseline
from rci.classification.predict import run_ml_diagnostic_pipeline
from rci.classification.train import build_synthetic_training_dataset, train_classifier
from rci.evidence.pipeline import run_diagnostic_pipeline

REPO_ROOT = Path(__file__).resolve().parents[2]
DIAGNOSTIC_SCHEMA_PATH = REPO_ROOT / "schemas" / "diagnostic_result.schema.json"


def _load_diagnostic_validator() -> jsonschema.Draft202012Validator:
    schema = json.loads(DIAGNOSTIC_SCHEMA_PATH.read_text(encoding="utf-8"))
    return jsonschema.Draft202012Validator(schema)


def test_synthetic_scenarios_produce_expected_diagnostics() -> None:
    sys.path.insert(0, str(REPO_ROOT))
    from simulator.scenarios import (
        congestion_like,
        handover_instability,
        healthy_network,
        service_outage,
        weak_coverage,
    )

    scenario_expectations = [
        (healthy_network.generate(seed=42), "healthy_coverage"),
        (weak_coverage.generate(seed=42), "coverage_dead_zone"),
        (congestion_like.generate(seed=42), "congestion_like_degradation"),
        (handover_instability.generate(seed=42), "handover_instability"),
        (service_outage.generate(seed=42), "service_outage"),
    ]

    validator = _load_diagnostic_validator()

    for events, expected_label in scenario_expectations:
        diagnostics = run_diagnostic_pipeline(events)
        assert len(diagnostics) >= 1
        for diag in diagnostics:
            assert diag["classification"] == expected_label
            assert diag["privacy_threshold_met"] is True
            assert diag["distinct_session_count"] >= 10
            assert diag["evidence_source"] == "observed_aggregate"
            errors = list(validator.iter_errors(diag))
            assert not errors, (
                f"{expected_label} output failed schema: {[e.message for e in errors]}"
            )


def test_ml_training_holdout_evaluation_and_shap_diagnostics(tmp_path: Path) -> None:
    if str(REPO_ROOT) not in sys.path:
        sys.path.insert(0, str(REPO_ROOT))
    from simulator.scenarios import weak_coverage

    samples = build_synthetic_training_dataset(samples_per_scenario=16, base_seed=200)
    eval_summary = evaluate_holdouts_and_baseline(samples)

    assert "geographic_holdout" in eval_summary
    assert "time_holdout" in eval_summary
    assert eval_summary["geographic_holdout"]["ml_model"]["macro_f1"] >= 0.8
    assert eval_summary["time_holdout"]["ml_model"]["macro_f1"] >= 0.8

    model_dir = tmp_path / "classification"
    meta_dir = tmp_path / "metadata"
    model, encoder, metadata = train_classifier(
        samples,
        model_version="root-cause-xgb-test-v1",
        random_state=42,
        save_model_dir=model_dir,
        save_metadata_dir=meta_dir,
        evaluation_summary=eval_summary,
    )
    assert (model_dir / "root-cause-xgb-test-v1.joblib").exists()
    assert (meta_dir / "root-cause-xgb-test-v1.json").exists()
    assert metadata["model_version"] == "root-cause-xgb-test-v1"

    validator = _load_diagnostic_validator()
    diagnostics = run_ml_diagnostic_pipeline(
        weak_coverage.generate(seed=999),
        model=model,
        label_encoder=encoder,
        model_version="root-cause-xgb-test-v1",
    )
    assert len(diagnostics) >= 1
    diag = diagnostics[0]
    assert diag["classification"] == "coverage_dead_zone"
    assert diag["classification_method"] == "ml_model"
    assert diag["model_version"] == "root-cause-xgb-test-v1"
    assert len(diag["supporting_evidence"]) == 3
    assert "SHAP attribution" in diag["supporting_evidence"][0]["observation"]
    errors = list(validator.iter_errors(diag))
    assert not errors, f"ML diagnostic failed schema: {[e.message for e in errors]}"

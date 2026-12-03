"""Repeatable training pipeline for the root-cause classifier."""

from __future__ import annotations

import hashlib
import json
import sys
from datetime import UTC, datetime, timedelta
from pathlib import Path

import joblib
import numpy as np
from sklearn.preprocessing import LabelEncoder
from xgboost import XGBClassifier

from rci.config.loader import load_thresholds
from rci.features.engineering import extract_cell_features

REPO_ROOT = Path(__file__).resolve().parents[4]

FEATURE_COLUMNS: tuple[str, ...] = (
    "rsrp_median",
    "rsrp_p10",
    "sinr_median",
    "rssi_median",
    "signal_failure_ratio",
    "no_service_ratio",
    "network_loss_ratio",
    "transition_rate",
    "download_speed_median_mbps",
    "upload_speed_median_mbps",
    "latency_median_ms",
    "packet_loss_median_pct",
    "jitter_median_ms",
)

SCENARIO_TO_LABEL: dict[str, str] = {
    "healthy_network": "healthy_coverage",
    "weak_coverage": "coverage_dead_zone",
    "congestion_like": "congestion_like_degradation",
    "handover_instability": "handover_instability",
    "service_outage": "service_outage",
}

SYNTHETIC_CELLS: tuple[str, ...] = ("tv2nz4y", "tv2nz4z", "tv2nz5b", "tv2nz5c")


def features_to_array(feature_dicts: list[dict]) -> np.ndarray:
    """Convert feature dicts into a float32 array preserving missing values as NaN."""
    rows = []
    for feat in feature_dicts:
        row = [
            np.nan if feat.get(col) is None else float(feat[col])
            for col in FEATURE_COLUMNS
        ]
        rows.append(row)
    return np.asarray(rows, dtype=np.float32)


def build_synthetic_training_dataset(
    samples_per_scenario: int = 24,
    base_seed: int = 100,
) -> list[dict]:
    """Generate labelled feature samples across simulator scenarios, cells, and windows."""
    if str(REPO_ROOT) not in sys.path:
        sys.path.insert(0, str(REPO_ROOT))
    from simulator.scenarios.engine import generate_scenario_events

    thresholds = load_thresholds()
    utc_offset = float(thresholds["features"]["local_utc_offset_hours"])
    base_time = datetime(2026, 10, 1, 0, 0, tzinfo=UTC)

    dataset: list[dict] = []
    for scenario_name, label in SCENARIO_TO_LABEL.items():
        for i in range(samples_per_scenario):
            cell_id = SYNTHETIC_CELLS[i % len(SYNTHETIC_CELLS)]
            window_idx = i // len(SYNTHETIC_CELLS)
            start_dt = base_time + timedelta(hours=4 * window_idx)
            events = generate_scenario_events(
                scenario_name,
                seed=base_seed + i * 17 + len(scenario_name),
                start_time=start_dt,
                overrides={"coarse_cell_id": cell_id},
            )
            features = extract_cell_features(events, local_utc_offset_hours=utc_offset)
            dataset.append(
                {
                    "features": features,
                    "label": label,
                    "coarse_cell_id": cell_id,
                    "window_index": window_idx,
                }
            )
    return dataset


def train_classifier(
    samples: list[dict],
    model_version: str = "root-cause-xgb-v1",
    random_state: int = 42,
    save_model_dir: Path | None = None,
    save_metadata_dir: Path | None = None,
    evaluation_summary: dict | None = None,
) -> tuple[XGBClassifier, LabelEncoder, dict]:
    """Train an XGBoost root-cause classifier and optionally persist model + metadata."""
    feature_dicts = [s["features"] for s in samples]
    labels = [s["label"] for s in samples]

    X = features_to_array(feature_dicts)
    encoder = LabelEncoder()
    y = encoder.fit_transform(labels)

    model = XGBClassifier(
        n_estimators=80,
        max_depth=4,
        learning_rate=0.1,
        subsample=0.9,
        colsample_bytree=0.9,
        random_state=random_state,
        eval_metric="mlogloss",
    )
    model.fit(X, y)

    metadata = {
        "model_version": model_version,
        "algorithm": "XGBClassifier",
        "random_state": random_state,
        "feature_columns": list(FEATURE_COLUMNS),
        "classes": encoder.classes_.tolist(),
        "training_sample_count": len(samples),
        "trained_at": datetime.now(UTC).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "synthetic_only_note": (
            "Trained on synthetic simulator scenarios; validates pipeline behaviour only, "
            "not real-world diagnostic accuracy."
        ),
        "evaluation": evaluation_summary or {},
    }

    if save_model_dir is not None:
        save_model_dir.mkdir(parents=True, exist_ok=True)
        model_path = save_model_dir / f"{model_version}.joblib"
        joblib.dump(
            {
                "model": model,
                "label_encoder": encoder,
                "feature_columns": list(FEATURE_COLUMNS),
                "model_version": model_version,
            },
            model_path,
        )
        metadata["artifact_sha256"] = hashlib.sha256(model_path.read_bytes()).hexdigest()

    if save_metadata_dir is not None:
        save_metadata_dir.mkdir(parents=True, exist_ok=True)
        (save_metadata_dir / f"{model_version}.json").write_text(
            json.dumps(metadata, indent=2), encoding="utf-8"
        )

    return model, encoder, metadata

"""Model evaluation, holdout splits, calibration, and rule-baseline comparison."""

from __future__ import annotations

import numpy as np
from sklearn.metrics import (
    classification_report,
    confusion_matrix,
    f1_score,
)

from rci.classification.rules import classify_features
from rci.classification.train import features_to_array, train_classifier


def multiclass_brier_score(y_true_idx: np.ndarray, y_proba: np.ndarray) -> float:
    """Compute multiclass Brier score (lower is better calibrated)."""
    n_classes = y_proba.shape[1]
    one_hot = np.eye(n_classes, dtype=np.float64)[y_true_idx]
    return round(float(np.mean(np.sum((y_proba - one_hot) ** 2, axis=1))), 4)


def evaluate_predictions(
    y_true: list[str],
    y_pred: list[str],
    labels: list[str],
    y_proba: np.ndarray | None = None,
    y_true_idx: np.ndarray | None = None,
) -> dict:
    """Compute macro-F1, per-class precision/recall/F1, confusion matrix, and calibration."""
    report = classification_report(
        y_true, y_pred, labels=labels, output_dict=True, zero_division=0
    )
    cm = confusion_matrix(y_true, y_pred, labels=labels).tolist()
    macro_f1 = round(
        float(f1_score(y_true, y_pred, labels=labels, average="macro", zero_division=0)),
        4,
    )

    per_class = {
        lbl: {
            "precision": round(float(report[lbl]["precision"]), 4),
            "recall": round(float(report[lbl]["recall"]), 4),
            "f1": round(float(report[lbl]["f1-score"]), 4),
            "support": int(report[lbl]["support"]),
        }
        for lbl in labels
    }

    result: dict = {
        "macro_f1": macro_f1,
        "per_class": per_class,
        "confusion_matrix": {"labels": labels, "matrix": cm},
    }
    if y_proba is not None and y_true_idx is not None:
        result["brier_score"] = multiclass_brier_score(y_true_idx, y_proba)
    return result


def evaluate_holdouts_and_baseline(samples: list[dict]) -> dict:
    """Evaluate ML classifier on geographic and time-based holdouts vs deterministic rules."""
    all_labels = sorted({s["label"] for s in samples})
    unique_cells = sorted({s["coarse_cell_id"] for s in samples})
    holdout_cell = unique_cells[-1]

    geo_train = [s for s in samples if s["coarse_cell_id"] != holdout_cell]
    geo_test = [s for s in samples if s["coarse_cell_id"] == holdout_cell]

    max_window = max(s["window_index"] for s in samples)
    time_train = [s for s in samples if s["window_index"] < max_window]
    time_test = [s for s in samples if s["window_index"] >= max_window]

    def _eval_split(train_split: list[dict], test_split: list[dict]) -> dict:
        model, encoder, _ = train_classifier(train_split)
        X_test = features_to_array([s["features"] for s in test_split])
        y_true = [s["label"] for s in test_split]
        y_true_idx = encoder.transform(y_true)
        y_proba = model.predict_proba(X_test)
        y_pred = encoder.inverse_transform(np.argmax(y_proba, axis=1)).tolist()
        rule_pred = [classify_features(s["features"])["classification"] for s in test_split]
        return {
            "ml_model": evaluate_predictions(
                y_true, y_pred, labels=all_labels, y_proba=y_proba, y_true_idx=y_true_idx
            ),
            "rule_baseline": evaluate_predictions(y_true, rule_pred, labels=all_labels),
        }

    return {
        "geographic_holdout": _eval_split(geo_train, geo_test),
        "time_holdout": _eval_split(time_train, time_test),
        "limitation_note": (
            "Evaluated on synthetic simulator scenarios. Real-world diagnostic accuracy "
            "must be established using independently verified field observations."
        ),
    }

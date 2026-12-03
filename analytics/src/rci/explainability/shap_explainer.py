"""SHAP explainability for root-cause classifier predictions."""

from __future__ import annotations

import numpy as np
import shap

from rci.classification.train import FEATURE_COLUMNS, features_to_array

FEATURE_UNITS: dict[str, str] = {
    "rsrp_median": "dBm",
    "rsrp_p10": "dBm",
    "sinr_median": "dB",
    "rssi_median": "dBm",
    "signal_failure_ratio": "ratio",
    "no_service_ratio": "ratio",
    "network_loss_ratio": "ratio",
    "transition_rate": "ratio",
    "download_speed_median_mbps": "Mbps",
    "upload_speed_median_mbps": "Mbps",
    "latency_median_ms": "ms",
    "packet_loss_median_pct": "pct",
    "jitter_median_ms": "ms",
    "observation_count": "count",
    "distinct_session_count": "count",
}


_EXPLAINER_CACHE: dict[int, shap.TreeExplainer] = {}


def _get_explainer(model: object) -> shap.TreeExplainer:
    key = id(model)
    if key not in _EXPLAINER_CACHE:
        _EXPLAINER_CACHE[key] = shap.TreeExplainer(model)
    return _EXPLAINER_CACHE[key]


def explain_features_with_shap(
    model: object,
    features: dict,
    predicted_class_idx: int,
    top_k: int = 3,
) -> list[dict]:
    """Compute top-k SHAP feature attributions for a single cell prediction.

    Note: SHAP explains model behaviour, not physical causation.
    """
    X = features_to_array([features])
    explainer = _get_explainer(model)
    shap_values = explainer.shap_values(X)

    # shap >= 0.45 returns (n_samples, n_features, n_classes) ndarray for multiclass trees,
    # whereas older versions return a list of (n_samples, n_features) arrays.
    if isinstance(shap_values, list):
        class_shap = np.asarray(shap_values[predicted_class_idx][0], dtype=float)
    elif shap_values.ndim == 3:
        class_shap = np.asarray(shap_values[0, :, predicted_class_idx], dtype=float)
    else:
        class_shap = np.asarray(shap_values[0], dtype=float)

    ranked_indices = np.argsort(np.abs(class_shap))[::-1][:top_k]
    evidence: list[dict] = []
    for idx in ranked_indices:
        col = FEATURE_COLUMNS[int(idx)]
        val = features.get(col)
        contrib = round(float(class_shap[int(idx)]), 4)
        direction = "increased" if contrib >= 0 else "decreased"
        evidence.append(
            {
                "metric": col,
                "value": None if val is None else round(float(val), 4),
                "unit": FEATURE_UNITS.get(col, "unit"),
                "observation": f"SHAP attribution {direction} class score ({contrib:+.4f})",
            }
        )
    return evidence

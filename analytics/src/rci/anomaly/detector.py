"""Anomaly detection over cell-level connectivity feature vectors."""

from __future__ import annotations

from sklearn.ensemble import IsolationForest
from sklearn.impute import SimpleImputer
from sklearn.pipeline import Pipeline

from rci.classification.train import features_to_array


class CellAnomalyDetector:
    """Isolation Forest detector for unusual shifts in cell-level network behaviour."""

    def __init__(self, contamination: float = 0.1, random_state: int = 42) -> None:
        self.pipeline = Pipeline(
            [
                ("imputer", SimpleImputer(strategy="median")),
                (
                    "forest",
                    IsolationForest(
                        contamination=contamination,
                        random_state=random_state,
                    ),
                ),
            ]
        )
        self._fitted = False

    def fit(self, baseline_features: list[dict]) -> CellAnomalyDetector:
        """Fit baseline distribution without leaking test samples."""
        if not baseline_features:
            raise ValueError("baseline_features must be non-empty")
        X = features_to_array(baseline_features)
        self.pipeline.fit(X)
        self._fitted = True
        return self

    def score(self, feature_rows: list[dict]) -> list[dict]:
        """Score cell feature vectors; -1 predictions are flagged as anomalous."""
        if not self._fitted:
            raise RuntimeError("CellAnomalyDetector must be fitted before scoring")
        X = features_to_array(feature_rows)
        preds = self.pipeline.predict(X)
        scores = self.pipeline.decision_function(X)
        return [
            {
                "is_anomaly": bool(pred == -1),
                "anomaly_score": round(float(score), 4),
                "note": (
                    "Anomalous shift relative to baseline; requires field verification"
                    if pred == -1
                    else "Within baseline behavioural range"
                ),
            }
            for pred, score in zip(preds, scores, strict=True)
        ]

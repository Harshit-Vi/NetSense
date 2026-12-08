"""Tests for G6.1 / G6.2 ML artifact metadata and version compatibility."""

from __future__ import annotations

from pathlib import Path

import joblib
import pytest
from sklearn.dummy import DummyClassifier

from rci.classification.artifact_meta import (
    compute_feature_schema_hash,
    load_artifact_with_meta,
    save_artifact_with_meta,
)


def test_artifact_metadata_roundtrip_and_major_mismatch_rejection(tmp_path: Path) -> None:
    features = ["rsrp_median", "drop_ratio"]
    model = DummyClassifier(strategy="most_frequent")
    model.fit([[0.0, 0.1], [1.0, 0.2]], [0, 1])

    out = save_artifact_with_meta(model, tmp_path / "model.joblib", features)
    loaded = load_artifact_with_meta(out, features)
    assert loaded.predict([[0.5, 0.1]]).tolist() == [0]

    # Schema hash mismatch fails clearly
    with pytest.raises(RuntimeError, match="schema_hash mismatch"):
        load_artifact_with_meta(out, ["rsrp_median"])

    # Incompatible sklearn major version fails clearly
    raw = joblib.load(out)
    raw["meta"]["versions"]["sklearn"] = "99.0.0"
    raw["meta"]["schema_hash"] = compute_feature_schema_hash(features)
    bad_path = tmp_path / "bad_major.joblib"
    joblib.dump(raw, bad_path)
    with pytest.raises(RuntimeError, match="Incompatible sklearn major version"):
        load_artifact_with_meta(bad_path, features)

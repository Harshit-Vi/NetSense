"""G6.2 Model artifact metadata & compatibility guard."""

from __future__ import annotations

import hashlib
import json
from pathlib import Path
from typing import Any

import joblib
import numpy as np
import sklearn
import xgboost


def current_runtime_versions() -> dict[str, str]:
    return {
        "sklearn": sklearn.__version__,
        "xgboost": xgboost.__version__,
        "numpy": np.__version__,
        "joblib": joblib.__version__,
    }


def compute_feature_schema_hash(feature_names: list[str]) -> str:
    payload = json.dumps(feature_names, separators=(",", ":")).encode("utf-8")
    return hashlib.sha256(payload).hexdigest()


def save_artifact_with_meta(
    model: Any,
    path: Path,
    feature_names: list[str],
) -> Path:
    bundle = {
        "model": model,
        "meta": {
            "versions": current_runtime_versions(),
            "schema_hash": compute_feature_schema_hash(feature_names),
        },
    }
    joblib.dump(bundle, path)
    return path


def load_artifact_with_meta(path: Path, expected_feature_names: list[str]) -> Any:
    bundle = joblib.load(path)
    if not isinstance(bundle, dict) or "meta" not in bundle or "model" not in bundle:
        raise RuntimeError("Artifact missing required compatibility metadata")

    meta = bundle["meta"]
    expected_hash = compute_feature_schema_hash(expected_feature_names)
    if meta.get("schema_hash") != expected_hash:
        raise RuntimeError("Artifact feature schema_hash mismatch")

    cur = current_runtime_versions()
    art_versions = meta.get("versions", {})
    for lib in ("sklearn", "xgboost"):
        art_major = str(art_versions.get(lib, "")).split(".")[0]
        cur_major = cur[lib].split(".")[0]
        if art_major != cur_major:
            art_ver = art_versions.get(lib)
            raise RuntimeError(
                f"Incompatible {lib} major version: artifact={art_ver} runtime={cur[lib]}"
            )
    return bundle["model"]

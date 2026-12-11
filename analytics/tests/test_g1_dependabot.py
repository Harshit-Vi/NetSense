"""Tests for G1/H4 dependency governance configuration."""

from pathlib import Path

import yaml

REPO_ROOT = Path(__file__).resolve().parents[2]


def test_dependabot_config_enforces_monthly_groups_and_toolchain_ignores() -> None:
    cfg = yaml.safe_load((REPO_ROOT / ".github" / "dependabot.yml").read_text(encoding="utf-8"))
    assert cfg["version"] == 2
    updates = cfg["updates"]
    ecosystems = {u["package-ecosystem"]: u for u in updates}
    assert set(ecosystems) == {"pip", "npm", "gradle", "github-actions"}

    for eco, entry in ecosystems.items():
        assert entry["schedule"]["interval"] == "monthly", f"{eco} must be monthly"
        assert entry["open-pull-requests-limit"] <= 5
        assert entry.get("groups"), f"{eco} must define dependency groups"

    npm_ignores = {i["dependency-name"]: i["update-types"] for i in ecosystems["npm"]["ignore"]}
    for pkg in (
        "react*",
        "@types/react*",
        "typescript",
        "vite",
        "vitest",
        "@vitejs/plugin-react",
        "jsdom",
    ):
        assert "version-update:semver-major" in npm_ignores[pkg]
        assert "version-update:semver-minor" in npm_ignores[pkg]

    gradle_ignores = {
        i["dependency-name"]: i["update-types"] for i in ecosystems["gradle"]["ignore"]
    }
    for pkg in (
        "gradle-wrapper",
        "com.android.application",
        "com.android.library",
        "org.jetbrains.kotlin.*",
        "com.google.devtools.ksp",
        "androidx.compose:compose-bom",
        "androidx.room:*",
        "androidx.work:*",
        "androidx.navigation:*",
        "org.jetbrains.kotlinx:kotlinx-serialization-json",
        "androidx.appcompat:appcompat",
    ):
        assert "version-update:semver-major" in gradle_ignores[pkg]
        assert "version-update:semver-minor" in gradle_ignores[pkg]

    pip_ignores = {i["dependency-name"]: i["update-types"] for i in ecosystems["pip"]["ignore"]}
    for pkg in ("scikit-learn", "xgboost", "numpy", "shap"):
        assert "version-update:semver-major" in pip_ignores[pkg]

#!/usr/bin/env bash
set -euo pipefail

echo "[prepush] Checking dashboard lockfile sync..."
npm --prefix dashboard ci --ignore-scripts --dry-run

echo "[prepush] Running dashboard typecheck..."
npm --prefix dashboard run typecheck

echo "[prepush] Running Python ruff..."
ruff check analytics/src analytics/tests analytics/scripts simulator

echo "[prepush] Running quick Python tests..."
pytest -c analytics/pyproject.toml analytics/tests -x -q

echo "[prepush] All pre-push checks passed."

$ErrorActionPreference = "Stop"

Write-Host "[prepush] Checking dashboard lockfile sync..."
npm --prefix dashboard ci --ignore-scripts --dry-run
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "[prepush] Running dashboard typecheck..."
npm --prefix dashboard run typecheck
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$ruff = if (Test-Path ".venv\Scripts\ruff.exe") { ".venv\Scripts\ruff.exe" } else { "ruff" }
$pytest = if (Test-Path ".venv\Scripts\pytest.exe") { ".venv\Scripts\pytest.exe" } else { "pytest" }

Write-Host "[prepush] Running Python ruff..."
& $ruff check analytics/src analytics/tests analytics/scripts simulator
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "[prepush] Running quick Python tests..."
& $pytest -c analytics/pyproject.toml analytics/tests -x -q
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "[prepush] All pre-push checks passed."

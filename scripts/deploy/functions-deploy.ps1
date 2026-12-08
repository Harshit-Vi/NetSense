param(
    [ValidateSet("staging", "production")][string]$Environment = "staging",
    [string]$ProjectRef = "",
    [bool]$DryRun = $true
)
$ErrorActionPreference = "Stop"
$envVarName = "SUPABASE_PROJECT_REF_" + $Environment.ToUpperInvariant()
$configuredRef = [Environment]::GetEnvironmentVariable($envVarName)
if (-not $ProjectRef) { $ProjectRef = $configuredRef }

$functions = @("ingest-events", "evidence-copilot", "cell-summaries", "generate-report")
if ($DryRun) {
    $displayRef = if ($ProjectRef) { $ProjectRef } else { "<$envVarName>" }
    foreach ($fn in $functions) {
        Write-Host "[DRY RUN] Would deploy Edge Function '$fn' to $Environment ($displayRef)"
    }
    exit 0
}

if (-not $configuredRef -or $ProjectRef -ne $configuredRef) {
    Write-Error "Refusing deploy: $envVarName is missing or does not match ProjectRef."
    exit 1
}
foreach ($fn in $functions) {
    supabase functions deploy $fn --project-ref $ProjectRef
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

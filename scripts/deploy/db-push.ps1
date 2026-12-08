param(
    [ValidateSet("staging", "production")][string]$Environment = "staging",
    [string]$ProjectRef = "",
    [bool]$DryRun = $true
)
$ErrorActionPreference = "Stop"
$envVarName = "SUPABASE_PROJECT_REF_" + $Environment.ToUpperInvariant()
$configuredRef = [Environment]::GetEnvironmentVariable($envVarName)
if (-not $ProjectRef) { $ProjectRef = $configuredRef }

if ($DryRun) {
    $displayRef = if ($ProjectRef) { $ProjectRef } else { "<$envVarName>" }
    Write-Host "[DRY RUN] Target environment: $Environment ($displayRef)"
    Write-Host "[DRY RUN] Would run: supabase db push --remote --dry-run (or --yes after owner approval)"
    exit 0
}

if (-not $configuredRef) {
    Write-Error "Refusing deploy: $envVarName is not set in environment."
    exit 1
}
if ($ProjectRef -ne $configuredRef) {
    Write-Error "Refusing deploy: ProjectRef does not match $envVarName."
    exit 1
}
supabase link --project-ref $ProjectRef
supabase db push --remote --yes

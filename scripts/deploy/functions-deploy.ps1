param(
    [Parameter(Mandatory=$true)][string]$ProjectRef,
    [string[]]$AllowedRefs = @("mclsqtozlkyhqgrbxolt"),
    [bool]$DryRun = $true
)
$ErrorActionPreference = "Stop"
if ($AllowedRefs -notcontains $ProjectRef) {
    Write-Error "Refusing deploy: ProjectRef '$ProjectRef' is not in allow-list."
    exit 1
}
$functions = @("ingest-events", "evidence-copilot", "cell-summaries", "generate-report")
foreach ($fn in $functions) {
    if ($DryRun) {
        Write-Host "[DRY RUN] Would deploy Edge Function '$fn' to project '$ProjectRef'"
    } else {
        supabase functions deploy $fn --project-ref $ProjectRef
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
}

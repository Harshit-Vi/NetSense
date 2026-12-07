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
Write-Host "Target project ref: $ProjectRef (DryRun=$DryRun)"
if ($DryRun) {
    Write-Host "[DRY RUN] Would run: supabase db push --remote --dry-run (or --yes after owner approval)"
    exit 0
}
supabase db push --remote --yes

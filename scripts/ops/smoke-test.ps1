param(
    [ValidateSet("staging", "production")][string]$Environment = "staging",
    [string]$BaseUrl = $env:SUPABASE_URL,
    [bool]$DryRun = $true
)
$ErrorActionPreference = "Stop"
$displayUrl = if ($BaseUrl) { $BaseUrl } else { "https://<project-ref>.supabase.co" }
if ($DryRun) {
    Write-Host "[DRY RUN] Smoke test ($Environment): would probe GET $displayUrl/functions/v1/cell-summaries?mode=regions and OPTIONS $displayUrl/functions/v1/ingest-events"
    exit 0
}
if (-not $BaseUrl) { throw "SUPABASE_URL is required when DryRun=false" }
$r1 = Invoke-WebRequest -Uri "$BaseUrl/functions/v1/cell-summaries?mode=regions" -Method Get -UseBasicParsing
Write-Host "cell-summaries regions HTTP $($r1.StatusCode)"
$r2 = Invoke-WebRequest -Uri "$BaseUrl/functions/v1/ingest-events" -Method Options -UseBasicParsing
Write-Host "ingest-events OPTIONS HTTP $($r2.StatusCode)"

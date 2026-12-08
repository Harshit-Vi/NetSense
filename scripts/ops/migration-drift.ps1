param([string]$RemoteListFile = "")
$ErrorActionPreference = "Stop"
$local = Get-ChildItem "supabase/migrations/*.sql" | ForEach-Object { ($_.BaseName -split "_")[0] } | Sort-Object
Write-Host "Local migrations ($($local.Count)): $($local -join ', ')"
if ($RemoteListFile -and (Test-Path $RemoteListFile)) {
    $raw = Get-Content $RemoteListFile -Raw
    $remote = [regex]::Matches($raw, '\b\d{14}\b') | ForEach-Object { $_.Value } | Sort-Object -Unique
    $pending = $local | Where-Object { $remote -notcontains $_ }
    Write-Host "Pending migrations: $(if ($pending) { $pending -join ', ' } else { 'none' })"
} else {
    Write-Host "No remote migration list file supplied; run 'supabase migration list > remote.txt' and pass -RemoteListFile."
}

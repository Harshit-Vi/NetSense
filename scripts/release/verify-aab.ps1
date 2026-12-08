param([Parameter(Mandatory=$true)][string]$ArtifactPath)
$ErrorActionPreference = "Stop"
if (-not (Test-Path $ArtifactPath)) { throw "Artifact not found: $ArtifactPath" }
jarsigner -verify -verbose -certs $ArtifactPath | Select-Object -Last 20
keytool -printcert -jarfile $ArtifactPath | Select-String -Pattern "Owner:|SHA256:"

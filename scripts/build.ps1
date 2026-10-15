<#
.SYNOPSIS
    Builds all backend modules (libs + services) and installs them in the local Maven repository.
    Uses the Maven Daemon (mvnd) when it is on PATH, otherwise mvn.
.EXAMPLE
    .\scripts\build.ps1           # incremental build, tests skipped
    .\scripts\build.ps1 -Clean    # clean build
    .\scripts\build.ps1 -Tests    # also run tests
    .\scripts\build.ps1 -NoDaemon # force plain mvn
#>
param(
    [switch]$Clean,
    [switch]$Tests,
    [switch]$NoDaemon
)

. "$PSScriptRoot\_common.ps1"
Assert-Java

$maven = if (-not $NoDaemon -and (Get-Command "mvnd" -ErrorAction SilentlyContinue)) { "mvnd" } else { "mvn" }
Assert-Command $maven "Install Maven 3.9+ or the Maven Daemon (docs/guide/01-prerequisites.md)."

$goals = @()
if ($Clean) { $goals += "clean" }
$goals += "install"
if (-not $Tests) { $goals += "-DskipTests" }

Write-Step "$maven $($goals -join ' ')"
Push-Location $RepoRoot
try {
    & $maven @goals
    if ($LASTEXITCODE -ne 0) { throw "Maven build failed." }
} finally {
    Pop-Location
}
Write-Ok "Backend built."

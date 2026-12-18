<#
.SYNOPSIS
    Applies Liquibase migrations for identity and chat (profile `migrate`: migrate, then exit).
    Needs Postgres running. Builds the backend first when the processing jar is missing.
.EXAMPLE
    .\scripts\migrate.ps1
#>
. "$PSScriptRoot\_common.ps1"
Assert-Java
Import-DevEnv

if (-not (Test-Port 54321)) {
    throw "Postgres is not reachable on localhost:54321. Start it with .\scripts\infra.ps1 up"
}

if (-not (Find-ServiceJar "processing-service")) {
    Write-Step "Building processing-service"
    & "$PSScriptRoot\build.ps1"
    if ($LASTEXITCODE -ne 0) { throw "Build failed." }
}

Write-Step "Migrating identity and chat"
$jar = Get-ServiceJar "processing-service"
& java -jar $jar --spring.profiles.active=migrate
if ($LASTEXITCODE -ne 0) { throw "Migration failed (see the output above)." }
Write-Ok "Identity and chat schemas are up to date"

<#
.SYNOPSIS
    Applies Liquibase migrations for identity and chat (profile `migrate`: migrate, then exit).
    Needs Postgres running. Builds the backend first when any migration jar is missing.
.EXAMPLE
    .\scripts\migrate.ps1
#>
. "$PSScriptRoot\_common.ps1"
Assert-Java
Import-DevEnv

if (-not (Test-Port 54321)) {
    throw "Postgres is not reachable on localhost:54321. Start it with .\scripts\infra.ps1 up"
}

$modules = @("auth-service", "chat-api")
if ($modules | Where-Object { -not (Find-ServiceJar $_) }) {
    Write-Step "Building migration jars"
    & "$PSScriptRoot\build.ps1"
    if ($LASTEXITCODE -ne 0) { throw "Build failed." }
}

# Serialize first startup because both changelogs use the public Liquibase tables.
foreach ($module in $modules) {
    Write-Step "Migrating $module"
    $jar = Get-ServiceJar $module
    & java -jar $jar --spring.profiles.active=migrate
    if ($LASTEXITCODE -ne 0) { throw "Migration of $module failed (see the output above)." }
}
Write-Ok "Identity and chat schemas are up to date"

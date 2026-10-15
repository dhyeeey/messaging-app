<#
.SYNOPSIS
    Applies Liquibase migrations for auth-service and chat-service (profile `migrate`: migrate, then exit).
    Needs the infrastructure running and a build (.\scripts\build.ps1).
.EXAMPLE
    .\scripts\migrate.ps1
#>
. "$PSScriptRoot\_common.ps1"
Assert-Java
Import-DevEnv

if (-not (Test-Port 54321)) {
    throw "Postgres is not reachable on localhost:54321. Start it with .\scripts\infra.ps1 up"
}

foreach ($module in @("auth-service", "chat-service")) {
    Write-Step "Migrating $module"
    $jar = Get-ServiceJar $module
    & java -jar $jar --spring.profiles.active=migrate
    if ($LASTEXITCODE -ne 0) { throw "Migration of $module failed (see the output above)." }
    Write-Ok "$module schema is up to date"
}

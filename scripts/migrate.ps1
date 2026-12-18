<#
.SYNOPSIS
    Applies Liquibase migrations for auth-service and chat-service (profile `migrate`: migrate, then exit).
    Needs Postgres running. Builds the backend first when the service jars are missing.
.EXAMPLE
    .\scripts\migrate.ps1
#>
. "$PSScriptRoot\_common.ps1"
Assert-Java
Import-DevEnv

if (-not (Test-Port 54321)) {
    throw "Postgres is not reachable on localhost:54321. Start it with .\scripts\infra.ps1 up"
}

$needBuild = @(@("auth-service", "chat-service") | Where-Object { -not (Find-ServiceJar $_) })
if ($needBuild.Count -gt 0) {
    Write-Step "No jar for $($needBuild -join ', '); running .\scripts\build.ps1"
    & "$PSScriptRoot\build.ps1"
    if ($LASTEXITCODE -ne 0) { throw "Build failed." }
}

foreach ($module in @("auth-service", "chat-service")) {
    Write-Step "Migrating $module"
    $jar = Get-ServiceJar $module
    & java -jar $jar --spring.profiles.active=migrate
    if ($LASTEXITCODE -ne 0) { throw "Migration of $module failed (see the output above)." }
    Write-Ok "$module schema is up to date"
}

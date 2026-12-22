<#
.SYNOPSIS
    Backend only: stop the running services -> build -> migrations -> start them again.
    Leaves Docker and the web client alone; the infrastructure must be running.
.EXAMPLE
    .\scripts\restart-backend.ps1                         # after any backend change
    .\scripts\restart-backend.ps1 -SkipMigrate            # no new Liquibase changelog
    .\scripts\restart-backend.ps1 -SkipBuild -SkipMigrate # plain restart
    .\scripts\restart-backend.ps1 -Hidden                 # no windows; follow logs\<name>.log
#>
param(
    [switch]$SkipBuild,
    [switch]$SkipMigrate,
    [switch]$Hidden
)

. "$PSScriptRoot\_common.ps1"
$Services = @(Get-BackendServices)
$started = Get-Date

# Stop first: Windows locks the jars of running services, so the build could not replace them.
Write-Step "Stopping backend services"
$running = @($Services)
[array]::Reverse($running)
foreach ($service in $running) {
    if (Stop-Logged $service.Name) {
        Write-Ok "$($service.Name) stopped"
    }
}
foreach ($service in $Services) {
    $deadline = (Get-Date).AddSeconds(15)
    while ((Test-Port $service.Port) -and (Get-Date) -lt $deadline) { Start-Sleep -Milliseconds 500 }
    if (Test-Port $service.Port) {
        throw "$($service.Name): port $($service.Port) is still in use (PID $(Get-PortOwner $service.Port)), probably started outside these scripts. Stop it, or run .\scripts\stop-all.ps1 -KeepInfra -ByPort"
    }
}

if (-not $SkipBuild)   { & "$PSScriptRoot\build.ps1" }
if (-not $SkipMigrate) { & "$PSScriptRoot\migrate.ps1" }
& "$PSScriptRoot\start-backend.ps1" -Hidden:$Hidden

Write-Step "Done in $([int]((Get-Date) - $started).TotalSeconds) s"
& "$PSScriptRoot\status.ps1"

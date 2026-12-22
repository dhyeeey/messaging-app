<#
.SYNOPSIS
    Stops the web client and backend services started by these scripts, then the infrastructure.
.EXAMPLE
    .\scripts\stop-all.ps1               # stop apps and Docker containers (data kept)
    .\scripts\stop-all.ps1 -KeepInfra    # stop apps only
    .\scripts\stop-all.ps1 -ByPort       # also stop whatever else listens on the app ports (e.g. started from the IDE)
#>
param(
    [switch]$KeepInfra,
    [switch]$ByPort
)

. "$PSScriptRoot\_common.ps1"
$Services = @(Get-BackendServices)

Write-Step "Stopping applications"
$apps = @($Frontend) + @($Services)
[array]::Reverse($apps)
foreach ($app in $apps) {
    if (Stop-Logged $app.Name) {
        Write-Ok "$($app.Name) stopped"
    }
    if (Test-Port $app.Port) {
        $owner = Get-PortOwner $app.Port
        if ($ByPort -and $owner) {
            & taskkill /PID $owner /T /F | Out-Null
            Write-Ok "$($app.Name): stopped PID $owner listening on port $($app.Port)"
        } else {
            Write-Warn "$($app.Name): port $($app.Port) is still in use (PID $owner). Use -ByPort to stop it."
        }
    }
}

if (-not $KeepInfra) {
    & "$PSScriptRoot\infra.ps1" down
}

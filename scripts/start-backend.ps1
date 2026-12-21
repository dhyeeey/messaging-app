<#
.SYNOPSIS
    Starts auth-service, chat-api, chat-worker and ws-gateway, each in its own window (logs in logs\).
    Uses the jars from the last build; the infrastructure must be running.
.EXAMPLE
    .\scripts\start-backend.ps1                         # all four services
    .\scripts\start-backend.ps1 -Only chat-worker     # just one service
    .\scripts\start-backend.ps1 -Hidden                 # no windows; follow logs\<name>.log
#>
param(
    [ValidateSet("auth-service", "chat-api", "chat-worker", "ws-gateway")]
    [string[]]$Only,
    [switch]$Hidden
)

. "$PSScriptRoot\_common.ps1"
Assert-Java
Import-DevEnv

foreach ($port in @(54321, 6379, 9092)) {
    if (-not (Test-Port $port)) {
        throw "Infrastructure is not running (localhost:$port closed). Start it with .\scripts\infra.ps1 up"
    }
}

$selected = @($Services | Where-Object { -not $Only -or $Only -contains $_.Name })
$started = @()
foreach ($service in $selected) {
    if (Test-Port $service.Port) {
        Write-Warn "$($service.Name): port $($service.Port) is already in use (PID $(Get-PortOwner $service.Port)); skipped."
        continue
    }
    Write-Step "Starting $($service.Name) on port $($service.Port)"
    Start-Logged -Name $service.Name -WorkingDirectory $RepoRoot -Command (Get-JavaCommand $service) -Hidden:$Hidden | Out-Null
    $started += $service
}

foreach ($service in $started) {
    Wait-Until { Test-Health $service.Port } $service.Name 120 | Out-Null
}
Write-Ok "Logs: $LogDir"

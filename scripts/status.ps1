<#
.SYNOPSIS
    Shows what is running: infrastructure ports, backend health endpoints and the web client.
.EXAMPLE
    .\scripts\status.ps1
#>
. "$PSScriptRoot\_common.ps1"
$Services = @(Get-BackendServices)

$rows = @(
    [pscustomobject]@{ Component = "postgres";   Address = "localhost:54321";       Status = $(if (Test-Port 54321) { "up" } else { "down" }) },
    [pscustomobject]@{ Component = "kafka";      Address = "localhost:9092";        Status = $(if (Test-Port 9092) { "up" } else { "down" }) },
    [pscustomobject]@{ Component = "valkey";     Address = "localhost:6379";        Status = $(if (Test-Port 6379) { "up" } else { "down" }) },
    [pscustomobject]@{ Component = "kafka-ui";   Address = "http://localhost:8090"; Status = $(if (Test-Port 8090) { "up" } else { "down" }) },
    [pscustomobject]@{ Component = "mailpit";    Address = "http://localhost:8025"; Status = $(if ((Test-Port 1025) -and (Test-Port 8025)) { "up" } else { "down" }) }
)
foreach ($service in $Services) {
    $status = if (Test-Health $service.Port) { "healthy" } elseif (Test-Port $service.Port) { "starting / unhealthy" } else { "down" }
    $rows += [pscustomobject]@{ Component = $service.Name; Address = "http://localhost:$($service.Port)"; Status = $status }
}
$rows += [pscustomobject]@{
    Component = $Frontend.Name
    Address   = "http://localhost:$($Frontend.Port)"
    Status    = $(if (Test-Port $Frontend.Port) { "up" } else { "down" })
}

$rows | Format-Table -AutoSize

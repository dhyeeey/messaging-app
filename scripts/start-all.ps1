<#
.SYNOPSIS
    Everything in one go: infrastructure -> build -> migrations -> backend services -> web client.
.EXAMPLE
    .\scripts\start-all.ps1                            # full start (builds and migrates)
    .\scripts\start-all.ps1 -SkipBuild -SkipMigrate    # fast restart when nothing changed
    .\scripts\start-all.ps1 -NoFrontend -Hidden
#>
param(
    [switch]$SkipBuild,
    [switch]$SkipMigrate,
    [switch]$NoFrontend,
    [switch]$Hidden
)

. "$PSScriptRoot\_common.ps1"
$started = Get-Date

& "$PSScriptRoot\infra.ps1" up
if (-not $SkipBuild)   { & "$PSScriptRoot\build.ps1" }
if (-not $SkipMigrate) { & "$PSScriptRoot\migrate.ps1" }
& "$PSScriptRoot\start-backend.ps1" -Hidden:$Hidden
if (-not $NoFrontend)  { & "$PSScriptRoot\start-frontend.ps1" -Hidden:$Hidden }

Write-Step "Done in $([int]((Get-Date) - $started).TotalSeconds) s"
& "$PSScriptRoot\status.ps1"

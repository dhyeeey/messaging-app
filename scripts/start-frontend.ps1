<#
.SYNOPSIS
    Starts the Next.js web client (pnpm dev --webpack, D60) on http://localhost:3000 in its own window.
.EXAMPLE
    .\scripts\start-frontend.ps1             # installs packages on first run
    .\scripts\start-frontend.ps1 -Install    # force pnpm install (after package.json changes)
    .\scripts\start-frontend.ps1 -Hidden
#>
param(
    [switch]$Install,
    [switch]$Hidden
)

. "$PSScriptRoot\_common.ps1"
Assert-Node

if (Test-Port $Frontend.Port) {
    Write-Warn "Port $($Frontend.Port) is already in use (PID $(Get-PortOwner $Frontend.Port)); frontend not started."
    return
}

if ($Install -or -not (Test-Path (Join-Path $Frontend.Dir "node_modules"))) {
    Write-Step "pnpm install"
    Push-Location $Frontend.Dir
    try {
        & pnpm install
        if ($LASTEXITCODE -ne 0) { throw "pnpm install failed." }
    } finally {
        Pop-Location
    }
}

Write-Step "Starting frontend on http://localhost:$($Frontend.Port)"
Start-Logged -Name $Frontend.Name -WorkingDirectory $Frontend.Dir -Command "& pnpm dev" -Hidden:$Hidden | Out-Null
Wait-Until { Test-Port $Frontend.Port } "frontend (http://localhost:$($Frontend.Port))" 90 | Out-Null

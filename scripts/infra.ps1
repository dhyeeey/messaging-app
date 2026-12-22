<#
.SYNOPSIS
    Local infrastructure (Postgres, Kafka, Kafka UI, Valkey, Valkey UI, Mailpit) in Docker.
.EXAMPLE
    .\scripts\infra.ps1 up        # start and wait until healthy
    .\scripts\infra.ps1 down      # stop, keep data
    .\scripts\infra.ps1 reset     # stop and DELETE all data, then start fresh (re-run migrations afterwards)
    .\scripts\infra.ps1 status
    .\scripts\infra.ps1 logs kafka
#>
param(
    [ValidateSet("up", "down", "reset", "status", "logs")]
    [string]$Action = "up",
    [string]$Service
)

. "$PSScriptRoot\_common.ps1"
Assert-ComposeEnvFile
Assert-Command "docker" "Install Docker Desktop and make sure it is running."

switch ($Action) {
    "up" {
        Write-Step "Starting infrastructure"
        # --wait blocks until containers with a healthcheck (postgres, valkey) are healthy.
        & docker @ComposeArgs up -d --wait --wait-timeout 180
        if ($LASTEXITCODE -ne 0) { throw "docker compose up failed. Is Docker Desktop running?" }
        Wait-Until { Test-Port 9092 } "Kafka (localhost:9092)" 90 | Out-Null
        Write-Ok "Postgres localhost:54321 | Kafka localhost:9092 | Valkey localhost:6379 | Kafka UI http://localhost:8090 | Valkey UI http://localhost:5540 | Mail inbox http://localhost:8025"
    }
    "down" {
        Write-Step "Stopping infrastructure (data kept)"
        & docker @ComposeArgs down
    }
    "reset" {
        $answer = Read-Host "This deletes all local Postgres and Kafka data. Type 'yes' to continue"
        if ($answer -ne "yes") { Write-Warn "Cancelled."; return }
        Write-Step "Removing containers and volumes"
        & docker @ComposeArgs down -v
        & docker @ComposeArgs up -d --wait --wait-timeout 180
        if ($LASTEXITCODE -ne 0) { throw "docker compose up failed." }
        Wait-Until { Test-Port 9092 } "Kafka (localhost:9092)" 90 | Out-Null
        Write-Warn "Fresh database: run .\scripts\migrate.ps1 before starting the services."
    }
    "status" {
        & docker @ComposeArgs ps
    }
    "logs" {
        if ($Service) { & docker @ComposeArgs logs -f --tail 200 $Service } else { & docker @ComposeArgs logs -f --tail 100 }
    }
}

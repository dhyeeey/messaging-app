<#
.SYNOPSIS
    Wipes identity + chat tables, then loads accounts/chats (seed.sql) and messages (messages.sql).
.EXAMPLE
    .\scripts\seed.ps1
#>
. "$PSScriptRoot\_common.ps1"
Assert-Command "docker" "Install Docker Desktop and make sure it is running."
Assert-ComposeEnvFile

$files = @(
    (Join-Path $PSScriptRoot "seed\seed.sql"),
    (Join-Path $PSScriptRoot "seed\messages.sql")
)
foreach ($file in $files) {
    if (-not (Test-Path $file)) { throw "Missing $file" }
}

$user = if ($env:DB_USERNAME) { $env:DB_USERNAME } else { (Read-EnvFile $ComposeEnvFile)["DB_USERNAME"] }
if (-not $user) { throw "Set DB_USERNAME in deploy/docker-compose/.env before seeding." }

& docker @ComposeArgs exec -T postgres pg_isready -U $user -d messaging
if ($LASTEXITCODE -ne 0) { throw "Compose PostgreSQL is not ready." }

Write-Step "Loading seed.sql then messages.sql (truncates identity + chat first)"
$sql = ($files | ForEach-Object { Get-Content -Raw -Encoding utf8 $_ }) -join "`n"
$sql | & docker @ComposeArgs exec -T postgres psql -U $user -d messaging -v ON_ERROR_STOP=1
if ($LASTEXITCODE -ne 0) { throw "Seed SQL failed (see the output above)." }

Write-Ok "91 users, password root for every account."
Write-Ok "Log in as dhyey.patel / root (80 direct chats, 20 groups)."
Write-Ok "Longest direct threads: Priya Patel 5000, Arjun Mehta 3000, Ananya Desai 2000."
Write-Warn "This wiped every account and session. Log in again with a seed user."
Write-Warn "Valkey membership keys are not written; live send still works (processing-service reads members from Postgres)."

# Shared helpers for the scripts in this folder. Dot-sourced by every script; not meant to be run directly.
# Works in Windows PowerShell 5.1 and PowerShell 7.

$ErrorActionPreference = "Stop"

$RepoRoot   = Split-Path -Parent $PSScriptRoot
$LogDir     = Join-Path $RepoRoot "logs"
$SecretsDir = Join-Path $RepoRoot ".secrets"
$ComposeArgs = @(
    "compose",
    "-f", (Join-Path $RepoRoot "deploy/docker-compose/compose.yml"),
    "--env-file", (Join-Path $RepoRoot "deploy/docker-compose/.env.dev")
)
# The PowerShell executable running this script (powershell.exe or pwsh.exe), used for child windows.
$ShellExe = (Get-Process -Id $PID).Path

# Backend processes, in start order. auth-service goes first: chat-api validates tokens with its keys.
$Services = @(
    [pscustomobject]@{ Name = "auth-service"; Module = "auth-service"; Profile = $null;    Port = 8081 },
    [pscustomobject]@{ Name = "chat-api";     Module = "chat-service"; Profile = "api";    Port = 8082 },
    [pscustomobject]@{ Name = "chat-worker";  Module = "chat-service"; Profile = "worker"; Port = 8092 },
    [pscustomobject]@{ Name = "ws-gateway";   Module = "ws-gateway";   Profile = $null;    Port = 8083 }
)
$Frontend = [pscustomobject]@{ Name = "frontend"; Port = 3000; Dir = (Join-Path $RepoRoot "frontend") }

function Write-Step([string]$Message) { Write-Host "==> $Message" -ForegroundColor Cyan }
function Write-Ok([string]$Message)   { Write-Host "    $Message" -ForegroundColor Green }
function Write-Warn([string]$Message) { Write-Host "    $Message" -ForegroundColor Yellow }

function Assert-Command([string]$Name, [string]$Hint) {
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) {
        throw "'$Name' was not found on PATH. $Hint"
    }
}

function Assert-Java {
    Assert-Command "java" "Install JDK 25 and put it first on PATH (docs/guide/01-prerequisites.md)."
    # cmd merges stderr so Windows PowerShell does not turn `java -version` output into errors.
    $version = (cmd /c "java -version 2>&1" | Select-Object -First 1)
    if ($version -notmatch '"25[".]') {
        Write-Warn "Expected JDK 25, found: $version"
    }
}

function Assert-Node {
    Assert-Command "node" "Install Node.js 24 LTS (docs/guide/01-prerequisites.md)."
    Assert-Command "pnpm" "Run 'corepack enable' once (ships with Node 24), or 'npm install -g pnpm@12.11.2'."
    $major = [int]((node -v).TrimStart("v").Split(".")[0])
    if ($major -lt 24) {
        Write-Warn "Node.js 24 LTS or newer is required, found $(node -v)."
    }
}

function Test-Port([int]$Port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $connect = $client.BeginConnect("127.0.0.1", $Port, $null, $null)
        return ($connect.AsyncWaitHandle.WaitOne(300) -and $client.Connected)
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

function Get-PortOwner([int]$Port) {
    $connection = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($connection) { return $connection.OwningProcess }
    return $null
}

function Test-Health([int]$Port) {
    try {
        $response = Invoke-WebRequest -Uri "http://localhost:$Port/actuator/health" -UseBasicParsing -TimeoutSec 2
        return $response.StatusCode -eq 200
    } catch {
        return $false
    }
}

function Wait-Until([scriptblock]$Condition, [string]$What, [int]$TimeoutSeconds = 120) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        if (& $Condition) {
            Write-Ok "$What is ready"
            return $true
        }
        Start-Sleep -Seconds 2
    }
    Write-Warn "$What did not become ready within $TimeoutSeconds s (see logs\)."
    return $false
}

function Read-EnvFile([string]$Path) {
    $values = [ordered]@{}
    if (Test-Path $Path) {
        foreach ($line in Get-Content $Path) {
            $trimmed = $line.Trim()
            if ($trimmed -and -not $trimmed.StartsWith("#") -and $trimmed.Contains("=")) {
                $index = $trimmed.IndexOf("=")
                $values[$trimmed.Substring(0, $index).Trim()] = $trimmed.Substring($index + 1).Trim()
            }
        }
    }
    return $values
}

function Set-DefaultEnv([string]$Name, [string]$Value) {
    if (-not [Environment]::GetEnvironmentVariable($Name)) {
        [Environment]::SetEnvironmentVariable($Name, $Value)
    }
}

# Local environment for the services (docs/guide/03-configuration.md). Precedence: variables already set in
# this terminal, then scripts\.env.local (your overrides, git-ignored), then the local defaults below.
function Import-DevEnv {
    $overrides = Read-EnvFile (Join-Path $PSScriptRoot ".env.local")
    foreach ($key in $overrides.Keys) { Set-DefaultEnv $key $overrides[$key] }

    $compose = Read-EnvFile (Join-Path $RepoRoot "deploy/docker-compose/.env.dev")
    foreach ($key in $compose.Keys) { Set-DefaultEnv $key $compose[$key] }

    # The browser drops Secure cookies on http://localhost, so the session would not survive a reload.
    Set-DefaultEnv "AUTH_COOKIE_SECURE" "false"
    Set-DefaultEnv "GATEWAY_ID" "local-gateway-1"

    $privateKey = Join-Path $SecretsDir "jwt-private.pem"
    $publicKey  = Join-Path $SecretsDir "jwt-public.pem"
    if ((Test-Path $privateKey) -and (Test-Path $publicKey)) {
        Set-DefaultEnv "JWT_PRIVATE_KEY_PATH" $privateKey
        Set-DefaultEnv "JWT_PUBLIC_KEY_PATH" $publicKey
    } elseif (-not $env:JWT_PRIVATE_KEY_PATH) {
        Write-Warn "No JWT key pair in .secrets\: everyone is logged out when auth-service restarts (docs/guide/04-jwt-signing-keys.md)."
    }

    # A stable verification-code key, so codes stay valid across restarts. Generated once, never printed.
    if (-not $env:OTP_HMAC_SECRET) {
        $secretFile = Join-Path $SecretsDir "otp-hmac.key"
        if (-not (Test-Path $secretFile)) {
            New-Item -ItemType Directory -Force -Path $SecretsDir | Out-Null
            $bytes = New-Object byte[] 48
            [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
            Set-Content -Path $secretFile -Value ([Convert]::ToBase64String($bytes)) -NoNewline
        }
        $env:OTP_HMAC_SECRET = (Get-Content $secretFile -Raw).Trim()
    }
}

function Find-ServiceJar([string]$Module) {
    $target = Join-Path $RepoRoot "services/$Module/target"
    $jar = Get-ChildItem -Path $target -Filter "$Module-*.jar" -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch '(-plain|-sources|-javadoc)\.jar$' } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
    if ($jar) { return $jar.FullName }
    return $null
}

function Get-ServiceJar([string]$Module) {
    $jar = Find-ServiceJar $Module
    if (-not $jar) {
        throw "No jar for $Module. Build first: .\scripts\build.ps1"
    }
    return $jar
}

function Get-JavaCommand($Service) {
    $jar = Get-ServiceJar $Service.Module
    $command = "& java -jar '$jar'"
    if ($Service.Profile) { $command += " --spring.profiles.active=$($Service.Profile)" }
    return $command
}

function Get-PidFile([string]$Name) { return Join-Path $LogDir "$Name.pid" }

# Runs $Command in a new PowerShell window titled $Name (or hidden with -Hidden), logging to logs\<Name>.log.
# Child processes inherit this script's environment variables.
function Start-Logged([string]$Name, [string]$WorkingDirectory, [string]$Command, [switch]$Hidden) {
    New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
    $log = Join-Path $LogDir "$Name.log"
    if ($Hidden) {
        $script = "$Command *> '$log'"
        $arguments = "-NoProfile -EncodedCommand $([Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($script)))"
        $process = Start-Process -FilePath $ShellExe -ArgumentList $arguments -WorkingDirectory $WorkingDirectory -WindowStyle Hidden -PassThru
    } else {
        $script = "`$Host.UI.RawUI.WindowTitle = '$Name'; $Command 2>&1 | Tee-Object -FilePath '$log'"
        $arguments = "-NoExit -NoProfile -EncodedCommand $([Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($script)))"
        $process = Start-Process -FilePath $ShellExe -ArgumentList $arguments -WorkingDirectory $WorkingDirectory -PassThru
    }
    Set-Content -Path (Get-PidFile $Name) -Value $process.Id
    return $process
}

# Stops a process started by Start-Logged (its whole tree: the window and the java/node child).
function Stop-Logged([string]$Name) {
    $pidFile = Get-PidFile $Name
    if (-not (Test-Path $pidFile)) { return $false }
    $processId = [int](Get-Content $pidFile -Raw)
    Remove-Item $pidFile -Force
    if (Get-Process -Id $processId -ErrorAction SilentlyContinue) {
        & taskkill /PID $processId /T /F | Out-Null
        return $true
    }
    return $false
}

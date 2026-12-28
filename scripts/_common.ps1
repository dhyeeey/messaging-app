# Shared helpers for the scripts in this folder. Dot-sourced by every script; not meant to be run directly.
# Works in Windows PowerShell 5.1 and PowerShell 7.

$ErrorActionPreference = "Stop"

$RepoRoot   = Split-Path -Parent $PSScriptRoot
$LogDir     = Join-Path $RepoRoot "logs"
$SecretsDir = Join-Path $RepoRoot ".secrets"
$ComposeEnvFile = Join-Path $RepoRoot "deploy/docker-compose/.env"
$ComposeArgs = @(
    "compose",
    "-f", (Join-Path $RepoRoot "deploy/docker-compose/compose.yml"),
    "--env-file", $ComposeEnvFile
)
# The PowerShell executable running this script (powershell.exe or pwsh.exe), used for child windows.
$ShellExe = (Get-Process -Id $PID).Path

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
    Assert-Command "java" "Install JDK 25 and put it first on PATH."
    # cmd merges stderr so Windows PowerShell does not turn `java -version` output into errors.
    $version = (cmd /c "java -version 2>&1" | Select-Object -First 1)
    if ($version -notmatch '"25[".]') {
        Write-Warn "Expected JDK 25, found: $version"
    }
}

function Assert-Node {
    Assert-Command "node" "Install Node.js 24 LTS."
    Assert-Command "pnpm" "Run 'corepack enable' once (ships with Node 24), or 'npm install -g pnpm@12.11.2'."
    $major = [int]((node -v).TrimStart("v").Split(".")[0])
    if ($major -lt 24) {
        Write-Warn "Node.js 24 LTS or newer is required, found $(node -v)."
    }
}

function Test-Port([int]$Port, [string]$Server = "127.0.0.1") {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $connect = $client.BeginConnect($Server, $Port, $null, $null)
        return ($connect.AsyncWaitHandle.WaitOne(300) -and $client.Connected)
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

function Assert-DatabaseEndpoint {
    # Let the JDBC driver handle multi-host URLs and implicit ports.
    if ($env:DB_URL -match '^jdbc:postgresql://([^/,]+)(/|$)') {
        $endpoint = [uri]("tcp://" + $Matches[1])
        if ($endpoint.Port -gt 0 -and -not (Test-Port $endpoint.Port $endpoint.DnsSafeHost)) {
            throw "PostgreSQL is unreachable. Check DB_URL and the database service."
        }
    }
}

function Assert-KafkaEndpoint {
    foreach ($address in ($env:KAFKA_BOOTSTRAP -split ',')) {
        $broker = [uri]("tcp://" + $address.Trim())
        if (Test-Port $broker.Port $broker.DnsSafeHost) { return }
    }
    throw "No Kafka broker is reachable. Check KAFKA_BOOTSTRAP and the broker service."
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

function Assert-ComposeEnvFile {
    if (-not (Test-Path -LiteralPath $ComposeEnvFile -PathType Leaf)) {
        throw "Missing deploy/docker-compose/.env. Copy deploy/docker-compose/.env.example to that path and fill in the settings."
    }
}

function Read-ServiceEnv([string]$Name) {
    $file = Join-Path $RepoRoot "services/$Name/.env"
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) {
        throw "Copy services/$Name/.env.example to services/$Name/.env and fill in the settings."
    }
    return Read-EnvFile $file
}

# Keep each service's environment local to its launch, including during sequential migrations.
function Invoke-WithServiceEnv([string]$Name, [scriptblock]$Action) {
    $settings = Read-ServiceEnv $Name
    $previous = @{}
    try {
        foreach ($key in $settings.Keys) {
            $previous[$key] = [Environment]::GetEnvironmentVariable($key)
            Set-DefaultEnv $key $settings[$key]
        }
        if ($Name -eq "auth-service") { Initialize-AuthSecrets }
        & $Action
    } finally {
        foreach ($key in $previous.Keys) {
            [Environment]::SetEnvironmentVariable($key, $previous[$key])
        }
    }
}

function Initialize-AuthSecrets {
    $privateKey = Join-Path $SecretsDir "jwt-private.pem"
    $publicKey  = Join-Path $SecretsDir "jwt-public.pem"
    if ((Test-Path $privateKey) -and (Test-Path $publicKey)) {
        Set-DefaultEnv "JWT_PRIVATE_KEY_PATH" $privateKey
        Set-DefaultEnv "JWT_PUBLIC_KEY_PATH" $publicKey
    } elseif (-not $env:JWT_PRIVATE_KEY_PATH) {
        Write-Warn "No JWT key pair in .secrets\: everyone is logged out when auth-service restarts."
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

# Resolve ports for start, stop and status without importing credentials into unrelated processes.
function Get-BackendServices {
    foreach ($name in @("auth-service", "chat-api", "ws-gateway", "chat-worker")) {
        $settings = Read-ServiceEnv $name
        $port = if ($env:PORT) { $env:PORT } else { $settings["PORT"] }
        if ($port -notmatch '^[0-9]{1,5}$' -or [int]$port -lt 1 -or [int]$port -gt 65535) {
            throw "Set a valid PORT in services/$name/.env."
        }
        [pscustomobject]@{ Name = $name; Port = [int]$port }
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
    $jar = Get-ServiceJar $Service.Name
    $command = "& java -jar '$jar'"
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

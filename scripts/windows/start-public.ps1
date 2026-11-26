# Publishes the platform from this computer at a public https address through a free Cloudflare
# quick tunnel. Started by start-public.bat; stop with stop-public.bat.
#
# 1. Starts cloudflared, which connects out to Cloudflare (no router or firewall changes) and gets a
#    random https://....trycloudflare.com address that forwards to http://localhost:3000.
# 2. Starts the whole platform in Docker with that address as its public address.
# 3. Waits until it answers and opens it in the browser.
$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
Set-Location $root

function Fail($message) { Write-Host ""; Write-Host "  $message" -ForegroundColor Red; exit 1 }

Write-Host ""
Write-Host "=== Analytics Platform: publish through Cloudflare Tunnel ===" -ForegroundColor Cyan
Write-Host ""

# ---------- 1. Checks ----------
Write-Host "[1/4] Checking prerequisites..."
if (-not (Test-Path .env)) { Fail ".env is missing. Copy .env.example to .env and fill it in first." }
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { Fail "Docker Desktop is not installed." }
docker info *> $null
if ($LASTEXITCODE -ne 0) { Fail "Docker Desktop is not running. Start it, wait until it is ready, then try again." }

$busy = Get-NetTCPConnection -State Listen -LocalPort 5050,8065,8066,8067,8068,8069 -ErrorAction SilentlyContinue |
    Where-Object { (Get-Process -Id $_.OwningProcess -ErrorAction SilentlyContinue).ProcessName -eq 'java' }
if ($busy) { Fail "The platform is already running from dev-start.bat. Run dev-stop.bat first, then try again." }

if (-not (Get-Command cloudflared -ErrorAction SilentlyContinue)) {
    Write-Host "      Installing cloudflared (Cloudflare's tunnel program) with winget..."
    winget install --id Cloudflare.cloudflared -e --silent --accept-source-agreements --accept-package-agreements | Out-Null
    $env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
    if (-not (Get-Command cloudflared -ErrorAction SilentlyContinue)) {
        $candidate = Get-ChildItem "${env:ProgramFiles(x86)}\cloudflared\cloudflared.exe", "$env:ProgramFiles\cloudflared\cloudflared.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($candidate) { $env:Path += ';' + $candidate.DirectoryName }
    }
    if (-not (Get-Command cloudflared -ErrorAction SilentlyContinue)) {
        Fail "cloudflared could not be installed. Install it from https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/downloads/ and try again."
    }
}

# ---------- 2. Tunnel ----------
Write-Host "[2/4] Opening the tunnel..."
Get-Process cloudflared -ErrorAction SilentlyContinue | Stop-Process -Force
$logDir = Join-Path $env:LOCALAPPDATA 'analytics-platform'
New-Item -ItemType Directory -Force -Path $logDir | Out-Null
$log = Join-Path $logDir 'tunnel.log'
Remove-Item $log -ErrorAction SilentlyContinue
$tunnel = Start-Process cloudflared -PassThru -WindowStyle Hidden -RedirectStandardError $log `
    -ArgumentList 'tunnel', '--no-autoupdate', '--url', 'http://localhost:3000'
$url = $null
for ($i = 0; $i -lt 90 -and -not $url; $i++) {
    Start-Sleep -Seconds 1
    if ($tunnel.HasExited) { break }
    $match = Select-String -Path $log -Pattern 'https://[a-z0-9-]+\.trycloudflare\.com' -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($match) { $url = $match.Matches[0].Value }
}
if (-not $url) { Fail "Cloudflare did not give an address. Check your internet connection; details are in $log" }
Write-Host "      Public address: $url" -ForegroundColor Green

# ---------- 3. Platform ----------
Write-Host "[3/4] Starting the platform in Docker (the first time builds everything: 10-20 minutes)..."
$env:PUBLIC_URL = $url
$env:ANALYTICS_STORAGE = Join-Path $env:USERPROFILE '.analytics-platform\storage'
New-Item -ItemType Directory -Force -Path $env:ANALYTICS_STORAGE | Out-Null
docker compose -f docker-compose.yml -f deploy/docker-compose.public.yml --profile app up -d --build --remove-orphans
if ($LASTEXITCODE -ne 0) { Fail "Docker Compose could not start the platform (see above)." }
Set-Content -Path (Join-Path $logDir 'public-url.txt') -Value $url

# ---------- 4. Ready ----------
Write-Host "[4/4] Waiting until it answers (Keycloak and the services take a few minutes)..."
$ready = $false
for ($i = 0; $i -lt 60 -and -not $ready; $i++) {
    $code = & curl.exe -s -o NUL -w "%{http_code}" --max-time 5 http://localhost:3000/api/me
    if ($code -eq '401' -or $code -eq '200') { $ready = $true } else { Start-Sleep -Seconds 5 }
}
Write-Host ""
if ($ready) {
    Write-Host "  The platform is online at:  $url" -ForegroundColor Green
    Start-Process $url
} else {
    Write-Host "  Still starting. Open $url in a few minutes." -ForegroundColor Yellow
}
Write-Host ""
Write-Host "  Share that address. It works while this computer is on and awake, and changes the next"
Write-Host "  time you run start-public.bat. Stop with stop-public.bat."
Write-Host "  Emails (alerts, reports) still arrive in Mailpit: http://localhost:8025"
Write-Host ""

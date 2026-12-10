# Starts everything Trivio needs: Docker Desktop (if it isn't running), Postgres + Redis,
# database migrations, the API and the worker. Connects a plugged-in phone/emulator at the end.
# The API and the worker each open in their own window. Stop everything with scripts\dev-stop.ps1.
#
# Usage:  powershell -ExecutionPolicy Bypass -File scripts\dev-start.ps1
# Needs:  Docker Desktop installed, backend\.venv created (see README).

$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root "backend"
$py = Join-Path $backend ".venv\Scripts\python.exe"

if (-not (Test-Path $py)) {
    Write-Host "backend\.venv not found. Create it first:  py -3.12 -m venv backend\.venv; backend\.venv\Scripts\pip install -r backend\requirements.txt" -ForegroundColor Red
    exit 1
}

# 1. Docker Desktop: open it if needed and wait until its engine answers (up to 3 minutes).
docker info *> $null
if ($LASTEXITCODE -ne 0) {
    $desktop = Join-Path $env:ProgramFiles "Docker\Docker\Docker Desktop.exe"
    if (-not (Test-Path $desktop)) { Write-Host "Docker Desktop isn't installed." -ForegroundColor Red; exit 1 }
    Write-Host "Starting Docker Desktop (first start takes up to a minute)..." -ForegroundColor Cyan
    Start-Process $desktop
    $deadline = (Get-Date).AddMinutes(3)
    do {
        Start-Sleep -Seconds 3
        docker info *> $null
    } until ($LASTEXITCODE -eq 0 -or (Get-Date) -gt $deadline)
    if ($LASTEXITCODE -ne 0) { Write-Host "Docker Desktop didn't start in time. Open it, wait for 'Engine running', then run this again." -ForegroundColor Red; exit 1 }
}

# 2. Postgres + Redis
Write-Host "Starting Postgres and Redis..." -ForegroundColor Cyan
docker compose -f (Join-Path $root "docker-compose.yml") up -d --wait
if ($LASTEXITCODE -ne 0) { Write-Host "Docker failed to start the containers." -ForegroundColor Red; exit 1 }

# 3. Database migrations
Write-Host "Applying database migrations..." -ForegroundColor Cyan
Push-Location $backend
& $py -m alembic upgrade head
Pop-Location

# 4. API + worker (skipped if they're already running)
$running = Get-CimInstance Win32_Process | Where-Object { "$($_.CommandLine)" -match 'app\.main:app|app\.worker' }
if ($running) {
    Write-Host "API/worker already running. Run scripts\dev-stop.ps1 first to restart them." -ForegroundColor Yellow
} else {
    Write-Host "Starting API (http://localhost:8000/docs) and worker in new windows..." -ForegroundColor Cyan
    Start-Process powershell -WorkingDirectory $backend -ArgumentList "-NoExit", "-Command", "& '$py' -m uvicorn app.main:app --reload --host 0.0.0.0 --port 8000"
    Start-Process powershell -WorkingDirectory $backend -ArgumentList "-NoExit", "-Command", "& '$py' -m app.worker"
}

# 5. Phone / emulator, if one is plugged in
& (Join-Path $PSScriptRoot "dev-connect.ps1")
if ($LASTEXITCODE -ne 0) {
    Write-Host "Plug in the phone later and run scripts\dev-connect.ps1." -ForegroundColor Yellow
}
Write-Host "Trivio is up. Stop everything with: powershell -ExecutionPolicy Bypass -File scripts\dev-stop.ps1" -ForegroundColor Green

# Starts the whole local backend: Postgres + Redis (Docker), migrations, API and worker.
# The API and the worker each open in their own window; close a window to stop it.
#
# Usage:  powershell -ExecutionPolicy Bypass -File scripts\dev-start.ps1
# Needs:  Docker Desktop running, backend\.venv created (see README).

$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root "backend"
$py = Join-Path $backend ".venv\Scripts\python.exe"

if (-not (Test-Path $py)) {
    Write-Host "backend\.venv not found. Create it first:  py -3.12 -m venv backend\.venv; backend\.venv\Scripts\pip install -r backend\requirements.txt" -ForegroundColor Red
    exit 1
}

Write-Host "Starting Postgres and Redis..." -ForegroundColor Cyan
docker compose -f (Join-Path $root "docker-compose.yml") up -d --wait
if ($LASTEXITCODE -ne 0) { Write-Host "Docker failed. Is Docker Desktop running?" -ForegroundColor Red; exit 1 }

Write-Host "Applying database migrations..." -ForegroundColor Cyan
Push-Location $backend
& $py -m alembic upgrade head
Pop-Location

Write-Host "Starting API (http://localhost:8000/docs) and worker in new windows..." -ForegroundColor Cyan
Start-Process powershell -WorkingDirectory $backend -ArgumentList "-NoExit", "-Command", "& '$py' -m uvicorn app.main:app --reload --host 0.0.0.0 --port 8000"
Start-Process powershell -WorkingDirectory $backend -ArgumentList "-NoExit", "-Command", "& '$py' -m app.worker"

Write-Host "Done. Run scripts\dev-connect.ps1 to connect your phone/emulator." -ForegroundColor Green

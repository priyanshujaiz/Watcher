# Stops everything Trivio started, so nothing keeps using memory or CPU:
#   1. the API and worker windows (and their Python processes)
#   2. the Postgres + Redis containers (your data is kept)
#   3. the Gradle and Kotlin build daemons (several GB of RAM after an Android build)
#   4. the adb server (and the phone's USB tunnel)
#   5. Docker Desktop and its WSL virtual machine ("VmmemWSL")
#
# Usage:  powershell -ExecutionPolicy Bypass -File scripts\dev-stop.ps1
#         add -KeepDocker  to leave Docker Desktop running (only the containers stop)
#         add -ShutdownWsl to also stop every WSL distro (e.g. Ubuntu), freeing all of VmmemWSL

param(
    [switch]$KeepDocker,
    [switch]$ShutdownWsl
)

$root = Split-Path -Parent $PSScriptRoot
$freedMb = 0

function Stop-Matching([string]$label, [scriptblock]$match) {
    $all = Get-CimInstance Win32_Process
    $procs = $all | Where-Object $match
    foreach ($p in $procs) {
        # Count the process and its children (e.g. uvicorn's auto-reload child), then end the whole tree.
        $tree = @($p) + @($all | Where-Object { $_.ParentProcessId -eq $p.ProcessId })
        $script:freedMb += [math]::Round((($tree | Measure-Object WorkingSetSize -Sum).Sum) / 1MB)
        taskkill /PID $p.ProcessId /T /F *> $null
    }
    $n = @($procs).Count
    Write-Host ("  {0,-34} {1}" -f $label, $(if ($n) { "stopped $n" } else { "not running" })) -ForegroundColor $(if ($n) { "Green" } else { "DarkGray" })
}

Write-Host "Stopping Trivio..." -ForegroundColor Cyan

# 1. API + worker: the Python processes from backend\.venv and the windows dev-start opened for them.
Stop-Matching "API and worker" {
    ($_.Name -match '^(python|uvicorn)' -and "$($_.CommandLine)" -match 'app\.main:app|app\.worker') -or
    ($_.Name -eq 'powershell.exe' -and "$($_.CommandLine)" -match 'app\.main:app|app\.worker')
}

# 2. Containers (data stays in the Docker volume).
$dockerUp = $false
if (Get-Command docker -ErrorAction SilentlyContinue) {
    docker info *> $null
    $dockerUp = ($LASTEXITCODE -eq 0)
}
if ($dockerUp) {
    docker compose -f (Join-Path $root "docker-compose.yml") stop *> $null
    Write-Host ("  {0,-34} stopped" -f "Postgres + Redis containers") -ForegroundColor Green
} else {
    Write-Host ("  {0,-34} not running" -f "Postgres + Redis containers") -ForegroundColor DarkGray
}

# 3. Android build daemons. Ask Gradle politely first, then stop anything left.
$gradlew = Join-Path $root "android\gradlew.bat"
if (Test-Path $gradlew) { & $gradlew --stop -q *> $null }
Stop-Matching "Gradle + Kotlin build daemons" {
    $_.Name -eq 'java.exe' -and "$($_.CommandLine)" -match 'GradleDaemon|KotlinCompileDaemon|kotlin-daemon|GradleWorkerMain'
}

# 4. adb (also drops the phone's port tunnel).
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "adb" }
& $adb kill-server *> $null
Stop-Matching "adb server" { $_.Name -eq 'adb.exe' }

# 5. Docker Desktop and its virtual machine.
if (-not $KeepDocker) {
    Stop-Matching "Docker Desktop" { $_.Name -match '^(Docker Desktop|com\.docker\.)' }
    wsl --terminate docker-desktop *> $null
    Start-Sleep -Seconds 3
    # If no other WSL distro is in use, shut the now-empty VM down instead of waiting for it to idle out.
    wsl -l --running *> $null
    if ($LASTEXITCODE -ne 0 -and (Get-Process vmmemWSL -ErrorAction SilentlyContinue)) { wsl --shutdown *> $null }
    Write-Host ("  {0,-34} stopped" -f "Docker's WSL machine") -ForegroundColor Green
}
if ($ShutdownWsl) {
    wsl --shutdown *> $null
    Write-Host ("  {0,-34} stopped" -f "All WSL distros (VmmemWSL)") -ForegroundColor Green
}

# Check
Start-Sleep -Seconds 2
$portBusy = [bool](Get-NetTCPConnection -LocalPort 8000 -State Listen -ErrorAction SilentlyContinue)
Write-Host ""
Write-Host ("Done. Freed about {0:N1} GB of memory from stopped processes." -f ($freedMb / 1024)) -ForegroundColor Cyan
if ($portBusy) { Write-Host "Something is still listening on port 8000." -ForegroundColor Yellow }
if (-not $ShutdownWsl -and (Get-Process vmmemWSL -ErrorAction SilentlyContinue)) {
    Write-Host "VmmemWSL is still running because another WSL distro is open. Add -ShutdownWsl to stop it too." -ForegroundColor DarkGray
}
Write-Host "Start again with: powershell -ExecutionPolicy Bypass -File scripts\dev-start.ps1"

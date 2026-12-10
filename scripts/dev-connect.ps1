# Connects every attached Android device (phone over USB, emulator) to the local backend.
# The app calls http://127.0.0.1:8000 on the device; `adb reverse` tunnels that to this laptop.
# Run again after reconnecting the phone or restarting the emulator.
#
# Usage:  powershell -ExecutionPolicy Bypass -File scripts\dev-connect.ps1

$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "adb" }

$devices = & $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match "\tdevice$" } | ForEach-Object { ($_ -split "\t")[0] }
if (-not $devices) {
    Write-Host "No devices found. Plug in the phone (USB debugging on) or start the emulator." -ForegroundColor Yellow
    exit 1
}
foreach ($d in $devices) {
    & $adb -s $d reverse tcp:8000 tcp:8000 | Out-Null
    Write-Host "Connected $d -> laptop:8000" -ForegroundColor Green
}

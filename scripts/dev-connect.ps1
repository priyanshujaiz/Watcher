# Connects every attached Android device (phone over USB, emulator) to the local backend.
# The app calls http://127.0.0.1:8000 on the device; `adb reverse` tunnels that to this laptop.
# Run again after reconnecting the phone or restarting the emulator.
#
# Usage:  powershell -ExecutionPolicy Bypass -File scripts\dev-connect.ps1

$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "adb" }

function Get-Devices {
    & $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match "\tdevice$" } | ForEach-Object { ($_ -split "\t")[0] }
}

# A freshly started adb server needs a few seconds to see a USB phone: start it, then wait up to 10s.
& $adb start-server *> $null
$devices = $null
for ($i = 0; $i -lt 10 -and -not $devices; $i++) {
    $devices = Get-Devices
    if (-not $devices) { Start-Sleep -Seconds 1 }
}

if (-not $devices) {
    $pending = & $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match "\tunauthorized$" }
    if ($pending) {
        Write-Host "Phone found but not allowed yet: unlock it and tap 'Allow' on the USB debugging prompt, then run this again." -ForegroundColor Yellow
    } else {
        Write-Host "No devices found. Plug in the phone (USB debugging on) or start the emulator." -ForegroundColor Yellow
    }
    exit 1
}
foreach ($d in $devices) {
    & $adb -s $d reverse tcp:8000 tcp:8000 | Out-Null
    # Check the tunnel really exists before saying so.
    if (& $adb -s $d reverse --list | Select-String "tcp:8000") {
        Write-Host "Connected $d -> laptop:8000" -ForegroundColor Green
    } else {
        Write-Host "Couldn't connect $d. Re-plug the cable and run this again." -ForegroundColor Red
    }
}

param(
    [ValidateSet("status", "pair", "tcpip", "connect", "disconnect", "auto")]
    [string]$Action = "status",
    [string]$Serial,
    [string]$Ip,
    [int]$Port = 5555,
    [int]$PairPort,
    [string]$PairCode
)

$ErrorActionPreference = "Stop"

function Ensure-Adb {
    $sdkPlatformTools = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools"
    if (Test-Path $sdkPlatformTools) {
        $env:PATH += ";$sdkPlatformTools"
    }

    if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
        throw "adb not found. Install Android SDK Platform-Tools and ensure adb is in PATH."
    }
}

function Get-ConnectedDevices {
    $raw = adb devices -l
    return $raw | Where-Object {
        $_ -match "\sdevice\b" -and $_ -notmatch "^List of devices"
    }
}

function Get-DefaultUsbSerial {
    $devices = Get-ConnectedDevices
    $usbLine = $devices | Where-Object {
        $_ -notmatch "^emulator-" -and $_ -notmatch "\d+\.\d+\.\d+\.\d+:\d+"
    } | Select-Object -First 1

    if (-not $usbLine) {
        return $null
    }

    return ($usbLine -split "\s+")[0]
}

function Get-DeviceIp {
    param(
        [Parameter(Mandatory = $true)][string]$TargetSerial
    )

    $ifaceOutput = adb -s $TargetSerial shell ip -f inet addr show wlan0 2>$null
    $match = [regex]::Match(($ifaceOutput | Out-String), "inet\s+(\d+\.\d+\.\d+\.\d+)")
    if ($match.Success) {
        return $match.Groups[1].Value
    }

    $routeOutput = adb -s $TargetSerial shell ip route 2>$null
    $routeMatch = [regex]::Match(($routeOutput | Out-String), "src\s+(\d+\.\d+\.\d+\.\d+)")
    if ($routeMatch.Success) {
        return $routeMatch.Groups[1].Value
    }

    return $null
}

Ensure-Adb

switch ($Action) {
    "status" {
        Write-Host "Connected devices:" -ForegroundColor Cyan
        adb devices -l
        break
    }

    "pair" {
        if (-not $Ip -or -not $PairPort -or -not $PairCode) {
            throw "For pair: provide -Ip, -PairPort, and -PairCode."
        }
        adb pair "$Ip`:$PairPort" $PairCode
        break
    }

    "tcpip" {
        if (-not $Serial) {
            $Serial = Get-DefaultUsbSerial
        }
        if (-not $Serial) {
            throw "No USB device found. Connect device via USB or pass -Serial."
        }

        adb -s $Serial tcpip $Port
        $deviceIp = Get-DeviceIp -TargetSerial $Serial
        if ($deviceIp) {
            Write-Host "Device IP: $deviceIp" -ForegroundColor Green
            Write-Host "Next: .\\tools\\wireless-debug.ps1 -Action connect -Ip $deviceIp -Port $Port" -ForegroundColor Yellow
        } else {
            Write-Host "Could not detect device IP automatically. Check Wi-Fi IP on phone and run connect action." -ForegroundColor Yellow
        }
        break
    }

    "connect" {
        if (-not $Ip) {
            throw "For connect: provide -Ip (phone Wi-Fi IP)."
        }

        adb connect "$Ip`:$Port"
        Write-Host "Connected devices after connect:" -ForegroundColor Cyan
        adb devices -l
        break
    }

    "disconnect" {
        if ($Ip) {
            adb disconnect "$Ip`:$Port"
        } else {
            adb disconnect
        }
        Write-Host "Disconnected." -ForegroundColor Cyan
        break
    }

    "auto" {
        if (-not $Serial) {
            $Serial = Get-DefaultUsbSerial
        }
        if (-not $Serial) {
            throw "No USB device found. Connect device via USB first or pass -Serial."
        }

        adb -s $Serial tcpip $Port
        $deviceIp = Get-DeviceIp -TargetSerial $Serial
        if (-not $deviceIp) {
            throw "Could not detect device IP. Connect manually with -Action connect -Ip <phone_ip>."
        }

        adb connect "$deviceIp`:$Port"
        Write-Host "Wireless debugging ready at ${deviceIp}:$Port" -ForegroundColor Green
        adb devices -l
        break
    }
}

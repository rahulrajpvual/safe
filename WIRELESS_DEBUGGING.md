# Wireless Debugging (SafePocket)

This guide gives a reliable Android wireless debugging setup using adb.

## Prerequisites

- Phone and PC on same Wi-Fi network
- Developer options enabled on phone
- USB debugging enabled
- Android SDK platform-tools installed (`adb` available)

## Option A: Fast setup (USB first, then wireless)

1. Connect phone once via USB.
2. Run:

```powershell
cd D:\SAFEPOCKET\SafePocket
.\tools\wireless-debug.ps1 -Action auto
```

3. Verify your device appears as `<phone-ip>:5555`:

```powershell
.\tools\wireless-debug.ps1 -Action status
```

4. Install and run app over wireless:

```powershell
.\gradlew.bat :app:installDebug
adb shell am start -n com.safepocket/.MainActivity
```

## Option B: Android 11+ Pairing mode

If your phone uses Wireless debugging pairing code:

1. On phone: Developer options -> Wireless debugging -> Pair device with pairing code.
2. Run pair command:

```powershell
.\tools\wireless-debug.ps1 -Action pair -Ip <phone-ip> -PairPort <pair-port> -PairCode <6-digit-code>
```

3. Then connect:

```powershell
.\tools\wireless-debug.ps1 -Action connect -Ip <phone-ip> -Port <debug-port>
```

## Useful script commands

```powershell
# Show connected devices
.\tools\wireless-debug.ps1 -Action status

# Switch USB device to adb tcpip mode
.\tools\wireless-debug.ps1 -Action tcpip -Serial <device-serial> -Port 5555

# Connect to device IP
.\tools\wireless-debug.ps1 -Action connect -Ip 192.168.1.45 -Port 5555

# Disconnect wireless adb sessions
.\tools\wireless-debug.ps1 -Action disconnect
```

## Troubleshooting

- If `device offline`: run `adb kill-server` then `adb start-server`, reconnect.
- If connect fails: confirm phone and PC are on same Wi-Fi and no VPN isolation.
- If IP changed: reconnect with new phone IP from Wi-Fi settings.
- Some phones disable wireless debugging after reboot; repeat `auto` or `pair` flow.

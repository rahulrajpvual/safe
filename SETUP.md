i# SafePocket - Complete Setup Guide

## 🎯 System Requirements

| Component | Version |
|-----------|---------|
| Android Studio | Flamingo (2022.2.1) or later |
| Java/Kotlin | JDK 11+ |
| Android SDK | API 24-34 |
| Gradle | 8.2.0+ |
| RAM Required | 4GB minimum (8GB recommended) |

---

## 📥 Installation Steps (Windows)

### Step 1: Android Studio Setup

1. **Download Android Studio**
   - Visit: https://developer.android.com/studio
   - Download Windows installer
   - Install to default location (C:\Program Files\Android\Studio)

2. **First Launch Configuration**
   - Open Android Studio
   - Follow "Android Studio Setup Wizard"
   - Install SDK components:
     - ✅ Android SDK
     - ✅ Android SDK Platform-Tools
     - ✅ Android Emulator
     - ✅ Google Play services

3. **Set JAVA_HOME (if not automatic)**
   ```powershell
   # Open PowerShell as Administrator
   $env:JAVA_HOME = "C:\Program Files\Android\Studio\jdk"
   [Environment]::SetEnvironmentVariable("JAVA_HOME", $env:JAVA_HOME, "Machine")
   ```

### Step 2: Clone SafePocket Project

```powershell
# Navigate to workspace
cd d:\SAFEPOCKET

# List to verify project exists
dir SafePocket
```

### Step 3: Open in Android Studio

1. Start Android Studio
2. File → Open → Navigate to `d:\SAFEPOCKET\SafePocket`
3. Wait for Gradle sync (may take 2-3 minutes first time)
4. If prompted: "Android SDK not found"
   - Tools → SDK Manager
   - Install API 34 (recommended)
   - Then sync again

### Step 4: Generate R.java

The R.java file is automatically generated. If missing/errors:

```powershell
cd d:\SAFEPOCKET\SafePocket

# Clean and rebuild
./gradlew clean
./gradlew build
```

### Step 5: Free Maps (No API Key Needed)

SafePocket now uses OpenStreetMap (osmdroid), so there is no Google Maps API key or billing requirement.

If map tiles do not appear:

1. Ensure internet is available in emulator/device.
2. Reinstall latest app build:
   ```powershell
   cd d:\SAFEPOCKET\SafePocket
   .\gradlew clean installDebug
   ```
3. Clear app data and relaunch if needed.

---

## 🏗️ First Build

### Method 1: Android Studio GUI (Recommended)

1. Top menu: **Build** → **Build Bundle(s) / APK(s)** → **Build APK**
2. Wait for build to complete
3. Status shows: ✅ Build successful
4. APK location: `app/build/outputs/apk/debug/app-debug.apk`

### Method 2: Terminal

```powershell
cd d:\SAFEPOCKET\SafePocket
./gradlew build
```

Output:
```
BUILD SUCCESSFUL
Build time: Xs
```

---

## 📱 Running the App

### Option A: Emulator (Recommended for First Test)

1. **Open AVD Manager**
   - Tools → Device Manager
   - Click "Create Device"
   - Select "Pixel 4" (or similar)
   - Choose Android 14 (API 34)
   - Click "Create"

2. **Start Emulator**
   - Device Manager → Your Device → Play button
   - Wait for Android to boot (2-3 minutes first time)

3. **Deploy App**
   - In Android Studio: Run → Run 'app'
   - Or: `./gradlew installDebug`
   - App launches on emulator

### Option B: Physical Device

1. **Enable Developer Mode**
   - Settings → About Phone
   - Tap "Build Number" 7 times
   - Developer Options now visible

2. **Enable USB Debugging**
   - Settings → Developer Options
   - Toggle "USB Debugging" ON

3. **Connect via USB**
   - Plug device into computer
   - Accept USB prompt on phone

4. **Deploy**
   - Android Studio detects device
   - Run → Run 'app'
   - App installs and launches

### Option C: Wireless Debugging (No Cable After Pair)

Use the dedicated guide and script:

- `WIRELESS_DEBUGGING.md`
- `tools/wireless-debug.ps1`

---

## 🎮 Using SafePocket

### First Launch

1. **App opens to Home Screen**
   ```
   SafePocket
   ────────────
   Safe Mode: OFF
   [Safe Mode: OFF button]
   ```

2. **Open Settings and configure emergency alerts**
   - Add trusted contact numbers (E.164 format, e.g. `+15551234567`)
   - Add your Twilio Account SID, Auth Token, and Twilio From Number
   - Set or generate the 7-digit friend access code
   - Tap **Save Contacts + Twilio**

3. **Activate Safe Mode**
   - Tap "Safe Mode: OFF" button
   - Button turns green: "Safe Mode: ON"
   - Debug panel appears below with live sensor data

4. **View Sensor Debug Data**
   - Shows real-time accelerometer readings
   - Shows gyroscope rotation data
   - Shows live sample rate (Hz) for both sensors
   - Updates every 200ms

### Testing Detection

**Method 1: Real Motion**
- With Safe Mode ON and debug panel visible
- Make quick sideways motion
- Watch acceleration spike
- If above thresholds → Alert triggers

**Method 2: Emulator Sensor Simulation**
- Android Emulator → Extended Controls
- Physics tab
- Adjust Roll/Pitch/Yaw values rapidly
- Watch debug panel respond

### Alert Screen

When theft detected:
```
━━━━━━━━━━━━━━━━━━
⚠️ THEFT DETECTED
━━━━━━━━━━━━━━━━━━

[Lock Icon]

Sudden motion detected!

Your phone has been
secured immediately.

SafePocket sends Twilio alert
to trusted contacts with
location + 7-digit code.

[View Incident Report]
[Dismiss]
```

- Full red screen
- Loud alarm sounds
- Haptic vibration
- Auto-navigates to Report after 10 seconds

### Incident Report Screen

Shows:
- Timestamp
- Detected motion data
- Risk score
- Event type

Actions available:
- 📋 Copy Report (to clipboard)
- 📤 Share Report (email, messaging, etc.)
- 🚨 Emergency Alert (notification)
- 🏠 Return Home (back to main)

---

## 🔧 Troubleshooting

### Issue: Gradle Sync Failed

**Error**: "_Module 'SafePocket.app' depends on framework 'android'_"

**Solution**:
```powershell
cd d:\SAFEPOCKET\SafePocket

# Option 1: Clean sync
./gradlew clean
./gradlew --refresh-dependencies

# Option 2: Update SDK
# Android Studio → Tools → SDK Manager
# Ensure API 34 is installed
```

### Issue: Build Fails with "cannot find symbol R"

**Solution**:
1. File → Invalidate Caches → Invalidate and Restart
2. Wait for reindex
3. Build → Clean Project
4. Build → Rebuild Project

### Issue: Emulator Sensors Not Working

**Solution**:
1. Emulator → Extended Controls (⋯)
2. Physics → Enable all sensors
3. Set Roll/Pitch values manually
4. Watch debug panel in app

### Issue: No Alarm Sound in Alert

**Solution**: 
- This is expected! Placeholder audio file included
- To add real sound:
  1. Prepare .mp3 or .wav file
  2. Right-click `app/src/main/res/raw/`
  3. New → Import
  4. Select audio file
  5. Or manually rename alarm.xml to alarm.mp3

### Issue: App Crashes Immediately

**Check Logcat**:
```powershell
# In Android Studio: View → Tool Windows → Logcat
# Filter: Process "com.safepocket"
# Look for red error lines
```

Common causes:
- Missing permissions (grant at runtime)
- Sensors not available (test on different device/emulator)
- Kotlin version mismatch (update in build.gradle)

---

## ⚙️ Configuration & Tuning

### Adjust Motion Thresholds

Edit: `app/src/main/java/com/safepocket/MotionDetector.kt`

Line ~30:
```kotlin
// Lower values = more sensitive (more false positives)
// Higher values = less sensitive (might miss real snatches)

var accelerationThreshold = 25f   // Default: ~2.5G
var rotationThreshold = 2.5f      // Default: ~143 deg/s
var cooldownMs = 5000L            // Minimum time between alerts
```

**Recommendation for Hackathon**:
```kotlin
// More sensitive (catches more motions, more false positives)
var accelerationThreshold = 20f
var rotationThreshold = 2.0f
var cooldownMs = 3000L

// Less sensitive (fewer false positives, might miss catches)
var accelerationThreshold = 30f
var rotationThreshold = 3.0f
var cooldownMs = 5000L
```

### Adjust Risk Score

Edit: `app/src/main/java/com/safepocket/MainActivity.kt`

Line ~60 (after detector initialization):
```kotlin
// Risk score: 0.0 = safe, 1.0 = high risk
// Changes sensitivity proportionally
detector?.setRiskScore(0.7f)  // Default: 0.5 (neutral)
```

---

## 📊 Demo Walkthrough

**Perfect for Hackathon Judges** (2 minutes):

1. **Home Screen (30 sec)**
   - Show Safe Mode toggle OFF
   - Explain it activates protection system
   - Toggle ON
   - Show debug panel with live sensor data

2. **Trigger Alert (30 sec)**
   - Tap "Simulate Theft" button
   - Full-screen alert appears
   - Explain alarm + vibration
   - Point out status color change

3. **View Report (30 sec)**
   - Wait or tap "View Incident Report"
   - Show structured data
   - Tap "Share Report"
   - Show clipboard/email options

4. **Explain Tech (30 sec)**
   - Accelerometer detects sudden acceleration
   - Gyroscope detects rapid rotation
   - Both must exceed thresholds simultaneously
   - Cooldown prevents false triggers

---

## 🏃 Performance Tips

- **First sync slow?** Normal. Gradle downloads 500MB+ of dependencies
- **Emulator slow?** Use at least 4GB RAM allocation
- **Builds taking long?** Enable Gradle offline mode after first sync
- **Debug slow?** Consider test device instead of emulator

---

## 📚 Useful Resources

- **Android Docs**: https://developer.android.com/docs
- **Kotlin Guide**: https://kotlinlang.org/docs/
- **Gradle Docs**: https://gradle.org/guides/
- **Sensor Programming**: https://developer.android.com/guide/topics/sensors/

---

## 🚀 Deployment (APK for Distribution)

To create APK for sharing:

```powershell
cd d:\SAFEPOCKET\SafePocket

# Debug APK (for testing, not release)
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk

# Alternatively in Android Studio:
# Build → Build Bundle(s) / APK(s) → Build APK(s)
```

Share APK file with others for installation.

---

## ✅ Quality Checklist

Before presenting at hackathon:

- [ ] App builds without errors
- [ ] Safe Mode toggle works
- [ ] Debug panel shows sensor data
- [ ] Simulate Theft triggers alert
- [ ] Alert screen is visually impressive
- [ ] Report screen displays data
- [ ] Share button works
- [ ] Return Home button resets state
- [ ] Real motion can trigger (if refined thresholds)
- [ ] Code comments explain key logic

---

**Ready to Demo! 🎉**

SafePocket v1.0 is now ready for any version of Android Studio and can be deployed within seconds.

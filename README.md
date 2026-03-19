# SafePocket: Real-time Theft Detection and Response System
Hackathon Prototype | Android Kotlin | Explainable On-device Intelligence

<p align="center">
  <img src="assets/readme/hero.svg" alt="SafePocket Hero" width="100%"/>
</p>

<p align="center">
  <a href="https://github.com/iamr7d/snatch"><img src="https://img.shields.io/badge/Android-Kotlin-3ddc84?style=for-the-badge&logo=android&logoColor=white" alt="Android Kotlin"/></a>
  <a href="https://github.com/iamr7d/snatch"><img src="https://img.shields.io/badge/Map-MapLibre%20%2B%20OSM-2f80ed?style=for-the-badge" alt="MapLibre OSM"/></a>
  <a href="https://github.com/iamr7d/snatch"><img src="https://img.shields.io/badge/Backend-Supabase-1f9d64?style=for-the-badge&logo=supabase&logoColor=white" alt="Supabase"/></a>
  <a href="https://github.com/iamr7d/snatch"><img src="https://img.shields.io/badge/Alerts-Twilio-ef3e42?style=for-the-badge&logo=twilio&logoColor=white" alt="Twilio"/></a>
</p>

<p align="center">
  <a href="#-overview">Overview</a> |
  <a href="#-features--screens">Features</a> |
  <a href="#-how-theft-detection-works">Detection Logic</a> |
  <a href="#-build--deploy-commands">Build</a> |
  <a href="app/build/outputs/apk/debug/app-debug.apk">Latest APK</a>
</p>

## 🎯 Overview

SafePocket is a lightweight Android application that demonstrates real-time phone theft detection using motion sensors (accelerometer + gyroscope), explainable AI interpretation, and immediate response workflows. It combines prevention, protection, and recovery features into a single, easy-to-use interface.

## 🖼️ Product Preview

<p align="center">
  <img src="assets/readme/dashboard-preview.svg" alt="SafePocket dashboard preview" width="96%"/>
</p>

<p align="center">
  <img src="assets/readme/architecture.svg" alt="SafePocket architecture overview" width="96%"/>
</p>

### Latest 2026 Hackathon Updates
- Reports removed from bottom navigation bar and moved fully into Settings (bottom action button).
- New live System Health graph dashboard on Home:
  - Real accelerometer XYZ and gyroscope XYZ overlays (not just magnitude)
  - Battery remaining graph
  - Wi-Fi and internet strength graph
- Added AI interpretation layer for incidents:
  - Alert screen now includes AI motion interpretation
  - Report screen includes AI Incident Summary card
- Theft detection upgraded with Temporal Motion Signature engine:
  - 1.5-second sliding motion window (not single instant trigger)
  - Window features: mean, std, peak, burst duration, jerk, coupled spikes
  - Confidence scoring + adaptive per-user baseline comparison
  - Local CSV logging + Supabase sync for dataset creation and future ML training
- Map upgraded to a decision-first Live Risk Map:
  - Built on MapLibre Android SDK + local OpenStreetMap raster style (no Google Maps cost)
  - Live/History mode toggle
  - Heat-style risk zones with recency fade
  - User location pulse + active alert ring
  - AI zone interpretation and action buttons (Enable High Sensitivity, Share Location)
- Trusted contacts section upgraded:
  - Add and edit up to 2 contacts
  - Per-contact relation dropdowns
  - Improved switch/toggle UI for feature controls
  - E.164 contact normalization for Twilio delivery reliability
- Country-based emergency helpline section in Settings with one-tap dial action.
- Community nearby robbery warning flow with YES/NO + hotspot alert messaging.
- Full Supabase setup script added at [SUPABASE_FULL_SETUP.sql](SUPABASE_FULL_SETUP.sql).
- Latest debug APK output path: [app/build/outputs/apk/debug/app-debug.apk](app/build/outputs/apk/debug/app-debug.apk)

### Core Philosophy
**Prevention → Protection → Recovery**

---

## 🚀 Quick Start

### Prerequisites
- Android Studio (Flamingo or later)
- Android SDK API 24+
- Gradle 8.2.0+
- Kotlin 1.9.22+

### Installation & Setup

1. **Clone/Extract the Project**
   ```bash
   cd SafePocket
   ```

2. **Open in Android Studio**
   - File → Open → Select SafePocket directory
   - Let Gradle sync automatically

3. **Configure Android SDK**
   - If SDK not found, Android Studio will prompt setup
   - Install API 34 (recommended)

4. **Build the APK**
   ```bash
   ./gradlew build
   ```

5. **Run on Emulator/Device**
   ```bash
   ./gradlew installDebug
   ```
   Or use Android Studio: Run → Run 'app'

---

## 📱 Features & Screens

### 1. **Home Screen (MainActivity)**
- **Safe Mode Toggle**: One-tap activation/deactivation
- **Status Display**: Real-time system state
- **Debug Panel**: Shows live sensor readings
  - Acceleration (X, Y, Z) + Magnitude
  - Rotation/Gyro (X, Y, Z) + Magnitude
  - Current thresholds
  - Temporal confidence and threat score
  - Suppressed spike counter + latest temporal decision reason
- **Simulation Button**: Trigger theft alert for demo

### 2. **Alert Screen (AlertActivity)**
- **Full-Screen Alert**: When snatch detected
- **Visual Elements**:
  - ⚠️ "THEFT DETECTED" banner
  - Lock icon animation
  - Red status bar
- **Audio/Vibration Feedback**:
  - Loud alarm sound (looped)
  - Haptic vibration pattern
- **Actions**:
  - View Incident Report (auto-navigates after 10s)
  - Dismiss (early exit)

### 3. **Report Screen (ReportActivity)**
- **Structured Incident Data**:
  - Timestamp of detection
  - Location (simulated for prototype)
  - Motion data at trigger moment
  - Risk score assessment
- **Sharing Options**:
  - 📋 Copy to clipboard
  - 📤 Share via system chooser
  - 🚨 Emergency contact notification (simulated)
- **Navigation**: Return to home

---

## 🔬 How Theft Detection Works

### Motion Detection Logic

```
Detection Triggers When:
├─ Adaptive threshold gates are crossed (accel + gyro)
├─ AND temporal sequence gate passes (burst duration + coupled spikes)
├─ AND signature is novel relative to learned user baseline
├─ AND confidence score exceeds trigger threshold
└─ AND not in cooldown period
```

### Key Components

#### MotionDetector (Core Engine)
- **Sensors Used**:
  - Accelerometer (TYPE_ACCELEROMETER): Detects sudden acceleration
  - Gyroscope (TYPE_GYROSCOPE): Detects rapid rotation
  
- **Detection Algorithm**:
  1. Continuously monitors 3-axis motion
  2. Builds a 1.5-second sliding motion signature window
  3. Extracts temporal features (mean/std/peak/burst/jerk/coupled spikes)
  4. Scores confidence using threshold intensity + temporal consistency + baseline novelty
  5. Triggers only when all gates pass, then enforces 5-second cooldown

- **Adaptive Sensitivity**:
  - Risk Score ranges 0.0 (safe) → 1.0 (high risk)
  - Higher risk = Lower thresholds (more sensitive)
  - Formula: `adaptiveThreshold = baseThreshold × (1.5 - riskScore)`

#### Default Thresholds (Tunable)
- **Acceleration**: 25 m/s²
- **Rotation**: 2.5 rad/s
- **Cooldown**: 5000ms
- **Temporal Window**: 1500ms
- **Confidence Trigger**: 0.72

#### Data Logging for Dataset Building
- Detector logs temporal-window features to internal app storage CSV:
  - `files/motion_signatures.csv`
- Each logged window is also pushed to Supabase table:
  - `public.motion_signatures`
- Logged fields include:
  - Time, feature values, adaptive thresholds, confidence, gate states, trigger flag
- This enables quick collection of 20-30 demo traces for baseline analysis and future ML training.

#### Commander Agent Situation Matrix (All Supported Cases)

| Situation Type | Trigger Pattern | Risk | Commander Decision |
|---|---|---|---|
| VERIFIED_SNATCH | Very high risk + very high temporal confidence | High | Start containment, lock device if admin active, request battery saver |
| TEMPORAL_SIGNATURE_CONFIRMED | Strong temporal confidence + high combined motion | High | Start containment, lock device, escalate immediately |
| VIOLENT_MOTION_BURST | Extreme acceleration + rotation burst | High | Treat as forceful handling, full hardening actions |
| COMBINED_HIGH_MOTION | Adaptive risk high OR high accel+gyro pair | High | Full Commander response |
| REPEATED_TRANSFER_PATTERN | Temporal explanation indicates repeated burst/coupled transfer | High | Full Commander response |
| MODERATE_ANOMALY | Medium risk and partial anomaly evidence | Medium | Containment mode + battery saver request |
| POSSIBLE_FALSE_POSITIVE | Low risk and low temporal confidence | Low | Monitor-only, no aggressive actions |
| STABLE_MONITORING | Signals stable and non-threatening | Low | Monitor-only |
| UNKNOWN | Mixed/insufficient signal agreement | Medium | Guarded containment and continued monitoring |

#### BEN Agent Situation Matrix (All Supported Cases)

| Situation | Trigger Pattern | Risk | BEN Recommended Action |
|---|---|---|---|
| Manual theft confirmation | User-confirmed event | High | Trigger full response and keep contact updates active |
| SIM removed + offline | Fast cellular loss then offline | High | Escalate immediately and preserve last location |
| Unreachable device | No network and no location | High | Use last known coordinates and alert contacts |
| High-risk + offline | High risk score with no network | High | Keep urgency high and preserve telemetry evidence |
| Network disabled during risk | Online to offline while risk elevated | High | Share last location snapshot and escalate |
| Reconnected while moving fast | Network restored and speed still high | High | Resume live tracking and re-alert contacts |
| Spike + repeated bursts | High-risk spike plus burst pattern | High | Keep alarm/live tracking active |
| Sensor spike snatch-like | Sudden strong accel+rotation | High | Lock + alert + contact notification |
| Fast transport hub transit | High speed in station/terminal corridor | High | Avoid pursuit, share live map updates |
| Fast escape transit | Sustained high speed after alert | High | Continue remote tracking only |
| Sudden stop after speed | Quick deceleration then static | Medium | Treat as hidden/parked possibility |
| Charging while static | Static and charging | Medium | Assume indoor location possibility |
| Static in commercial zone | Low movement in shop/building area | Medium | Avoid direct confrontation |
| Static in park/street zone | Low movement in open public zone | Medium | Approach cautiously with support |
| Reconnected after offline period | Offline to online transition | High | Restart tracking and notify contacts |
| Rapid battery drain | Significant battery drop in short period | Medium | Act before shutdown |
| Critical unplugged battery | Very low battery while unplugged | Medium | Escalate and capture final stable location |
| Location jump with medium+ risk | High GPS noise with non-low risk | Medium | Treat location as approximate |
| Long static duration | 1 to 2 hours static | Medium | Investigate carefully with support |
| Entered transport hub | Area indicates station/terminal | High | Keep live tracking and contact informed |
| Repeated stop-start movement | Burst count threshold exceeded | High | Treat as possible handoff pattern |
| Late-night unusual movement | Suspicious overnight movement | Medium | Notify user/contact and monitor |
| Fast but weak theft signal | High speed with low theft confidence | Low | Keep passive observation |
| Walking-speed movement | Slow transit profile | Medium | Continue live tracking, avoid confrontation |
| Low-risk GPS noise | Low score + jumpy location | Low | Avoid strong assumptions |
| Conservative low-risk profile | Stable network + low burst + low score | Low | Continue monitoring only |
| Fallback suspicious telemetry | Mixed suspicious signals | Medium/High | Continue monitoring and keep contact informed |

### Example Detection Scenario

```
User walking normally:
├─ Accel: ~2 m/s² (gravity) → Threshold: 25 m/s² ✗ No trigger
├─ Gyro: ~0.1 rad/s → Threshold: 2.5 rad/s ✗ No trigger
└─ Result: ✅ No false alarm

Sudden snatch:
├─ Accel: ~35 m/s² (sudden jerk) → Threshold: 25 m/s² ✓ Match
├─ Gyro: ~3.2 rad/s (rotation) → Threshold: 2.5 rad/s ✓ Match
└─ Result: 🚨 THEFT DETECTED
```

---

## 📊 System Architecture

```
┌─────────────────────────────────────────┐
│       MainActivity (Home Screen)         │
│  - Safe Mode Toggle                     │
│  - Debug Display (Live Sensors)         │
│  - Simulate Theft Button                │
└──────────────┬──────────────────────────┘
               │
        ┌──────▼───────┐
        │  Safe Mode ON │
        └──────┬────────┘
               │
       ┌───────▼────────┐
       │ MotionDetector │
       │ (Sensor Loop)  │
       └───────┬────────┘
               │
        ┌──────▼───────────┐
        │ Snatch Detected? │
        │ (Threshold Met)  │
        └──────┬───────────┘
               │ YES
    ┌──────────▼──────────┐
    │  AlertActivity      │
    │  - Full-screen UI   │
    │  - Alarm + Vibrate  │
    │  - Auto-timeout 10s │
    └──────────┬──────────┘
               │
       ┌───────▼─────────┐
       │  ReportActivity │
       │  - Incident Log │
       │  - Share Options│
       │  - Emergency    │
       └─────────────────┘
```

---

## 🎮 Demo Mode

### Simulated Theft Trigger
- Button on home screen: "🎬 Simulate Theft (Demo)"
- Instantly triggers alert flow (doesn't require actual motion)
- Useful for:
  - Testing alert UI without moving device
  - Hackathon demonstrations
  - Testing report generation

### To Trigger Real Detection
1. Enable Safe Mode
2. Quick sideways flick OR sudden acceleration
3. Alert activates

---

## ⚙️ Configuration & Tuning

### Modify Sensitivity

In `MotionDetector.kt`, adjust:

```kotlin
// Line ~25: Default thresholds
var accelerationThreshold = 25f  // Lower = More sensitive
var rotationThreshold = 2.5f     // Lower = More sensitive

// Usage:
detector.updateSensitivity(accelThreshold = 20f, rotationThreshold = 2.0f)
```

### Adjust Risk Score

```kotlin
// In MainActivity or any context
detector.updateRiskScore(0.8f)  // 0.0=safe, 1.0=high risk
```

### Cooldown Duration

In `MotionDetector.kt`, line ~28:
```kotlin
private val cooldownMs = 5000L  // 5 seconds between triggers
```

---

## 📋 Code Structure

```
SafePocket/
├── app/
│   ├── src/main/
│   │   ├── java/com/safepocket/
│   │   │   ├── MainActivity.kt           # Home screen
│   │   │   ├── AlertActivity.kt          # Theft alert
│   │   │   ├── ReportActivity.kt         # Incident report
│   │   │   ├── MotionDetector.kt         # Core detection engine
│   │   │   ├── MotionSignatureLogger.kt  # Temporal feature CSV logger
│   │   │   ├── SnatchDetectionService.kt # Background service
│   │   │   └── IncidentReport.kt         # Data model
│   │   ├── res/
│   │   │   ├── layout/
│   │   │   │   ├── activity_main.xml     # Home UI
│   │   │   │   ├── activity_alert.xml    # Alert UI
│   │   │   │   └── activity_report.xml   # Report UI
│   │   │   ├── values/
│   │   │   │   ├── strings.xml
│   │   │   │   ├── colors.xml
│   │   │   │   └── styles.xml
│   │   │   ├── drawable/
│   │   │   │   ├── rounded_box.xml      # Customs shapes
│   │   │   │   └── ic_lock.xml          # Lock icon
│   │   │   └── raw/
│   │   │       └── alarm.xml             # Alarm sound
│   │   └── AndroidManifest.xml
│   ├── build.gradle.kts
│   └── proguard-rules.pro
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

---

## 🧪 Testing

### Unit Testing (Optional)
```kotlin
// Test detection algorithm
val detector = MotionDetector(context) { /* trigger callback */ }
detector.updateSensitivity(20f, 2f)
// Simulate accelerometer event
```

### Manual Testing Checklist
- [ ] Safe Mode toggle enables/disables detection
- [ ] Debug panel shows live sensor data
- [ ] Simulate button triggers alert (when Safe Mode ON)
- [ ] Alert screen displays full-screen with alarm
- [ ] Report screen shows populated data
- [ ] Copy/Share buttons work
- [ ] Return Home resets to main screen
- [ ] Real motion triggers alert (test after tuning thresholds)

---

## 🚨 Known Limitations (Prototype)

- ❌ No real backend integration
- ❌ No actual SMS/push notifications (simulated)
- ❌ Location is hardcoded
- ❌ No machine learning (threshold-based only)
- ❌ No police integration
- ❌ Alarm sound is placeholder (needs real audio file)
- ⚠️ Temporal model is still heuristic (not yet trained classifier)
- ⚠️ Extreme transport motion (metro/bike/vehicle jumps) can still produce occasional false positives; further contextual filtering is planned.

---

## 🔮 Future Enhancements

1. **ML-Based Detection**: Train model on actual snatch patterns
2. **Backend Integration**: Cloud incident logging
3. **Real Emergency Alerts**: SMS + Push notifications
4. **Geofencing**: Context-aware risk scoring
5. **Multi-User Support**: Family/team protection
6. **OS-Level Integration**: Deeper system access
7. **Biometric Requirements**: For incident verification

---

## 🛠️ Troubleshooting

### APK Won't Build
```
Issue: "SDK not found"
Solution: 
- Tools → SDK Manager
- Install required APIs (34 recommended)
- Sync Gradle

Issue: "kotlin-stdlib not found"
Solution:
- File → Sync Now
- Or: ./gradlew clean build
```

### App Crashes on Startup
```
Issue: "Permission Denied"
Solution:
- Grant sensor permissions at runtime
- Or use API 24+ with runtime permissions

Issue: "Sensor not available"
Solution:
- Some emulators lack sensor support
- Use Android Studio emulator with sensor simulation
- Or test on physical device
```

### No Alarm Sound Playing
```
Issue: "No audio output in alert"
Solution:
- Replace app/src/main/res/raw/alarm.xml with actual .mp3
- Use Android Studio: New → Other → Raw Resource File
- Add your audio file there
- Update code if different filename used
```

### Twilio/WhatsApp Not Sending
```
Issue: "Twilio alert failed"
Solution:
- Save trusted contacts in international format (example: +15551234567)
- If using Twilio WhatsApp Sandbox, recipient must join sandbox first
- Verify Twilio API key/SID are active and not revoked
- Re-open Settings and save contacts again after edits
```

---

## 💡 Hackathon Talking Points

1. **Prevention**: Risk awareness adapts detection sensitivity
2. **Protection**: Temporal motion signature analysis over short windows (not single-point trigger)
3. **Recovery**: Structured incident reports for authorities
4. **Adaptive**: Confidence + per-user baseline reduce noise-triggered alerts
5. **Data Strategy Ready**: Local CSV motion signatures enable rapid case collection for ML iteration
6. **No Backend Required**: Core detection works offline
7. **Demo-Ready**: Simulated trigger for live presentations

---

## 📄 License & Credits

Developed for hackathon demonstration.

---

## 👨‍💻 Build & Deploy Commands

```bash
# Clean build
./gradlew clean build

# Install to connected device
./gradlew installDebug

# Run tests
./gradlew test

# Create release APK (requires signing key)
./gradlew assembleRelease

# View all available tasks
./gradlew tasks
```

---

## 📞 Support

For issues during hackathon:
1. Check logcat: `adb logcat | grep SafePocket`
2. Verify sensors on device: Settings → About → Sensors
3. Test on emulator with extended controls (sensor simulation)

---

**SafePocket v1.0** | Ready for Hackathon Demo 🚀

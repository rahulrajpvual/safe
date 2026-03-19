# SafePocket - Architecture Overview

## 🏗️ High-Level Architecture

```
┌─────────────────────────────────────────────────────┐
│              SafePocket Application                 │
│                                                      │
│  ┌─────────────────────────────────────────────┐   │
│  │     PRESENTATION LAYER (UI Activities)       │   │
│  ├─────────────────────────────────────────────┤   │
│  │ • MainActivity          - Home/Control       │   │
│  │ • AlertActivity         - Alert Trigger     │   │
│  │ • ReportActivity        - Incident Report   │   │
│  └─────────────────────────────────────────────┘   │
│                          ▲                          │
│                          │                          │
│  ┌─────────────────────────────────────────────┐   │
│  │     BUSINESS LOGIC LAYER (Detection)        │   │
│  ├─────────────────────────────────────────────┤   │
│  │ • MotionDetector        - Core Algorithm    │   │
│  │ • SnatchDetectionService - Background Svc  │   │
│  │ • IncidentReport        - Data Model        │   │
│  └─────────────────────────────────────────────┘   │
│                          ▲                          │
│                          │                          │
│  ┌─────────────────────────────────────────────┐   │
│  │     SENSOR LAYER (Hardware Interface)       │   │
│  ├─────────────────────────────────────────────┤   │
│  │ • SensorManager (Android Framework)         │   │
│  │ • Accelerometer (TYPE_ACCELEROMETER)        │   │
│  │ • Gyroscope (TYPE_GYROSCOPE)                │   │
│  └─────────────────────────────────────────────┘   │
│                                                      │
└─────────────────────────────────────────────────────┘

                    Android Device
           [Camera] [Sensors] [Audio]
```

---

## 🔄 Application Flow

```
APP START
    │
    ▼
MainActivity (Home Screen)
    │
    ├─→ Toggle Safe Mode
    │   │
    │   ├─→ ON
    │   │   ├─→ Initialize MotionDetector
    │   │   ├─→ Register Sensor Listeners
    │   │   ├─→ Show Debug Panel
    │   │   └─→ Status: "🟢 ARMED"
    │   │
    │   └─→ OFF
    │       ├─→ Unregister Listeners
    │       ├─→ Hide Debug Panel
    │       └─→ Status: "🔴 DISARMED"
    │
    ├─→ Simulate Theft (For Demo)
    │   └─→ Immediately trigger snatch
    │
    └─→ Wait for Real Motion Detection
        │
        During Monitoring:
        ├─→ Accelerometer → onSensorChanged()
        ├─→ Gyroscope → onSensorChanged()
        ├─→ Check Detection Criteria
        │   ├─ Acceleration > Threshold? ✓
        │   ├─ Rotation > Threshold? ✓
        │   ├─ RiskScore adapts sensitivity? ✓
        │   └─ Cooldown expired? ✓
        │
        ▼ ALL CRITERIA MET
        │
        Theft Detected Callback
        │
        ▼
AlertActivity (Theft Alert)
    │
    ├─→ Display: Full RED screen
    ├─→ Play: Alarm sound (looped)
    ├─→ Trigger: Vibration pattern
    ├─→ Show: "⚠️ THEFT DETECTED"
    │
    ├─→ Wait 10 seconds (auto-navigate)
    │   OR User taps "View Incident Report"
    │
    ▼
ReportActivity (Incident Report)
    │
    ├─→ Display: Structured incident data
    │   ├─ Timestamp
    │   ├─ Motion data (accel, rotation)
    │   ├─ Risk score
    │   └─ Event type
    │
    ├─→ Actions:
    │   ├─ 📋 Copy to clipboard
    │   ├─ 📤 Share via market apps
    │   ├─ 🚨 Emergency notification
    │   └─ 🏠 Return to home
    │
    ▼
Return to MainActivity
    │
    └─→ Continue monitoring (if Safe Mode still ON)
```

---

## 📦 Class Dependency Diagram

```
MainActivity
    │
    ├─→ MotionDetector (Aggregation)
    │   ├─→ SensorManager (via Context)
    │   ├─→ Accelerometer (Sensor)
    │   ├─→ Gyroscope (Sensor)
    │   └─→ Handler (for callbacks)
    │
    ├─→ AlertActivity (Intent)
    │   ├─→ IncidentReport (Data)
    │   │   └─→ motion data & timestamp
    │   │
    │   └─→ SoundPool (Audio)
    │   └─→ Vibrator (Haptics)
    │
    └─→ ReportActivity (Intent)
        ├─→ IncidentReport (Display)
        └─→ ClipboardManager (Share)
```

---

## 🔌 Module Responsibilities

### MainActivity
**Responsibility**: User interface control layer
```
- Display Safe Mode toggle
- Show real-time sensor debug panel
- Launch Alert on snatch via callback
- Manage Safe Mode state
- Handle UI lifecycle
```

### AlertActivity
**Responsibility**: Theft alert presentation
```
- Full-screen visual alert
- Alarm sound playback
- Vibration patterns
- Auto-dismiss to report
- Capture incident data
```

### ReportActivity
**Responsibility**: Incident data display & sharing
```
- Format incident report
- Copy to clipboard
- Share via standard intent
- Send emergency notifications (simulated)
- User navigation
```

### MotionDetector
**Responsibility**: Sensors & detection algorithm
```
- Register sensor listeners
- Read accelerometer data
- Read gyroscope data
- Implement detection logic
- Manage sensitivity thresholds
- Handle cooldown mechanism
- Invoke callback on detection
```

### SnatchDetectionService
**Responsibility**: Background monitoring
```
- Run detection even when app backgrounded
- Maintain sensor listeners
- Broadcast detection events
- Handle lifecycle properly
```

### IncidentReport
**Responsibility**: Data model
```
- Structure motion data
- Store timestamp
- Generate formatted report
- Provide sharing format
```

---

## 🔄 Data Flow: Sensor → Detection → Alert

```
Step 1: Sensor Acquisition
┌──────────────────────────────────┐
│  SensorManager.onSensorChanged() │ (Every 50ms @ GAME rate)
│  ├─ TYPE_ACCELEROMETER           │
│  │  ├─ X: -0.45 m/s²             │
│  │  ├─ Y: 9.81 m/s²              │
│  │  └─ Z: 0.12 m/s²              │
│  │                               │
│  └─ TYPE_GYROSCOPE               │
│     ├─ X: 0.01 rad/s             │
│     ├─ Y: 0.02 rad/s             │
│     └─ Z: 0.01 rad/s             │
└──────────────────────────────────┘
            │
            ▼
Step 2: Data Processing
┌──────────────────────────────────┐
│  MotionDetector.onSensorChanged()│
│  ├─ Store: currentAcceleration[] │
│  ├─ Store: currentRotation[]      │
│  ├─ Calc: accelMagnitude = 9.82  │
│  ├─ Calc: rotationMagnitude=0.02 │
│  └─ Call: checkForTheft()         │
└──────────────────────────────────┘
            │
            ▼
Step 3: Threshold Checking
┌──────────────────────────────────┐
│  checkForTheft()                  │
│  ├─ accelMagnitude (9.82) <       │
│  │  adaptiveThreshold (25.0)  ✗   │
│  ├─ Doesn't meet criteria         │
│  └─ No alert this cycle           │
└──────────────────────────────────┘

(Later in time...)

            ▼
Step 3: Threshold Checking (Snatch)
┌──────────────────────────────────┐
│  checkForTheft()                  │
│  ├─ accelMagnitude (32.5) >       │
│  │  adaptiveThreshold (25.0)  ✓   │
│  ├─ rotationMagnitude (3.8) >     │
│  │  adaptiveThreshold (2.5)   ✓   │
│  ├─ Cooldown not active       ✓   │
│  └─ ALL CONDITIONS MET        ✓   │
└──────────────────────────────────┘
            │
            ▼
Step 4: Callback Trigger
┌──────────────────────────────────┐
│  onTheftDetected() callback       │
│  └─ Post to Handler               │
└──────────────────────────────────┘
            │
            ▼
Step 5: Activity Launch
┌──────────────────────────────────┐
│  MainActivity.triggerTheftAlert() │
│  ├─ Capture current sensor data   │
│  ├─ Stop monitoring               │
│  ├─ Create Intent for Alert       │
│  └─ startActivity(AlertActivity)  │
└──────────────────────────────────┘
            │
            ▼
       [AlertActivity Displays]
```

---

## 🎯 State Management

### Safe Mode States

```
┌─────────────┐
│   OFF       │ ← Initial state
├─────────────┤
│ • No monitoring
│ • No listeners
│ • Status: Gray
└─────────────┘
    │
    │ User taps toggle
    ▼
┌─────────────┐
│   ON        │ ← Active monitoring
├─────────────┤
│ • Sensors registered
│ • Debug panel visible
│ • Status: Green
│ • RiskScore: 0.5
└─────────────┘
    │
    │ Snatch detected
    │ or User taps toggle
    ▼
┌─────────────┐
│   ALERT     │ ← Full alert mode
├─────────────┤
│ • Listeners paused
│ • AlertActivity shown
│ • Alarm + Vibration
│ • Full RED screen
└─────────────┘
    │
    │ Auto-navigate or user action
    ▼
┌─────────────┐
│   REPORT    │ ← Report view
├─────────────┤
│ • Incident data shown
│ • Share options available
│ • Can return to home
└─────────────┘
    │
    │ Return home
    ▼
 (Back to ON or OFF)
```

---

## ⚙️ Configuration Points

### Customizable Parameters

```kotlin
// MotionDetector.kt - Detection thresholds
var accelerationThreshold = 25f
var rotationThreshold = 2.5f
var cooldownMs = 5000L

// RiskScore adjustment
detector.setRiskScore(0.5f)  // 0.0 to 1.0

// Sampling rate
SensorManager.SENSOR_DELAY_GAME  // Options: FASTEST, GAME, UI, NORMAL
```

### UI Customization

```xml
<!-- colors.xml -->
<color name="alert_red">#D32F2F</color>
<color name="primary_blue">#1976D2</color>

<!-- strings.xml -->
"SafePocket"
"Safe Mode: ON"
"Theft Detected"
```

---

## 🔐 Permission Model

### Required Permissions (AndroidManifest.xml)

```xml
<uses-permission android:name="android.permission.BODY_SENSORS" />
<!-- Accelerometer, Gyroscope -->

<uses-permission android:name="android.permission.VIBRATE" />
<!-- Haptic feedback -->

<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
<!-- Reserved for future GPS incident logging -->
```

### Runtime Permissions

```kotlin
// For API 23+, prompt user for body sensors access
if (ContextCompat.checkSelfPermission(this, Manifest.permission.BODY_SENSORS)
    != PackageManager.PERMISSION_GRANTED) {
    
    ActivityCompat.requestPermissions(this,
        arrayOf(Manifest.permission.BODY_SENSORS),
        PERMISSION_CODE)
}
```

---

## 📊 Performance Characteristics

| Metric | Value | Notes |
|--------|-------|-------|
| Detection latency | ~50ms | One sensor update cycle |
| Alert response | ~200ms | Activity launch + UI |
| Memory (idle) | ~50MB | Normal app overhead |
| Memory (active) | ~60MB | With detection running |
| CPU (detection) | 5-8% | Single core on typical device |
| Battery drain | 5-10% / hr | Acceptable for safety feature |
| Sensor sampling | 50ms | SENSOR_DELAY_GAME rate |

---

## 🚀 Deployment Architecture

### Build Variants

```
├─ Debug Build (development)
│  └─ app-debug.apk (6-8MB)
│
└─ Release Build (production)
   └─ app-release.apk (requires signing key)
```

### Installation Methods

```
1. Android Studio (GUI)
   Run → Run 'app'

2. Command Line
   ./gradlew installDebug

3. APK Manual Install
   adb install app/build/outputs/apk/debug/app-debug.apk

4. Store Deployment (future)
   Google Play Store
```

---

## 🔄 Extension Points

### For Future Enhancement

```
├─ Add ML Model
│  └─ Replace threshold logic with TensorFlow Lite inference
│
├─ Add Location Service
│  └─ GPS integration for geo-tagged incident reports
│
├─ Add Cloud Backend
│  └─ Firebase for incident logging & push notifications
│
├─ Add Biometric Auth
│  └─ Fingerprint to dismiss alerts (prevent thieves from fixing)
│
├─ Add More Sensors
│  └─ Proximity, Magnetometer for context
│
└─ Add Remote Access
   └─ Web dashboard to view incidents from another device
```

---

**Architecture is modular, scalable, and hackathon-ready!** ✅

# ⚡ SafePocket - Quick Start (5 Minutes)

## 🚀 TL;DR for Hackathon

**Goal**: Build and run a phone theft detection app on your phone/emulator

### Prerequisites (Install First)
- Android Studio latest version
- That's it! Rest is built-in

### Copy-Paste Commands

```powershell
# 1. Navigate to project
cd d:\SAFEPOCKET\SafePocket

# 2. Build
./gradlew clean build

# 3. Run (after emulator/device connected)
./gradlew installDebug
```

**OR** just open in Android Studio and click ▶️ Run

---

## 📱 What to Expect

1. **App launches** → Home screen with toggle button
2. **Tap "Safe Mode: OFF"** → Turns to "Safe Mode: ON"
3. **See debug panel** → Live motion sensor readings
4. **Tap "Simulate Theft"** → BOOM! Full-screen alert
5. **Tap "View Report"** → Shows incident data to share

---

## 🎯 Key Features

| Feature | What it does |
|---------|-------------|
| **Safe Mode Toggle** | On/Off switch for theft detection |
| **Live Debug Panel** | Shows real acceleration & rotation values |
| **Simulate Theft** | Demo button to test alert system instantly |
| **Theft Alert** | Full red screen + alarm + vibration |
| **Incident Report** | Shareable report with timestamp & motion data |

---

## ⚙️ Tuning Motion Sensitivity (Optional)

If simulation isn't triggering or false positives happen:

Edit: `app/src/main/java/com/safepocket/MotionDetector.kt`

```kotlin
// Line 30 - Make it EASIER to trigger
var accelerationThreshold = 20f  // Default 25
var rotationThreshold = 2.0f     // Default 2.5f
```

---

## 🐛 Common Issues

| Problem | Fix |
|---------|-----|
| APK won't build | `./gradlew clean && ./gradlew build` |
| Emulator won't start | Allocate 4GB+ RAM in Android Studio |
| No alarm sound | Expected - placeholder file included |
| Simulate button doesn't work | Enable Safe Mode first |
| Debug panel empty | Might need to wait 2 seconds |

---

## 📋 Checklist Before Demo

- [ ] App builds successfully
- [ ] Runs on emulator/device
- [ ] Safe Mode toggle works
- [ ] Simulate button triggers alert
- [ ] Alert screen is full red with icon
- [ ] Report screen shows data
- [ ] Share button works

✅ Ready to impress judges!

---

## 📚 More Details?

- **Setup**: Read `SETUP.md` (detailed Windows setup)
- **Technical**: Read `TECHNICAL.md` (algorithm deep dive)
- **Full Features**: Read `README.md` (complete documentation)

---

**That's it! You're ready.** 🚀

package com.safepocket

import android.Manifest
import android.os.Build
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet

/**
 * MainActivity: Home screen with Safe Mode toggle and bottom navigation
 * Allows users to activate/deactivate theft detection
 */
class MainActivity : AppCompatActivity() {

    private lateinit var toggleButton: Button
    private lateinit var statusTextView: TextView
    private lateinit var statusSubTextView: TextView
    private lateinit var debugTextView: TextView
    private lateinit var debugContainer: FrameLayout
    private lateinit var theftDrillButton: Button
    private lateinit var bottomNavigation: BottomNavigationView
    private lateinit var notificationManager: NotificationManager
    private lateinit var communityAlertAgent: CommunityAlertAgent
    private lateinit var accelerometerChart: LineChart
    private lateinit var gyroscopeChart: LineChart
    private lateinit var batteryChart: LineChart
    private lateinit var networkChart: LineChart
    private lateinit var batteryValueText: TextView
    private lateinit var wifiValueText: TextView
    private lateinit var internetValueText: TextView

    private lateinit var accelXSet: LineDataSet
    private lateinit var accelYSet: LineDataSet
    private lateinit var accelZSet: LineDataSet
    private lateinit var gyroXSet: LineDataSet
    private lateinit var gyroYSet: LineDataSet
    private lateinit var gyroZSet: LineDataSet
    private lateinit var batterySet: LineDataSet
    private lateinit var wifiSet: LineDataSet
    private lateinit var internetSet: LineDataSet
    
    private var safeModeActive = false
    private var detector: MotionDetector? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    private var chartPointX = 0f
    private val maxGraphPoints = 120
    private val healthGraphHandler = Handler(Looper.getMainLooper())

    private val healthGraphRunnable = object : Runnable {
        override fun run() {
            val detectorRef = detector
            val accel = detectorRef?.currentAcceleration ?: floatArrayOf(0f, 0f, 0f)
            val gyro = detectorRef?.currentRotation ?: floatArrayOf(0f, 0f, 0f)

            updateHealthCharts(accel, gyro)
            healthGraphHandler.postDelayed(this, 250)
        }
    }

    private val communityCheckHandler = Handler(Looper.getMainLooper())
    private val communityCheckRunnable = object : Runnable {
        override fun run() {
            if (!safeModeActive) {
                return
            }
            checkNearbyCommunityRisk()
            communityCheckHandler.postDelayed(this, 45_000)
        }
    }
    
    private val snatchReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "com.safepocket.SNATCH_DETECTED") {
                Log.d("MainActivity", "Snatch detected! Starting alert activity...")
                triggerTheftAlert()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguageManager.applySavedLanguage(this)
        super.onCreate(savedInstanceState)

        if (!SupabaseAuthManager.hasAccess(this)) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_main)

        // Initialize UI
        toggleButton = findViewById(R.id.toggleButton)
        statusTextView = findViewById(R.id.statusTextView)
        statusSubTextView = findViewById(R.id.statusSubTextView)
        debugTextView = findViewById(R.id.debugTextView)
        debugContainer = findViewById(R.id.debugContainer)
        theftDrillButton = findViewById(R.id.theftDrillButton)
        bottomNavigation = findViewById(R.id.bottomNavigation)
        accelerometerChart = findViewById(R.id.accelerometerChart)
        gyroscopeChart = findViewById(R.id.gyroscopeChart)
        batteryChart = findViewById(R.id.batteryChart)
        networkChart = findViewById(R.id.networkChart)
        batteryValueText = findViewById(R.id.batteryValueText)
        wifiValueText = findViewById(R.id.wifiValueText)
        internetValueText = findViewById(R.id.internetValueText)

        // Initialize notification manager
        notificationManager = NotificationManager(this)
        communityAlertAgent = CommunityAlertAgent(this)
        setupHealthCharts()

        // Initialize detector
        detector = MotionDetector(this) {
            triggerTheftAlert()
        }

        // Toggle button handler
        toggleButton.setOnClickListener {
            safeModeActive = !safeModeActive
            updateUI()
        }

        theftDrillButton.setOnClickListener {
            runRealisticTheftDrill()
        }

        // Handle bottom navigation
        bottomNavigation.setOnItemSelectedListener { menuItem ->
            when (menuItem.itemId) {
                R.id.nav_home -> {
                    // Already on home
                    true
                }
                R.id.nav_map -> {
                    startActivity(Intent(this, MapActivity::class.java))
                    true
                }
                R.id.nav_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    true
                }
                else -> false
            }
        }

        // Set home as selected by default
        bottomNavigation.selectedItemId = R.id.nav_home

        // Register broadcast receiver
        val filter = IntentFilter("com.safepocket.SNATCH_DETECTED")
        androidx.core.content.ContextCompat.registerReceiver(
            this, snatchReceiver, filter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )

        updateUI()
    }

    override fun onResume() {
        super.onResume()
        bottomNavigation.selectedItemId = R.id.nav_home
        startHealthGraphLoop()
    }

    override fun onPause() {
        super.onPause()
        stopHealthGraphLoop()
    }

    /**
     * Update UI state based on Safe Mode status
     */
    private fun updateUI() {
        if (safeModeActive) {
            toggleButton.text = getString(R.string.safe_mode_on)
            toggleButton.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.success_green)
            )
            statusTextView.text = getString(R.string.safe_mode_active_title)
            statusSubTextView.text = getString(R.string.safe_mode_active_subtitle)
            statusTextView.setTextColor(ContextCompat.getColor(this, R.color.oneui_text_primary))
            statusSubTextView.setTextColor(ContextCompat.getColor(this, R.color.oneui_success))

            requestLocationPermissionsIfMissing()
            requestNotificationPermissionIfMissing()
            applySensitivityFromSettings()
            
            detector?.startMonitoring()
            startDebugDisplay()
            startCommunityRiskChecks()
            theftDrillButton.isEnabled = true
        } else {
            toggleButton.text = getString(R.string.safe_mode_off)
            toggleButton.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.gray)
            )
            statusTextView.text = getString(R.string.safe_mode_inactive_title)
            statusSubTextView.text = getString(R.string.safe_mode_inactive_subtitle)
            statusTextView.setTextColor(ContextCompat.getColor(this, R.color.oneui_text_primary))
            statusSubTextView.setTextColor(ContextCompat.getColor(this, R.color.oneui_text_secondary))
            debugContainer.visibility = android.view.View.GONE
            
            detector?.stopMonitoring()
            debugTextView.text = ""
            stopCommunityRiskChecks()
            theftDrillButton.isEnabled = true
        }
    }

    private fun startCommunityRiskChecks() {
        communityCheckHandler.removeCallbacks(communityCheckRunnable)
        communityCheckHandler.post(communityCheckRunnable)
    }

    private fun stopCommunityRiskChecks() {
        communityCheckHandler.removeCallbacks(communityCheckRunnable)
    }

    private fun checkNearbyCommunityRisk() {
        val fineGranted = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            return
        }

        val priority = if (fineGranted) {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        } else {
            Priority.PRIORITY_LOW_POWER
        }

        val cancellationToken = CancellationTokenSource()
        LocationServices.getFusedLocationProviderClient(this)
            .getCurrentLocation(priority, cancellationToken.token)
            .addOnSuccessListener { location ->
                if (location == null) {
                    return@addOnSuccessListener
                }

                communityAlertAgent.scanNearbyIncidents(location, 900) { result ->
                    if (result.incidents.isNotEmpty()) {
                        val wasNotified = communityAlertAgent.notifyIfNewNearbyIncident(result)
                        if (wasNotified) {
                            statusSubTextView.text = if (result.hotspot) {
                                getString(R.string.community_nearby_yes_hotspot)
                            } else {
                                getString(R.string.community_nearby_yes)
                            }
                        }
                    } else {
                        statusSubTextView.text = getString(R.string.community_nearby_no)
                    }
                }
            }
    }

    /**
     * Display live sensor debug data
     */
    private fun startDebugDisplay() {
        debugContainer.visibility = android.view.View.VISIBLE
        
        val updateRunnable = object : Runnable {
            override fun run() {
                if (safeModeActive && detector != null) {
                    val accel = detector!!.currentAcceleration
                    val rotation = detector!!.currentRotation
                    val accelMag = kotlin.math.sqrt(
                        accel[0] * accel[0] + accel[1] * accel[1] + accel[2] * accel[2]
                    )
                    val rotMag = kotlin.math.sqrt(
                        rotation[0] * rotation[0] + rotation[1] * rotation[1] + rotation[2] * rotation[2]
                    )

                    debugTextView.text = """
                        LIVE SENSOR DEBUG
                        ────────────────────
                        Sensors:
                        Accelerometer: %s
                        Gyroscope: %s
                        Accel Sample Rate: %.1f Hz
                        Gyro Sample Rate: %.1f Hz

                        Acceleration:
                        X: %.2f  Y: %.2f  Z: %.2f
                        Magnitude: %.2f
                        Threshold: %.2f
                        
                        Rotation (Gyroscope):
                        X: %.2f  Y: %.2f  Z: %.2f
                        Magnitude: %.2f
                        Threshold: %.2f

                        Temporal Signature:
                        Window: %d ms
                        Confidence: %.2f
                        Threat Score: %.2f
                        Suppressed Spikes: %d
                        Decision: %s
                        
                        Risk Score: %.2f
                        Status: %s
                    """.trimIndent().format(
                        if (detector!!.accelerometerAvailable) "online" else "missing",
                        if (detector!!.gyroscopeAvailable) "online" else "missing",
                        detector!!.accelSampleRateHz,
                        detector!!.gyroSampleRateHz,
                        accel[0], accel[1], accel[2], accelMag,
                        detector!!.accelerationThreshold,
                        rotation[0], rotation[1], rotation[2], rotMag,
                        detector!!.rotationThreshold,
                        detector!!.temporalWindowMs,
                        detector!!.temporalConfidence,
                        detector!!.currentThreatScore,
                        detector!!.suppressedSpikeCount,
                        detector!!.latestDetectionExplanation,
                        detector!!.riskScore,
                        if (safeModeActive) "ARMED" else "DISARMED"
                    )

                    debugTextView.postDelayed(this, 200)
                }
            }
        }
        debugTextView.post(updateRunnable)
    }

    private fun startHealthGraphLoop() {
        healthGraphHandler.removeCallbacks(healthGraphRunnable)
        healthGraphHandler.post(healthGraphRunnable)
    }

    private fun stopHealthGraphLoop() {
        healthGraphHandler.removeCallbacks(healthGraphRunnable)
    }

    /**
     * Trigger theft alert - navigate to AlertActivity
     */
    private fun triggerTheftAlert() {
        detector?.stopMonitoring()
        notificationManager.playTheftAlert()
        
        val intent = Intent(this, AlertActivity::class.java).apply {
            putExtra("acceleration_x", detector?.currentAcceleration?.get(0) ?: 0f)
            putExtra("acceleration_y", detector?.currentAcceleration?.get(1) ?: 0f)
            putExtra("acceleration_z", detector?.currentAcceleration?.get(2) ?: 0f)
            putExtra("rotation_x", detector?.currentRotation?.get(0) ?: 0f)
            putExtra("rotation_y", detector?.currentRotation?.get(1) ?: 0f)
            putExtra("rotation_z", detector?.currentRotation?.get(2) ?: 0f)
            putExtra("risk_score", detector?.currentThreatScore ?: (detector?.riskScore ?: 0.5f))
            putExtra("temporal_confidence", detector?.temporalConfidence ?: 0f)
            putExtra("temporal_explanation", detector?.latestDetectionExplanation ?: "")
        }
        startActivity(intent)
    }

    private fun runRealisticTheftDrill() {
        theftDrillButton.isEnabled = false
        statusSubTextView.text = getString(R.string.drill_phase_1)
        notificationManager.playVibration(NotificationManager.AlertPattern.URGENT)

        uiHandler.postDelayed({
            statusSubTextView.text = getString(R.string.drill_phase_2)
        }, 900)

        uiHandler.postDelayed({
            statusSubTextView.text = getString(R.string.drill_phase_3)
        }, 1700)

        uiHandler.postDelayed({
            val intent = Intent(this, AlertActivity::class.java).apply {
                putExtra("acceleration_x", 19.7f)
                putExtra("acceleration_y", -14.2f)
                putExtra("acceleration_z", 24.8f)
                putExtra("rotation_x", 3.4f)
                putExtra("rotation_y", 4.1f)
                putExtra("rotation_z", 5.6f)
                putExtra("risk_score", 0.98f)
                putExtra("temporal_confidence", 0.96f)
                putExtra(
                    "temporal_explanation",
                    "Simulated temporal theft signature generated for drill mode"
                )
            }
            startActivity(intent)
            theftDrillButton.isEnabled = true
        }, 2500)
    }

    private fun applySensitivityFromSettings() {
        val preferences = getSharedPreferences(AlertPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val sensitivity = preferences.getInt("sensitivity", 50).coerceIn(0, 100)
        val inverse = (100 - sensitivity) / 100f

        val accelThreshold = 10f + (inverse * 25f)
        val rotationThreshold = 1.2f + (inverse * 3.0f)
        detector?.updateSensitivity(accelThreshold, rotationThreshold)
    }

    private fun requestLocationPermissionsIfMissing() {
        val fineGranted = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                1201
            )
        }
    }

    private fun requestNotificationPermissionIfMissing() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }

        val granted = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                1301
            )
        }
    }

    private fun setupHealthCharts() {
        configureChart(accelerometerChart, axisMin = -35f, axisMax = 35f)
        configureChart(gyroscopeChart, axisMin = -10f, axisMax = 10f)
        configureChart(batteryChart, axisMin = 0f, axisMax = 100f)
        configureChart(networkChart, axisMin = 0f, axisMax = 100f)

        accelXSet = createDataSet("Accel X", ContextCompat.getColor(this, R.color.oneui_primary))
        accelYSet = createDataSet("Accel Y", ContextCompat.getColor(this, R.color.oneui_alert))
        accelZSet = createDataSet("Accel Z", ContextCompat.getColor(this, R.color.oneui_secondary))

        gyroXSet = createDataSet("Gyro X", ContextCompat.getColor(this, R.color.oneui_primary_dark))
        gyroYSet = createDataSet("Gyro Y", ContextCompat.getColor(this, R.color.oneui_error))
        gyroZSet = createDataSet("Gyro Z", ContextCompat.getColor(this, R.color.oneui_success))

        batterySet = createDataSet(
            "Battery",
            ContextCompat.getColor(this, R.color.oneui_success),
            drawFilled = true
        )
        wifiSet = createDataSet(
            "Wi-Fi",
            ContextCompat.getColor(this, R.color.oneui_primary_dark),
            drawFilled = true
        )
        internetSet = createDataSet(
            "Internet",
            ContextCompat.getColor(this, R.color.oneui_error),
            drawFilled = true
        )

        accelerometerChart.data = LineData(accelXSet, accelYSet, accelZSet)
        gyroscopeChart.data = LineData(gyroXSet, gyroYSet, gyroZSet)
        batteryChart.data = LineData(batterySet)
        networkChart.data = LineData(wifiSet, internetSet)
    }

    private fun configureChart(chart: LineChart, axisMin: Float, axisMax: Float) {
        chart.description.isEnabled = false
        chart.setNoDataText("")
        chart.setTouchEnabled(false)
        chart.setPinchZoom(false)
        chart.setScaleEnabled(false)
        chart.setDrawGridBackground(false)
        chart.setViewPortOffsets(40f, 14f, 14f, 26f)
        chart.legend.isEnabled = true
        chart.legend.textColor = ContextCompat.getColor(this, R.color.oneui_text_secondary)
        chart.legend.textSize = 10f
        chart.legend.isWordWrapEnabled = true

        chart.xAxis.apply {
            position = XAxis.XAxisPosition.BOTTOM
            setDrawGridLines(false)
            textColor = ContextCompat.getColor(this@MainActivity, R.color.oneui_text_tertiary)
            setDrawAxisLine(false)
        }

        chart.axisLeft.apply {
            axisMinimum = axisMin
            this.axisMaximum = axisMax
            textColor = ContextCompat.getColor(this@MainActivity, R.color.oneui_text_tertiary)
            gridColor = ContextCompat.getColor(this@MainActivity, R.color.oneui_divider)
        }

        chart.axisRight.isEnabled = false
    }

    private fun createDataSet(label: String, color: Int, drawFilled: Boolean = false): LineDataSet {
        return LineDataSet(mutableListOf(), label).apply {
            this.color = color
            lineWidth = 2f
            setDrawCircles(false)
            setDrawValues(false)
            mode = LineDataSet.Mode.LINEAR
            setDrawFilled(drawFilled)
            fillColor = color
            fillAlpha = 26
            highLightColor = color
        }
    }

    private fun updateHealthCharts(acceleration: FloatArray, rotation: FloatArray) {
        val batteryPercent = readBatteryPercent()
        val wifiPercent = readWifiStrengthPercent()
        val internetPercent = readInternetStrengthPercent()

        batteryValueText.text = getString(R.string.main_battery_value_format, batteryPercent)
        wifiValueText.text = getString(R.string.main_wifi_value_format, wifiPercent)
        internetValueText.text = getString(R.string.main_internet_value_format, internetPercent)

        val x = chartPointX
        chartPointX += 1f

        addPointToChart(accelerometerChart, accelXSet, x, acceleration.getOrElse(0) { 0f }.coerceIn(-35f, 35f))
        addPointToChart(accelerometerChart, accelYSet, x, acceleration.getOrElse(1) { 0f }.coerceIn(-35f, 35f))
        addPointToChart(accelerometerChart, accelZSet, x, acceleration.getOrElse(2) { 0f }.coerceIn(-35f, 35f))

        addPointToChart(gyroscopeChart, gyroXSet, x, rotation.getOrElse(0) { 0f }.coerceIn(-10f, 10f))
        addPointToChart(gyroscopeChart, gyroYSet, x, rotation.getOrElse(1) { 0f }.coerceIn(-10f, 10f))
        addPointToChart(gyroscopeChart, gyroZSet, x, rotation.getOrElse(2) { 0f }.coerceIn(-10f, 10f))

        addPointToChart(batteryChart, batterySet, x, batteryPercent.toFloat().coerceIn(0f, 100f))

        addPointToChart(networkChart, wifiSet, x, wifiPercent.toFloat().coerceIn(0f, 100f))
        addPointToChart(networkChart, internetSet, x, internetPercent.toFloat().coerceIn(0f, 100f))
    }

    private fun addPointToChart(chart: LineChart, set: LineDataSet, x: Float, y: Float) {
        set.addEntry(Entry(x, y))
        while (set.entryCount > maxGraphPoints) {
            set.values.removeAt(0)
        }

        chart.data.notifyDataChanged()
        chart.notifyDataSetChanged()
        chart.setVisibleXRangeMaximum(maxGraphPoints.toFloat())
        chart.moveViewToX(x)
    }

    private fun readBatteryPercent(): Int {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level < 0 || scale <= 0) {
            return 0
        }
        return ((level * 100f) / scale).toInt().coerceIn(0, 100)
    }

    private fun readWifiStrengthPercent(): Int {
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val rssi = wifiManager.connectionInfo?.rssi ?: -127
        if (rssi <= -127 || rssi >= 0) {
            return 0
        }
        @Suppress("DEPRECATION")
        return WifiManager.calculateSignalLevel(rssi, 101).coerceIn(0, 100)
    }

    private fun readInternetStrengthPercent(): Int {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
            ?: return 0

        val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        if (!validated) {
            return 5
        }

        val down = capabilities.linkDownstreamBandwidthKbps.coerceAtLeast(0)
        return when {
            down >= 100_000 -> 100
            down >= 50_000 -> 90
            down >= 20_000 -> 78
            down >= 5_000 -> 62
            down >= 1_000 -> 45
            else -> 25
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        detector?.stopMonitoring()
        stopCommunityRiskChecks()
        stopHealthGraphLoop()
        unregisterReceiver(snatchReceiver)
    }
}

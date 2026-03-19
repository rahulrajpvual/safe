package com.safepocket

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

/**
 * AlertActivity: Theft alert screen
 * Full-screen alert with alarm sound and vibration
 * Shows when theft is detected
 */
class AlertActivity : AppCompatActivity() {

    private lateinit var alertTitleTextView: TextView
    private lateinit var alertMessageTextView: TextView
    private lateinit var deliveryStatusTextView: TextView
    private lateinit var lockIconImageView: ImageView
    private lateinit var viewReportButton: Button
    private lateinit var dismissButton: Button
    private lateinit var notificationManager: NotificationManager
    private lateinit var emergencyAlertSender: EmergencyAlertSender
    private lateinit var commanderSecurityAgent: CommanderSecurityAgent
    private lateinit var communityAlertAgent: CommunityAlertAgent
    
    private var acceleration = floatArrayOf(0f, 0f, 0f)
    private var rotation = floatArrayOf(0f, 0f, 0f)
    private var riskScore = 0.5f
    private var temporalConfidence = 0f
    private var temporalExplanation = ""
    private var detectedLocation: Location? = null
    private var alertDispatchStarted = false
    private var liveTrackingActive = false
    private var liveUpdateIndex = 0
    private var previousTrackedLocation: Location? = null
    private var currentAccessCode: String = ""
    private var commanderSummary: String = ""
    private var aiIncidentSummary: String = ""
    private val liveUpdateHandler = Handler(Looper.getMainLooper())
    private lateinit var incidentReport: IncidentReport

    private val liveUpdateRunnable: Runnable = object : Runnable {
        override fun run() {
            val selfRunnable = this
            if (!liveTrackingActive) {
                return
            }

            emergencyAlertSender.hasStopCommandFromTrustedContacts { shouldStop ->
                if (shouldStop) {
                    stopLiveTracking()
                    deliveryStatusTextView.text = getString(R.string.alert_live_updates_stopped)
                    return@hasStopCommandFromTrustedContacts
                }

                fetchCurrentLocationOnce { currentLocation: Location? ->
                    val locationForUpdate = currentLocation ?: detectedLocation
                    if (locationForUpdate != null) {
                        detectedLocation = locationForUpdate
                        incidentReport = incidentReport.copy(location = formatLocation(locationForUpdate))
                    }

                    liveUpdateIndex += 1
                    emergencyAlertSender.sendLiveTrackingUpdate(
                        report = incidentReport,
                        location = locationForUpdate,
                        previousLocation = previousTrackedLocation,
                        accessCode = currentAccessCode,
                        updateSequence = liveUpdateIndex
                    ) { status ->
                        deliveryStatusTextView.text = "${getString(R.string.alert_live_updates_running)} | $status"
                        previousTrackedLocation = locationForUpdate
                        if (liveTrackingActive) {
                            liveUpdateHandler.postDelayed(selfRunnable, 30_000)
                        }
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguageManager.applySavedLanguage(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_alert)

        // Make status bar red for full alert
        window.statusBarColor = ContextCompat.getColor(this, R.color.oneui_error_dark)

        // Get data from intent
        acceleration[0] = intent.getFloatExtra("acceleration_x", 0f)
        acceleration[1] = intent.getFloatExtra("acceleration_y", 0f)
        acceleration[2] = intent.getFloatExtra("acceleration_z", 0f)
        rotation[0] = intent.getFloatExtra("rotation_x", 0f)
        rotation[1] = intent.getFloatExtra("rotation_y", 0f)
        rotation[2] = intent.getFloatExtra("rotation_z", 0f)
        riskScore = intent.getFloatExtra("risk_score", 0.5f)
        temporalConfidence = intent.getFloatExtra("temporal_confidence", 0f)
        temporalExplanation = intent.getStringExtra("temporal_explanation") ?: ""
        aiIncidentSummary = AiSafetyInterpreter.summarizeIncident(acceleration, rotation, riskScore)
        if (temporalConfidence > 0f) {
            aiIncidentSummary =
                "$aiIncidentSummary Temporal confidence ${"%.2f".format(temporalConfidence)}. $temporalExplanation"
        }

        // Initialize notification manager
        notificationManager = NotificationManager(this)

        // Initialize UI
        alertTitleTextView = findViewById(R.id.alertTitle)
        alertMessageTextView = findViewById(R.id.alertMessage)
        deliveryStatusTextView = findViewById(R.id.deliveryStatusText)
        lockIconImageView = findViewById(R.id.lockIcon)
        viewReportButton = findViewById(R.id.viewReportButton)
        dismissButton = findViewById(R.id.dismissButton)
        emergencyAlertSender = EmergencyAlertSender(this)
        commanderSecurityAgent = CommanderSecurityAgent(this)
        communityAlertAgent = CommunityAlertAgent(this)

        engageCommanderMode()

        detectedLocation = resolveBestLastKnownLocation()
        incidentReport = IncidentReport.create(
            acceleration = acceleration,
            rotation = rotation,
            riskScore = riskScore,
            location = formatLocation(detectedLocation)
        )

        resolveLiveLocationThenSendAlert()

        // Button handlers
        viewReportButton.setOnClickListener {
            navigateToReport()
        }

        dismissButton.setOnClickListener {
            stopLiveTracking()
            finish()
        }

        // Start alarm and vibration using NotificationManager
        notificationManager.playTheftAlert()

    }

    private fun engageCommanderMode() {
        val result = commanderSecurityAgent.execute(
            CommanderSecurityAgent.ScenarioInput(
                acceleration = acceleration,
                rotation = rotation,
                riskScore = riskScore,
                temporalConfidence = temporalConfidence,
                temporalExplanation = temporalExplanation
            )
        )

        commanderSummary = result.summary
        alertMessageTextView.text = "${getString(R.string.theft_detected_message)}\n\n${result.summary}\n\nAI interpretation: $aiIncidentSummary"
    }

    /**
     * Navigate to incident report
     */
    private fun navigateToReport() {
        notificationManager.stopAllAlerts()
        val intent = Intent(this, ReportActivity::class.java).apply {
            putExtra("report_timestamp", incidentReport.timestamp)
            putExtra("report_acceleration", incidentReport.accelerationData)
            putExtra("report_rotation", incidentReport.rotationData)
            putExtra("report_risk_score", incidentReport.riskScore)
            putExtra("report_ai_summary", aiIncidentSummary)
            putExtra("full_report", incidentReport.getFormattedReport())
        }
        startActivity(intent)
    }

    private fun sendTrustedContactAlert() {
        if (alertDispatchStarted) {
            return
        }
        alertDispatchStarted = true

        val accessCode = resolveOrCreateAccessCode()
        currentAccessCode = accessCode
        deliveryStatusTextView.text = getString(R.string.alert_delivery_sending)

        emergencyAlertSender.sendTheftAlert(
            report = incidentReport,
            location = detectedLocation,
            accessCode = accessCode
        ) { status ->
            deliveryStatusTextView.text = getString(
                R.string.alert_delivery_status_with_code,
                status,
                accessCode
            )
            startLiveTracking()
        }

        detectedLocation?.let { currentLocation ->
            communityAlertAgent.publishSnatchIncident(currentLocation, riskScore) {
                // Best-effort community broadcast; no UI interruption required.
            }
        }
    }

    private fun startLiveTracking() {
        if (liveTrackingActive) {
            return
        }
        liveTrackingActive = true
        previousTrackedLocation = detectedLocation
        deliveryStatusTextView.text = getString(R.string.alert_live_updates_started)
        liveUpdateHandler.postDelayed(liveUpdateRunnable, 30_000)
    }

    private fun stopLiveTracking() {
        liveTrackingActive = false
        liveUpdateHandler.removeCallbacks(liveUpdateRunnable)
    }

    private fun resolveLiveLocationThenSendAlert() {
        deliveryStatusTextView.text = getString(R.string.alert_location_fetching)

        val hasFinePermission = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarsePermission = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFinePermission && !hasCoarsePermission) {
            sendTrustedContactAlert()
            return
        }

        val timeoutHandler = Handler(Looper.getMainLooper())
        val cancellationTokenSource = CancellationTokenSource()

        timeoutHandler.postDelayed({
            if (!alertDispatchStarted) {
                cancellationTokenSource.cancel()
                sendTrustedContactAlert()
            }
        }, 3500)

        val priority = if (hasFinePermission) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        LocationServices.getFusedLocationProviderClient(this)
            .getCurrentLocation(priority, cancellationTokenSource.token)
            .addOnSuccessListener { currentLocation ->
                if (currentLocation != null) {
                    detectedLocation = currentLocation
                    incidentReport = incidentReport.copy(location = formatLocation(currentLocation))
                }
                if (!alertDispatchStarted) {
                    sendTrustedContactAlert()
                }
            }
            .addOnFailureListener {
                if (!alertDispatchStarted) {
                    sendTrustedContactAlert()
                }
            }
    }

    private fun resolveOrCreateAccessCode(): String {
        val prefs = getSharedPreferences(AlertPreferences.PREFS_NAME, MODE_PRIVATE)
        val saved = prefs.getString(AlertPreferences.KEY_ACCESS_CODE, "") ?: ""
        val validSaved = AlertPreferences.normalizeAccessCode(saved)
        if (validSaved != null) {
            return validSaved
        }

        val generated = AlertPreferences.generateAccessCode()
        prefs.edit().putString(AlertPreferences.KEY_ACCESS_CODE, generated).apply()
        return generated
    }

    private fun resolveBestLastKnownLocation(): Location? {
        val hasFinePermission = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarsePermission = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFinePermission && !hasCoarsePermission) {
            return null
        }

        val locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        val candidates = mutableListOf<Location>()
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )

        providers.forEach { provider ->
            try {
                val location = locationManager.getLastKnownLocation(provider)
                if (location != null) {
                    candidates.add(location)
                }
            } catch (_: Exception) {
                // Ignore provider errors and continue with other providers.
            }
        }

        return candidates.maxByOrNull { it.time }
    }

    private fun fetchCurrentLocationOnce(onResult: (Location?) -> Unit) {
        val hasFinePermission = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarsePermission = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFinePermission && !hasCoarsePermission) {
            onResult(resolveBestLastKnownLocation())
            return
        }

        val priority = if (hasFinePermission) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        val cancellationToken = CancellationTokenSource()
        LocationServices.getFusedLocationProviderClient(this)
            .getCurrentLocation(priority, cancellationToken.token)
            .addOnSuccessListener { onResult(it ?: resolveBestLastKnownLocation()) }
            .addOnFailureListener { onResult(resolveBestLastKnownLocation()) }
    }

    private fun formatLocation(location: Location?): String {
        return if (location == null) {
            "Unavailable"
        } else {
            "Lat: %.6f, Lng: %.6f".format(location.latitude, location.longitude)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopLiveTracking()
        notificationManager.stopAllAlerts()
    }
}

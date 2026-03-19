package com.safepocket

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.bottomnavigation.BottomNavigationView

/**
 * ReportActivity: Incident report screen
 * Shows incident details and allows sharing
 */
class ReportActivity : AppCompatActivity() {

    private lateinit var titleTextView: TextView
    private lateinit var aiSummaryTextView: TextView
    private lateinit var reportTextView: TextView
    private lateinit var copyButton: Button
    private lateinit var shareButton: Button
    private lateinit var homeButton: Button
    private lateinit var emergencyContactButton: Button
    private lateinit var bottomNavigation: BottomNavigationView
    private lateinit var emergencyAlertSender: EmergencyAlertSender
    
    private var fullReport = ""
    private var reportTimestamp = "Unknown"
    private var reportAcceleration = "N/A"
    private var reportRotation = "N/A"
    private var reportRiskScore = 0.5f
    private var aiSummary = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguageManager.applySavedLanguage(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_report)

        // Keep report screen in One UI neutral surface tone
        window.statusBarColor = ContextCompat.getColor(this, R.color.oneui_bg_primary)

        // Initialize UI
        titleTextView = findViewById(R.id.reportTitle)
        aiSummaryTextView = findViewById(R.id.aiSummaryText)
        reportTextView = findViewById(R.id.reportContent)
        copyButton = findViewById(R.id.copyButton)
        shareButton = findViewById(R.id.shareButton)
        homeButton = findViewById(R.id.homeButton)
        emergencyContactButton = findViewById(R.id.emergencyContactButton)
        bottomNavigation = findViewById(R.id.bottomNavigation)
        emergencyAlertSender = EmergencyAlertSender(this)
        setupBottomNavigation()

        // Get data from intent
        fullReport = intent.getStringExtra("full_report") ?: "No report data"
        
        reportTimestamp = intent.getStringExtra("report_timestamp") ?: "Unknown"
        reportAcceleration = intent.getStringExtra("report_acceleration") ?: "N/A"
        reportRotation = intent.getStringExtra("report_rotation") ?: "N/A"
        reportRiskScore = intent.getFloatExtra("report_risk_score", 0.5f)
        aiSummary = intent.getStringExtra("report_ai_summary")
            ?: AiSafetyInterpreter.summarizeIncident(
                parseVector(reportAcceleration),
                parseVector(reportRotation),
                reportRiskScore
            )

        aiSummaryTextView.text = aiSummary

        if (!fullReport.contains("AI Summary:")) {
            fullReport = "$fullReport\n\nAI Summary:\n$aiSummary"
        }

        // Display report
        reportTextView.text = fullReport

        // Button handlers
        copyButton.setOnClickListener {
            copyToClipboard()
        }

        shareButton.setOnClickListener {
            shareReport()
        }

        homeButton.setOnClickListener {
            goHome()
        }

        emergencyContactButton.setOnClickListener {
            notifyEmergencyContact()
        }
    }

    override fun onResume() {
        super.onResume()
        bottomNavigation.selectedItemId = R.id.nav_settings
    }

    /**
     * Copy report to clipboard
     */
    private fun copyToClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(getString(R.string.report_clipboard_label), fullReport)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(this, getString(R.string.report_copied), Toast.LENGTH_SHORT).show()
    }

    /**
     * Share report via system share dialog
     */
    private fun shareReport() {
        val shareIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, fullReport)
            type = "text/plain"
        }
        startActivity(Intent.createChooser(shareIntent, getString(R.string.report_share_chooser)))
    }

    /**
     * Return to home screen
     */
    private fun goHome() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
        finish()
    }

    /**
     * Send emergency alert to trusted contacts using Twilio configuration.
     */
    private fun notifyEmergencyContact() {
        val reportForResend = IncidentReport(
            timestamp = reportTimestamp,
            location = "Unavailable",
            accelerationData = reportAcceleration,
            rotationData = reportRotation,
            riskScore = reportRiskScore
        )

        val prefs = getSharedPreferences(AlertPreferences.PREFS_NAME, MODE_PRIVATE)
        val existingCode = prefs.getString(AlertPreferences.KEY_ACCESS_CODE, "") ?: ""
        val accessCode = AlertPreferences.normalizeAccessCode(existingCode)
            ?: AlertPreferences.generateAccessCode().also {
                prefs.edit().putString(AlertPreferences.KEY_ACCESS_CODE, it).apply()
            }

        emergencyAlertSender.sendTheftAlert(reportForResend, null, accessCode) { status ->
            Toast.makeText(this, status, Toast.LENGTH_LONG).show()
        }
    }

    private fun setupBottomNavigation() {
        bottomNavigation.setOnItemSelectedListener { menuItem ->
            when (menuItem.itemId) {
                R.id.nav_home -> {
                    startActivity(Intent(this, MainActivity::class.java))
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
    }

    private fun parseVector(raw: String): FloatArray {
        val matches = Regex("-?\\d+(?:\\.\\d+)?").findAll(raw).toList()
        val values = matches.mapNotNull { it.value.toFloatOrNull() }
        return floatArrayOf(
            values.getOrElse(0) { 0f },
            values.getOrElse(1) { 0f },
            values.getOrElse(2) { 0f }
        )
    }
}

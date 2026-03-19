package com.safepocket

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import java.util.Locale

/**
 * SettingsActivity: App preferences and configuration
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var preferences: SharedPreferences
    private lateinit var vibrationSwitch: SwitchCompat
    private lateinit var soundSwitch: SwitchCompat
    private lateinit var sensitivitySlider: SeekBar
    private lateinit var sensitivityLabel: TextView
    private lateinit var mapSwitch: SwitchCompat
    private lateinit var notificationsSwitch: SwitchCompat
    private lateinit var languageSpinner: Spinner
    private lateinit var applyLanguageButton: Button
    private lateinit var editContactsButton: Button
    private lateinit var contact1NameInput: EditText
    private lateinit var contact1RelationSpinner: Spinner
    private lateinit var contact1NumberInput: EditText
    private lateinit var contact2NameInput: EditText
    private lateinit var contact2RelationSpinner: Spinner
    private lateinit var contact2NumberInput: EditText
    private lateinit var friendCodeInput: EditText
    private lateinit var saveEmergencyConfigButton: Button
    private lateinit var generateCodeButton: Button
    private lateinit var openReportsButton: Button
    private lateinit var logoutButton: Button
    private lateinit var helplineCountryText: TextView
    private lateinit var helplineNumbersText: TextView
    private lateinit var dialHelplineButton: Button
    private lateinit var bottomNavigation: BottomNavigationView

    private var emergencyDialNumber: String = "112"
    private var contactsEditable = false

    private val relationOptions by lazy {
        listOf(
            RelationOption("friend", getString(R.string.relation_friend)),
            RelationOption("son", getString(R.string.relation_son)),
            RelationOption("daughter", getString(R.string.relation_daughter)),
            RelationOption("brother", getString(R.string.relation_brother)),
            RelationOption("sister", getString(R.string.relation_sister)),
            RelationOption("parent", getString(R.string.relation_parent)),
            RelationOption("spouse", getString(R.string.relation_spouse))
        )
    }

    private data class RelationOption(val key: String, val label: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguageManager.applySavedLanguage(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        preferences = getSharedPreferences(AlertPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        
        // Initialize UI elements
        vibrationSwitch = findViewById(R.id.vibrationSwitch)
        soundSwitch = findViewById(R.id.soundSwitch)
        sensitivitySlider = findViewById(R.id.sensitivitySlider)
        sensitivityLabel = findViewById(R.id.sensitivityLabel)
        mapSwitch = findViewById(R.id.mapCheckbox)
        notificationsSwitch = findViewById(R.id.notificationsCheckbox)
        languageSpinner = findViewById(R.id.languageSpinner)
        applyLanguageButton = findViewById(R.id.applyLanguageButton)
        editContactsButton = findViewById(R.id.editContactsButton)
        contact1NameInput = findViewById(R.id.contact1NameInput)
        contact1RelationSpinner = findViewById(R.id.contact1RelationSpinner)
        contact1NumberInput = findViewById(R.id.contact1NumberInput)
        contact2NameInput = findViewById(R.id.contact2NameInput)
        contact2RelationSpinner = findViewById(R.id.contact2RelationSpinner)
        contact2NumberInput = findViewById(R.id.contact2NumberInput)
        friendCodeInput = findViewById(R.id.friendCodeInput)
        saveEmergencyConfigButton = findViewById(R.id.saveEmergencyConfigButton)
        generateCodeButton = findViewById(R.id.generateCodeButton)
        openReportsButton = findViewById(R.id.openReportsButton)
        logoutButton = findViewById(R.id.logoutButton)
        helplineCountryText = findViewById(R.id.helplineCountryText)
        helplineNumbersText = findViewById(R.id.helplineNumbersText)
        dialHelplineButton = findViewById(R.id.dialHelplineButton)
        bottomNavigation = findViewById(R.id.bottomNavigation)

        setupLanguageOptions()
        loadSettings()
        setupEmergencyHelplineUi()
        setupListeners()
        setupBottomNavigation()
    }

    override fun onResume() {
        super.onResume()
        bottomNavigation.selectedItemId = R.id.nav_settings
    }

    private fun loadSettings() {
        val vibrationEnabled = preferences.getBoolean("vibration_enabled", true)
        val soundEnabled = preferences.getBoolean("sound_enabled", true)
        val sensitivity = preferences.getInt("sensitivity", 50)
        val mapEnabled = preferences.getBoolean("map_enabled", true)
        val notificationsEnabled = preferences.getBoolean("notifications_enabled", true)

        val savedContacts = AlertPreferences.parseContactNumbers(
            preferences.getString(AlertPreferences.KEY_CONTACTS, "") ?: ""
        )

        val contact1Name = preferences.getString(
            AlertPreferences.KEY_CONTACT1_NAME,
            preferences.getString(AlertPreferences.KEY_OWNER_NAME, "")
        ) ?: ""
        val contact1Relation = preferences.getString(
            AlertPreferences.KEY_CONTACT1_RELATION,
            preferences.getString(AlertPreferences.KEY_RELATION, "friend")
        ) ?: "friend"
        val contact1Number = preferences.getString(
            AlertPreferences.KEY_CONTACT1_NUMBER,
            savedContacts.getOrNull(0) ?: ""
        ) ?: ""

        val contact2Name = preferences.getString(AlertPreferences.KEY_CONTACT2_NAME, "") ?: ""
        val contact2Relation = preferences.getString(AlertPreferences.KEY_CONTACT2_RELATION, "friend") ?: "friend"
        val contact2Number = preferences.getString(
            AlertPreferences.KEY_CONTACT2_NUMBER,
            savedContacts.getOrNull(1) ?: ""
        ) ?: ""

        val friendCode = preferences.getString(AlertPreferences.KEY_ACCESS_CODE, "") ?: ""

        vibrationSwitch.isChecked = vibrationEnabled
        soundSwitch.isChecked = soundEnabled
        sensitivitySlider.progress = sensitivity
        sensitivityLabel.text = "$sensitivity%"
        mapSwitch.isChecked = mapEnabled
        notificationsSwitch.isChecked = notificationsEnabled

        contact1NameInput.setText(contact1Name)
        contact1NumberInput.setText(contact1Number)
        val relation1Index = relationOptions.indexOfFirst { it.key == contact1Relation }.coerceAtLeast(0)
        contact1RelationSpinner.setSelection(relation1Index, false)

        contact2NameInput.setText(contact2Name)
        contact2NumberInput.setText(contact2Number)
        val relation2Index = relationOptions.indexOfFirst { it.key == contact2Relation }.coerceAtLeast(0)
        contact2RelationSpinner.setSelection(relation2Index, false)

        friendCodeInput.setText(friendCode)
        languageSpinner.setSelection(AppLanguageManager.selectedIndex(this), false)
        setContactsEditingEnabled(false)
    }

    private fun setupListeners() {
        vibrationSwitch.setOnCheckedChangeListener { _, isChecked ->
            preferences.edit().putBoolean("vibration_enabled", isChecked).apply()
            Toast.makeText(
                this,
                if (isChecked) getString(R.string.settings_vibration_enabled) else getString(R.string.settings_vibration_disabled),
                Toast.LENGTH_SHORT
            ).show()
        }

        soundSwitch.setOnCheckedChangeListener { _, isChecked ->
            preferences.edit().putBoolean("sound_enabled", isChecked).apply()
            Toast.makeText(
                this,
                if (isChecked) getString(R.string.settings_sound_enabled) else getString(R.string.settings_sound_disabled),
                Toast.LENGTH_SHORT
            ).show()
        }

        sensitivitySlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                sensitivityLabel.text = "$progress%"
                preferences.edit().putInt("sensitivity", progress).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        mapSwitch.setOnCheckedChangeListener { _, isChecked ->
            preferences.edit().putBoolean("map_enabled", isChecked).apply()
        }

        notificationsSwitch.setOnCheckedChangeListener { _, isChecked ->
            preferences.edit().putBoolean("notifications_enabled", isChecked).apply()
        }

        applyLanguageButton.setOnClickListener {
            val selected = AppLanguageManager.options[languageSpinner.selectedItemPosition]
            AppLanguageManager.updateLanguage(this, selected.tag)
            Toast.makeText(
                this,
                getString(R.string.settings_language_updated, selected.label),
                Toast.LENGTH_SHORT
            ).show()
            recreate()
        }

        generateCodeButton.setOnClickListener {
            friendCodeInput.setText(AlertPreferences.generateAccessCode())
        }

        editContactsButton.setOnClickListener {
            setContactsEditingEnabled(!contactsEditable)
        }

        saveEmergencyConfigButton.setOnClickListener {
            saveEmergencyConfig()
        }

        openReportsButton.setOnClickListener {
            startActivity(Intent(this, ReportActivity::class.java))
        }

        dialHelplineButton.setOnClickListener {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$emergencyDialNumber")))
        }

        logoutButton.setOnClickListener {
            SupabaseAuthManager.clearSession(this)
            Toast.makeText(this, getString(R.string.logout_success), Toast.LENGTH_SHORT).show()
            val intent = Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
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
                R.id.nav_settings -> true
                else -> false
            }
        }
    }

    private fun saveSettings() {
        preferences.edit().apply {
            putBoolean("vibration_enabled", vibrationSwitch.isChecked)
            putBoolean("sound_enabled", soundSwitch.isChecked)
            putInt("sensitivity", sensitivitySlider.progress)
            putBoolean("map_enabled", mapSwitch.isChecked)
            putBoolean("notifications_enabled", notificationsSwitch.isChecked)
        }.apply()
    }

    private fun saveEmergencyConfig() {
        val countryIso = Locale.getDefault().country
        val contact1Name = contact1NameInput.text.toString().trim()
        val contact1Relation = relationOptions[contact1RelationSpinner.selectedItemPosition].key
        val contact1Raw = contact1NumberInput.text.toString()
        val contact1Number = AlertPreferences.normalizeToE164(contact1Raw, countryIso)

        val contact2Name = contact2NameInput.text.toString().trim()
        val contact2Relation = relationOptions[contact2RelationSpinner.selectedItemPosition].key
        val contact2Raw = contact2NumberInput.text.toString()
        val contact2Number = AlertPreferences.normalizeToE164(contact2Raw, countryIso)

        val validatedCode = AlertPreferences.normalizeAccessCode(friendCodeInput.text.toString())

        if (validatedCode == null) {
            Toast.makeText(this, getString(R.string.settings_access_code_error), Toast.LENGTH_LONG).show()
            return
        }

        val invalidContact1 = contact1Raw.isNotBlank() && contact1Number == null
        val invalidContact2 = contact2Raw.isNotBlank() && contact2Number == null
        if (invalidContact1 || invalidContact2) {
            Toast.makeText(this, getString(R.string.settings_contacts_invalid), Toast.LENGTH_LONG).show()
            return
        }

        val contacts = listOfNotNull(contact1Number, contact2Number).filter { it.isNotBlank() }
        if (contacts.isEmpty()) {
            Toast.makeText(this, getString(R.string.settings_contacts_required), Toast.LENGTH_LONG).show()
            return
        }

        preferences.edit().apply {
            putString(AlertPreferences.KEY_OWNER_NAME, contact1Name)
            putString(AlertPreferences.KEY_RELATION, contact1Relation)
            putString(AlertPreferences.KEY_CONTACTS, contacts.joinToString(","))

            putString(AlertPreferences.KEY_CONTACT1_NAME, contact1Name)
            putString(AlertPreferences.KEY_CONTACT1_RELATION, contact1Relation)
            putString(AlertPreferences.KEY_CONTACT1_NUMBER, contact1Number ?: "")
            putString(AlertPreferences.KEY_CONTACT2_NAME, contact2Name)
            putString(AlertPreferences.KEY_CONTACT2_RELATION, contact2Relation)
            putString(AlertPreferences.KEY_CONTACT2_NUMBER, contact2Number ?: "")

            putString(AlertPreferences.KEY_ACCESS_CODE, validatedCode)
        }.apply()

        setContactsEditingEnabled(false)
        Toast.makeText(this, getString(R.string.settings_saved), Toast.LENGTH_SHORT).show()
    }

    private fun setupLanguageOptions() {
        val labels = AppLanguageManager.options.map { it.label }
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            labels
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        languageSpinner.adapter = adapter

        val relationAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            relationOptions.map { it.label }
        )
        relationAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        contact1RelationSpinner.adapter = relationAdapter
        contact2RelationSpinner.adapter = relationAdapter
    }

    private fun setContactsEditingEnabled(enabled: Boolean) {
        contactsEditable = enabled

        contact1NameInput.isEnabled = enabled
        contact1RelationSpinner.isEnabled = enabled
        contact1NumberInput.isEnabled = enabled

        contact2NameInput.isEnabled = enabled
        contact2RelationSpinner.isEnabled = enabled
        contact2NumberInput.isEnabled = enabled

        friendCodeInput.isEnabled = enabled
        generateCodeButton.isEnabled = enabled

        editContactsButton.text = if (enabled) {
            getString(R.string.settings_lock_contacts)
        } else {
            getString(R.string.settings_edit_contacts)
        }
    }

    private fun setupEmergencyHelplineUi() {
        val countryIso = resolveCountryIso()
        val (countryName, numbers, dialPrimary) = helplineForCountry(countryIso)
        emergencyDialNumber = dialPrimary

        helplineCountryText.text = "Country: $countryName"
        helplineNumbersText.text = "Numbers: $numbers"
    }

    private fun resolveCountryIso(): String {
        val fineGranted = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fineGranted || coarseGranted) {
            try {
                val locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
                val providers = listOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER
                )

                val best = providers
                    .mapNotNull { provider -> runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull() }
                    .maxByOrNull { it.time }

                if (best != null) {
                    val geocoder = Geocoder(this, Locale.getDefault())
                    val addresses = geocoder.getFromLocation(best.latitude, best.longitude, 1)
                    val iso = addresses?.firstOrNull()?.countryCode
                    if (!iso.isNullOrBlank()) {
                        return iso.uppercase(Locale.US)
                    }
                }
            } catch (_: Exception) {
                // Fall back to locale below.
            }
        }

        return Locale.getDefault().country.uppercase(Locale.US)
    }

    private fun helplineForCountry(countryIso: String): Triple<String, String, String> {
        return when (countryIso) {
            "GB" -> Triple("United Kingdom", "999 / 112", "999")
            "US" -> Triple("United States", "911", "911")
            "CA" -> Triple("Canada", "911", "911")
            "IN" -> Triple("India", "112", "112")
            "AU" -> Triple("Australia", "000 / 112", "000")
            "NZ" -> Triple("New Zealand", "111", "111")
            "DE" -> Triple("Germany", "112 / 110", "112")
            "FR" -> Triple("France", "112 / 17", "112")
            "ES" -> Triple("Spain", "112", "112")
            "IT" -> Triple("Italy", "112", "112")
            "IE" -> Triple("Ireland", "112 / 999", "112")
            else -> Triple("$countryIso (default)", "112", "112")
        }
    }
}

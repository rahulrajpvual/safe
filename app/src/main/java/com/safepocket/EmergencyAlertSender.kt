package com.safepocket

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Geocoder
import android.location.Location
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Sends theft alerts to trusted contacts via Twilio REST API.
 */
class EmergencyAlertSender(private val context: Context) {

    private val prefs = context.getSharedPreferences(AlertPreferences.PREFS_NAME, Context.MODE_PRIVATE)
    private val client = OkHttpClient()
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val appContext = context.applicationContext

    private val estimatedDailyCapMb = 2048L
    private val trafficDayKey = "traffic_day"
    private val trafficBaseBytesKey = "traffic_base_bytes"
    private val lastSpeedKey = "ben_last_speed_mps"
    private val burstCountKey = "ben_burst_count"
    private val burstWindowStartKey = "ben_burst_window_start"
    private val staticAnchorLatKey = "ben_static_anchor_lat"
    private val staticAnchorLngKey = "ben_static_anchor_lng"
    private val staticAnchorTimeKey = "ben_static_anchor_time"
    private val hasStaticAnchorKey = "ben_has_static_anchor"
    private val lastBatteryPercentKey = "ben_last_battery_pct"
    private val lastBatteryCheckMsKey = "ben_last_battery_ms"
    private val lastNetworkOnlineKey = "ben_last_network_online"
    private val lastNetworkCellularKey = "ben_last_network_cellular"
    private val lastNetworkChangeMsKey = "ben_last_network_change_ms"

    fun sendTheftAlert(
        report: IncidentReport,
        location: Location?,
        accessCode: String,
        onComplete: (String) -> Unit
    ) {
        val relation = prefs.getString(AlertPreferences.KEY_RELATION, "friend") ?: "friend"
        sendBenIntelligentMessage(
            report = report,
            location = location,
            previousLocation = null,
            accessCode = accessCode,
            relation = relation,
            updateSequence = 0,
            isLiveUpdate = false,
            onComplete = onComplete
        )
    }

    fun sendLiveTrackingUpdate(
        report: IncidentReport,
        location: Location?,
        previousLocation: Location?,
        accessCode: String,
        updateSequence: Int,
        onComplete: (String) -> Unit
    ) {
        val relation = prefs.getString(AlertPreferences.KEY_RELATION, "friend") ?: "friend"
        sendBenIntelligentMessage(
            report = report,
            location = location,
            previousLocation = previousLocation,
            accessCode = accessCode,
            relation = relation,
            updateSequence = updateSequence,
            isLiveUpdate = true,
            onComplete = onComplete
        )
    }

    fun hasStopCommandFromTrustedContacts(onComplete: (Boolean) -> Unit) {
        val apiKeySid = AlertPreferences.TWILIO_API_KEY_SID
        val apiKeySecret = AlertPreferences.TWILIO_API_KEY_SECRET
        val fromNumber = AlertPreferences.TWILIO_WHATSAPP_FROM_NUMBER

        worker.execute {
            val contacts = resolveContacts()
            if (contacts.isEmpty()) {
                mainHandler.post { onComplete(false) }
                return@execute
            }
            val shouldStop = contacts.any { contact ->
                hasStopCommandFromContact(
                    apiKeySid = apiKeySid,
                    apiKeySecret = apiKeySecret,
                    fromNumber = fromNumber,
                    contactNumber = contact
                )
            }
            mainHandler.post { onComplete(shouldStop) }
        }
    }

    private fun sendBenIntelligentMessage(
        report: IncidentReport,
        location: Location?,
        previousLocation: Location?,
        accessCode: String,
        relation: String,
        updateSequence: Int,
        isLiveUpdate: Boolean,
        onComplete: (String) -> Unit
    ) {
        val apiKeySid = AlertPreferences.TWILIO_API_KEY_SID
        val apiKeySecret = AlertPreferences.TWILIO_API_KEY_SECRET
        val fromNumber = AlertPreferences.TWILIO_WHATSAPP_FROM_NUMBER
        val ownerName = prefs.getString(AlertPreferences.KEY_OWNER_NAME, "Your friend")?.trim().orEmpty()

        worker.execute {
            if (apiKeySid.isBlank() || apiKeySecret.isBlank()) {
                onCompleteMain(onComplete, "Twilio API key is not configured in code")
                return@execute
            }

            val contacts = resolveContacts()
            if (contacts.isEmpty()) {
                onCompleteMain(
                    onComplete,
                    "No trusted contact configured in E.164 format. Add at least one valid number like +15551234567"
                )
                return@execute
            }

            val bodyText = buildAlertMessage(
                ownerName = ownerName,
                relation = relation,
                report = report,
                location = location,
                previousLocation = previousLocation,
                accessCode = accessCode,
                updateSequence = updateSequence,
                isLiveUpdate = isLiveUpdate
            )

            val templateSid = AlertPreferences.TWILIO_WHATSAPP_TEMPLATE_SID
            val templateVariables = buildTemplateVariables(report, accessCode)

            var successCount = 0
            var failCount = 0
            val failures = mutableListOf<String>()
            contacts.forEach { target ->
                val bodyResult = sendTwilioBodyMessage(
                    apiKeySid = apiKeySid,
                    apiKeySecret = apiKeySecret,
                    fromNumber = fromNumber,
                    toNumber = target,
                    messageBody = bodyText
                )

                val templateResult = if (bodyResult.success) {
                    TwilioSendResult(success = true)
                } else {
                    // WhatsApp sandbox often requires template mode outside the service window.
                    sendTwilioTemplateMessage(
                        apiKeySid = apiKeySid,
                        apiKeySecret = apiKeySecret,
                        fromNumber = fromNumber,
                        toNumber = target,
                        templateSid = templateSid,
                        templateVariables = templateVariables
                    )
                }

                val success = if (bodyResult.success) {
                    true
                } else {
                    templateResult.success
                }

                if (success) {
                    successCount += 1
                } else {
                    failCount += 1
                    val code = templateResult.errorCode ?: bodyResult.errorCode
                    val message = templateResult.errorMessage ?: bodyResult.errorMessage
                    failures.add("$target${if (code != null) " (code $code)" else ""}${if (!message.isNullOrBlank()) ": $message" else ""}")
                }
            }

            val status = if (successCount > 0) {
                if (isLiveUpdate) {
                    "Live update sent to $successCount contact(s), failed for $failCount"
                } else {
                    "Alert sent to $successCount contact(s), failed for $failCount"
                }
            } else {
                val reason = failures.firstOrNull().orEmpty()
                val sandboxHint = if (reason.contains("63016") || reason.contains("63003")) {
                    " | WhatsApp sandbox may require recipient join"
                } else {
                    ""
                }
                "Failed to send Twilio alerts${if (reason.isBlank()) "" else " -> $reason"}$sandboxHint"
            }
            onCompleteMain(onComplete, status)
        }
    }

    private fun resolveContacts(): List<String> {
        val countryIso = Locale.getDefault().country
        val fromNumber = AlertPreferences.normalizeToE164(
            AlertPreferences.TWILIO_WHATSAPP_FROM_NUMBER,
            countryIso
        )
        val fallbackTo = AlertPreferences.normalizeToE164(
            AlertPreferences.TWILIO_WHATSAPP_FALLBACK_TO,
            countryIso
        )

        val legacyContacts = AlertPreferences.parseContactNumbers(
            prefs.getString(AlertPreferences.KEY_CONTACTS, "").orEmpty()
        )

        val contact1 = prefs.getString(AlertPreferences.KEY_CONTACT1_NUMBER, "").orEmpty()
        val contact2 = prefs.getString(AlertPreferences.KEY_CONTACT2_NUMBER, "").orEmpty()

        return (legacyContacts + listOf(contact1, contact2))
            .mapNotNull { AlertPreferences.normalizeToE164(it, countryIso) }
            .distinct()
            .filter { candidate ->
                candidate.isNotBlank() &&
                    candidate != fromNumber &&
                    candidate != fallbackTo
            }
    }

    private data class TwilioSendResult(
        val success: Boolean,
        val errorCode: Int? = null,
        val errorMessage: String? = null
    )

    private fun sendTwilioBodyMessage(
        apiKeySid: String,
        apiKeySecret: String,
        fromNumber: String,
        toNumber: String,
        messageBody: String
    ): TwilioSendResult {
        val endpoint = AlertPreferences.TWILIO_MESSAGES_URL
        val requestBody = FormBody.Builder()
            .add("To", toWhatsAppAddress(toNumber))
            .add("From", toWhatsAppAddress(fromNumber))
            .add("Body", messageBody)
            .build()

        return executeTwilioSend(endpoint, requestBody, apiKeySid, apiKeySecret)
    }

    private fun sendTwilioTemplateMessage(
        apiKeySid: String,
        apiKeySecret: String,
        fromNumber: String,
        toNumber: String,
        templateSid: String,
        templateVariables: String
    ): TwilioSendResult {
        val endpoint = AlertPreferences.TWILIO_MESSAGES_URL
        val requestBody = FormBody.Builder()
            .add("To", toWhatsAppAddress(toNumber))
            .add("From", toWhatsAppAddress(fromNumber))
            .add("ContentSid", templateSid)
            .add("ContentVariables", templateVariables)
            .build()

        return executeTwilioSend(endpoint, requestBody, apiKeySid, apiKeySecret)
    }

    private fun executeTwilioSend(
        endpoint: String,
        requestBody: FormBody,
        apiKeySid: String,
        apiKeySecret: String
    ): TwilioSendResult {
        val authHeader = okhttp3.Credentials.basic(apiKeySid, apiKeySecret)

        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", authHeader)
            .post(requestBody)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    TwilioSendResult(success = true)
                } else {
                    TwilioSendResult(
                        success = false,
                        errorCode = parseTwilioErrorCode(raw),
                        errorMessage = parseTwilioErrorMessage(raw)
                    )
                }
            }
        } catch (_: IOException) {
            TwilioSendResult(success = false, errorMessage = "network error")
        }
    }

    private fun parseTwilioErrorCode(raw: String): Int? {
        return try {
            if (raw.isBlank()) {
                null
            } else {
                JSONObject(raw).optInt("code").takeIf { it > 0 }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseTwilioErrorMessage(raw: String): String? {
        return try {
            if (raw.isBlank()) {
                null
            } else {
                JSONObject(raw).optString("message").takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun hasStopCommandFromContact(
        apiKeySid: String,
        apiKeySecret: String,
        fromNumber: String,
        contactNumber: String
    ): Boolean {
        val authHeader = okhttp3.Credentials.basic(apiKeySid, apiKeySecret)
        val endpoint = AlertPreferences.TWILIO_MESSAGES_URL
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("PageSize", "10")
            .addQueryParameter("To", toWhatsAppAddress(fromNumber))
            .addQueryParameter("From", toWhatsAppAddress(contactNumber))
            .build()

        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", authHeader)
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return false
                }

                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) {
                    return false
                }

                val messages = JSONObject(raw).optJSONArray("messages") ?: return false
                for (i in 0 until messages.length()) {
                    val item = messages.optJSONObject(i) ?: continue
                    val direction = item.optString("direction", "")
                    if (!direction.startsWith("inbound")) {
                        continue
                    }
                    val body = item.optString("body", "").trim().lowercase(Locale.US)
                    if (body == "stop" || body.contains("stop tracking") || body.contains("stop ben")) {
                        return true
                    }
                }
                false
            }
        } catch (_: IOException) {
            false
        }
    }

    private fun buildAlertMessage(
        ownerName: String,
        relation: String,
        report: IncidentReport,
        location: Location?,
        previousLocation: Location?,
        accessCode: String,
        updateSequence: Int,
        isLiveUpdate: Boolean
    ): String {
        val intel = collectDeviceIntel(location, previousLocation, report)
        val relationLabel = relation.ifBlank { "friend" }
        val targetName = if (ownerName.isBlank()) "your $relationLabel" else "$relationLabel $ownerName"
        val commanderStatus = prefs.getString(AlertPreferences.KEY_COMMANDER_STATUS, "")?.trim().orEmpty()

        val locationLine = if (location != null) {
            val accuracyText = if (location.hasAccuracy()) {
                " ±${location.accuracy.toInt()}m"
            } else {
                ""
            }
            val ageSeconds = ((System.currentTimeMillis() - location.time).coerceAtLeast(0L)) / 1000L
            "Realtime location$accuracyText (age ${ageSeconds}s): https://maps.google.com/?q=${location.latitude},${location.longitude}"
        } else {
            "Realtime location: unavailable (permission/location off)"
        }

        val lastLocationLine = if (previousLocation != null) {
            "Last location of phone was: https://maps.google.com/?q=${previousLocation.latitude},${previousLocation.longitude}"
        } else {
            "Last location of phone was: ${report.location}"
        }

        val header = if (isLiveUpdate) {
            "BEN AI Movement Update #$updateSequence"
        } else {
            "SafePocket Friendly Theft Alert"
        }

        val introLine = if (isLiveUpdate) {
            "Hi friend, BEN here again with a friendly 30-second tracking update for $targetName."
        } else {
            "Hi friend, this is BEN, phone safety commander agent for your $targetName."
        }

        val incidentLine = "Unfortunately, your $relationLabel's phone appears to be at theft risk."

        val baseMessage = """
            $header
            $introLine
            $incidentLine
            $locationLine
            $lastLocationLine
            Commander actions: ${if (commanderStatus.isBlank()) "Commander monitoring mode active." else commanderStatus}
            Movement AI Agent: ${intel.movementSummary}

            Situation observed: ${intel.assessment.observedData}
            Signals: ${intel.assessment.signals}
            AI interpretation (cautious): ${intel.assessment.interpretation}
            Risk level: ${intel.assessment.riskLevel}
            Recommended action: ${intel.assessment.recommendedAction}

            Battery left: ${intel.batteryPercent}%
            Charging now: ${if (intel.isCharging) "Yes" else "No"}
            Data left today (est): ${intel.dataLeftMb} MB
            Mobile data used today: ${intel.dataUsedMb} MB
            Network status: ${intel.networkSummary}
            Switch-off risk: ${intel.switchOffRisk}
            Signal shielding check: ${intel.shieldingHint}
            Area intelligence: ${intel.areaHint}
            Risk score: ${"%.2f".format(report.riskScore)}
            Motion snapshot: ${report.accelerationData}
            Time: ${report.timestamp}
            Reply STOP to end BEN live updates every 30 seconds.
            Access details code (7 digits): $accessCode
        """.trimIndent()

        return rewriteWithGroq(baseMessage, isLiveUpdate)
    }

    private data class DeviceIntel(
        val batteryPercent: Int,
        val isCharging: Boolean,
        val dataUsedMb: Long,
        val dataLeftMb: Long,
        val networkSummary: String,
        val switchOffRisk: String,
        val shieldingHint: String,
        val movementSummary: String,
        val areaHint: String,
        val assessment: SituationAssessment
    )

    private data class SituationAssessment(
        val observedData: String,
        val signals: String,
        val interpretation: String,
        val riskLevel: String,
        val recommendedAction: String
    )

    private data class NetworkState(
        val label: String,
        val online: Boolean,
        val cellular: Boolean,
        val wifi: Boolean
    )

    private data class NetworkTransition(
        val turnedOff: Boolean,
        val restored: Boolean,
        val simRemovedQuickly: Boolean
    )

    private fun collectDeviceIntel(
        location: Location?,
        previousLocation: Location?,
        report: IncidentReport
    ): DeviceIntel {
        val battery = getBatteryStatus()
        val batteryTrend = checkBatteryTrend(battery.level)
        val dataUsedMb = getTodayMobileDataUsageMb()
        val dataLeftMb = (estimatedDailyCapMb - dataUsedMb).coerceAtLeast(0L)
        val networkState = getNetworkState()
        val networkTransition = detectNetworkTransition(networkState)

        val speedMps = calculateSpeedMps(location, previousLocation)
        val previousSpeedMps = prefs.getFloat(lastSpeedKey, speedMps)
        prefs.edit().putFloat(lastSpeedKey, speedMps).apply()
        val movementStopsSuddenly = previousSpeedMps >= 8f && speedMps <= 0.5f
        val repeatedBurstCount = updateBurstCounter(previousSpeedMps, speedMps)
        val staticMinutes = updateStaticDurationMinutes(location)

        val placeText = if (location != null) reverseGeocode(location) else "unknown area"
        val areaHint = inferAreaHint(placeText, speedMps, staticMinutes)

        val switchOffRisk = when {
            battery.level <= 10 && !battery.charging -> "High. Low battery and unplugged, may be switched off soon."
            battery.level <= 20 && !battery.charging -> "Medium. Battery dropping while unplugged."
            networkTransition.turnedOff -> "High. Network was just turned off after movement."
            networkState.label.contains("offline", ignoreCase = true) -> "Medium. Network disabled pattern detected."
            else -> "Low right now."
        }

        val shieldingHint = when {
            networkTransition.simRemovedQuickly ->
                "Cellular dropped very quickly, possible SIM removal or shielding attempt."
            networkState.label.contains("offline", ignoreCase = true) ->
                "Mobile network appears off or shielded, possible airplane mode or foil blocking."
            networkState.label.contains("wifi only", ignoreCase = true) ->
                "Cellular seems off while Wi-Fi is present, could be manual data disable."
            else -> "No shielding-like signal pattern detected."
        }

        val movementSummary = when {
            speedMps >= 8f -> "Phone moving fast (vehicle or bike-like speed)."
            speedMps in 0.8f..2.2f -> "Phone moving at walking speed."
            movementStopsSuddenly -> "Movement stopped suddenly after fast travel."
            staticMinutes >= 1 -> "Phone mostly static recently."
            report.riskScore >= 0.85f -> "High-risk movement pattern from sensors."
            else -> "Movement pattern is moderate."
        }

        val assessment = assessSituation(
            report = report,
            location = location,
            speedMps = speedMps,
            previousSpeedMps = previousSpeedMps,
            movementStopsSuddenly = movementStopsSuddenly,
            repeatedBurstCount = repeatedBurstCount,
            staticMinutes = staticMinutes,
            areaText = placeText,
            networkState = networkState,
            networkTransition = networkTransition,
            battery = battery,
            batteryTrend = batteryTrend,
            isCharging = battery.charging
        )

        return DeviceIntel(
            batteryPercent = battery.level,
            isCharging = battery.charging,
            dataUsedMb = dataUsedMb,
            dataLeftMb = dataLeftMb,
            networkSummary = networkState.label,
            switchOffRisk = switchOffRisk,
            shieldingHint = shieldingHint,
            movementSummary = movementSummary,
            areaHint = areaHint,
            assessment = assessment
        )
    }

    private data class BatteryStatus(val level: Int, val charging: Boolean)

    private data class BatteryTrend(val rapidDrop: Boolean, val dropAmount: Int)

    private fun getBatteryStatus(): BatteryStatus {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val percent = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).toInt()
        } else {
            0
        }

        return BatteryStatus(level = percent.coerceIn(0, 100), charging = charging)
    }

    private fun getNetworkState(): NetworkState {
        val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?: return NetworkState(
                label = "offline",
                online = false,
                cellular = false,
                wifi = false
            )

        val hasCellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val hasWifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

        val label = when {
            hasInternet && hasCellular -> "online via cellular"
            hasInternet && hasWifi -> "online via wifi only"
            hasInternet -> "online (non-cellular transport)"
            else -> "offline"
        }

        return NetworkState(
            label = label,
            online = hasInternet,
            cellular = hasCellular,
            wifi = hasWifi
        )
    }

    private fun detectNetworkTransition(current: NetworkState): NetworkTransition {
        val now = System.currentTimeMillis()
        val previousOnline = prefs.getBoolean(lastNetworkOnlineKey, current.online)
        val previousCellular = prefs.getBoolean(lastNetworkCellularKey, current.cellular)
        val previousChangeMs = prefs.getLong(lastNetworkChangeMsKey, now)

        val turnedOff = previousOnline && !current.online
        val restored = !previousOnline && current.online
        val simRemovedQuickly = previousCellular && !current.cellular && !current.online &&
            (now - previousChangeMs) <= 45_000L

        prefs.edit()
            .putBoolean(lastNetworkOnlineKey, current.online)
            .putBoolean(lastNetworkCellularKey, current.cellular)
            .putLong(lastNetworkChangeMsKey, now)
            .apply()

        return NetworkTransition(
            turnedOff = turnedOff,
            restored = restored,
            simRemovedQuickly = simRemovedQuickly
        )
    }

    private fun calculateSpeedMps(location: Location?, previousLocation: Location?): Float {
        if (location == null) {
            return 0f
        }

        if (previousLocation != null) {
            val distance = previousLocation.distanceTo(location)
            val elapsedMs = (location.time - previousLocation.time).let { if (it > 0) it else 30_000L }
            val seconds = (elapsedMs / 1000f).coerceAtLeast(1f)
            return (distance / seconds).coerceAtLeast(0f)
        }

        return if (location.hasSpeed()) location.speed.coerceAtLeast(0f) else 0f
    }

    private fun updateBurstCounter(previousSpeedMps: Float, speedMps: Float): Int {
        val now = System.currentTimeMillis()
        val windowStart = prefs.getLong(burstWindowStartKey, now)
        val currentBurstCount = if ((now - windowStart) > 30 * 60_000L) {
            0
        } else {
            prefs.getInt(burstCountKey, 0)
        }

        val isBurst = previousSpeedMps < 0.8f && speedMps > 2.2f
        val nextCount = if (isBurst) currentBurstCount + 1 else currentBurstCount

        prefs.edit()
            .putInt(burstCountKey, nextCount)
            .putLong(burstWindowStartKey, if ((now - windowStart) > 30 * 60_000L) now else windowStart)
            .apply()

        return nextCount
    }

    private fun updateStaticDurationMinutes(location: Location?): Long {
        if (location == null) {
            return 0L
        }

        val now = System.currentTimeMillis()
        val hasAnchor = prefs.getBoolean(hasStaticAnchorKey, false)
        if (!hasAnchor) {
            prefs.edit()
                .putBoolean(hasStaticAnchorKey, true)
                .putFloat(staticAnchorLatKey, location.latitude.toFloat())
                .putFloat(staticAnchorLngKey, location.longitude.toFloat())
                .putLong(staticAnchorTimeKey, now)
                .apply()
            return 0L
        }

        val anchorLat = prefs.getFloat(staticAnchorLatKey, location.latitude.toFloat()).toDouble()
        val anchorLng = prefs.getFloat(staticAnchorLngKey, location.longitude.toFloat()).toDouble()
        val anchorTime = prefs.getLong(staticAnchorTimeKey, now)

        val anchorLocation = Location("anchor").apply {
            latitude = anchorLat
            longitude = anchorLng
        }

        val distanceFromAnchor = anchorLocation.distanceTo(location)
        if (distanceFromAnchor > 25f) {
            prefs.edit()
                .putFloat(staticAnchorLatKey, location.latitude.toFloat())
                .putFloat(staticAnchorLngKey, location.longitude.toFloat())
                .putLong(staticAnchorTimeKey, now)
                .apply()
            return 0L
        }

        return ((now - anchorTime).coerceAtLeast(0L)) / 60_000L
    }

    private fun checkBatteryTrend(currentLevel: Int): BatteryTrend {
        val now = System.currentTimeMillis()
        val previousLevel = prefs.getInt(lastBatteryPercentKey, currentLevel)
        val previousTime = prefs.getLong(lastBatteryCheckMsKey, now)

        val drop = (previousLevel - currentLevel).coerceAtLeast(0)
        val elapsed = (now - previousTime).coerceAtLeast(0L)
        val rapidDrop = drop >= 8 && elapsed <= 20 * 60_000L

        prefs.edit()
            .putInt(lastBatteryPercentKey, currentLevel)
            .putLong(lastBatteryCheckMsKey, now)
            .apply()

        return BatteryTrend(rapidDrop = rapidDrop, dropAmount = drop)
    }

    private fun inferAreaHint(placeText: String, speedMps: Float, staticMinutes: Long): String {
        val lower = placeText.lowercase(Locale.US)
        val isParkLike = lower.contains("park") || lower.contains("garden")
        val isStreetLike = lower.contains("street") || lower.contains("road")
        val staticLongEnough = staticMinutes >= 2

        return when {
            isParkLike && staticLongEnough ->
                "Static around park/garden. Phone may be hidden nearby, possibly close to a bin."
            isParkLike ->
                "Phone appears near park/garden area."
            isStreetLike && speedMps < 0.7f ->
                "Phone is stationary in a street-side area."
            staticLongEnough ->
                "Phone appears static in one area."
            else ->
                "Area is changing, phone may be in transit."
        }
    }

    private fun assessSituation(
        report: IncidentReport,
        location: Location?,
        speedMps: Float,
        previousSpeedMps: Float,
        movementStopsSuddenly: Boolean,
        repeatedBurstCount: Int,
        staticMinutes: Long,
        areaText: String,
        networkState: NetworkState,
        networkTransition: NetworkTransition,
        battery: BatteryStatus,
        batteryTrend: BatteryTrend,
        isCharging: Boolean
    ): SituationAssessment {
        val lowerArea = areaText.lowercase(Locale.US)
        val accelSpikeLikely = report.riskScore >= 0.85f
        val inTransportHub = lowerArea.contains("station") || lowerArea.contains("terminal") ||
            lowerArea.contains("metro") || lowerArea.contains("airport")
        val inCommercialZone = lowerArea.contains("mall") || lowerArea.contains("shop") ||
            lowerArea.contains("market") || lowerArea.contains("store") || lowerArea.contains("plaza")
        val inParkStreetZone = lowerArea.contains("park") || lowerArea.contains("garden") ||
            lowerArea.contains("street") || lowerArea.contains("road")
        val lateNight = LocalTime.now().hour in 0..5
        val locationJumpLikely = location != null && location.hasAccuracy() && location.accuracy > 120f
        val movingSlowly = speedMps in 0.7f..2.3f
        val fastTransit = speedMps >= 8f
        val noSignal = !networkState.online
        val noMovementLong = staticMinutes in 60..120
        val gpsStatic = speedMps < 0.7f
        val reconnectAfterOffline = networkTransition.restored
        val simRemovedQuickly = networkTransition.simRemovedQuickly
        val userConfirmed = report.eventType.contains("confirmed", ignoreCase = true)
        val criticalBattery = battery.level <= 8 && !isCharging
        val chargingStaticIndoors = isCharging && gpsStatic && staticMinutes >= 5
        val highRiskAndNoSignal = report.riskScore >= 0.8f && noSignal
        val restoredAndStillFast = reconnectAfterOffline && speedMps >= 4f
        val likelyFalsePositiveTransit = fastTransit && report.riskScore < 0.55f && !accelSpikeLikely
        val conservativeLowRisk =
            report.riskScore < 0.4f &&
                repeatedBurstCount == 0 &&
                !networkTransition.turnedOff &&
                !batteryTrend.rapidDrop

        return when {
            userConfirmed -> SituationAssessment(
                observedData = "User manually confirmed theft",
                signals = "manual confirmation",
                interpretation = "Incident is verified by the owner.",
                riskLevel = "High",
                recommendedAction = "Trigger full response protocol and keep trusted contacts updated."
            )

            simRemovedQuickly && noSignal -> SituationAssessment(
                observedData = "Cellular removed and device immediately offline",
                signals = "SIM-loss pattern + no network",
                interpretation = "Likely deliberate tracking disable behavior.",
                riskLevel = "High",
                recommendedAction = "Escalate immediately and preserve last confirmed location."
            )

            noSignal && location == null -> SituationAssessment(
                observedData = "Device unreachable after alert",
                signals = "no network and no location",
                interpretation = "Phone may be powered down or shielded.",
                riskLevel = "High",
                recommendedAction = "Use only last known coordinates and alert trusted contacts now."
            )

            highRiskAndNoSignal -> SituationAssessment(
                observedData = "High-risk event followed by network loss",
                signals = "risk ${"%.2f".format(report.riskScore)} + offline",
                interpretation = "Signals suggest active theft progression.",
                riskLevel = "High",
                recommendedAction = "Maintain high urgency and preserve telemetry evidence."
            )

            networkTransition.turnedOff && report.riskScore >= 0.7f -> SituationAssessment(
                observedData = "Network suddenly turned off during risky movement",
                signals = "network-off transition + elevated risk",
                interpretation = "Possible manual disable attempt after snatch.",
                riskLevel = "High",
                recommendedAction = "Increase escalation and share last location snapshot."
            )

            restoredAndStillFast -> SituationAssessment(
                observedData = "Network restored while device keeps moving quickly",
                signals = "reconnect + speed ${"%.1f".format(speedMps)} m/s",
                interpretation = "Device may have resumed transit after disruption.",
                riskLevel = "High",
                recommendedAction = "Continue live tracking and send renewed alert update."
            )

            accelSpikeLikely && repeatedBurstCount >= 2 -> SituationAssessment(
                observedData = "High sensor spike with repeated burst pattern",
                signals = "risk spike + stop-start bursts",
                interpretation = "Pattern aligns with forceful movement and handoff behavior.",
                riskLevel = "High",
                recommendedAction = "Keep alarm protocol active and continue location updates."
            )

            accelSpikeLikely -> SituationAssessment(
                observedData = "Sudden high acceleration and rotation",
                signals = "accel spike, orientation change",
                interpretation = "Likely snatch-like motion detected.",
                riskLevel = "High",
                recommendedAction = "Lock device, trigger alert, and notify trusted contact."
            )

            inTransportHub && fastTransit -> SituationAssessment(
                observedData = "Fast movement through transport hub",
                signals = "hub area + speed ${"%.1f".format(speedMps)} m/s",
                interpretation = "High-risk escape corridor behavior.",
                riskLevel = "High",
                recommendedAction = "Do not pursue directly; share live map updates with contact."
            )

            fastTransit && !likelyFalsePositiveTransit -> SituationAssessment(
                observedData = "Fast continuous movement after alert",
                signals = "high speed, steady movement",
                interpretation = "Device may be in transit (vehicle or bike).",
                riskLevel = "High",
                recommendedAction = "Avoid direct pursuit and share live location updates."
            )

            movementStopsSuddenly && staticMinutes >= 2 -> SituationAssessment(
                observedData = "Rapid movement ended and device became static",
                signals = "speed drop from ${"%.1f".format(previousSpeedMps)} to ${"%.1f".format(speedMps)}",
                interpretation = "Device may be hidden, parked, or placed indoors.",
                riskLevel = "Medium",
                recommendedAction = "Approach only with support and verify location before moving in."
            )

            chargingStaticIndoors -> SituationAssessment(
                observedData = "Device is charging while static",
                signals = "charging true + no movement",
                interpretation = "Likely indoors or connected to fixed power.",
                riskLevel = "Medium",
                recommendedAction = "Share likely indoor location and avoid direct confrontation."
            )

            gpsStatic && inCommercialZone -> SituationAssessment(
                observedData = "Device stationary inside commercial zone",
                signals = "GPS + POI indicators",
                interpretation = "Device may be inside a shop or building.",
                riskLevel = "Medium",
                recommendedAction = "Do not confront directly and consider reporting."
            )

            gpsStatic && inParkStreetZone -> SituationAssessment(
                observedData = "Device stationary in public area",
                signals = "GPS stable, open map area",
                interpretation = "Device likely placed or left in open area.",
                riskLevel = "Medium",
                recommendedAction = "Approach cautiously and avoid going alone."
            )

            reconnectAfterOffline -> SituationAssessment(
                observedData = "Device reconnected after offline period",
                signals = "network restored",
                interpretation = "Device may have been restarted or moved.",
                riskLevel = "High",
                recommendedAction = "Resume tracking and notify trusted contacts again."
            )

            batteryTrend.rapidDrop && battery.level <= 25 -> SituationAssessment(
                observedData = "Battery rapidly decreasing",
                signals = "battery drop ${batteryTrend.dropAmount}%",
                interpretation = "Device may be active or intentionally drained.",
                riskLevel = "Medium",
                recommendedAction = "Act quickly before shutdown and preserve updates."
            )

            criticalBattery -> SituationAssessment(
                observedData = "Critical battery and unplugged",
                signals = "battery ${battery.level}%",
                interpretation = "Phone may shut down soon, reducing tracking continuity.",
                riskLevel = "Medium",
                recommendedAction = "Escalate now and capture last stable location."
            )

            locationJumpLikely && report.riskScore >= 0.45f -> SituationAssessment(
                observedData = "Frequent location jumps",
                signals = "inconsistent GPS accuracy",
                interpretation = "Possible signal instability or shielding.",
                riskLevel = "Medium",
                recommendedAction = "Treat location as approximate and continue monitoring."
            )

            noMovementLong -> SituationAssessment(
                observedData = "No movement for long duration",
                signals = "static signal for 1 to 2 hours",
                interpretation = "Device likely stationary in one place.",
                riskLevel = "Medium",
                recommendedAction = "Investigate location carefully with support."
            )

            inTransportHub -> SituationAssessment(
                observedData = "Device enters transport hub area",
                signals = "POI indicates station or terminal",
                interpretation = "High-risk movement corridor.",
                riskLevel = "High",
                recommendedAction = "Notify contact and keep live tracking on."
            )

            repeatedBurstCount >= 3 -> SituationAssessment(
                observedData = "Repeated short bursts of movement",
                signals = "stop-start pattern",
                interpretation = "Possible handling or transfer between people.",
                riskLevel = "High",
                recommendedAction = "Continue monitoring and notify contact."
            )

            lateNight && speedMps > 2.5f -> SituationAssessment(
                observedData = "Late-night unusual movement",
                signals = "time anomaly + movement",
                interpretation = "Context appears suspicious.",
                riskLevel = "Medium",
                recommendedAction = "Notify user and trusted contact."
            )

            likelyFalsePositiveTransit -> SituationAssessment(
                observedData = "Fast travel but weak theft indicators",
                signals = "speed high, risk low",
                interpretation = "Likely normal commuting rather than theft progression.",
                riskLevel = "Low",
                recommendedAction = "Keep passive monitoring and wait for stronger evidence."
            )

            movingSlowly -> SituationAssessment(
                observedData = "Device moving slowly",
                signals = "walking-speed motion",
                interpretation = "Device may be carried by a person.",
                riskLevel = "Medium",
                recommendedAction = "Continue live tracking and avoid direct confrontation."
            )

            report.riskScore < 0.45f && locationJumpLikely -> SituationAssessment(
                observedData = "Location fluctuates in same area",
                signals = "GPS noise",
                interpretation = "Likely signal instability.",
                riskLevel = "Low",
                recommendedAction = "Avoid strong assumptions and keep observing."
            )

            conservativeLowRisk -> SituationAssessment(
                observedData = "Low-risk telemetry profile",
                signals = "stable network + low burst + low sensor risk",
                interpretation = "Current evidence is insufficient for aggressive escalation.",
                riskLevel = "Low",
                recommendedAction = "Continue monitoring and request manual confirmation if needed."
            )

            else -> SituationAssessment(
                observedData = "Suspicious movement and telemetry",
                signals = "sensor risk + network + battery",
                interpretation = "Device may still be under theft risk.",
                riskLevel = if (report.riskScore >= 0.7f) "High" else "Medium",
                recommendedAction = "Continue monitoring and keep trusted contact informed."
            )
        }
    }

    private fun rewriteWithGroq(baseMessage: String, isLiveUpdate: Boolean): String {
        val key = AlertPreferences.GROQ_API_KEY
        if (key.isBlank()) {
            return baseMessage
        }

        val maxTokens = if (isLiveUpdate) 220 else 360

        val systemPrompt = """
            You are BEN, a friendly and cautious phone-safety assistant.
            Rewrite the provided alert message so it sounds warm and supportive.
            Keep all facts, risks, and actions unchanged.
            Avoid panic language and avoid aggressive commands.
            Keep concise plain text with short lines.
        """.trimIndent()

        val userPrompt = "Rewrite this message in a friendlier tone without dropping any facts:\n\n$baseMessage"

        val payload = JSONObject()
            .put("model", AlertPreferences.GROQ_MODEL_ID)
            .put("temperature", 0.2)
            .put("max_tokens", maxTokens)
            .put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            })

        val request = Request.Builder()
            .url(AlertPreferences.GROQ_API_URL)
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return baseMessage
                }

                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) {
                    return baseMessage
                }

                val root = JSONObject(raw)
                val choices = root.optJSONArray("choices") ?: return baseMessage
                val first = choices.optJSONObject(0) ?: return baseMessage
                val messageObj = first.optJSONObject("message") ?: return baseMessage
                val rewritten = messageObj.optString("content", "").trim()
                if (rewritten.isBlank()) {
                    baseMessage
                } else {
                    rewritten.take(1500)
                }
            }
        } catch (_: Exception) {
            baseMessage
        }
    }

    private fun getTodayMobileDataUsageMb(): Long {
        val totalBytes = TrafficStats.getMobileRxBytes() + TrafficStats.getMobileTxBytes()
        if (totalBytes < 0L) {
            return 0L
        }

        val today = LocalDate.now().toString()
        val storedDay = prefs.getString(trafficDayKey, "") ?: ""
        if (storedDay != today) {
            prefs.edit()
                .putString(trafficDayKey, today)
                .putLong(trafficBaseBytesKey, totalBytes)
                .apply()
            return 0L
        }

        val baseBytes = prefs.getLong(trafficBaseBytesKey, totalBytes)
        return ((totalBytes - baseBytes).coerceAtLeast(0L)) / (1024L * 1024L)
    }

    private fun reverseGeocode(location: Location): String {
        return try {
            val geocoder = Geocoder(appContext, Locale.getDefault())
            val list = geocoder.getFromLocation(location.latitude, location.longitude, 1)
            val address = list?.firstOrNull()
            address?.featureName
                ?: address?.subLocality
                ?: address?.locality
                ?: "unknown area"
        } catch (_: Exception) {
            "unknown area"
        }
    }

    private fun buildTemplateVariables(report: IncidentReport, accessCode: String): String {
        val valueOne = report.timestamp.ifBlank { "today" }
        val valueTwo = "Alert code $accessCode"
        return "{\"1\":\"${jsonEscape(valueOne)}\",\"2\":\"${jsonEscape(valueTwo)}\"}"
    }

    private fun jsonEscape(input: String): String {
        return input
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
    }

    private fun toWhatsAppAddress(number: String): String {
        val normalized = AlertPreferences.normalizeToE164(number)
            ?: AlertPreferences.sanitizeNumber(number)
        val clean = normalized.trim()
        return if (clean.startsWith("whatsapp:")) clean else "whatsapp:$clean"
    }

    private fun onCompleteMain(callback: (String) -> Unit, message: String) {
        mainHandler.post { callback(message) }
    }
}

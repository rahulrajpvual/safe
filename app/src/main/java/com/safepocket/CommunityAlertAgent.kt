package com.safepocket

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.location.Location
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.Executors
import kotlin.math.cos

/**
 * CommunityAlertAgent publishes robbery/snatch incidents and warns nearby users.
 */
class CommunityAlertAgent(private val context: Context) {

    data class NearbyIncident(
        val id: String,
        val latitude: Double,
        val longitude: Double,
        val riskScore: Double,
        val createdAt: String,
        val distanceMeters: Float
    )

    data class NearbyScanResult(
        val incidents: List<NearbyIncident>,
        val hotspot: Boolean
    )

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(AlertPreferences.PREFS_NAME, Context.MODE_PRIVATE)
    private val client = OkHttpClient()
    private val worker = Executors.newSingleThreadExecutor()

    private val channelId = "community_alerts"
    private val lastNotifiedIncidentIdKey = "community_last_notified_incident_id"

    fun publishSnatchIncident(location: Location, riskScore: Float, onComplete: (Boolean) -> Unit) {
        worker.execute {
            val endpoint = "${AlertPreferences.SUPABASE_PROJECT_URL}/rest/v1/${AlertPreferences.SUPABASE_COMMUNITY_TABLE}"
            val payload = JSONObject()
                .put("latitude", location.latitude)
                .put("longitude", location.longitude)
                .put("risk_score", riskScore)
                .put("source", "safepocket")
                .put("created_at", Instant.now().toString())

            val request = Request.Builder()
                .url(endpoint)
                .addHeader("apikey", AlertPreferences.SUPABASE_ANON_KEY)
                .addHeader("Authorization", "Bearer ${AlertPreferences.SUPABASE_ANON_KEY}")
                .addHeader("Prefer", "return=minimal")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val success = try {
                client.newCall(request).execute().use { response ->
                    response.isSuccessful
                }
            } catch (_: Exception) {
                false
            }

            runOnMain { onComplete(success) }
        }
    }

    fun scanNearbyIncidents(
        currentLocation: Location,
        radiusMeters: Int = 900,
        onComplete: (NearbyScanResult) -> Unit
    ) {
        worker.execute {
            val incidents = fetchNearbyIncidents(currentLocation, radiusMeters)
            val hotspot = incidents.size >= 3
            runOnMain {
                onComplete(
                    NearbyScanResult(
                        incidents = incidents,
                        hotspot = hotspot
                    )
                )
            }
        }
    }

    fun notifyIfNewNearbyIncident(result: NearbyScanResult): Boolean {
        val nearest = result.incidents.minByOrNull { it.distanceMeters } ?: return false
        val lastId = prefs.getString(lastNotifiedIncidentIdKey, "") ?: ""
        if (nearest.id == lastId) {
            return false
        }

        prefs.edit().putString(lastNotifiedIncidentIdKey, nearest.id).apply()
        showNearbyNotification(nearest, result.hotspot)
        return true
    }

    private fun fetchNearbyIncidents(currentLocation: Location, radiusMeters: Int): List<NearbyIncident> {
        val lat = currentLocation.latitude
        val lng = currentLocation.longitude

        val latDelta = radiusMeters / 111_320.0
        val lngDelta = radiusMeters / (111_320.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.2))

        val url = "${AlertPreferences.SUPABASE_PROJECT_URL}/rest/v1/${AlertPreferences.SUPABASE_COMMUNITY_TABLE}"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("select", "id,latitude,longitude,risk_score,created_at")
            .addQueryParameter("latitude", "gte.${lat - latDelta}")
            .addQueryParameter("latitude", "lte.${lat + latDelta}")
            .addQueryParameter("longitude", "gte.${lng - lngDelta}")
            .addQueryParameter("longitude", "lte.${lng + lngDelta}")
            .addQueryParameter("order", "created_at.desc")
            .addQueryParameter("limit", "30")
            .build()

        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", AlertPreferences.SUPABASE_ANON_KEY)
            .addHeader("Authorization", "Bearer ${AlertPreferences.SUPABASE_ANON_KEY}")
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return emptyList()
                }

                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) {
                    return emptyList()
                }

                parseNearbyIncidents(raw, currentLocation, radiusMeters)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseNearbyIncidents(
        raw: String,
        currentLocation: Location,
        radiusMeters: Int
    ): List<NearbyIncident> {
        val results = mutableListOf<NearbyIncident>()
        val array = JSONArray(raw)

        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id", "")
            val lat = item.optDouble("latitude", Double.NaN)
            val lng = item.optDouble("longitude", Double.NaN)
            if (id.isBlank() || lat.isNaN() || lng.isNaN()) {
                continue
            }

            val distanceOut = FloatArray(1)
            Location.distanceBetween(
                currentLocation.latitude,
                currentLocation.longitude,
                lat,
                lng,
                distanceOut
            )

            val distance = distanceOut[0]
            if (distance > radiusMeters) {
                continue
            }

            results.add(
                NearbyIncident(
                    id = id,
                    latitude = lat,
                    longitude = lng,
                    riskScore = item.optDouble("risk_score", 0.5),
                    createdAt = item.optString("created_at", ""),
                    distanceMeters = distance
                )
            )
        }

        return results
    }

    private fun showNearbyNotification(incident: NearbyIncident, hotspot: Boolean) {
        createNotificationChannelIfNeeded()

        val yesNo = "Robbery happened nearby? YES"
        val hotspotText = if (hotspot) " (hotspot)" else ""
        val body = "$yesNo$hotspotText. Be alert. Distance ${incident.distanceMeters.toInt()}m."

        val notification = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_lock)
            .setContentTitle("SafePocket Community Alert")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(appContext).notify(3007, notification)
        } catch (_: SecurityException) {
            // Notification permission might be missing on Android 13+.
        }
    }

    private fun createNotificationChannelIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(channelId)
        if (existing != null) {
            return
        }

        val channel = NotificationChannel(
            channelId,
            "Community Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Nearby robbery/snatch safety warnings"
        }
        manager.createNotificationChannel(channel)
    }

    private fun runOnMain(action: () -> Unit) {
        android.os.Handler(android.os.Looper.getMainLooper()).post { action() }
    }
}

package com.safepocket

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Uploads temporal motion-signature windows to Supabase for dataset collection.
 */
class SupabaseMotionSignatureAgent(context: Context) {

    data class SignaturePayload(
        val timestampMs: Long,
        val windowSpanMs: Float,
        val accelerationMean: Float,
        val accelerationStd: Float,
        val accelerationPeak: Float,
        val rotationMean: Float,
        val rotationStd: Float,
        val rotationPeak: Float,
        val meanJerk: Float,
        val longestBurstMs: Float,
        val coupledSpikes: Int,
        val adaptiveAccelThreshold: Float,
        val adaptiveRotThreshold: Float,
        val riskScore: Float,
        val confidence: Float,
        val threatScore: Float,
        val thresholdGate: Boolean,
        val temporalGate: Boolean,
        val noveltyGate: Boolean,
        val triggered: Boolean,
        val explanation: String
    )

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(AlertPreferences.PREFS_NAME, Context.MODE_PRIVATE)
    private val client = OkHttpClient()
    private val worker = Executors.newSingleThreadExecutor()
    private val sessionIdKey = "motion_signature_session_id"

    fun enqueueUpload(payload: SignaturePayload) {
        worker.execute {
            upload(payload)
        }
    }

    private fun upload(payload: SignaturePayload) {
        val endpoint =
            "${AlertPreferences.SUPABASE_PROJECT_URL}/rest/v1/${AlertPreferences.SUPABASE_MOTION_SIGNATURE_TABLE}"

        val metadata = JSONObject()
            .put("session_id", resolveSessionId())
            .put("source", "android")

        val body = JSONObject()
            .put("event_time_ms", payload.timestampMs)
            .put("window_ms", payload.windowSpanMs)
            .put("accel_mean", payload.accelerationMean)
            .put("accel_std", payload.accelerationStd)
            .put("accel_peak", payload.accelerationPeak)
            .put("gyro_mean", payload.rotationMean)
            .put("gyro_std", payload.rotationStd)
            .put("gyro_peak", payload.rotationPeak)
            .put("mean_jerk", payload.meanJerk)
            .put("burst_ms", payload.longestBurstMs)
            .put("coupled_spikes", payload.coupledSpikes)
            .put("adaptive_accel_threshold", payload.adaptiveAccelThreshold)
            .put("adaptive_gyro_threshold", payload.adaptiveRotThreshold)
            .put("risk_score", payload.riskScore)
            .put("confidence", payload.confidence)
            .put("threat_score", payload.threatScore)
            .put("threshold_gate", payload.thresholdGate)
            .put("temporal_gate", payload.temporalGate)
            .put("novelty_gate", payload.noveltyGate)
            .put("triggered", payload.triggered)
            .put("explanation", payload.explanation)
            .put("source", "safepocket")
            .put("metadata", metadata)

        val request = Request.Builder()
            .url(endpoint)
            .addHeader("apikey", AlertPreferences.SUPABASE_ANON_KEY)
            .addHeader("Authorization", "Bearer ${AlertPreferences.SUPABASE_ANON_KEY}")
            .addHeader("Prefer", "return=minimal")
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        try {
            client.newCall(request).execute().use {
                // Best-effort upload only. Local CSV remains fallback source of truth.
            }
        } catch (_: Exception) {
            // Network or policy failures are ignored to keep detector realtime-safe.
        }
    }

    private fun resolveSessionId(): String {
        val existing = prefs.getString(sessionIdKey, "") ?: ""
        if (existing.isNotBlank()) {
            return existing
        }

        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(sessionIdKey, generated).apply()
        return generated
    }
}

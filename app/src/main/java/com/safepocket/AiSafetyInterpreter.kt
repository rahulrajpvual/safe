package com.safepocket

import kotlin.math.sqrt

/**
 * Lightweight on-device AI interpretation layer using explainable rules.
 */
object AiSafetyInterpreter {

    fun summarizeIncident(acceleration: FloatArray, rotation: FloatArray, riskScore: Float): String {
        val accel = magnitude(acceleration)
        val gyro = magnitude(rotation)

        val motionSignal = when {
            accel >= 30f -> "very high acceleration"
            accel >= 22f -> "high acceleration"
            accel >= 14f -> "elevated acceleration"
            else -> "normal acceleration"
        }

        val rotationSignal = when {
            gyro >= 4f -> "sharp rotation"
            gyro >= 2.7f -> "strong rotation"
            gyro >= 1.4f -> "moderate rotation"
            else -> "low rotation"
        }

        val confidence = when {
            accel >= 24f && gyro >= 2.7f -> "high confidence"
            accel >= 18f || gyro >= 2.2f -> "medium confidence"
            else -> "low confidence"
        }

        val interpretation = when {
            accel >= 24f && gyro >= 2.7f -> {
                "Pattern is consistent with rapid external force followed by device rotation, typical of snatch-like motion."
            }
            accel >= 18f || gyro >= 2.2f -> {
                "Pattern indicates abnormal movement and may represent attempted theft or aggressive handling."
            }
            else -> {
                "Pattern is currently inconclusive and may reflect normal handling; continue monitoring for repeated spikes."
            }
        }

        val riskBand = when {
            riskScore >= 0.8f -> "critical"
            riskScore >= 0.6f -> "high"
            riskScore >= 0.4f -> "elevated"
            else -> "guarded"
        }

        return "$motionSignal + $rotationSignal observed, with $confidence theft pattern confidence. $interpretation Current risk context is $riskBand (score ${"%.2f".format(riskScore)})."
    }

    fun summarizeMapDecision(riskLevel: String, recentIncidents: Int, lastIncidentMinutes: Int): String {
        val urgency = when (riskLevel.uppercase()) {
            "HIGH" -> "Immediate caution recommended"
            "MEDIUM" -> "Stay alert in this zone"
            else -> "Routine awareness is sufficient"
        }

        val recency = when {
            lastIncidentMinutes <= 5 -> "very recent activity"
            lastIncidentMinutes <= 20 -> "recent activity"
            lastIncidentMinutes <= 60 -> "activity within the hour"
            else -> "older historical activity"
        }

        val action = when (riskLevel.uppercase()) {
            "HIGH" -> "Enable high sensitivity and share location with a trusted contact."
            "MEDIUM" -> "Keep Safe Mode on and avoid isolated paths."
            else -> "Monitor passively and keep emergency contact settings ready."
        }

        return "$urgency: $recentIncidents nearby incidents with $recency. $action"
    }

    private fun magnitude(values: FloatArray): Float {
        val x = values.getOrElse(0) { 0f }
        val y = values.getOrElse(1) { 0f }
        val z = values.getOrElse(2) { 0f }
        return sqrt(x * x + y * y + z * z)
    }
}

package com.safepocket

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Appends temporal motion features for later dataset creation and model training.
 */
class MotionSignatureLogger(context: Context) {

    private val outputFile = File(context.filesDir, "motion_signatures.csv")
    private val supabaseAgent = SupabaseMotionSignatureAgent(context.applicationContext)
    @Volatile
    private var initialized = false

    fun logWindow(
        timestampMs: Long,
        windowSpanMs: Float,
        accelerationMean: Float,
        accelerationStd: Float,
        accelerationPeak: Float,
        rotationMean: Float,
        rotationStd: Float,
        rotationPeak: Float,
        meanJerk: Float,
        longestBurstMs: Float,
        coupledSpikes: Int,
        adaptiveAccelThreshold: Float,
        adaptiveRotThreshold: Float,
        riskScore: Float,
        confidence: Float,
        threatScore: Float,
        thresholdGate: Boolean,
        temporalGate: Boolean,
        noveltyGate: Boolean,
        triggered: Boolean,
        explanation: String
    ) {
        ensureHeader()

        val safeExplanation = explanation
            .replace(',', ';')
            .replace('\n', ' ')
            .replace('\r', ' ')

        val line = listOf(
            timestampMs.toString(),
            "%.1f".format(windowSpanMs),
            "%.3f".format(accelerationMean),
            "%.3f".format(accelerationStd),
            "%.3f".format(accelerationPeak),
            "%.3f".format(rotationMean),
            "%.3f".format(rotationStd),
            "%.3f".format(rotationPeak),
            "%.3f".format(meanJerk),
            "%.1f".format(longestBurstMs),
            coupledSpikes.toString(),
            "%.3f".format(adaptiveAccelThreshold),
            "%.3f".format(adaptiveRotThreshold),
            "%.3f".format(riskScore),
            "%.3f".format(confidence),
            "%.3f".format(threatScore),
            if (thresholdGate) "1" else "0",
            if (temporalGate) "1" else "0",
            if (noveltyGate) "1" else "0",
            if (triggered) "1" else "0",
            '"' + safeExplanation + '"'
        ).joinToString(",")

        appendLine(line)

        supabaseAgent.enqueueUpload(
            SupabaseMotionSignatureAgent.SignaturePayload(
                timestampMs = timestampMs,
                windowSpanMs = windowSpanMs,
                accelerationMean = accelerationMean,
                accelerationStd = accelerationStd,
                accelerationPeak = accelerationPeak,
                rotationMean = rotationMean,
                rotationStd = rotationStd,
                rotationPeak = rotationPeak,
                meanJerk = meanJerk,
                longestBurstMs = longestBurstMs,
                coupledSpikes = coupledSpikes,
                adaptiveAccelThreshold = adaptiveAccelThreshold,
                adaptiveRotThreshold = adaptiveRotThreshold,
                riskScore = riskScore,
                confidence = confidence,
                threatScore = threatScore,
                thresholdGate = thresholdGate,
                temporalGate = temporalGate,
                noveltyGate = noveltyGate,
                triggered = triggered,
                explanation = safeExplanation
            )
        )
    }

    private fun ensureHeader() {
        if (initialized) {
            return
        }

        synchronized(this) {
            if (initialized) {
                return
            }

            try {
                if (!outputFile.exists()) {
                    outputFile.parentFile?.mkdirs()
                    outputFile.createNewFile()
                }

                if (outputFile.length() == 0L) {
                    appendLine(
                        "timestamp_ms,window_ms,accel_mean,accel_std,accel_peak," +
                            "gyro_mean,gyro_std,gyro_peak,mean_jerk,burst_ms,coupled_spikes," +
                            "adaptive_accel_threshold,adaptive_gyro_threshold,risk_score," +
                            "confidence,threat_score,threshold_gate,temporal_gate,novelty_gate," +
                            "triggered,explanation"
                    )
                }
            } catch (_: IOException) {
                // Logging should never interrupt safety detection.
            }

            initialized = true
        }
    }

    private fun appendLine(line: String) {
        synchronized(this) {
            try {
                outputFile.appendText(line + "\n")
            } catch (_: IOException) {
                // Best-effort telemetry write.
            }
        }
    }
}

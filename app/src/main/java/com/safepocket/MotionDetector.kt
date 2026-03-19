package com.safepocket

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * MotionDetector: Core theft detection engine
 * Uses accelerometer + gyroscope with temporal motion signature scoring.
 */
class MotionDetector(context: Context, private val onTheftDetected: () -> Unit) :
    SensorEventListener {

    private data class WindowSample(
        val timestampNs: Long,
        val accelerationMagnitude: Float,
        val rotationMagnitude: Float
    )

    private data class TemporalFeatures(
        val windowSpanMs: Float,
        val accelerationMean: Float,
        val accelerationStd: Float,
        val accelerationPeak: Float,
        val rotationMean: Float,
        val rotationStd: Float,
        val rotationPeak: Float,
        val longestBurstMs: Float,
        val coupledSpikeCount: Int,
        val meanJerk: Float
    )

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val motionSignatureLogger = MotionSignatureLogger(context)

    private val temporalWindowDurationNs = 1_500_000_000L
    private val minWindowSamples = 20
    private val minCoupledSpikes = 4
    private val confidenceTriggerThreshold = 0.72f
    private val motionWindow = ArrayDeque<WindowSample>()
    private var baselineWindowCount = 0
    private var baselineAccelerationVar = 1.5f
    private var baselineRotationVar = 0.4f
    private var lastLoggedWindowTimeMs = 0L

    // Motion data buffers
    private var lastAccelerationMagnitude = 0f
    private var lastRotationMagnitude = 0f

    var accelerometerAvailable = false
    var gyroscopeAvailable = false
    var accelerationMagnitude = 0f
    var rotationMagnitude = 0f
    var accelSampleRateHz = 0f
    var gyroSampleRateHz = 0f
    var lastAccelTimestampNs = 0L
    var lastGyroTimestampNs = 0L
    var temporalConfidence = 0f
        private set
    var currentThreatScore = 0.5f
        private set
    var temporalWindowMs = (temporalWindowDurationNs / 1_000_000L)
        private set
    var suppressedSpikeCount = 0
        private set
    var latestDetectionExplanation = "Temporal window warming up"
        private set
    var baselineAccelerationMean = 9.81f
        private set
    var baselineRotationMean = 0.25f
        private set
    
    // Risk score: 0.0 (safe) to 1.0 (high risk)
    var riskScore = 0.5f
    
    // Debug data for UI display
    var currentAcceleration = floatArrayOf(0f, 0f, 0f)
    var currentRotation = floatArrayOf(0f, 0f, 0f)
    var accelerationThreshold = 25f
    var rotationThreshold = 2.5f
    
    // Cooldown to prevent repeated triggers
    private var lastTriggerTime = 0L
    private val cooldownMs = 5000L
    
    private val handler = Handler(Looper.getMainLooper())
    private var isMonitoring = false

    init {
        accelerometerAvailable = accelerometer != null
        gyroscopeAvailable = gyroscope != null
    }

    /**
     * Start monitoring sensors
     */
    fun startMonitoring() {
        if (!isMonitoring) {
            motionWindow.clear()
            accelerometer?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
            gyroscope?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
            isMonitoring = true
        }
    }

    /**
     * Stop monitoring sensors
     */
    fun stopMonitoring() {
        if (isMonitoring) {
            sensorManager.unregisterListener(this)
            motionWindow.clear()
            isMonitoring = false
        }
    }

    /**
     * SensorEventListener callback
     */
    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                currentAcceleration = event.values.clone()
                lastAccelerationMagnitude = calculateMagnitude(event.values)
                accelerationMagnitude = lastAccelerationMagnitude
                updateAccelRate(event.timestamp)
                recordWindowSample(event.timestamp)
                checkForTheft()
            }
            Sensor.TYPE_GYROSCOPE -> {
                currentRotation = event.values.clone()
                lastRotationMagnitude = calculateMagnitude(event.values)
                rotationMagnitude = lastRotationMagnitude
                updateGyroRate(event.timestamp)
                recordWindowSample(event.timestamp)
                checkForTheft()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}

    /**
     * Calculate vector magnitude: sqrt(x² + y² + z²)
     */
    private fun calculateMagnitude(values: FloatArray): Float {
        return sqrt((values[0] * values[0]) + (values[1] * values[1]) + (values[2] * values[2]))
    }

    private fun updateAccelRate(timestampNs: Long) {
        if (lastAccelTimestampNs > 0L) {
            val deltaNs = timestampNs - lastAccelTimestampNs
            if (deltaNs > 0) {
                val instantRate = 1_000_000_000f / deltaNs.toFloat()
                accelSampleRateHz = if (accelSampleRateHz == 0f) {
                    instantRate
                } else {
                    (accelSampleRateHz * 0.8f) + (instantRate * 0.2f)
                }
            }
        }
        lastAccelTimestampNs = timestampNs
    }

    private fun updateGyroRate(timestampNs: Long) {
        if (lastGyroTimestampNs > 0L) {
            val deltaNs = timestampNs - lastGyroTimestampNs
            if (deltaNs > 0) {
                val instantRate = 1_000_000_000f / deltaNs.toFloat()
                gyroSampleRateHz = if (gyroSampleRateHz == 0f) {
                    instantRate
                } else {
                    (gyroSampleRateHz * 0.8f) + (instantRate * 0.2f)
                }
            }
        }
        lastGyroTimestampNs = timestampNs
    }

    private fun recordWindowSample(timestampNs: Long) {
        motionWindow.addLast(
            WindowSample(
                timestampNs = timestampNs,
                accelerationMagnitude = lastAccelerationMagnitude,
                rotationMagnitude = lastRotationMagnitude
            )
        )

        while (motionWindow.isNotEmpty()) {
            val firstSample = motionWindow.first()
            if ((timestampNs - firstSample.timestampNs) <= temporalWindowDurationNs) {
                break
            }
            motionWindow.removeFirst()
        }
    }

    /**
     * Temporal theft detection logic.
     * Uses threshold gates + temporal consistency + baseline novelty.
     */
    private fun checkForTheft() {
        val adaptiveAccelThreshold = accelerationThreshold * (1.5f - riskScore)
        val adaptiveRotThreshold = rotationThreshold * (1.5f - riskScore)

        val temporalFeatures = extractTemporalFeatures(adaptiveAccelThreshold, adaptiveRotThreshold)
        if (temporalFeatures == null) {
            temporalConfidence = 0f
            currentThreatScore = (riskScore * 0.55f).coerceIn(0f, 1f)
            latestDetectionExplanation = "Collecting temporal signature window"
            return
        }

        updateBaselineIfCalm(temporalFeatures, adaptiveAccelThreshold, adaptiveRotThreshold)

        val temporalNoveltyPass = hasNovelSignature(temporalFeatures)
        temporalConfidence = computeTemporalConfidence(
            temporalFeatures,
            adaptiveAccelThreshold,
            adaptiveRotThreshold
        )
        currentThreatScore = ((riskScore * 0.35f) + (temporalConfidence * 0.65f)).coerceIn(0f, 1f)

        val thresholdGate =
            temporalFeatures.accelerationPeak >= adaptiveAccelThreshold &&
                temporalFeatures.rotationPeak >= adaptiveRotThreshold
        val temporalGate =
            temporalFeatures.coupledSpikeCount >= minCoupledSpikes &&
                temporalFeatures.longestBurstMs in 70f..850f

        val shouldTrigger = thresholdGate && temporalGate && temporalNoveltyPass &&
            temporalConfidence >= confidenceTriggerThreshold

        if (thresholdGate && !shouldTrigger) {
            suppressedSpikeCount += 1
        }

        latestDetectionExplanation = buildExplanation(
            temporalFeatures,
            temporalConfidence,
            thresholdGate,
            temporalGate,
            temporalNoveltyPass
        )

        logTemporalWindow(
            features = temporalFeatures,
            adaptiveAccelThreshold = adaptiveAccelThreshold,
            adaptiveRotThreshold = adaptiveRotThreshold,
            thresholdGate = thresholdGate,
            temporalGate = temporalGate,
            noveltyGate = temporalNoveltyPass,
            triggered = shouldTrigger
        )

        val currentTime = System.currentTimeMillis()
        if (shouldTrigger && (currentTime - lastTriggerTime) > cooldownMs) {
            lastTriggerTime = currentTime
            handler.post {
                onTheftDetected()
            }
        }
    }

    private fun extractTemporalFeatures(
        adaptiveAccelThreshold: Float,
        adaptiveRotThreshold: Float
    ): TemporalFeatures? {
        if (motionWindow.size < minWindowSamples) {
            return null
        }

        val samples = motionWindow.toList()
        val firstTimestampNs = samples.first().timestampNs
        val lastTimestampNs = samples.last().timestampNs
        if (lastTimestampNs <= firstTimestampNs) {
            return null
        }

        var accelSum = 0f
        var rotSum = 0f
        var accelPeak = 0f
        var rotPeak = 0f
        var coupledSpikeCount = 0
        var jerkAccum = 0f
        var burstStartNs = -1L
        var longestBurstNs = 0L

        samples.forEachIndexed { index, sample ->
            accelSum += sample.accelerationMagnitude
            rotSum += sample.rotationMagnitude
            if (sample.accelerationMagnitude > accelPeak) {
                accelPeak = sample.accelerationMagnitude
            }
            if (sample.rotationMagnitude > rotPeak) {
                rotPeak = sample.rotationMagnitude
            }

            if (
                sample.accelerationMagnitude >= adaptiveAccelThreshold &&
                sample.rotationMagnitude >= adaptiveRotThreshold
            ) {
                coupledSpikeCount += 1
            }

            val inBurst =
                sample.accelerationMagnitude >= adaptiveAccelThreshold ||
                    sample.rotationMagnitude >= adaptiveRotThreshold

            if (inBurst) {
                if (burstStartNs < 0L) {
                    burstStartNs = sample.timestampNs
                }
            } else if (burstStartNs >= 0L) {
                val burstNs = sample.timestampNs - burstStartNs
                if (burstNs > longestBurstNs) {
                    longestBurstNs = burstNs
                }
                burstStartNs = -1L
            }

            if (index > 0) {
                val prev = samples[index - 1]
                val deltaSec =
                    ((sample.timestampNs - prev.timestampNs).coerceAtLeast(1L)).toFloat() /
                        1_000_000_000f
                val jerk = abs(sample.accelerationMagnitude - prev.accelerationMagnitude) / deltaSec
                jerkAccum += jerk.coerceAtMost(140f)
            }
        }

        if (burstStartNs >= 0L) {
            val trailingBurst = lastTimestampNs - burstStartNs
            if (trailingBurst > longestBurstNs) {
                longestBurstNs = trailingBurst
            }
        }

        val sampleCount = samples.size.toFloat()
        val accelerationMean = accelSum / sampleCount
        val rotationMean = rotSum / sampleCount

        var accelVarSum = 0f
        var rotVarSum = 0f
        samples.forEach { sample ->
            val accelDelta = sample.accelerationMagnitude - accelerationMean
            val rotDelta = sample.rotationMagnitude - rotationMean
            accelVarSum += accelDelta * accelDelta
            rotVarSum += rotDelta * rotDelta
        }

        val accelerationStd = sqrt(accelVarSum / sampleCount)
        val rotationStd = sqrt(rotVarSum / sampleCount)
        val meanJerk = jerkAccum / (sampleCount - 1f).coerceAtLeast(1f)

        return TemporalFeatures(
            windowSpanMs = ((lastTimestampNs - firstTimestampNs).toFloat() / 1_000_000f),
            accelerationMean = accelerationMean,
            accelerationStd = accelerationStd,
            accelerationPeak = accelPeak,
            rotationMean = rotationMean,
            rotationStd = rotationStd,
            rotationPeak = rotPeak,
            longestBurstMs = (longestBurstNs.toFloat() / 1_000_000f),
            coupledSpikeCount = coupledSpikeCount,
            meanJerk = meanJerk
        )
    }

    private fun updateBaselineIfCalm(
        features: TemporalFeatures,
        adaptiveAccelThreshold: Float,
        adaptiveRotThreshold: Float
    ) {
        val calmWindow =
            features.accelerationPeak < adaptiveAccelThreshold * 0.75f &&
                features.rotationPeak < adaptiveRotThreshold * 0.75f &&
                features.coupledSpikeCount == 0

        if (!calmWindow) {
            return
        }

        val alpha = if (baselineWindowCount < 60) 0.08f else 0.03f

        val accelDelta = features.accelerationMean - baselineAccelerationMean
        baselineAccelerationMean += alpha * accelDelta
        baselineAccelerationVar =
            ((1f - alpha) * baselineAccelerationVar) + (alpha * accelDelta * accelDelta)

        val rotationDelta = features.rotationMean - baselineRotationMean
        baselineRotationMean += alpha * rotationDelta
        baselineRotationVar =
            ((1f - alpha) * baselineRotationVar) + (alpha * rotationDelta * rotationDelta)

        baselineWindowCount += 1
    }

    private fun hasNovelSignature(features: TemporalFeatures): Boolean {
        if (baselineWindowCount < 15) {
            return true
        }

        val accelZ = zScore(features.accelerationPeak, baselineAccelerationMean, baselineAccelerationVar)
        val rotZ = zScore(features.rotationPeak, baselineRotationMean, baselineRotationVar)
        return accelZ >= 1.8f || rotZ >= 1.5f
    }

    private fun computeTemporalConfidence(
        features: TemporalFeatures,
        adaptiveAccelThreshold: Float,
        adaptiveRotThreshold: Float
    ): Float {
        val accelPeakScore = safeRatio(features.accelerationPeak, adaptiveAccelThreshold)
            .coerceIn(0f, 1.5f) / 1.5f
        val rotationPeakScore = safeRatio(features.rotationPeak, adaptiveRotThreshold)
            .coerceIn(0f, 1.5f) / 1.5f

        val coupledScore = (features.coupledSpikeCount / 8f).coerceIn(0f, 1f)
        val jerkScore = (features.meanJerk / 40f).coerceIn(0f, 1f)

        val durationScore = when {
            features.longestBurstMs in 80f..650f -> 1f
            features.longestBurstMs in 40f..900f -> 0.6f
            else -> 0.2f
        }

        val varianceScore = (
            (features.accelerationStd / (adaptiveAccelThreshold * 0.25f)).coerceIn(0f, 1f) +
                (features.rotationStd / (adaptiveRotThreshold * 0.35f)).coerceIn(0f, 1f)
            ) / 2f

        val accelNovelty = zScore(features.accelerationPeak, baselineAccelerationMean, baselineAccelerationVar)
        val rotationNovelty = zScore(features.rotationPeak, baselineRotationMean, baselineRotationVar)
        val noveltyScore = (
            (accelNovelty / 4f).coerceIn(0f, 1f) +
                (rotationNovelty / 4f).coerceIn(0f, 1f)
            ) / 2f

        return (
            (accelPeakScore * 0.22f) +
                (rotationPeakScore * 0.22f) +
                (coupledScore * 0.2f) +
                (durationScore * 0.12f) +
                (varianceScore * 0.1f) +
                (noveltyScore * 0.08f) +
                (jerkScore * 0.06f)
            ).coerceIn(0f, 1f)
    }

    private fun buildExplanation(
        features: TemporalFeatures,
        confidence: Float,
        thresholdGate: Boolean,
        temporalGate: Boolean,
        noveltyGate: Boolean
    ): String {
        val gateSummary =
            "Gates T:${if (thresholdGate) "Y" else "N"}" +
                "/Seq:${if (temporalGate) "Y" else "N"}" +
                "/Novel:${if (noveltyGate) "Y" else "N"}"
        return (
            "Temporal signature conf ${"%.2f".format(confidence)}, " +
                "peakA ${"%.1f".format(features.accelerationPeak)}, " +
                "peakG ${"%.1f".format(features.rotationPeak)}, " +
                "coupled ${features.coupledSpikeCount}, " +
                "burst ${"%.0f".format(features.longestBurstMs)}ms, " +
                gateSummary
            )
    }

    private fun logTemporalWindow(
        features: TemporalFeatures,
        adaptiveAccelThreshold: Float,
        adaptiveRotThreshold: Float,
        thresholdGate: Boolean,
        temporalGate: Boolean,
        noveltyGate: Boolean,
        triggered: Boolean
    ) {
        val nowMs = System.currentTimeMillis()
        if (!triggered && (nowMs - lastLoggedWindowTimeMs) < 2_000L) {
            return
        }
        lastLoggedWindowTimeMs = nowMs

        motionSignatureLogger.logWindow(
            timestampMs = nowMs,
            windowSpanMs = features.windowSpanMs,
            accelerationMean = features.accelerationMean,
            accelerationStd = features.accelerationStd,
            accelerationPeak = features.accelerationPeak,
            rotationMean = features.rotationMean,
            rotationStd = features.rotationStd,
            rotationPeak = features.rotationPeak,
            meanJerk = features.meanJerk,
            longestBurstMs = features.longestBurstMs,
            coupledSpikes = features.coupledSpikeCount,
            adaptiveAccelThreshold = adaptiveAccelThreshold,
            adaptiveRotThreshold = adaptiveRotThreshold,
            riskScore = riskScore,
            confidence = temporalConfidence,
            threatScore = currentThreatScore,
            thresholdGate = thresholdGate,
            temporalGate = temporalGate,
            noveltyGate = noveltyGate,
            triggered = triggered,
            explanation = latestDetectionExplanation
        )
    }

    private fun safeRatio(value: Float, base: Float): Float {
        if (base <= 0f) {
            return 0f
        }
        return value / base
    }

    private fun zScore(value: Float, mean: Float, variance: Float): Float {
        val safeStd = sqrt(variance.coerceAtLeast(0.01f))
        return ((value - mean) / safeStd).coerceAtLeast(0f)
    }

    /**
     * Set risk score from 0.0 (safe) to 1.0 (high risk)
     */
    fun updateRiskScore(score: Float) {
        riskScore = score.coerceIn(0f, 1f)
    }

    /**
     * Update sensitivity thresholds manually
     */
    fun updateSensitivity(accelThreshold: Float, rotationThreshold: Float) {
        this.accelerationThreshold = accelThreshold
        this.rotationThreshold = rotationThreshold
    }
}

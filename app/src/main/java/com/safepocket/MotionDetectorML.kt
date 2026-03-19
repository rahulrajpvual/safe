package com.safepocket

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import kotlin.math.sqrt

/**
 * MotionDetector with ML Support (Hybrid Mode)
 * 
 * Uses dual detection strategy:
 * 1. Threshold-based (fast, always available)
 * 2. ML-based (accurate, when model available)
 * 
 * Falls back to thresholds if ML model not available
 */
class MotionDetectorML(context: Context, private val onTheftDetected: () -> Unit) :
    SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    // Sensor data buffers
    private var lastAccelerationMagnitude = 0f
    private var lastRotationMagnitude = 0f
    
    // Risk score and thresholds
    var riskScore = 0.5f
    var accelerationThreshold = 25f
    var rotationThreshold = 2.5f
    
    // Debug data for UI
    var currentAcceleration = floatArrayOf(0f, 0f, 0f)
    var currentRotation = floatArrayOf(0f, 0f, 0f)
    var lastConfidence = 0f  // ML model confidence (0-1)
    
    // Cooldown
    private var lastTriggerTime = 0L
    private val cooldownMs = 5000L
    
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var isMonitoring = false
    
    // ML Model state (loaded optionally)
    private var mlModelAvailable = false
    private var sensorHistory = mutableListOf<FloatArray>()
    private val WINDOW_SIZE = 20  // Matches training data
    
    // Detection mode
    enum class DetectionMode {
        THRESHOLD_ONLY,      // Fast, reliable
        ML_WITH_FALLBACK,    // Accurate, with threshold fallback
        THRESHOLD_ML_VOTING  // Ensemble (both must agree)
    }
    
    var detectionMode = DetectionMode.THRESHOLD_ONLY

    fun startMonitoring() {
        if (!isMonitoring) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
            sensorManager.registerListener(this, gyroscope, SensorManager.SENSOR_DELAY_GAME)
            isMonitoring = true
            Log.d("MotionDetectorML", "Monitoring started [Mode: $detectionMode]")
        }
    }

    fun stopMonitoring() {
        if (isMonitoring) {
            sensorManager.unregisterListener(this)
            isMonitoring = false
            sensorHistory.clear()
            Log.d("MotionDetectorML", "Monitoring stopped")
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                currentAcceleration = event.values.clone()
                lastAccelerationMagnitude = calculateMagnitude(event.values)
            }
            Sensor.TYPE_GYROSCOPE -> {
                currentRotation = event.values.clone()
                lastRotationMagnitude = calculateMagnitude(event.values)
            }
        }
        
        // Maintain sliding window for ML
        if (detectionMode != DetectionMode.THRESHOLD_ONLY) {
            recordSensorData()
        }
        
        checkForTheft()
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}

    private fun calculateMagnitude(values: FloatArray): Float {
        return sqrt((values[0] * values[0]) + (values[1] * values[1]) + (values[2] * values[2]))
    }

    /**
     * Core theft detection with hybrid strategy
     */
    private fun checkForTheft() {
        val currentTime = System.currentTimeMillis()
        if ((currentTime - lastTriggerTime) < cooldownMs) return

        // Threshold-based detection (always available)
        val thresholdDetected = checkThresholdDetection()

        // ML-based detection (if available)
        val mlDetected = if (mlModelAvailable && sensorHistory.size >= WINDOW_SIZE) {
            checkMLDetection()
        } else {
            false
        }

        // Decision based on mode
        val shouldTrigger = when (detectionMode) {
            DetectionMode.THRESHOLD_ONLY -> thresholdDetected
            DetectionMode.ML_WITH_FALLBACK -> mlDetected || thresholdDetected
            DetectionMode.THRESHOLD_ML_VOTING -> mlDetected && thresholdDetected
        }

        if (shouldTrigger) {
            lastTriggerTime = currentTime
            handler.post {
                Log.d("MotionDetectorML", "Theft detected! [Threshold: $thresholdDetected, ML: $mlDetected]")
                onTheftDetected()
            }
        }
    }

    /**
     * Threshold-based detection (original logic)
     */
    private fun checkThresholdDetection(): Boolean {
        val adaptiveAccelThreshold = accelerationThreshold * (1.5f - riskScore)
        val adaptiveRotThreshold = rotationThreshold * (1.5f - riskScore)

        return (lastAccelerationMagnitude > adaptiveAccelThreshold &&
                lastRotationMagnitude > adaptiveRotThreshold)
    }

    /**
     * ML-based detection (requires trained model)
     * Placeholder - actual implementation needs TensorFlow Lite
     */
    private fun checkMLDetection(): Boolean {
        if (!mlModelAvailable || sensorHistory.size < WINDOW_SIZE) return false

        // TODO: Implement actual ML inference
        // For now: confidence > 0.90 acts like second threshold
        
        // Placeholder: Simple heuristic for testing
        val hasHighAccel = sensorHistory.any { 
            calculateMagnitude(it.sliceArray(0..2)) > 20f 
        }
        val hasHighRotation = sensorHistory.any { 
            calculateMagnitude(it.sliceArray(3..5)) > 3f 
        }
        
        lastConfidence = if (hasHighAccel && hasHighRotation) 0.95f else 0.2f
        
        return lastConfidence > 0.90f
    }

    /**
     * Record sensor data for ML window
     */
    private fun recordSensorData() {
        val combined = currentAcceleration + currentRotation
        sensorHistory.add(combined.clone())

        if (sensorHistory.size > WINDOW_SIZE) {
            sensorHistory.removeAt(0)  // Keep sliding window
        }
    }

    fun updateRiskScore(score: Float) {
        riskScore = score.coerceIn(0f, 1f)
    }

    fun updateSensitivity(accelThreshold: Float, rotationThreshold: Float) {
        this.accelerationThreshold = accelThreshold
        this.rotationThreshold = rotationThreshold
    }

    fun updateDetectionMode(mode: DetectionMode) {
        detectionMode = mode
        Log.d("MotionDetectorML", "Detection mode changed to: $mode")
    }

    fun initializeMLModel(context: Context) {
        // TODO: Load TensorFlow Lite model from resources
        // val modelBuffer = loadModelFile(context, R.raw.snatch_detector_model)
        // tfliteInterpreter = Interpreter(modelBuffer)
        // mlModelAvailable = true
        
        Log.d("MotionDetectorML", "ML model initialization skipped (not yet implemented)")
        mlModelAvailable = false
    }

    fun getDetectionStatus(): String {
        return """
            Detection Mode: $detectionMode
            Threshold-based: ${if (checkThresholdDetection()) "🔴 TRIGGERED" else "✅ NORMAL"}
            ML-based: ${if (mlDetected()) "🔴 TRIGGERED" else "✅ NORMAL"}
            ML Confidence: ${"%.2f".format(lastConfidence)}
            Accel: ${"%.2f".format(lastAccelerationMagnitude)} (threshold: ${"%.2f".format(accelerationThreshold)})
            Rotation: ${"%.2f".format(lastRotationMagnitude)} (threshold: ${"%.2f".format(rotationThreshold)})
            Risk Score: $riskScore
        """.trimIndent()
    }

    private fun mlDetected(): Boolean {
        return mlModelAvailable && sensorHistory.size >= WINDOW_SIZE && checkMLDetection()
    }
}

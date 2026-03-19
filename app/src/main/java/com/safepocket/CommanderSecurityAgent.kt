package com.safepocket

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import kotlin.math.sqrt

/**
 * CommanderSecurityAgent applies scenario-based hardening actions when theft risk rises.
 */
class CommanderSecurityAgent(private val activity: Activity) {

    enum class RiskLevel {
        LOW,
        MEDIUM,
        HIGH
    }

    enum class SituationType {
        VERIFIED_SNATCH,
        TEMPORAL_SIGNATURE_CONFIRMED,
        VIOLENT_MOTION_BURST,
        COMBINED_HIGH_MOTION,
        REPEATED_TRANSFER_PATTERN,
        MODERATE_ANOMALY,
        POSSIBLE_FALSE_POSITIVE,
        STABLE_MONITORING,
        UNKNOWN
    }

    data class ScenarioInput(
        val acceleration: FloatArray,
        val rotation: FloatArray,
        val riskScore: Float,
        val temporalConfidence: Float = 0f,
        val temporalExplanation: String = ""
    )

    data class CommanderResult(
        val situationType: SituationType,
        val riskLevel: RiskLevel,
        val lockTaskEnabled: Boolean,
        val deviceLocked: Boolean,
        val batterySaverRequested: Boolean,
        val adminPromptShown: Boolean,
        val shutdownGuardNote: String,
        val summary: String
    )

    private data class SituationEvaluation(
        val situationType: SituationType,
        val riskLevel: RiskLevel,
        val rationale: String
    )

    private val appContext = activity.applicationContext
    private val prefs = appContext.getSharedPreferences(AlertPreferences.PREFS_NAME, Context.MODE_PRIVATE)
    private val devicePolicyManager =
        appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val adminComponent = ComponentName(appContext, SafePocketDeviceAdminReceiver::class.java)

    fun execute(input: ScenarioInput): CommanderResult {
        val evaluation = evaluateSituation(input)

        var lockTaskEnabled = false
        var deviceLocked = false
        var batterySaverRequested = false
        var adminPromptShown = false

        when (evaluation.situationType) {
            SituationType.VERIFIED_SNATCH,
            SituationType.TEMPORAL_SIGNATURE_CONFIRMED,
            SituationType.VIOLENT_MOTION_BURST,
            SituationType.COMBINED_HIGH_MOTION,
            SituationType.REPEATED_TRANSFER_PATTERN -> {
                lockTaskEnabled = enableContainmentMode()
                deviceLocked = lockDeviceNowIfPossible()
                if (!deviceLocked && !devicePolicyManager.isAdminActive(adminComponent)) {
                    adminPromptShown = promptEnableDeviceAdmin()
                }
                batterySaverRequested = requestBatterySaverScreen()
            }

            SituationType.MODERATE_ANOMALY,
            SituationType.UNKNOWN -> {
                lockTaskEnabled = enableContainmentMode()
                batterySaverRequested = requestBatterySaverScreen()
            }

            SituationType.POSSIBLE_FALSE_POSITIVE,
            SituationType.STABLE_MONITORING -> {
                // Low risk: monitor only.
            }
        }

        val shutdownGuardNote =
            "Android does not allow a normal app to fully disable device power-off; lock mode is applied as strongest safe guard."

        val summary = buildString {
            append("Commander ${evaluation.riskLevel.name} [${evaluation.situationType.name}]: ")
            append(if (lockTaskEnabled) "containment ON" else "containment limited")
            append(", ")
            append(if (deviceLocked) "device locked" else "device lock pending admin")
            append(", ")
            append(
                if (powerManager.isPowerSaveMode) {
                    "battery saver active"
                } else if (batterySaverRequested) {
                    "battery saver requested"
                } else {
                    "battery saver manual"
                }
            )
            append(", shutdown guard: system-limited")
            append(". Decision: ${evaluation.rationale}")
        }

        prefs.edit().putString(AlertPreferences.KEY_COMMANDER_STATUS, summary).apply()

        return CommanderResult(
            situationType = evaluation.situationType,
            riskLevel = evaluation.riskLevel,
            lockTaskEnabled = lockTaskEnabled,
            deviceLocked = deviceLocked,
            batterySaverRequested = batterySaverRequested,
            adminPromptShown = adminPromptShown,
            shutdownGuardNote = shutdownGuardNote,
            summary = summary
        )
    }

    private fun evaluateSituation(input: ScenarioInput): SituationEvaluation {
        val accelMagnitude = sqrt(
            input.acceleration[0] * input.acceleration[0] +
                input.acceleration[1] * input.acceleration[1] +
                input.acceleration[2] * input.acceleration[2]
        )

        val rotationMagnitude = sqrt(
            input.rotation[0] * input.rotation[0] +
                input.rotation[1] * input.rotation[1] +
                input.rotation[2] * input.rotation[2]
        )

        val temporalConfidence = input.temporalConfidence.coerceIn(0f, 1f)
        val hasBurstWord = input.temporalExplanation.contains("burst", ignoreCase = true)
        val hasCoupledWord = input.temporalExplanation.contains("coupled", ignoreCase = true)

        val highMotion = accelMagnitude >= 20f && rotationMagnitude >= 3.0f
        val violentMotion = accelMagnitude >= 24f && rotationMagnitude >= 3.5f
        val repeatedTransferPattern = (hasBurstWord || hasCoupledWord) && temporalConfidence >= 0.7f

        return when {
            input.riskScore >= 0.95f && temporalConfidence >= 0.9f -> SituationEvaluation(
                situationType = SituationType.VERIFIED_SNATCH,
                riskLevel = RiskLevel.HIGH,
                rationale = "Sensor and temporal confidence both indicate a verified theft event"
            )

            temporalConfidence >= 0.85f && highMotion -> SituationEvaluation(
                situationType = SituationType.TEMPORAL_SIGNATURE_CONFIRMED,
                riskLevel = RiskLevel.HIGH,
                rationale = "Temporal signature confirms sustained abnormal motion"
            )

            violentMotion -> SituationEvaluation(
                situationType = SituationType.VIOLENT_MOTION_BURST,
                riskLevel = RiskLevel.HIGH,
                rationale = "Extreme acceleration and rotation indicate forceful handling"
            )

            input.riskScore >= 0.82f || highMotion -> SituationEvaluation(
                situationType = SituationType.COMBINED_HIGH_MOTION,
                riskLevel = RiskLevel.HIGH,
                rationale = "Adaptive risk score and motion envelope exceed high-risk bounds"
            )

            repeatedTransferPattern -> SituationEvaluation(
                situationType = SituationType.REPEATED_TRANSFER_PATTERN,
                riskLevel = RiskLevel.HIGH,
                rationale = "Repeated stop-start motion suggests device handoff or transfer"
            )

            input.riskScore >= 0.62f || temporalConfidence >= 0.6f ||
                accelMagnitude >= 14f || rotationMagnitude >= 2.1f -> SituationEvaluation(
                    situationType = SituationType.MODERATE_ANOMALY,
                    riskLevel = RiskLevel.MEDIUM,
                    rationale = "Anomalous activity present but not yet fully confirmed"
                )

            input.riskScore <= 0.45f && temporalConfidence <= 0.42f -> SituationEvaluation(
                situationType = SituationType.POSSIBLE_FALSE_POSITIVE,
                riskLevel = RiskLevel.LOW,
                rationale = "Signals are weak and likely caused by normal handling"
            )

            input.riskScore < 0.55f && temporalConfidence < 0.5f -> SituationEvaluation(
                situationType = SituationType.STABLE_MONITORING,
                riskLevel = RiskLevel.LOW,
                rationale = "Current telemetry indicates stable and non-threatening activity"
            )

            else -> SituationEvaluation(
                situationType = SituationType.UNKNOWN,
                riskLevel = RiskLevel.MEDIUM,
                rationale = "Insufficient agreement across signals, keep guarded monitoring"
            )
        }
    }

    private fun enableContainmentMode(): Boolean {
        return try {
            activity.startLockTask()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun lockDeviceNowIfPossible(): Boolean {
        return try {
            if (devicePolicyManager.isAdminActive(adminComponent)) {
                devicePolicyManager.lockNow()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun promptEnableDeviceAdmin(): Boolean {
        return try {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Enable SafePocket lock protection for Commander mode."
                )
            }
            activity.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun requestBatterySaverScreen(): Boolean {
        if (powerManager.isPowerSaveMode) {
            return false
        }

        return try {
            val intent = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            activity.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}

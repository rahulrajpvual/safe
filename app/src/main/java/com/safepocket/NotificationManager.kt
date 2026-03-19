package com.safepocket

import android.content.Context
import android.media.RingtoneManager
import android.media.Ringtone
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * NotificationManager: Handle vibrations, sounds, and notifications
 */
class NotificationManager(private val context: Context) {

    private var activeRingtone: Ringtone? = null

    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    enum class AlertPattern {
        QUICK,          // Single short buzz
        URGENT,         // Triple rapid buzz
        SEVERE,         // Long pulse
        CRITICAL        // Repeating pattern
    }

    fun playVibration(pattern: AlertPattern = AlertPattern.URGENT) {
        try {
            if (!vibrator.hasVibrator()) {
                Log.w("NotificationManager", "Device doesn't support vibration")
                return
            }

            val vibrationPattern = when (pattern) {
                AlertPattern.QUICK -> longArrayOf(0, 100)              // 100ms buzz
                AlertPattern.URGENT -> longArrayOf(0, 100, 100, 100)   // Triple buzz
                AlertPattern.SEVERE -> longArrayOf(0, 500, 200, 500)   // Long-pause-long
                AlertPattern.CRITICAL -> longArrayOf(0, 250, 80, 250, 80, 250, 120, 700, 90, 700)  // Strong repeating pulse
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val repeatIndex = if (pattern == AlertPattern.CRITICAL) 0 else -1
                vibrator.vibrate(
                    VibrationEffect.createWaveform(vibrationPattern, repeatIndex),
                    null
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(vibrationPattern, if (pattern == AlertPattern.CRITICAL) 0 else -1)
            }
            
            Log.d("NotificationManager", "Vibration played: $pattern")
        } catch (e: Exception) {
            Log.e("NotificationManager", "Vibration error: ${e.message}")
        }
    }

    fun playSound() {
        try {
            stopAlertTone()
            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val ringtone = RingtoneManager.getRingtone(context, alarmUri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone.isLooping = true
            }
            ringtone.play()
            activeRingtone = ringtone
            Log.d("NotificationManager", "Alert sound played")
        } catch (e: Exception) {
            Log.e("NotificationManager", "Sound error: ${e.message}")
        }
    }

    fun stopAlertTone() {
        try {
            activeRingtone?.stop()
            activeRingtone = null
        } catch (e: Exception) {
            Log.e("NotificationManager", "Stop sound error: ${e.message}")
        }
    }

    fun stopVibration() {
        try {
            vibrator.cancel()
            Log.d("NotificationManager", "Vibration stopped")
        } catch (e: Exception) {
            Log.e("NotificationManager", "Stop vibration error: ${e.message}")
        }
    }

    fun playSOS() {
        // SOS pattern: dot-dot-dot dash-dash-dash dot-dot-dot
        playVibration(AlertPattern.CRITICAL)
    }

    fun playTheftAlert() {
        // Strong combined alert.
        playSound()
        playVibration(AlertPattern.CRITICAL)
    }

    fun stopAllAlerts() {
        stopAlertTone()
        stopVibration()
    }
}

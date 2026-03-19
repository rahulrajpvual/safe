package com.safepocket

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log

/**
 * SnatchDetectionService: Background service for theft detection
 * Monitors sensors continuously and posts events
 */
class SnatchDetectionService : Service() {

    private var detector: MotionDetector? = null

    override fun onCreate() {
        super.onCreate()
        Log.d("SnatchDetectionService", "Service created")
        
        detector = MotionDetector(this) {
            Log.d("SnatchDetectionService", "Theft detected! Broadcasting event...")
            // Send broadcast to notify app
            val intent = Intent("com.safepocket.SNATCH_DETECTED")
            intent.setPackage(packageName)  // Make intent explicit
            sendBroadcast(intent)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d("SnatchDetectionService", "Service started")
        detector?.startMonitoring()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("SnatchDetectionService", "Service destroyed")
        detector?.stopMonitoring()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

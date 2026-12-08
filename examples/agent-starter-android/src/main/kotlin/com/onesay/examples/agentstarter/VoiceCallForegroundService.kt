package com.onesay.examples.agentstarter

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Minimal Android 14+ microphone foreground service matching the `microphone` manifest entry
 * for active voice calls.
 *
 * Audio routing and hardware AEC remain owned exclusively by LiveKit `AudioSwitchHandler`.
 */
class VoiceCallForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("OneSay Voice Call")
            .setContentText("Voice call active")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
        val notification = builder.build()
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Active Voice Calls",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID: String = "onesay_voice_call"
        private const val NOTIFICATION_ID: Int = 1001
    }
}

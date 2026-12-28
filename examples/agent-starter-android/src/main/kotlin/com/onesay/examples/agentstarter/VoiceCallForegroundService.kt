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
 * Microphone foreground service for a voice call. [VoiceCallScreen] starts it in the Start click, while the
 * screen is visible, and stops it when the join fails or the call ends, as LiveKit's own sample does around
 * its call (livekit/client-sdk-android v2.31.0, sample-app-common `ForegroundService` and `CallViewModel`).
 *
 * From Android 11 it enters the foreground with the `microphone` type, which matches the manifest entry and
 * which Android 14 requires. Audio routing and audio focus stay with LiveKit's `AudioSwitchHandler`; echo
 * cancellation is WebRTC's, as LiveKit sets it up.
 */
class VoiceCallForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The stop command comes after the start that brought the service into the foreground, so stopping
        // here keeps Android's rule that a service started with startForegroundService enters the foreground
        // before it stops. stopSelf(startId) stops the service only while no newer start is waiting: a stop
        // that is delivered after the user has started the next call leaves that call's start alone.
        if (intent?.action == ACTION_STOP) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!enterForeground()) {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** Enters the foreground with the `microphone` type from Android 11. False when Android refuses it. */
    private fun enterForeground(): Boolean {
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
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
            true
        } catch (_: SecurityException) {
            // Android 14 and later refuse the microphone type when the app is no longer visible.
            false
        } catch (_: IllegalStateException) {
            false
        }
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
        /** The command [VoiceCallScreen] sends to have the service stop itself. */
        const val ACTION_STOP: String = "com.onesay.examples.agentstarter.action.STOP_VOICE_CALL_SERVICE"
        private const val CHANNEL_ID: String = "onesay_voice_call"
        private const val NOTIFICATION_ID: Int = 1001
    }
}

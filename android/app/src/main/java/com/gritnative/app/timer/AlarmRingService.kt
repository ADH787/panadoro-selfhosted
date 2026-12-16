package com.gritnative.app.timer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.gritnative.app.R
import com.gritnative.app.data.StoreRepository

/**
 * Keeps the completion alarm alive when the app is in the background or the
 * process that finished the phase is about to go away. A finished phase can
 * outlive the timer notification (and a broadcast receiver's goAsync window),
 * so the sound/vibration is owned by a foreground service until the ring is
 * over or the user stops it. SessionAlarmPlayer still follows the ringer mode:
 * ring + vibrate on normal, vibrate only on vibrate, quiet on silent.
 */
class AlarmRingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val stopRunnable = Runnable { finishRing() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureServiceChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                SessionAlarmPlayer.stop()
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                runCatching { manager.cancel(CompletionAlert.NOTIFICATION_ID) }
                finishRing()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val durationMs = intent.getLongExtra(EXTRA_DURATION_MS, DEFAULT_RING_MS)
                    .coerceIn(500L, 60_000L)
                startForeground(NOTIFICATION_ID, buildNotification())
                handler.removeCallbacks(stopRunnable)
                if (StoreRepository.currentSettings.alarmSound) {
                    SessionAlarmPlayer.play(this, durationMs)
                }
                handler.postDelayed(stopRunnable, durationMs + 400L)
                return START_NOT_STICKY
            }
        }
        finishRing()
        return START_NOT_STICKY
    }

    private fun finishRing() {
        handler.removeCallbacks(stopRunnable)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { stopSelf() }
    }

    override fun onDestroy() {
        handler.removeCallbacks(stopRunnable)
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, com.gritnative.app.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, AlarmRingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle("Focus alarm")
            .setContentText("Tap Stop alarm to silence it")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(R.drawable.ic_stat_pause, "Stop alarm", stopIntent)
            .build()
    }

    private fun ensureServiceChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Focus alarm playback",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps the completion alarm alive in the background"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "focus_alarm_ringing"
        const val NOTIFICATION_ID = 2003
        const val ACTION_START = "com.gritnative.app.timer.ALARM_START"
        const val ACTION_STOP = "com.gritnative.app.timer.ALARM_STOP"
        const val EXTRA_DURATION_MS = "duration_ms"
        const val DEFAULT_RING_MS = 20_000L

        /** Starts the foreground ring; returns false only if the platform refuses it. */
        fun start(context: Context, durationMs: Long = DEFAULT_RING_MS): Boolean {
            val intent = Intent(context, AlarmRingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_DURATION_MS, durationMs)
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, AlarmRingService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}

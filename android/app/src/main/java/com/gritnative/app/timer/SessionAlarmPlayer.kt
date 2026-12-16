package com.gritnative.app.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Audible/vibrating fallback for devices where the completion notification
 * cannot sound (notifications denied, channel muted, or a channel created
 * without sound), and the in-app completion ring.
 *
 * The ring always follows the phone's ringer mode: a normal phone plays the
 * alarm tone, a phone on vibrate only buzzes with the same pattern, and a
 * silenced phone stays quiet. The player is held by this singleton for the
 * whole ring, so neither path depends on a short-lived receiver staying alive.
 */
object SessionAlarmPlayer {
    private const val TAG = "GritAlarm"
    /** A completion rings long enough to be found, without being endless. */
    private const val RING_MS = 20_000L
    private val VIBRATION_PATTERN = longArrayOf(0L, 500L, 350L, 500L, 350L, 800L)

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val stopTask = Runnable { stopInternal() }

    fun play(context: Context, durationMs: Long = RING_MS) {
        val app = context.applicationContext
        handler.post {
            stopInternal()
            val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            when (audioManager?.ringerMode) {
                AudioManager.RINGER_MODE_VIBRATE -> startVibration(app, durationMs)
                AudioManager.RINGER_MODE_SILENT -> Unit
                else -> {
                    // A normal phone rings and vibrates, like the system alarm.
                    startSound(app, durationMs)
                    startVibration(app, durationMs)
                }
            }
        }
    }

    private fun startSound(context: Context, durationMs: Long) {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        val next = MediaPlayer()
        try {
            next.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            next.setDataSource(context, uri)
            next.isLooping = true
            next.setOnPreparedListener { prepared ->
                if (prepared === player) {
                    runCatching { prepared.start() }
                }
            }
            next.setOnErrorListener { failed, what, extra ->
                Log.w(TAG, "Alarm playback failed ($what/$extra)")
                if (failed === player) stopInternal()
                true
            }
            player = next
            next.prepareAsync()
            handler.removeCallbacks(stopTask)
            handler.postDelayed(stopTask, durationMs)
        } catch (error: Exception) {
            Log.w(TAG, "Could not prepare the alarm", error)
            runCatching { next.release() }
            player = null
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration(context: Context, durationMs: Long) {
        val deviceVibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        val target = deviceVibrator?.takeIf { it.hasVibrator() } ?: return
        runCatching {
            val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                VibrationEffect.createWaveform(VIBRATION_PATTERN, 0)
            } else {
                null
            }
            if (effect != null) {
                target.vibrate(effect)
            } else {
                target.vibrate(VIBRATION_PATTERN, 0)
            }
            vibrator = target
            handler.removeCallbacks(stopTask)
            handler.postDelayed(stopTask, durationMs)
        }.onFailure { Log.w(TAG, "Could not vibrate the alarm", it) }
    }

    fun stop() {
        handler.post { stopInternal() }
    }

    private fun stopInternal() {
        handler.removeCallbacks(stopTask)
        player?.let { current ->
            runCatching { if (current.isPlaying) current.stop() }
            runCatching { current.release() }
        }
        player = null
        vibrator?.let { current -> runCatching { current.cancel() } }
        vibrator = null
    }
}

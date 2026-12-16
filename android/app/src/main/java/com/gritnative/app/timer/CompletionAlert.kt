package com.gritnative.app.timer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gritnative.app.MainActivity
import com.gritnative.app.AppForeground
import com.gritnative.app.R
import com.gritnative.app.data.StoreRepository
import com.gritnative.app.data.PhaseCompletion
import com.gritnative.app.data.formatMinutesShort

/** Sound, vibration and a high-priority notification when a phase ends. */
object CompletionAlert {
    const val CHANNEL_ALARM = "focus_alarm"
    const val CHANNEL_VIBRATE = "focus_alarm_vibrate"
    const val CHANNEL_QUIET = "focus_alarm_quiet"
    @Deprecated("Old combined silent channel; kept so existing installs can ignore it.")
    const val CHANNEL_SILENT = "focus_alarm_silent"
    const val NOTIFICATION_ID = 2002

    private val VIBRATION_PATTERN = longArrayOf(0L, 500L, 350L, 500L, 350L, 800L)

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val alarmChannel = NotificationChannel(
            CHANNEL_ALARM,
            "Focus alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Plays when a focus session or break ends"
            enableVibration(true)
            vibrationPattern = VIBRATION_PATTERN
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        val vibrateChannel = NotificationChannel(
            CHANNEL_VIBRATE,
            "Focus alarms (vibrate)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Vibrates when a focus session or break ends in vibrate mode"
            enableVibration(true)
            vibrationPattern = VIBRATION_PATTERN
            setSound(null, null)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        val quietChannel = NotificationChannel(
            CHANNEL_QUIET,
            "Focus alarms (silent)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Shows phase changes without sound or vibration"
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(alarmChannel)
        manager.createNotificationChannel(vibrateChannel)
        manager.createNotificationChannel(quietChannel)
    }

    fun notifyCompletion(context: Context, completion: PhaseCompletion) {
        createChannels(context)
        // Only the device that last drove the timer alarms. Every other
        // signed-in device records the finished phase quietly, so one
        // session can never ring on the whole account at once.
        if (completion.ownerDevice.isNotBlank() && completion.ownerDevice != StoreRepository.deviceId) {
            return
        }
        val settings = StoreRepository.currentSettings
        val inApp = AppForeground.isForeground
        if (inApp) {
            // The full-screen overlay owns the moment while the app is on
            // screen: no completion notification is posted at all, so no
            // channel can beep or buzz behind it. One ring, one stop button,
            // and a double alarm is impossible. The background path below
            // keeps the notification alarm for when the app is not visible.
            CompletionAlarm.start(context, completion)
            return
        }
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        val ringerMode = audioManager?.ringerMode ?: android.media.AudioManager.RINGER_MODE_NORMAL
        val vibrateOnly = settings.alarmSound &&
            ringerMode == android.media.AudioManager.RINGER_MODE_VIBRATE
        val audible = settings.alarmSound &&
            ringerMode == android.media.AudioManager.RINGER_MODE_NORMAL

        // In vibrate mode the foreground ring service owns the buzz so a
        // denied notification, a quiet channel or Focus DND cannot swallow it.
        // The notification is still posted as a heads-up visual (quiet channel),
        // and if the service refuses to start we fall back to the vibrate
        // notification channel itself.
        var directRing = false
        var ringDuration = if (completion.focusCompleted) 20_000L else 4_000L
        if (vibrateOnly) {
            directRing = AlarmRingService.start(context, ringDuration)
        }
        val channel = when {
            audible -> CHANNEL_ALARM
            vibrateOnly -> if (directRing) CHANNEL_QUIET else CHANNEL_VIBRATE
            else -> CHANNEL_QUIET
        }
        val finishedFocus = completion.focusCompleted
        val tagName = completion.tag?.name ?: "Focus"
        val title = if (finishedFocus) "Focus complete · $tagName" else "Break complete"
        val minutes = completion.session?.let { (it.durationSec / 60.0).toInt() }?.coerceAtLeast(1)
        val text = when {
            finishedFocus && completion.session != null ->
                "${formatMinutesShort(minutes ?: 0)} banked. ${completion.next.phase.let {
                    if (it == "longBreak") "Long break is ready." else "Short break is ready."
                }}"
            finishedFocus -> "Time for a break."
            else -> "The next focus session is ready."
        }
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, AlarmRingService::class.java).setAction(AlarmRingService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.ic_stat_pause, "Stop alarm", stopIntent)
        if (channel == CHANNEL_QUIET) {
            builder.setSilent(true)
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            // Pre-O has no channels; give the notification its own pattern.
            builder.setVibrate(VIBRATION_PATTERN)
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        }
        // In normal mode the system alarm channel handles ring + vibration.
        // If notifications are denied, the channel was muted, or our own focus
        // DND is holding the phone quiet, let the foreground ring service play
        // the alarm itself (normal -> sound + vibration, vibrate -> vibration).
        if (audible && !directRing &&
            (!notificationAlarmCanSound(context) || FocusDnd.isBlocking)
        ) {
            directRing = AlarmRingService.start(context, ringDuration)
            if (!directRing) SessionAlarmPlayer.play(context, ringDuration)
        }
    }

    private fun notificationAlarmCanSound(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = manager.getNotificationChannel(CHANNEL_ALARM) ?: return true
        return channel.importance != NotificationManager.IMPORTANCE_NONE && channel.sound != null
    }
}

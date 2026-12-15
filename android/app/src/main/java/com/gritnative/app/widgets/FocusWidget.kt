package com.gritnative.app.widgets

import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import com.gritnative.app.R
import com.gritnative.app.data.AppSettings
import com.gritnative.app.data.Store
import com.gritnative.app.data.activeTag
import com.gritnative.app.data.computeSecondsLeft
import com.gritnative.app.data.elapsedSecondsExact
import com.gritnative.app.data.focusMinutesInRange
import com.gritnative.app.data.formatClock
import com.gritnative.app.data.formatMinutesShort
import com.gritnative.app.data.progress
import com.gritnative.app.data.sessionsInRange
import com.gritnative.app.data.tagById

class FocusWidget : BaseGritWidget() {
    @Composable
    override fun WidgetContent(store: Store, settings: AppSettings, colors: WidgetColors) {
        FocusWidgetContent(store, colors)
    }
}

class FocusWidgetReceiver : GlanceAppWidgetReceiver() {
    // The shared instance matters: updates resolve widget ids through the
    // instance the receiver hosted, so a fresh one here would leave pinned
    // widgets stale.
    override val glanceAppWidget: GlanceAppWidget = GritWidgetHost.focus
}

@Composable
internal fun FocusWidgetContent(store: Store, colors: WidgetColors) {
    val context = LocalContext.current
    val size = LocalSize.current
    val timer = store.timer
    val tag = timer?.let { store.tagById(it.tagId) } ?: store.activeTag
    val running = timer?.running == true
    val secondsLeft = timer?.let { computeSecondsLeft(it) }
        ?: ((tag?.focusMinutes ?: 25) * 60)
    val progress = timer?.progress() ?: 0f
    val phase = when (timer?.phase) {
        "shortBreak" -> "Short break"
        "longBreak" -> "Long break"
        else -> "Focus"
    }
    val widthDp = size.width.value
    val heightDp = size.height.value
    val dense = heightDp < 150f || widthDp < 205f
    val tiny = heightDp < 118f || widthDp < 150f
    val compact = heightDp < 185f || widthDp < 215f
    val roomy = widthDp >= 250f && heightDp >= 230f
    val controlsLabel = if (running) "Pause" else if (timer != null && secondsLeft > 0) "Resume" else "Start"
    val controlsIcon = if (running) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
    val cycle = timer?.let {
        "Cycle ${it.cycle.coerceAtLeast(1)}/${tag?.cycles ?: 4}"
    } ?: (tag?.let { "${it.focusMinutes}m focus" } ?: "Ready")
    val openAction = openGritAction(context, "focus")

    GritWidgetRoot(colors, dense = dense) {
        WidgetHeader(
            icon = R.drawable.ic_widget_timer,
            title = if (timer == null) "Focus" else phase,
            subtitle = tag?.name ?: "Pick a focus tag",
            colors = colors,
            trailing = if (tiny) null else cycle,
            dense = dense,
            action = openAction
        )
        Spacer(GlanceModifier.height(if (dense) 4.dp else 8.dp))
        val clockSp = when {
            tiny -> 23f
            dense -> 26f
            compact -> 31f
            roomy -> 46f
            else -> 38f
        }
        if (running && timer != null) {
            // A real Chronometer ticks the countdown itself every second on
            // the launcher, so the widget stays live without waking the app
            // or flooding WorkManager with one update per second.
            val now = System.currentTimeMillis()
            val leftMs = (
                (timer.durationSec.coerceAtLeast(1) - elapsedSecondsExact(timer, now))
                    .coerceAtLeast(0.0) * 1000.0
                ).toLong()
            val clockViews = RemoteViews(context.packageName, R.layout.widget_focus_clock).apply {
                setChronometer(
                    R.id.widget_focus_chronometer,
                    SystemClock.elapsedRealtime() + leftMs,
                    null,
                    true
                )
                setChronometerCountDown(R.id.widget_focus_chronometer, true)
                setTextColor(R.id.widget_focus_chronometer, colors.primary.toArgb())
                setTextViewTextSize(
                    R.id.widget_focus_chronometer,
                    TypedValue.COMPLEX_UNIT_SP,
                    clockSp
                )
            }
            AndroidRemoteViews(
                remoteViews = clockViews,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height((clockSp * 1.22f).dp)
            )
        } else {
            WidgetText(
                text = formatClock(secondsLeft),
                color = colors.text,
                size = clockSp.sp,
                weight = FontWeight.Bold
            )
        }
        if (heightDp >= 112f) {
            Spacer(GlanceModifier.height(if (dense) 3.dp else 6.dp))
            WidgetProgress(progress, colors, height = if (dense) 5.dp else 6.dp)
        }
        if (!compact) {
            Spacer(GlanceModifier.height(3.dp))
            WidgetText(
                text = when {
                    timer == null -> "Tap start to begin a session"
                    running -> "Running · tap pause when you need a breath"
                    secondsLeft <= 0 -> "Session complete"
                    else -> "Paused · your place is saved"
                },
                color = colors.subtext,
                size = 10.sp,
                maxLines = 1
            )
        }
        Spacer(GlanceModifier.height(if (dense) 5.dp else 9.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetPrimaryAction(
                label = controlsLabel,
                icon = controlsIcon,
                colors = colors,
                action = actionRunCallback<ToggleTimerAction>(),
                height = if (dense) 30.dp else 36.dp
            )
            if (!tiny && timer != null) {
                Spacer(GlanceModifier.width(7.dp))
                WidgetTextAction(
                    label = "Skip",
                    icon = R.drawable.ic_widget_skip,
                    colors = colors,
                    action = actionRunCallback<SkipTimerAction>(),
                    height = if (dense) 30.dp else 36.dp
                )
            }
            Spacer(GlanceModifier.defaultWeight())
            if (!tiny) {
                WidgetTextAction(
                    label = "Open",
                    icon = R.drawable.ic_widget_arrow,
                    colors = colors,
                    action = openAction,
                    height = if (dense) 30.dp else 36.dp
                )
            } else {
                Row(
                    modifier = GlanceModifier
                        .height(30.dp)
                        .cornerRadius(15.dp)
                        .background(colors.surfaceHigh)
                        .clickable(openAction)
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WidgetIcon(R.drawable.ic_widget_arrow, colors.primary, 15.dp)
                }
            }
        }
        if (roomy) {
            Spacer(GlanceModifier.height(10.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetStat(
                    label = "Focused today",
                    value = formatMinutesShort(store.focusMinutesInRange(1)),
                    colors = colors,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(GlanceModifier.width(8.dp))
                WidgetStat(
                    label = "Sessions",
                    value = store.sessionsInRange(1, "focus").size.toString(),
                    colors = colors,
                    modifier = GlanceModifier.defaultWeight()
                )
            }
        }
    }
}

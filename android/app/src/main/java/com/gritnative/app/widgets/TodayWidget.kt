package com.gritnative.app.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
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
import com.gritnative.app.data.Habit
import com.gritnative.app.data.Store
import com.gritnative.app.data.currentStreak
import com.gritnative.app.data.dateKey
import com.gritnative.app.data.habitDone
import com.gritnative.app.data.habitValue
import com.gritnative.app.data.todayHabits
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class TodayWidget : BaseGritWidget() {
    @Composable
    override fun WidgetContent(store: Store, settings: AppSettings, colors: WidgetColors) {
        TodayWidgetContent(store, colors)
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    // Shared with the updater so refreshes reach the pinned ids.
    override val glanceAppWidget: GlanceAppWidget = GritWidgetHost.today
}

@Composable
internal fun TodayWidgetContent(store: Store, colors: WidgetColors) {
    val context = LocalContext.current
    val size = LocalSize.current
    val today = dateKey()
    val habits = store.todayHabits
    val total = habits.size
    val done = habits.count { store.habitDone(it, today) }
    val progress = if (total == 0) 0f else done.toFloat() / total

    val widthDp = size.width.value
    val heightDp = size.height.value
    val dense = heightDp < 150f || widthDp < 205f
    val tiny = heightDp < 118f || widthDp < 150f
    val narrow = widthDp < 190f
    val date = LocalDate.now().format(
        DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())
    )
    val openAction = openGritAction(context, "today")

    // Rows + the optional "+N more" line share Glance's ten-child Column cap.
    val rowHeight = if (dense) 27f else 34f
    val listSpace = (heightDp - if (dense) 62f else 92f).coerceAtLeast(rowHeight)
    val fitRows = (listSpace / rowHeight).toInt().coerceIn(1, 8)
    val maxRows = if (total <= fitRows) total else (fitRows - 1).coerceAtLeast(1)
    val showFooter = !tiny

    GritWidgetRoot(colors, dense = dense) {
        WidgetHeader(
            icon = R.drawable.ic_widget_sun,
            title = if (tiny) "Today" else "Habits",
            subtitle = if (dense) "" else "$date · $done of $total done",
            colors = colors,
            trailing = if (total == 0) null else "$done/$total",
            dense = dense,
            action = openAction
        )
        Spacer(GlanceModifier.height(if (dense) 5.dp else 8.dp))
        WidgetProgress(
            progress = progress,
            colors = colors,
            height = if (dense) 5.dp else 6.dp
        )
        Spacer(GlanceModifier.height(if (dense) 5.dp else 8.dp))
        if (total == 0) {
            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetText(
                    text = "A clear day.",
                    color = colors.text,
                    size = if (dense) 14.sp else 16.sp,
                    weight = FontWeight.Bold
                )
                Spacer(GlanceModifier.height(2.dp))
                WidgetText(
                    text = "No habits scheduled today.",
                    color = colors.subtext,
                    size = 10.sp,
                    maxLines = 2
                )
            }
        } else {
            Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                habits.take(maxRows).forEach { habit ->
                    WidgetHabitRow(
                        store = store,
                        habit = habit,
                        isDone = store.habitDone(habit, today),
                        today = today,
                        colors = colors,
                        dense = dense,
                        narrow = narrow
                    )
                }
                if (total > maxRows) {
                    WidgetText(
                        text = "+${total - maxRows} more",
                        color = colors.subtext,
                        size = 9.sp,
                        modifier = GlanceModifier.padding(top = 1.dp)
                    )
                }
            }
        }
        if (showFooter) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetText(
                    text = when {
                        total == 0 -> "Tap to plan a habit"
                        done == total -> "All clear. Nicely done."
                        else -> "${total - done} left · tap to check in"
                    },
                    color = colors.subtext,
                    size = 9.sp,
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1
                )
                WidgetTextAction(
                    label = "Open",
                    icon = R.drawable.ic_widget_arrow,
                    colors = colors,
                    action = openAction,
                    height = if (dense) 28.dp else 32.dp
                )
            }
        }
    }
}

@Composable
private fun WidgetHabitRow(
    store: Store,
    habit: Habit,
    isDone: Boolean,
    today: String,
    colors: WidgetColors,
    dense: Boolean,
    narrow: Boolean
) {
    val value = store.habitValue(habit.id, today)
    val streak = store.currentStreak(habit, today)
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .cornerRadius(10.dp)
                .clickable(
                    actionRunCallback<ToggleHabitAction>(
                        actionParametersOf(HabitIdKey to habit.id)
                    )
                )
                .padding(vertical = if (dense) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetCheck(isDone, colors, if (dense) 20.dp else 23.dp)
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                WidgetText(
                    text = habit.name,
                    color = if (isDone) colors.subtext else colors.text,
                    size = if (dense) 10.5.sp else 12.sp,
                    weight = if (isDone) FontWeight.Normal else FontWeight.Medium,
                    maxLines = 1
                )
                if (!dense && !narrow && streak > 0) {
                    WidgetText(
                        text = "$streak day streak",
                        color = colors.subtext,
                        size = 9.sp
                    )
                }
            }
        }
        if (habit.target > 1) {
            Spacer(GlanceModifier.width(4.dp))
            Row(
                modifier = GlanceModifier
                    .cornerRadius(10.dp)
                    .background(colors.surfaceHigh)
                    .clickable(
                        actionRunCallback<IncrementHabitAction>(
                            actionParametersOf(HabitIdKey to habit.id)
                        )
                    )
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetText(
                    text = "$value/${habit.target}",
                    color = if (isDone) colors.success else colors.text,
                    size = 9.5.sp,
                    weight = FontWeight.Bold
                )
                if (!isDone) {
                    Spacer(GlanceModifier.width(3.dp))
                    WidgetIcon(R.drawable.ic_widget_add, colors.primary, 11.dp)
                }
            }
        } else if (isDone && !narrow) {
            WidgetText(
                text = "Done",
                color = colors.success,
                size = 9.5.sp,
                weight = FontWeight.Bold
            )
        }
    }
}

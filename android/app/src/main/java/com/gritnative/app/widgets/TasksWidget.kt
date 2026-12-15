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
import androidx.glance.layout.Box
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
import com.gritnative.app.data.Task
import com.gritnative.app.data.addDays
import com.gritnative.app.data.dateKey
import com.gritnative.app.data.openTaskCount
import com.gritnative.app.data.overdueTaskCount
import com.gritnative.app.data.relativeDay
import com.gritnative.app.data.taskFiltered
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class TasksWidget : BaseGritWidget() {
    @Composable
    override fun WidgetContent(store: Store, settings: AppSettings, colors: WidgetColors) {
        TasksWidgetContent(store, colors)
    }
}

class TasksWidgetReceiver : GlanceAppWidgetReceiver() {
    // Shared with the updater so refreshes reach the pinned ids.
    override val glanceAppWidget: GlanceAppWidget = GritWidgetHost.tasks
}

@Composable
internal fun TasksWidgetContent(store: Store, colors: WidgetColors) {
    val context = LocalContext.current
    val size = LocalSize.current
    val today = dateKey()
    val due = store.taskFiltered("today", today)
    val open = store.taskFiltered("open", today)
    val shown = if (due.isNotEmpty()) due else open
    val overdue = store.overdueTaskCount(today)
    val openCount = store.openTaskCount()

    val widthDp = size.width.value
    val heightDp = size.height.value
    val dense = heightDp < 150f || widthDp < 205f
    val tiny = heightDp < 118f || widthDp < 150f
    val narrow = widthDp < 190f
    val date = LocalDate.now().format(
        DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())
    )
    val openAction = openGritAction(context, "tasks")

    val rowHeight = if (dense) 28f else 36f
    val listSpace = (heightDp - if (dense) 62f else 92f).coerceAtLeast(rowHeight)
    val fitRows = (listSpace / rowHeight).toInt().coerceIn(1, 8)
    val maxRows = if (shown.size <= fitRows) shown.size else (fitRows - 1).coerceAtLeast(1)
    val showFooter = !tiny

    GritWidgetRoot(colors, dense = dense) {
        WidgetHeader(
            icon = R.drawable.ic_widget_tasks,
            title = "Tasks",
            subtitle = if (dense) {
                ""
            } else if (due.isEmpty() && openCount > 0) {
                "$date · clear runway"
            } else {
                "$date · ${due.size} due"
            },
            colors = colors,
            trailing = if (openCount > 0) "$openCount open" else null,
            dense = dense,
            action = openAction
        )
        Spacer(GlanceModifier.height(if (dense) 5.dp else 8.dp))
        if (shown.isEmpty()) {
            Column(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetText(
                    text = "Nothing waiting.",
                    color = colors.text,
                    size = if (dense) 14.sp else 16.sp,
                    weight = FontWeight.Bold
                )
                Spacer(GlanceModifier.height(2.dp))
                WidgetText(
                    text = "That is the whole list.",
                    color = colors.subtext,
                    size = 10.sp,
                    maxLines = 2
                )
            }
        } else {
            Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                shown.take(maxRows).forEach { task ->
                    WidgetTaskRow(
                        task = task,
                        today = today,
                        colors = colors,
                        dense = dense,
                        narrow = narrow
                    )
                }
                if (shown.size > maxRows) {
                    WidgetText(
                        text = "+${shown.size - maxRows} more",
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
                        openCount == 0 -> "Everything is done"
                        overdue > 0 -> "$overdue overdue · $openCount open"
                        else -> "$openCount open · tap to complete"
                    },
                    color = if (overdue > 0) colors.error else colors.subtext,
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
private fun WidgetTaskRow(
    task: Task,
    today: String,
    colors: WidgetColors,
    dense: Boolean,
    narrow: Boolean
) {
    val priorityColor = when (task.priority) {
        2 -> colors.error
        1 -> colors.tertiary
        else -> colors.outline
    }
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .cornerRadius(10.dp)
            .clickable(
                actionRunCallback<ToggleTaskAction>(
                    actionParametersOf(TaskIdKey to task.id)
                )
            )
            .padding(vertical = if (dense) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .width(3.dp)
                .height(if (dense) 18.dp else 24.dp)
                .cornerRadius(2.dp)
                .background(priorityColor)
        ) { }
        Spacer(GlanceModifier.width(7.dp))
        WidgetCheck(false, colors, if (dense) 20.dp else 23.dp)
        Spacer(GlanceModifier.width(8.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            WidgetText(
                text = task.title,
                color = colors.text,
                size = if (dense) 10.5.sp else 12.sp,
                weight = FontWeight.Medium,
                maxLines = 1
            )
            if (!dense && !narrow) {
                val detail = dueDetail(task.due, today)
                if (detail.isNotBlank()) {
                    WidgetText(
                        text = detail,
                        color = if (task.due.isNotEmpty() && task.due < today) {
                            colors.error
                        } else {
                            colors.subtext
                        },
                        size = 9.sp
                    )
                }
            }
        }
        if (task.subtasks.isNotEmpty() && !narrow) {
            Spacer(GlanceModifier.width(4.dp))
            WidgetText(
                text = "${task.subtasks.count { it.done }}/${task.subtasks.size}",
                color = colors.subtext,
                size = 9.sp,
                weight = FontWeight.Medium
            )
        }
    }
}

private fun dueDetail(due: String, today: String): String = when {
    due.isEmpty() -> ""
    due < today -> "Overdue · ${relativeDay(due, today)}"
    due == today -> "Due today"
    due == addDays(today, 1) -> "Tomorrow"
    else -> relativeDay(due, today)
}

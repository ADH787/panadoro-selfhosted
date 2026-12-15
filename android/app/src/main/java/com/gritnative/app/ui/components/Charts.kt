package com.gritnative.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gritnative.app.data.DayTagFocus
import com.gritnative.app.data.HeatCell
import com.gritnative.app.data.dateKey
import com.gritnative.app.ui.theme.Grit
import com.gritnative.app.ui.theme.lerpColor
import com.gritnative.app.ui.theme.tagColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class DonutSlice(
    val name: String,
    val value: Long,
    val color: Color
)

/**
 * A stacked bar chart of focus time per day. Each segment keeps its tag's colour,
 * so one chart answers both "when" and "on what" — the same contract as Grit's
 * desktop chart.
 */
@Composable
fun TagBarChart(
    series: List<DayTagFocus>,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 150.dp,
    showLabels: Boolean = true,
    labelEvery: Int = 1,
    fallbackColor: Color = MaterialTheme.colorScheme.primary,
    goalSeconds: Long = 0L
) {
    val segmentColors = series.map { day ->
        day.segments.map { segment ->
            if (segment.tag != null) tagColors(segment.tag).accent else fallbackColor
        }
    }
    val trackColor = Grit.colors.field
    val labelColor = Grit.colors.subtext
    val enter = remember { Animatable(0f) }
    LaunchedEffect(series.map { it.total }, goalSeconds) {
        enter.snapTo(0f)
        enter.animateTo(1f, tween(720, easing = FastOutSlowInEasing))
    }
    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
        ) {
            if (series.isEmpty()) return@Canvas
            val count = series.size
            val slot = size.width / count
            // Wider slots get a little more air between the capsule bars.
            val gap = (slot * 0.22f).coerceIn(2.5.dp.toPx(), 6.dp.toPx())
            val barWidth = (slot - gap).coerceAtLeast(1f)
            // Scale to the busiest real day, not the goal, so the chart always
            // uses its full height instead of sitting half empty under a tall
            // two-hour goal line.
            val maxValue = (series.maxOfOrNull { it.total.toFloat() } ?: 0f)
                .coerceAtLeast(1f)
            val usableHeight = size.height
            for (index in series.indices) {
                val day = series[index]
                val x = index * slot + gap / 2f
                // The idle track is a full capsule too, so empty days read as
                // part of the design instead of as a flat strip.
                drawRoundRect(
                    color = trackColor.copy(alpha = 0.30f),
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, usableHeight),
                    cornerRadius = CornerRadius(barWidth / 2f)
                )
                if (day.total <= 0L) continue
                val stagger = (enter.value * 1.55f - index.toFloat() / count * 0.55f)
                    .coerceIn(0f, 1f)
                if (stagger <= 0f) continue
                val barHeight = usableHeight * (day.total.toFloat() / maxValue) * stagger
                // Each tag's slice is its own capsule, with a sliver of air
                // between the slices so the stack reads as a tidy column of
                // coloured pills.
                val visibleCount = day.segments.count { it.seconds > 0L }
                val segmentGap = 2.dp.toPx()
                val gapsTotal = (visibleCount - 1).coerceAtLeast(0) * segmentGap
                val colorHeight = (barHeight - gapsTotal).coerceAtLeast(0f)
                var bottom = usableHeight
                var drawn = 0
                day.segments.forEachIndexed { segmentIndex, segment ->
                    if (segment.seconds <= 0L) return@forEachIndexed
                    if (drawn > 0) bottom -= segmentGap
                    val height = (colorHeight * segment.seconds.toFloat() /
                        day.total.coerceAtLeast(1L)).coerceAtLeast(0.5f)
                    val color = segmentColors[index].getOrElse(segmentIndex) { fallbackColor }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, bottom - height),
                        size = Size(barWidth, height),
                        cornerRadius = CornerRadius(min(barWidth / 2f, height / 2f))
                    )
                    bottom -= height
                    drawn++
                }
            }
            if (goalSeconds > 0L && goalSeconds.toFloat() <= maxValue) {
                val y = usableHeight * (1f - goalSeconds.toFloat() / maxValue)
                drawLine(
                    color = labelColor.copy(alpha = 0.6f * enter.value),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f))
                )
            }
        }
        if (showLabels) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                series.forEachIndexed { index, day ->
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (index % labelEvery.coerceAtLeast(1) == 0) {
                            Text(
                                text = day.label,
                                color = labelColor,
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                maxLines = 1,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The rhythm chart with gestures: one finger pans across the days, a pinch
 * spreads or squeezes them — zooming in fits fewer, larger days, zooming out
 * fits more. Everything is drawn in a single canvas so zooming never
 * re-lays-out a row of boxes and cannot flicker; off-screen days are skipped
 * entirely so even years of history pan smoothly.
 */
@Composable
fun ZoomableRhythmChart(
    series: List<DayTagFocus>,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 158.dp,
    fallbackColor: Color = MaterialTheme.colorScheme.primary,
    goalSeconds: Long = 0L,
    visibleDays: Int = 0,
    showDayLabels: Boolean = true
) {
    if (series.isEmpty()) return
    val density = LocalDensity.current
    val trackColor = Grit.colors.field
    val labelColor = Grit.colors.subtext
    val segmentColors = series.map { day ->
        day.segments.map { segment ->
            if (segment.tag != null) tagColors(segment.tag).accent else fallbackColor
        }
    }
    val minDayPx = with(density) { 7.dp.toPx() }
    val maxDayPx = with(density) { 64.dp.toPx() }

    // Pan and zoom live in plain state, and the canvas is the only thing that
    // redraws — no layout pass runs on a gesture, so nothing can jump.
    var dayWidthPx by remember(series.size) { mutableFloatStateOf(0f) }
    var scrollPx by remember(series.size) { mutableFloatStateOf(0f) }
    var measuredViewport by remember(series.size) { mutableFloatStateOf(0f) }

    // The default view fits a sensible window; scroll starts at the newest
    // day, so "today" is what you see without touching anything.
    LaunchedEffect(series.size, measuredViewport > 0f) {
        if (measuredViewport <= 0f) return@LaunchedEffect
        if (dayWidthPx <= 0f) {
            // Never reserve room for days that do not exist: a seven-day
            // series in a fourteen-day window used to fill only half the box.
            val window = if (visibleDays > 0) minOf(visibleDays, series.size)
            else minOf(series.size, 30)
            // Fit the real days to the full width: no maximum cap here, or a
            // short range would sit in the corner with empty space beside it.
            dayWidthPx = (measuredViewport / window.coerceAtLeast(1))
                .coerceAtLeast(minDayPx)
        }
        val content = series.size * dayWidthPx
        scrollPx = (content - measuredViewport).coerceAtLeast(0f)
    }

    val labelPaint = remember(labelColor) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = labelColor.toArgb()
            textSize = with(density) { 9.dp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight + 22.dp)
                .onSizeChanged { measuredViewport = it.width.toFloat() }
                .pointerInput(series.size, minDayPx, maxDayPx, measuredViewport) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        // Never consume the initial down: the parent Stats
                        // scroll must still be able to take over a vertical drag.
                        awaitFirstDown(requireUnconsumed = false)
                        var mode = 0 // 0 undecided, 1 chart pan/zoom, 2 vertical scroll
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (pressed.size > 1 || abs(zoomChange - 1f) > 0.01f) {
                                // Two fingers always mean pinch/zoom on the chart.
                                mode = 1
                                if (dayWidthPx > 0f) {
                                    val zoomFloor = maxOf(minDayPx, measuredViewport / series.size)
                                    val zoomCeiling = maxOf(zoomFloor, maxDayPx)
                                    dayWidthPx = (dayWidthPx * zoomChange).coerceIn(zoomFloor, zoomCeiling)
                                    val content = series.size * dayWidthPx
                                    val maxScroll = (content - measuredViewport).coerceAtLeast(0f)
                                    scrollPx = (scrollPx - panChange.x).coerceIn(0f, maxScroll)
                                }
                                event.changes.forEach { it.consume() }
                            } else {
                                val change = pressed.first()
                                val delta = change.positionChange()
                                if (mode == 0 && (abs(delta.x) > touchSlop || abs(delta.y) > touchSlop)) {
                                    mode = if (abs(delta.x) > abs(delta.y)) 1 else 2
                                }
                                if (mode == 1) {
                                    if (dayWidthPx > 0f) {
                                        val content = series.size * dayWidthPx
                                        val maxScroll = (content - measuredViewport).coerceAtLeast(0f)
                                        scrollPx = (scrollPx - delta.x).coerceIn(0f, maxScroll)
                                    }
                                    change.consume()
                                }
                                // mode == 2: leave the event alone so the
                                // Stats Column scrolls vertically as usual.
                            }
                        }
                    }
                }
        ) {
            if (series.isEmpty() || dayWidthPx <= 0f) return@Canvas
            val chartBottom = size.height - 22.dp.toPx()
            val slot = dayWidthPx
            val gap = (slot * 0.22f).coerceIn(1.5.dp.toPx(), 6.dp.toPx())
            val barWidth = (slot - gap).coerceAtLeast(1f)
            // Scale to the busiest real day, not the goal, so the chart always
            // uses its full height instead of sitting half empty under a tall
            // two-hour goal line.
            val maxValue = (series.maxOfOrNull { it.total.toFloat() } ?: 0f)
                .coerceAtLeast(1f)
            // Only days whose slot intersects the viewport are drawn.
            val firstVisible = floor(scrollPx / slot).toInt().coerceAtLeast(0)
            val lastVisible = ceil((scrollPx + size.width) / slot).toInt()
                .coerceAtMost(series.lastIndex)
            for (index in firstVisible..lastVisible) {
                val day = series[index]
                val x = index * slot - scrollPx + gap / 2f
                drawRoundRect(
                    color = trackColor.copy(alpha = 0.30f),
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, chartBottom),
                    cornerRadius = CornerRadius(barWidth / 2f)
                )
                if (day.total <= 0L) continue
                val barHeight = chartBottom * (day.total.toFloat() / maxValue)
                val visibleCount = day.segments.count { it.seconds > 0L }
                val segmentGap = 2.dp.toPx()
                val gapsTotal = (visibleCount - 1).coerceAtLeast(0) * segmentGap
                val colorHeight = (barHeight - gapsTotal).coerceAtLeast(0f)
                var bottom = chartBottom
                var drawn = 0
                day.segments.forEachIndexed { segmentIndex, segment ->
                    if (segment.seconds <= 0L) return@forEachIndexed
                    if (drawn > 0) bottom -= segmentGap
                    val height = (colorHeight * segment.seconds.toFloat() /
                        day.total.coerceAtLeast(1L)).coerceAtLeast(0.5f)
                    val color = segmentColors[index].getOrElse(segmentIndex) { fallbackColor }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, bottom - height),
                        size = Size(barWidth, height),
                        cornerRadius = CornerRadius(min(barWidth / 2f, height / 2f))
                    )
                    bottom -= height
                    drawn++
                }
            }
            if (goalSeconds > 0L && goalSeconds.toFloat() <= maxValue) {
                val y = chartBottom * (1f - goalSeconds.toFloat() / maxValue)
                drawLine(
                    color = labelColor.copy(alpha = 0.6f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f))
                )
            }
            if (showDayLabels) {
                // Day labels ride the same pan and zoom as the bars.
                val labelEvery = max(1, ceil(34f / slot).toInt())
                for (index in firstVisible..lastVisible) {
                    if (index % labelEvery != 0) continue
                    val x = index * slot - scrollPx + slot / 2f
                    if (x < 0f || x > size.width) continue
                    drawContext.canvas.nativeCanvas.drawText(
                        series[index].label,
                        x,
                        size.height - 4.dp.toPx(),
                        labelPaint
                    )
                }
            }
        }
    }
}

/**
 * A quiet donut of focus time. The middle carries the total for the range and the
 * legend is laid out by the caller.
 */
@Composable
fun FocusDonut(
    slices: List<DonutSlice>,
    centerValue: String,
    centerLabel: String,
    modifier: Modifier = Modifier,
    thickness: Dp = 22.dp
) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(slices.map { it.value }) {
        enter.snapTo(0f)
        enter.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val track = Grit.colors.field
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = thickness.toPx()
            val diameter = (min(size.width, size.height) - strokeWidth).coerceAtLeast(1f)
            val topLeft = Offset(
                x = (size.width - diameter) / 2f,
                y = (size.height - diameter) / 2f
            )
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = Size(diameter, diameter),
                style = Stroke(width = strokeWidth)
            )
            val total = slices.sumOf { it.value.coerceAtLeast(0L) }
            if (total <= 0L) return@Canvas
            var start = -90f
            slices.forEach { slice ->
                val value = slice.value.coerceAtLeast(0L)
                if (value <= 0L) return@forEach
                val sweep = value.toFloat() / total.toFloat() * 360f * enter.value
                drawArc(
                    color = slice.color,
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(diameter, diameter),
                    // Round caps give the ring soft ends — including the
                    // leading edge while the entrance animation sweeps it in.
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerValue,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 26.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            if (centerLabel.isNotBlank()) {
                Text(
                    text = centerLabel,
                    color = Grit.colors.subtext,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Twelve weeks of weeks-aligned focus cells. Columns are weeks, rows are days of
 * the week, and the intensity is deliberately restrained.
 */
@Composable
fun FocusHeatmap(
    values: List<HeatCell>,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    cellSize: Dp? = null,
    cellGap: Dp = 3.dp,
    showLabels: Boolean = true,
    mondayStart: Boolean = true
) {
    if (values.isEmpty()) return
    val weeks = remember(values) { values.chunked(7) }
    val track = Grit.colors.field
    val subtext = Grit.colors.subtext
    val maxValue = remember(values) {
        values.maxOfOrNull { it.value }?.coerceAtLeast(1L) ?: 1L
    }
    val today = dateKey()
    val firstDay = if (mondayStart) 1 else 0
    val labels = remember(mondayStart) {
        (0 until 7).map { index ->
            val day = java.time.DayOfWeek.of(((firstDay + index) % 7).let { if (it == 0) 7 else it })
            day.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault())
        }
    }
    val density = LocalDensity.current
    val enter = remember(values) { Animatable(0f) }
    LaunchedEffect(values) {
        enter.snapTo(0f)
        enter.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
    }
    val labelPaint = remember(subtext, density) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = subtext.toArgb()
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val gapDp = cellGap
        val labelWidth = if (showLabels) 15.dp else 0.dp
        val computedCell = cellSize ?: run {
            val horizontalGaps = gapDp.value * weeks.size
            val available = (maxWidth - labelWidth).value - horizontalGaps
            (available / weeks.size.coerceAtLeast(1)).coerceIn(9f, 24f).dp
        }
        val rows = weeks.maxOfOrNull { it.size } ?: 7
        val height = computedCell * rows + gapDp * (rows - 1).coerceAtLeast(0)
        // One canvas draws all 12x7 cells and the weekday letters. The old
        // version created ~90 composables per heatmap, which made Stats slow
        // to open and stutter while scrolling; a single draw pass is instant.
        Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
            val cellPx = computedCell.toPx()
            val gapPx = gapDp.toPx()
            val labelPx = labelWidth.toPx()
            val cols = weeks.size.coerceAtLeast(1)
            val startX = labelPx + (if (showLabels) gapPx else 0f)
            val revealValue = enter.value
            val total = values.size.coerceAtLeast(1)
            if (showLabels) {
                labelPaint.textSize = cellPx * 0.48f
                val metrics = labelPaint.fontMetrics
                val baselineOffset = -(metrics.ascent + metrics.descent) / 2f
                for (row in 0 until rows) {
                    val cy = row * (cellPx + gapPx) + cellPx / 2f
                    drawContext.canvas.nativeCanvas.drawText(
                        labels.getOrElse(row) { "" },
                        labelPx / 2f,
                        cy + baselineOffset,
                        labelPaint
                    )
                }
            }
            for (weekIndex in 0 until cols) {
                val week = weeks.getOrNull(weekIndex) ?: continue
                val x = startX + weekIndex * (cellPx + gapPx)
                for (dayIndex in week.indices) {
                    val cell = week[dayIndex]
                    val y = dayIndex * (cellPx + gapPx)
                    val reveal = (
                        revealValue * 1.55f -
                            (weekIndex * 7 + dayIndex).toFloat() / total * 0.55f
                        ).coerceIn(0f, 1f)
                    val intensity = if (cell.value <= 0L) 0f
                    else (0.28f + 0.72f * sqrt(cell.value.toFloat() / maxValue.toFloat()))
                        .coerceIn(0f, 1f)
                    val baseColor = if (cell.value <= 0L) {
                        track.copy(alpha = if (cell.future) 0.25f else 0.62f)
                    } else {
                        lerpColor(track, accent, intensity)
                    }
                    val alpha = (if (cell.future) 0.35f else 1f) * (0.25f + 0.75f * reveal)
                    val scale = 0.72f + 0.28f * reveal
                    val inset = cellPx * (1f - scale) / 2f
                    val radius = CornerRadius(cellPx * 0.22f, cellPx * 0.22f)
                    drawRoundRect(
                        color = baseColor.copy(alpha = baseColor.alpha * alpha),
                        topLeft = Offset(x + inset, y + inset),
                        size = Size(cellPx - inset * 2f, cellPx - inset * 2f),
                        cornerRadius = radius
                    )
                    if (cell.date == today) {
                        drawRoundRect(
                            color = accent.copy(alpha = 0.85f * alpha),
                            topLeft = Offset(x + inset, y + inset),
                            size = Size(cellPx - inset * 2f, cellPx - inset * 2f),
                            cornerRadius = radius,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

/** Legend dots used by the stats cards. */
@Composable
fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color)
        )
        Text(
            text = label,
            color = Grit.colors.subtext,
            fontSize = 10.5.sp,
            lineHeight = 13.sp,
            maxLines = 1
        )
    }
}

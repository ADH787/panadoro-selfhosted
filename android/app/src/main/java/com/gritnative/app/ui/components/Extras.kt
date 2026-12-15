package com.gritnative.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gritnative.app.ui.theme.Grit
import com.gritnative.app.ui.theme.LocalPanadoro
import com.gritnative.app.ui.theme.Symbol
import com.gritnative.app.ui.theme.panadoroDropShadow
import com.gritnative.app.ui.theme.panadoroShape
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A Grit progress ring. It can undulate while a timer runs, matching the wavy
 * ring in the quickshell app, and otherwise stays a calm round track.
 */
private const val WAVES = 14.0

@Composable
fun WavyRing(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = Grit.colors.field,
    strokeWidth: Dp = 7.dp,
    amplitude: Dp = 1.8.dp,
    wavy: Boolean = false,
    centerFill: Color? = null,
    content: @Composable BoxScope.() -> Unit = {}
) {
    WavyRingCanvas(
        progress = { progress },
        modifier = modifier,
        color = color,
        track = track,
        strokeWidth = strokeWidth,
        amplitude = amplitude,
        wavy = wavy,
        centerFill = centerFill,
        content = content
    )
}

/**
 * A ring driven by wall-clock time rather than recomposition. While [running]
 * is true the clock updates once per frame, and because the state is read only
 * inside the Canvas draw pass, the rest of the screen does not recompose.
 */
@Composable
fun LiveWavyRing(
    progressAt: (Long) -> Float,
    running: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = Grit.colors.field,
    strokeWidth: Dp = 7.dp,
    amplitude: Dp = 1.8.dp,
    wavy: Boolean = false,
    centerFill: Color? = null,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val clock = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running) {
        if (running) {
            while (true) {
                withFrameMillis { clock.longValue = System.currentTimeMillis() }
            }
        } else {
            clock.longValue = System.currentTimeMillis()
        }
    }
    WavyRingCanvas(
        progress = { progressAt(clock.longValue) },
        modifier = modifier,
        color = color,
        track = track,
        strokeWidth = strokeWidth,
        amplitude = amplitude,
        wavy = wavy,
        centerFill = centerFill,
        content = content
    )
}

@Composable
private fun WavyRingCanvas(
    progress: () -> Float,
    modifier: Modifier,
    color: Color,
    track: Color,
    strokeWidth: Dp,
    amplitude: Dp,
    wavy: Boolean,
    centerFill: Color?,
    content: @Composable BoxScope.() -> Unit
) {
    // The wave never pops between shapes: pausing flattens it and resuming
    // raises it again over one calm motion, exactly like the desktop ring.
    // The animated value is read inside the draw pass only, so the morph
    // invalidates the canvas without recomposing this composable every frame.
    val waveAmount = animateFloatAsState(
        targetValue = if (wavy) 1f else 0f,
        animationSpec = tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "wavy-ring-amount"
    )
    val palette = LocalPanadoro.current
    // Reused across frames so a running ring does not allocate two Paths on
    // every vsync tick.
    val ringPath = remember { Path() }
    val arcPath = remember { Path() }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val blackLine = if (palette != null) 2.8.dp.toPx() else 0f
            // Leave room for the ink outline so it is never sliced off at the
            // edge of the canvas.
            val radius = ((min(size.width, size.height) - stroke - blackLine) / 2f)
                .coerceAtLeast(1f)
            val center = Offset(size.width / 2f, size.height / 2f)
            if (centerFill != null) {
                drawCircle(
                    centerFill,
                    (radius - stroke / 2f - blackLine / 2f).coerceAtLeast(1f),
                    center
                )
            }
            val fraction = progress().coerceIn(0f, 1f)
            val sweep = 360f * fraction
            val wave = amplitude.toPx() * waveAmount.value
            // In the Panadoro skin the ink ring sits underneath the track; a
            // translucent track would let that dark ink bleed through. Flatten
            // the track against the stage fill instead so it reads as the same
            // soft tinted band in both the wavy and straight states.
            val trackColor = if (centerFill != null) {
                com.gritnative.app.ui.theme.lerpColor(
                    centerFill,
                    track.copy(alpha = 1f),
                    track.alpha
                )
            } else {
                track
            }
            if (wave > 0.05f) {
                // While the ring is wavy, the track and the ink edge ride the
                // same wave as the progress arc. A straight circle behind the
                // squiggle would peek out between every crest and trough.
                val ring = wavyArcPath(ringPath, center, radius, wave, 360f)
                if (palette != null) {
                    drawPath(
                        path = ring,
                        color = palette.ink,
                        style = Stroke(width = stroke + blackLine, cap = StrokeCap.Round)
                    )
                }
                drawPath(
                    path = ring,
                    color = trackColor,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                if (fraction > 0.0005f) {
                    val path = wavyArcPath(arcPath, center, radius, wave, sweep)
                    if (palette != null) {
                        drawPath(
                            path = path,
                            color = palette.ink,
                            style = Stroke(width = stroke + blackLine, cap = StrokeCap.Round)
                        )
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            } else {
                if (palette != null) {
                    drawCircle(
                        color = palette.ink,
                        radius = radius,
                        center = center,
                        style = Stroke(width = stroke + blackLine)
                    )
                }
                drawCircle(
                    color = trackColor,
                    radius = radius,
                    center = center,
                    style = Stroke(width = stroke)
                )
                if (fraction > 0.0005f) {
                    val topLeft = Offset(center.x - radius, center.y - radius)
                    val arcSize = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
                    if (palette != null) {
                        drawArc(
                            color = palette.ink,
                            startAngle = -90f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke + blackLine, cap = StrokeCap.Round)
                        )
                    }
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            }
        }
        content()
    }
}

/**
 * The wave hangs on the arc's own degrees, anchored at the twelve-o'clock
 * start, so the pattern stays exactly where it was drawn while the countdown
 * drains — no crawling, no sliding around the dial.
 */
private fun wavyArcPath(
    path: Path,
    center: Offset,
    radius: Float,
    wave: Float,
    sweepDegrees: Float
): Path {
    path.reset()
    if (sweepDegrees <= 0f) return path
    val steps = (sweepDegrees * 0.7f).roundToInt().coerceAtLeast(3)
    for (index in 0..steps) {
        val arcDegrees = sweepDegrees * index / steps
        val theta = Math.toRadians((-90.0 + arcDegrees))
        val ripple = (sin(arcDegrees * Math.PI / 180.0 * WAVES) * wave).toFloat()
        val r = radius + ripple
        val x = center.x + (r * cos(theta)).toFloat()
        val y = center.y + (r * sin(theta)).toFloat()
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    return path
}

data class SegmentOption<T>(val value: T, val label: String, val symbol: String? = null)

/** A compact full-width selector, used for ranges, filters and themes. */
@Composable
fun <T> SegmentedSelector(
    options: List<SegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    accentContainer: Color = MaterialTheme.colorScheme.primaryContainer,
    onAccentContainer: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    val dense = options.size > 3
    val iconSize = if (dense) 13.dp else 15.dp
    val iconGap = if (dense) 3.dp else 5.dp
    val segmentPadding = if (dense) 3.dp else 6.dp
    val labelSize = if (dense) 10.5.sp else 11.5.sp
    val palette = LocalPanadoro.current
    val selectorShape = panadoroShape(1000.dp, seed = 9)
    Surface(
        modifier = modifier.fillMaxWidth().then(
            if (palette != null) {
                Modifier.panadoroDropShadow(selectorShape, offsetY = 3.dp, alpha = 0.45f)
            } else {
                Modifier
            }
        ),
        shape = selectorShape,
        color = Grit.colors.field,
        border = if (palette != null) BorderStroke(2.4.dp, palette.cream) else null
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            options.forEach { option ->
                val active = option.value == selected
                val segmentColor by animateColorAsState(
                    targetValue = if (active) accentContainer else Color.Transparent,
                    animationSpec = tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                    label = "segment-color"
                )
                val segmentContent by animateColorAsState(
                    targetValue = if (active) onAccentContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(220),
                    label = "segment-content"
                )
                val symbolScale by animateFloatAsState(
                    targetValue = if (active) 1.08f else 0.96f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 460f),
                    label = "segment-symbol-scale"
                )
                val segmentShape = if (palette != null) {
                    panadoroShape(16.dp, seed = option.label.hashCode())
                } else {
                    RoundedCornerShape(16.dp)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .then(
                            if (palette != null && active) {
                                Modifier.panadoroDropShadow(segmentShape, offsetY = 2.dp, alpha = 0.4f)
                            } else {
                                Modifier
                            }
                        )
                        .clip(segmentShape)
                        .background(segmentColor)
                        .clickable { onSelect(option.value) }
                        .padding(horizontal = segmentPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (option.symbol != null) {
                        Symbol(
                            option.symbol,
                            modifier = Modifier.scale(symbolScale),
                            size = iconSize,
                            color = segmentContent,
                            filled = active
                        )
                        Box(Modifier.size(iconGap))
                    }
                    Text(
                        text = option.label,
                        color = segmentContent,
                        fontSize = labelSize,
                        lineHeight = (labelSize.value + 2.5f).sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** A rounded card in the app's calm surface language. */
@Composable
fun GritPanel(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    borderColor: Color? = null,
    animateEntrance: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    if (animateEntrance) {
        StaggeredEntry {
            GritPanelSurface(modifier, container, contentPadding, borderColor, content)
        }
    } else {
        // Stats builds several data-heavy panels at once; skipping the staged
        // entrance lets the whole page appear on the first frame instead of
        // composing cards one delay at a time.
        GritPanelSurface(modifier, container, contentPadding, borderColor, content)
    }
}

@Composable
private fun GritPanelSurface(
    modifier: Modifier,
    container: Color,
    contentPadding: PaddingValues,
    borderColor: Color?,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalPanadoro.current
    val shape = panadoroShape(24.dp, seed = 4)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (palette != null) {
                    Modifier.panadoroDropShadow(shape, offsetY = 4.dp, alpha = 0.5f)
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = container,
        border = when {
            palette != null -> BorderStroke(2.6.dp, palette.cream)
            borderColor != null -> BorderStroke(1.dp, borderColor)
            else -> null
        }
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/** Tiny coloured legend item with a shape dot. */
@Composable
fun LegendShape(
    color: Color,
    label: String,
    modifier: Modifier = Modifier,
    shapeName: String = "Cookie4Sided"
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(com.gritnative.app.ui.theme.gritShape(shapeName))
                .background(color)
        )
        Text(
            text = label,
            color = Grit.colors.subtext,
            fontSize = 10.5.sp,
            lineHeight = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

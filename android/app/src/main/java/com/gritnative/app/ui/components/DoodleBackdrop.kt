package com.gritnative.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.gritnative.app.ui.theme.LocalPanadoro
import com.gritnative.app.ui.theme.PanadoroPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The Panadoro sky: softly drifting clouds, twinkling stars, hand-drawn
 * squiggles, dots and a little sprout.
 *
 * The scene is split into two layers. The paper grain, fields and arcs never
 * move, so they are drawn once on a static canvas. The moving elements share a
 * small pool of reusable paths and read their animation state inside the draw
 * pass, so a frame only redraws a handful of light shapes instead of
 * recomposing the whole screen or allocating new geometry 60 times a second.
 */
@Composable
fun DoodleBackdrop(modifier: Modifier = Modifier) {
    val palette = LocalPanadoro.current ?: return
    val transition = rememberInfiniteTransition(label = "doodle-backdrop")
    val drift = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(28_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "doodle-drift"
    )
    val sway = transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(6_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "doodle-sway"
    )
    val bob = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(4_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "doodle-bob"
    )
    val twinkle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2_300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "doodle-twinkle"
    )
    val spin = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(46_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "doodle-spin"
    )
    val paths = remember { DoodlePaths() }

    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            drawStaticDoodleScene(palette)
        }
        Canvas(Modifier.fillMaxSize()) {
            drawAnimatedDoodleScene(
                palette = palette,
                paths = paths,
                drift = drift.value,
                sway = sway.value,
                bob = bob.value,
                twinkle = twinkle.value,
                spin = spin.value
            )
        }
    }
}

private val DoodleStars = floatArrayOf(
    0.08f, 0.30f,
    0.90f, 0.23f,
    0.73f, 0.79f,
    0.21f, 0.66f,
    0.50f, 0.43f,
    0.94f, 0.63f,
    0.06f, 0.93f,
    0.63f, 0.19f
)

private val DoodleDots = floatArrayOf(
    0.14f, 0.52f,
    0.34f, 0.24f,
    0.67f, 0.64f,
    0.46f, 0.80f,
    0.86f, 0.46f,
    0.28f, 0.95f,
    0.78f, 0.91f
)

/** Reusable path scratch space for the animated doodle layer. */
private class DoodlePaths {
    val cloud = Path()
    val star = Path()
    val squiggleA = Path()
    val squiggleB = Path()
    val squiggleC = Path()
    val spiral = Path()
    val stem = Path()
    val leaf = Path()
}

private fun DrawScope.drawStaticDoodleScene(palette: PanadoroPalette) {
    val w = size.width
    val h = size.height
    val cloud = palette.doodle
    val cloudSoft = palette.doodleSoft

    // Paper grain, fixed and subtle on the deep paper.
    val grain = kotlin.random.Random(71)
    repeat(90) {
        val x = grain.nextFloat() * w
        val y = grain.nextFloat() * h
        val radius = (0.5f + grain.nextFloat() * 1.1f).dp.toPx()
        drawCircle(
            color = palette.cream.copy(alpha = 0.035f + grain.nextFloat() * 0.035f),
            radius = radius,
            center = Offset(x, y)
        )
    }

    // Soft blue fields, like a night sky seen through paper.
    drawCircle(
        color = cloudSoft.copy(alpha = 0.10f),
        radius = w * 0.36f,
        center = Offset(w * 0.10f, h * 0.17f)
    )
    drawCircle(
        color = cloud.copy(alpha = 0.08f),
        radius = w * 0.30f,
        center = Offset(w * 0.92f, h * 0.74f)
    )

    // Little arcs.
    drawArc(
        color = palette.blue.copy(alpha = 0.20f),
        startAngle = 200f,
        sweepAngle = 120f,
        useCenter = false,
        topLeft = Offset(w * 0.03f, h * 0.72f),
        size = Size(w * 0.16f, w * 0.16f),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
    )
    drawArc(
        color = palette.cream.copy(alpha = 0.12f),
        startAngle = 20f,
        sweepAngle = 110f,
        useCenter = false,
        topLeft = Offset(w * 0.84f, h * 0.08f),
        size = Size(w * 0.12f, w * 0.12f),
        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawAnimatedDoodleScene(
    palette: PanadoroPalette,
    paths: DoodlePaths,
    drift: Float,
    sway: Float,
    bob: Float,
    twinkle: Float,
    spin: Float
) {
    val w = size.width
    val h = size.height
    val cloud = palette.doodle
    val cloudSoft = palette.doodleSoft

    // Slow clouds.
    drawCloud(
        path = paths.cloud,
        center = Offset(w * (0.10f + 0.72f * drift), h * 0.135f),
        radius = w * 0.105f,
        color = cloud.copy(alpha = 0.20f)
    )
    drawCloud(
        path = paths.cloud,
        center = Offset(w * (0.88f - 0.58f * drift), h * 0.56f),
        radius = w * 0.085f,
        color = cloudSoft.copy(alpha = 0.17f)
    )
    drawCloud(
        path = paths.cloud,
        center = Offset(w * (0.18f + 0.46f * drift), h * 0.885f),
        radius = w * 0.075f,
        color = cloud.copy(alpha = 0.14f)
    )

    // Twinkling four-point stars.
    var index = 0
    while (index * 2 + 1 < DoodleStars.size) {
        val fx = DoodleStars[index * 2]
        val fy = DoodleStars[index * 2 + 1]
        val phase = (twinkle + index * 0.17f) % 1f
        val strength = 0.45f + 0.55f * abs(sin(phase * PI.toFloat()))
        val direction = if (index % 2 == 0) 1f else -1f
        drawStar(
            path = paths.star,
            center = Offset(
                w * fx + sway * 3.dp.toPx(),
                h * fy + bob * 5.dp.toPx() * direction
            ),
            radius = (2.8f + (index % 3) * 1.2f).dp.toPx() * (0.82f + 0.30f * strength),
            color = if (index % 4 == 0) {
                palette.yellow.copy(alpha = 0.35f + 0.45f * strength)
            } else {
                palette.cream.copy(alpha = 0.18f + 0.32f * strength)
            }
        )
        index++
    }

    // Old marker squiggles.
    drawSquiggle(
        path = paths.squiggleA,
        start = Offset(w * 0.05f, h * 0.455f),
        width = w * 0.15f,
        phase = sway,
        color = palette.blue.copy(alpha = 0.26f)
    )
    drawSquiggle(
        path = paths.squiggleB,
        start = Offset(w * 0.76f, h * 0.355f),
        width = w * 0.14f,
        phase = -sway,
        color = palette.blue.copy(alpha = 0.22f)
    )
    drawSquiggle(
        path = paths.squiggleC,
        start = Offset(w * 0.58f, h * 0.925f),
        width = w * 0.12f,
        phase = sway * 0.7f,
        color = palette.cream.copy(alpha = 0.16f)
    )

    // Dots that bob independently.
    index = 0
    while (index * 2 + 1 < DoodleDots.size) {
        val fx = DoodleDots[index * 2]
        val fy = DoodleDots[index * 2 + 1]
        val direction = if (index % 2 == 0) 1f else -1f
        drawCircle(
            color = if (index % 3 == 0) {
                palette.orange.copy(alpha = 0.62f)
            } else {
                cloud.copy(alpha = 0.32f)
            },
            radius = (1.2f + (index % 2) * 0.8f).dp.toPx(),
            center = Offset(w * fx, h * fy + bob * 4.dp.toPx() * direction)
        )
        index++
    }

    // The little sprout and spiral.
    drawSprout(
        stem = paths.stem,
        leaf = paths.leaf,
        base = Offset(w * 0.90f, h * 0.88f),
        sway = sway,
        color = palette.green.copy(alpha = 0.55f)
    )
    drawSpiral(
        path = paths.spiral,
        center = Offset(w * 0.11f, h * 0.80f),
        radius = w * 0.045f,
        rotation = spin,
        color = palette.cream.copy(alpha = 0.16f)
    )
}

/** Small black-ink marks inside bright cards. */
@Composable
fun CardDoodles(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    seed: Int = 0
) {
    val palette = LocalPanadoro.current ?: return
    val ink = if (color == Color.Unspecified) palette.ink else color
    val transition = rememberInfiniteTransition(label = "card-doodles-$seed")
    val bob = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3_600 + (seed % 5) * 220, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "card-doodle-bob"
    )
    val wiggle = transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(5_100 + (seed % 4) * 300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "card-doodle-wiggle"
    )
    val paths = remember { DoodlePaths() }
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val y = bob.value
        val x = wiggle.value

        drawStar(
            path = paths.star,
            center = Offset(w * 0.84f, h * 0.16f + y * 3.dp.toPx()),
            radius = 5.dp.toPx() * (0.85f + y * 0.2f),
            color = ink.copy(alpha = 0.30f)
        )
        drawStar(
            path = paths.star,
            center = Offset(w * 0.10f, h * 0.74f + y * -2.dp.toPx()),
            radius = 3.4.dp.toPx(),
            color = ink.copy(alpha = 0.18f)
        )
        drawSquiggle(
            path = paths.squiggleA,
            start = Offset(w * 0.07f, h * 0.18f),
            width = w * 0.13f,
            phase = x,
            color = ink.copy(alpha = 0.22f)
        )
        drawSquiggle(
            path = paths.squiggleB,
            start = Offset(w * 0.68f, h * 0.89f),
            width = w * 0.16f,
            phase = -x,
            color = ink.copy(alpha = 0.18f)
        )
        drawCircle(
            color = ink.copy(alpha = 0.25f),
            radius = 1.5.dp.toPx(),
            center = Offset(w * 0.91f, h * 0.58f + y * 4.dp.toPx())
        )
    }
}

private fun DrawScope.drawCloud(path: Path, center: Offset, radius: Float, color: Color) {
    val r = radius
    path.reset()
    path.moveTo(center.x - r * 1.55f, center.y + r * 0.35f)
    path.cubicTo(
        center.x - r * 1.70f, center.y - r * 0.25f,
        center.x - r * 0.85f, center.y - r * 0.55f,
        center.x - r * 0.32f, center.y - r * 0.12f
    )
    path.cubicTo(
        center.x - r * 0.18f, center.y - r * 0.88f,
        center.x + r * 0.68f, center.y - r * 0.80f,
        center.x + r * 0.74f, center.y - r * 0.10f
    )
    path.cubicTo(
        center.x + r * 1.38f, center.y - r * 0.20f,
        center.x + r * 1.58f, center.y + r * 0.46f,
        center.x + r * 1.08f, center.y + r * 0.54f
    )
    path.lineTo(center.x - r * 1.18f, center.y + r * 0.54f)
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawStar(path: Path, center: Offset, radius: Float, color: Color) {
    path.reset()
    for (index in 0 until 8) {
        val angle = (-90.0 + index * 45.0) * PI / 180.0
        val distance = if (index % 2 == 0) radius else radius * 0.34f
        val x = center.x + (cos(angle) * distance).toFloat()
        val y = center.y + (sin(angle) * distance).toFloat()
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawSquiggle(
    path: Path,
    start: Offset,
    width: Float,
    phase: Float,
    color: Color
) {
    path.reset()
    val steps = 20
    for (index in 0..steps) {
        val t = index / steps.toFloat()
        val x = start.x + width * t
        val y = start.y + sin((t * 3.2f + phase) * PI.toFloat() * 2f) * width * 0.075f
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
}

private fun DrawScope.drawSpiral(
    path: Path,
    center: Offset,
    radius: Float,
    rotation: Float,
    color: Color
) {
    path.reset()
    val steps = 32
    val rotationRad = rotation * PI.toFloat() / 180f
    for (index in 0..steps) {
        val t = index / steps.toFloat()
        val angle = (t * 4f * PI.toFloat()) + rotationRad
        val r = radius * t
        val x = center.x + cos(angle) * r
        val y = center.y + sin(angle) * r
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
}

private fun DrawScope.drawSprout(
    stem: Path,
    leaf: Path,
    base: Offset,
    sway: Float,
    color: Color
) {
    stem.reset()
    stem.moveTo(base.x, base.y + 12.dp.toPx())
    stem.cubicTo(
        base.x + sway * 3.dp.toPx(), base.y + 4.dp.toPx(),
        base.x - sway * 2.dp.toPx(), base.y - 4.dp.toPx(),
        base.x + sway * 4.dp.toPx(), base.y - 12.dp.toPx()
    )
    drawPath(stem, color, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
    leaf.reset()
    leaf.moveTo(base.x + sway * 3.dp.toPx(), base.y - 8.dp.toPx())
    leaf.cubicTo(
        base.x + 10.dp.toPx(), base.y - 16.dp.toPx(),
        base.x + 14.dp.toPx(), base.y - 9.dp.toPx(),
        base.x + 4.dp.toPx(), base.y - 4.dp.toPx()
    )
    leaf.close()
    drawPath(leaf, color.copy(alpha = color.alpha * 0.9f))
}

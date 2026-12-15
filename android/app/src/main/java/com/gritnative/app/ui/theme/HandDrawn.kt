package com.gritnative.app.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The hand-drawn Panadoro skin is a separate palette rather than a colour
 * profile: the ink, paper, border and doodle colours all have a job that a
 * Material scheme alone cannot describe.
 */
@Immutable
data class PanadoroPalette(
    val background: Color = Color(0xFF0B1928),
    val surface: Color = Color(0xFF102338),
    val surfaceAlt: Color = Color(0xFF16304A),
    val ink: Color = Color(0xFF20120B),
    val cream: Color = Color(0xFFFFF0D8),
    val creamDim: Color = Color(0xFFE7D3B5),
    val red: Color = Color(0xFFEF4B33),
    val redDark: Color = Color(0xFFA92A1A),
    val orange: Color = Color(0xFFFFB43A),
    val green: Color = Color(0xFF58B356),
    val greenDark: Color = Color(0xFF2C6B31),
    val blue: Color = Color(0xFF9DB9D8),
    val yellow: Color = Color(0xFFFFD24C),
    val doodle: Color = Color(0xFF1C3856),
    val doodleSoft: Color = Color(0xFF17304A)
)

val LocalPanadoro = staticCompositionLocalOf<PanadoroPalette?> { null }

/**
 * The actual silhouette of a Panadoro surface. Unlike a plain rounded rect,
 * this path wanders a little and is inset just enough for a marker border to
 * sit fully inside the layout. Fills, clips and borders all use this one
 * shape, so the ink is part of the object instead of a separate line drawn
 * over the top of it.
 */
@Immutable
class HandDrawnShape(
    private val corner: Dp,
    private val seed: Int,
    private val inset: Dp = 1.6.dp,
    private val jitter: Dp = 0.85.dp
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val short = min(size.width, size.height)
        return with(density) {
            val insetPx = min(inset.toPx(), short * 0.055f)
            val jitterPx = min(jitter.toPx(), short * 0.018f)
            Outline.Generic(
                wobblyRoundRect(
                    size = size,
                    cornerPx = corner.toPx(),
                    insetPx = insetPx,
                    jitterPx = jitterPx,
                    seed = seed
                )
            )
        }
    }
}

/**
 * A hard, offset marker shadow. Bright Panadoro buttons sit on this instead
 * of carrying a thin outline; the ink is painted behind the fill so the
 * button reads as one puffy sticker.
 */
@Composable
fun Modifier.panadoroDropShadow(
    shape: Shape,
    offsetY: Dp = 3.5.dp,
    alpha: Float = 0.5f,
    color: Color? = null
): Modifier {
    val palette = LocalPanadoro.current ?: return this
    val layoutDirection = LocalLayoutDirection.current
    val ink = color ?: palette.ink
    return drawBehind {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = outline.toShapePath()
        val offsetPx = offsetY.toPx()
        withTransform({
            translate(0f, offsetPx)
        }) {
            drawPath(path, ink.copy(alpha = alpha))
        }
        withTransform({
            translate(0f, offsetPx * 0.46f)
        }) {
            drawPath(path, ink.copy(alpha = alpha * 0.42f))
        }
    }
}

private fun Outline.toShapePath(): Path = Path().apply {
    when (this@toShapePath) {
        is Outline.Generic -> addPath(this@toShapePath.path)
        is Outline.Rounded -> addRoundRect(this@toShapePath.roundRect)
        is Outline.Rectangle -> addRect(this@toShapePath.rect)
    }
}

/** A genuinely round hand-drawn silhouette for circular controls. */
@Immutable
class HandDrawnCircleShape(
    private val seed: Int,
    private val inset: Dp = 1.6.dp,
    private val jitter: Dp = 0.7.dp
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val short = min(size.width, size.height)
        return with(density) {
            val insetPx = min(inset.toPx(), short * 0.05f)
            val jitterPx = min(jitter.toPx(), short * 0.018f)
            val radius = short / 2f - insetPx
            val path = Path()
            val steps = 44
            for (index in 0..steps) {
                val angle = index / steps.toFloat() * (PI * 2.0 - 0.18).toFloat() - 1.4f
                val wobble = sin(angle * 3f + seed * 0.013f) * jitterPx +
                    sin(angle * 5f + 1.2f) * jitterPx * 0.35f
                val r = radius + wobble
                val x = size.width / 2f + cos(angle) * r
                val y = size.height / 2f + sin(angle) * r
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            Outline.Generic(path)
        }
    }
}

@Composable
fun panadoroCircleShape(seed: Int): Shape {
    val handDrawn = LocalPanadoro.current != null
    return remember(handDrawn, seed) {
        if (handDrawn) HandDrawnCircleShape(seed) else CircleShape
    }
}

/** Rounded in the classic themes, genuinely hand-cut in Panadoro. */
@Composable
fun panadoroShape(corner: Dp = 24.dp, seed: Int = 0): Shape {
    val handDrawn = LocalPanadoro.current != null
    return remember(handDrawn, corner, seed) {
        if (handDrawn) HandDrawnShape(corner, seed) else RoundedCornerShape(corner)
    }
}


object Panadoro {
    val palette: PanadoroPalette?
        @Composable get() = LocalPanadoro.current

    val active: Boolean
        @Composable get() = LocalPanadoro.current != null
}

/**
 * A slightly uneven rounded rectangle. The wobble is deterministic per
 * [seed], so a card keeps the same friendly outline across recompositions
 * instead of shimmering.
 */
private fun wobblyRoundRect(
    size: Size,
    cornerPx: Float,
    insetPx: Float,
    jitterPx: Float,
    seed: Int
): Path {
    val random = Random(seed)
    fun jitter() = (random.nextFloat() * 2f - 1f) * jitterPx

    val left = insetPx
    val top = insetPx
    val right = size.width - insetPx
    val bottom = size.height - insetPx
    val width = (right - left).coerceAtLeast(1f)
    val height = (bottom - top).coerceAtLeast(1f)
    val radius = min(cornerPx, min(width, height) / 2f)

    val path = Path()
    path.moveTo(left + radius * 0.5f, top + jitter())
    path.cubicTo(
        left + width * 0.34f, top + jitter(),
        left + width * 0.66f, top + jitter(),
        right - radius * 0.5f, top + jitter()
    )
    path.cubicTo(
        right - radius * 0.15f, top + jitter() * 0.4f,
        right + jitter() * 0.4f, top + radius * 0.15f,
        right + jitter(), top + radius * 0.5f
    )
    path.cubicTo(
        right + jitter(), top + height * 0.34f,
        right + jitter(), top + height * 0.66f,
        right + jitter(), bottom - radius * 0.5f
    )
    path.cubicTo(
        right + jitter() * 0.4f, bottom - radius * 0.15f,
        right - radius * 0.15f, bottom + jitter() * 0.4f,
        right - radius * 0.5f, bottom + jitter()
    )
    path.cubicTo(
        left + width * 0.66f, bottom + jitter(),
        left + width * 0.34f, bottom + jitter(),
        left + radius * 0.5f, bottom + jitter()
    )
    path.cubicTo(
        left + radius * 0.15f, bottom + jitter() * 0.4f,
        left + jitter() * 0.4f, bottom - radius * 0.15f,
        left + jitter(), bottom - radius * 0.5f
    )
    path.cubicTo(
        left + jitter(), top + height * 0.66f,
        left + jitter(), top + height * 0.34f,
        left + jitter(), top + radius * 0.5f
    )
    path.cubicTo(
        left + jitter() * 0.4f, top + radius * 0.15f,
        left + radius * 0.15f, top + jitter() * 0.4f,
        left + radius * 0.5f, top + jitter()
    )
    path.close()
    return path
}

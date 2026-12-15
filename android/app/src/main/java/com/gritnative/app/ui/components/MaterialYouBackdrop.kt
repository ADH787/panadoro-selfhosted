package com.gritnative.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.rotate

/**
 * A calm Material You backdrop for the classic themes: a tonal wash built from
 * the live color scheme (so it follows dynamic wallpaper colors on Android 12+
 * and every Panadoro color profile), with soft container-colour fields and two
 * large rounded Material shapes. It is static Canvas work, so the sign-in
 * screen stays smooth on low-end phones while the Panadoro skin keeps its
 * animated doodle sky.
 */
@Composable
fun MaterialYouBackdrop(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(color = scheme.background)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    scheme.surfaceContainerHigh,
                    scheme.background,
                    scheme.surfaceContainerLow
                )
            )
        )

        // Soft tonal fields, all from the Material You container roles.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    scheme.primaryContainer.copy(alpha = 0.62f),
                    scheme.primaryContainer.copy(alpha = 0f)
                ),
                center = Offset(w * 0.08f, h * 0.10f),
                radius = w * 0.88f
            ),
            radius = w * 0.88f,
            center = Offset(w * 0.08f, h * 0.10f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    scheme.secondaryContainer.copy(alpha = 0.55f),
                    scheme.secondaryContainer.copy(alpha = 0f)
                ),
                center = Offset(w * 0.94f, h * 0.40f),
                radius = w * 0.72f
            ),
            radius = w * 0.72f,
            center = Offset(w * 0.94f, h * 0.40f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    scheme.tertiaryContainer.copy(alpha = 0.50f),
                    scheme.tertiaryContainer.copy(alpha = 0f)
                ),
                center = Offset(w * 0.26f, h * 0.94f),
                radius = w * 0.84f
            ),
            radius = w * 0.84f,
            center = Offset(w * 0.26f, h * 0.94f)
        )

        // Two oversized expressive pills, tucked into the corners.
        rotate(degrees = -26f, pivot = Offset(w * 0.84f, h * 0.10f)) {
            drawRoundRect(
                color = scheme.surfaceContainerHighest.copy(alpha = 0.38f),
                topLeft = Offset(w * 0.62f, -h * 0.035f),
                size = Size(w * 0.58f, h * 0.115f),
                cornerRadius = CornerRadius(h * 0.058f, h * 0.058f)
            )
        }
        rotate(degrees = 22f, pivot = Offset(w * 0.12f, h * 0.88f)) {
            drawRoundRect(
                color = scheme.surfaceContainerHigh.copy(alpha = 0.42f),
                topLeft = Offset(-w * 0.14f, h * 0.82f),
                size = Size(w * 0.48f, h * 0.10f),
                cornerRadius = CornerRadius(h * 0.05f, h * 0.05f)
            )
        }
    }
}

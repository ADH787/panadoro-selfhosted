package com.gritnative.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * A fading top bar instead of a frosted one. The bar keeps its measured
 * height, but its background goes from the theme surface at the title down to
 * transparent at the bottom edge. Page content can therefore be seen and
 * scrolled underneath it, growing sharper as it leaves the bar.
 */
@Composable
fun FadingHeader(
    tint: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val fade = Brush.verticalGradient(
        0f to tint,
        0.58f to tint,
        0.79f to tint.copy(alpha = 0.62f),
        1f to Color.Transparent
    )

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(fade)
        )
        // Keep taps and swipes on the bar from reaching the page below. The
        // real header controls are composed afterwards, above this shield.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        )
        content()
    }
}

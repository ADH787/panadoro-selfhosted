package com.gritnative.app.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Height of the floating, frosted top bar. Pages use it as scroll content
 * padding so their first row starts below the bar at rest, while later rows
 * can still glide underneath it.
 */
val LocalTopBarInset = compositionLocalOf<Dp> { 0.dp }

package com.gritnative.app.timer

import android.content.Context
import android.content.res.Configuration

/**
 * The colour roles of the app's current theme, flattened to ARGB ints so the
 * overlay can match Material You, a colour profile or the Panadoro skin
 * without starting Compose. GritTheme refreshes and persists this snapshot
 * whenever the user changes appearance; the timer service can then theme the
 * bubble even when it wakes up before the UI.
 */
data class BubbleThemePalette(
    val panadoro: Boolean,
    val dark: Boolean,
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiary: Int,
    val onTertiary: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val error: Int,
    val onError: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val surface: Int,
    val surfaceContainerLow: Int,
    val success: Int,
    val onSuccess: Int,
    val successContainer: Int,
    val onSuccessContainer: Int,
    val field: Int
) {
    internal fun encode(): String = listOf(
        if (panadoro) 1 else 0,
        if (dark) 1 else 0,
        primary,
        onPrimary,
        primaryContainer,
        onPrimaryContainer,
        secondary,
        onSecondary,
        secondaryContainer,
        onSecondaryContainer,
        tertiary,
        onTertiary,
        tertiaryContainer,
        onTertiaryContainer,
        error,
        onError,
        errorContainer,
        onErrorContainer,
        onSurface,
        onSurfaceVariant,
        surface,
        surfaceContainerLow,
        success,
        onSuccess,
        successContainer,
        onSuccessContainer,
        field
    ).joinToString("|")

    companion object {
        fun decode(value: String): BubbleThemePalette? {
            val parts = value.split("|").map { it.toIntOrNull() ?: return null }
            if (parts.size != 27) return null
            return BubbleThemePalette(
                panadoro = parts[0] == 1,
                dark = parts[1] == 1,
                primary = parts[2],
                onPrimary = parts[3],
                primaryContainer = parts[4],
                onPrimaryContainer = parts[5],
                secondary = parts[6],
                onSecondary = parts[7],
                secondaryContainer = parts[8],
                onSecondaryContainer = parts[9],
                tertiary = parts[10],
                onTertiary = parts[11],
                tertiaryContainer = parts[12],
                onTertiaryContainer = parts[13],
                error = parts[14],
                onError = parts[15],
                errorContainer = parts[16],
                onErrorContainer = parts[17],
                onSurface = parts[18],
                onSurfaceVariant = parts[19],
                surface = parts[20],
                surfaceContainerLow = parts[21],
                success = parts[22],
                onSuccess = parts[23],
                successContainer = parts[24],
                onSuccessContainer = parts[25],
                field = parts[26]
            )
        }

        /** Only used if the service starts before any UI has saved a theme. */
        fun fallback(context: Context): BubbleThemePalette {
            val dark = (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            return if (dark) {
                BubbleThemePalette(
                    panadoro = false, dark = true,
                    primary = 0xFFA4D0BA.toInt(), onPrimary = 0xFF0B3728.toInt(),
                    primaryContainer = 0xFF254E3D.toInt(), onPrimaryContainer = 0xFFC0ECD5.toInt(),
                    secondary = 0xFFB5CCBF.toInt(), onSecondary = 0xFF21352A.toInt(),
                    secondaryContainer = 0xFF374B40.toInt(), onSecondaryContainer = 0xFFD1E8DA.toInt(),
                    tertiary = 0xFFE4C27C.toInt(), onTertiary = 0xFF402D04.toInt(),
                    tertiaryContainer = 0xFF5A4318.toInt(), onTertiaryContainer = 0xFFFFE0A6.toInt(),
                    error = 0xFFFFB4AB.toInt(), onError = 0xFF690005.toInt(),
                    errorContainer = 0xFF93000A.toInt(), onErrorContainer = 0xFFFFDAD6.toInt(),
                    onSurface = 0xFFDEE4DE.toInt(), onSurfaceVariant = 0xFFC0C9C1.toInt(),
                    surface = 0xFF0F1511.toInt(), surfaceContainerLow = 0xFF171D19.toInt(),
                    success = 0xFF8BD5AC.toInt(), onSuccess = 0xFF003821.toInt(),
                    successContainer = 0xFF1E5240.toInt(), onSuccessContainer = 0xFFB4F1CE.toInt(),
                    field = 0xFF303631.toInt()
                )
            } else {
                BubbleThemePalette(
                    panadoro = false, dark = false,
                    primary = 0xFF3E6654.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
                    primaryContainer = 0xFFC0ECD5.toInt(), onPrimaryContainer = 0xFF002115.toInt(),
                    secondary = 0xFF4E6358.toInt(), onSecondary = 0xFFFFFFFF.toInt(),
                    secondaryContainer = 0xFFD1E8DA.toInt(), onSecondaryContainer = 0xFF0B1F16.toInt(),
                    tertiary = 0xFF755B2F.toInt(), onTertiary = 0xFFFFFFFF.toInt(),
                    tertiaryContainer = 0xFFFFE0A6.toInt(), onTertiaryContainer = 0xFF281900.toInt(),
                    error = 0xFFBA1A1A.toInt(), onError = 0xFFFFFFFF.toInt(),
                    errorContainer = 0xFFFFDAD6.toInt(), onErrorContainer = 0xFF410002.toInt(),
                    onSurface = 0xFF171D19.toInt(), onSurfaceVariant = 0xFF404943.toInt(),
                    surface = 0xFFF6FBF5.toInt(), surfaceContainerLow = 0xFFF0F5EF.toInt(),
                    success = 0xFF2C6B4B.toInt(), onSuccess = 0xFFFFFFFF.toInt(),
                    successContainer = 0xFFB4F1CE.toInt(), onSuccessContainer = 0xFF002114.toInt(),
                    field = 0xFFDEE4DE.toInt()
                )
            }
        }
    }
}

object BubbleTheme {
    private const val PREFS = "grit_bubble_theme"
    private const val KEY = "palette_v1"

    @Volatile
    private var snapshot: BubbleThemePalette? = null

    /** Called from GritTheme; cheap when the palette has not changed. */
    fun update(context: Context, palette: BubbleThemePalette) {
        if (snapshot == palette) return
        snapshot = palette
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, palette.encode())
                .apply()
        }
    }

    fun get(context: Context): BubbleThemePalette {
        snapshot?.let { return it }
        synchronized(this) {
            snapshot?.let { return it }
            val saved = runCatching {
                context.applicationContext
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY, null)
                    ?.let { BubbleThemePalette.decode(it) }
            }.getOrNull()
            val value = saved ?: BubbleThemePalette.fallback(context)
            snapshot = value
            return value
        }
    }
}

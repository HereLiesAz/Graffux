package com.hereliesaz.graffitixr.design.theme

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/*
 * Every Material 3 colour role is set, so no default tint (the lavender containers, the purple
 * surface tint) can leak through from a component nobody checked. Chroma is not a theme colour:
 * the paint in hand is the only colour on screen and it is drawn from state.
 *
 * `surfaceVariant` and `onSurfaceVariant` are the *second* tone in each pair and components rely
 * on the difference: a window's title bar against its body, a card against the page, secondary
 * text against primary. They are near-black and mid-grey, not Black and White.
 */
val DarkColorScheme: ColorScheme = darkColorScheme(
    primary = Ink,
    onPrimary = Black,
    primaryContainer = Graphite800,
    onPrimaryContainer = Ink,
    inversePrimary = Black,
    secondary = Ink,
    onSecondary = Black,
    secondaryContainer = Graphite800,
    onSecondaryContainer = Ink,
    tertiary = Ink,
    onTertiary = Black,
    tertiaryContainer = Graphite800,
    onTertiaryContainer = Ink,
    background = Black,
    onBackground = Ink,
    surface = Black,
    onSurface = Ink,
    // Several call sites draw this at 40% over black, so it has to be light enough to survive that.
    surfaceVariant = Graphite700,
    onSurfaceVariant = Ash,
    // No tonal tint: elevated surfaces stay black.
    surfaceTint = Black,
    inverseSurface = Ink,
    inverseOnSurface = Black,
    // No red either. An error is said in words and drawn in ink.
    error = Ink,
    onError = Black,
    errorContainer = Graphite800,
    onErrorContainer = Ink,
    outline = Graphite500,
    outlineVariant = Graphite600,
    scrim = Black,
    surfaceBright = Graphite800,
    surfaceDim = Black,
    surfaceContainerLowest = Black,
    surfaceContainerLow = Black,
    surfaceContainer = Graphite900,
    surfaceContainerHigh = Graphite800,
    surfaceContainerHighest = Graphite700,
    primaryFixed = Ink,
    primaryFixedDim = AshLight,
    onPrimaryFixed = Black,
    onPrimaryFixedVariant = Graphite800,
    secondaryFixed = Ink,
    secondaryFixedDim = AshLight,
    onSecondaryFixed = Black,
    onSecondaryFixedVariant = Graphite800,
    tertiaryFixed = Ink,
    tertiaryFixedDim = AshLight,
    onTertiaryFixed = Black,
    onTertiaryFixedVariant = Graphite800,
)

/**
 * The high-contrast variant: pure black ground, pure white ink, white outlines. Drawn with the
 * thick strokes of [Gx.StrokesHighContrast]; nothing in it is translucent or dim.
 */
val HighContrastColorScheme: ColorScheme = DarkColorScheme.copy(
    primary = White,
    onPrimary = Black,
    primaryContainer = Black,
    onPrimaryContainer = White,
    secondary = White,
    onSecondary = Black,
    secondaryContainer = Black,
    onSecondaryContainer = White,
    tertiary = White,
    onTertiary = Black,
    tertiaryContainer = Black,
    onTertiaryContainer = White,
    onBackground = White,
    onSurface = White,
    surfaceVariant = Black,
    onSurfaceVariant = White,
    inverseSurface = White,
    error = White,
    onError = Black,
    errorContainer = Black,
    onErrorContainer = White,
    outline = White,
    outlineVariant = White,
    surfaceBright = Black,
    surfaceContainer = Black,
    surfaceContainerHigh = Black,
    surfaceContainerHighest = Black,
    primaryFixed = White,
    primaryFixedDim = White,
    secondaryFixed = White,
    secondaryFixedDim = White,
    tertiaryFixed = White,
    tertiaryFixedDim = White,
    onPrimaryFixedVariant = Black,
    onSecondaryFixedVariant = Black,
    onTertiaryFixedVariant = Black,
)

/**
 * The one persisted theme choice. It is a SharedPreferences flag read by [GraffitiXRTheme]
 * itself, so turning it on needs no wiring in the activity: [set] and the next recomposition do it.
 */
object ThemeSettings {
    private const val FILE = "graffux_theme"
    private const val KEY_HIGH_CONTRAST = "high_contrast"

    private var loaded = false
    private var highContrastState by mutableStateOf(false)

    /** Whether the high-contrast variant is on. Observable from composition. */
    fun highContrast(context: Context): Boolean {
        if (!loaded) {
            highContrastState = runCatching {
                context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                    .getBoolean(KEY_HIGH_CONTRAST, false)
            }.getOrDefault(false)
            loaded = true
        }
        return highContrastState
    }

    /** Turns the variant on or off and remembers it. */
    fun setHighContrast(context: Context, on: Boolean) {
        highContrastState = on
        loaded = true
        runCatching {
            context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_HIGH_CONTRAST, on).apply()
        }
    }
}

/**
 * The main theme composable.
 *
 * Graffux is a dark app on every device: the light scheme it used to fall back to (on any phone
 * set to light mode) left theme-coloured text near-black on the app's black panels. There is no
 * dynamic (wallpaper) colour either: the app's only colour is the paint.
 *
 * @param highContrast Draw in pure black and white with thick strokes; defaults to the saved choice.
 * @param content The content to be styled.
 */
@Suppress("FunctionNaming")
@Composable
fun GraffitiXRTheme(
    highContrast: Boolean = ThemeSettings.highContrast(LocalContext.current),
    content: @Composable () -> Unit
) {
    val colorScheme = if (highContrast) HighContrastColorScheme else DarkColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            // A themed or wrapped context (a dialog, a preview host) is not itself the Activity.
            view.context.hostActivity()?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
            }
        }
    }

    CompositionLocalProvider(
        LocalStrokes provides if (highContrast) Gx.StrokesHighContrast else Gx.Strokes,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography
        ) {
            Surface(
                color = colorScheme.background,
                modifier = Modifier.fillMaxSize(),
                content = content
            )
        }
    }
}

/** The colour a role resolves to in [scheme]; used by the palette test to walk every role. */
internal fun ColorScheme.roles(): Map<String, Color> = mapOf(
    "primary" to primary, "onPrimary" to onPrimary,
    "primaryContainer" to primaryContainer, "onPrimaryContainer" to onPrimaryContainer,
    "inversePrimary" to inversePrimary,
    "secondary" to secondary, "onSecondary" to onSecondary,
    "secondaryContainer" to secondaryContainer, "onSecondaryContainer" to onSecondaryContainer,
    "tertiary" to tertiary, "onTertiary" to onTertiary,
    "tertiaryContainer" to tertiaryContainer, "onTertiaryContainer" to onTertiaryContainer,
    "background" to background, "onBackground" to onBackground,
    "surface" to surface, "onSurface" to onSurface,
    "surfaceVariant" to surfaceVariant, "onSurfaceVariant" to onSurfaceVariant,
    "surfaceTint" to surfaceTint,
    "inverseSurface" to inverseSurface, "inverseOnSurface" to inverseOnSurface,
    "error" to error, "onError" to onError,
    "errorContainer" to errorContainer, "onErrorContainer" to onErrorContainer,
    "outline" to outline, "outlineVariant" to outlineVariant, "scrim" to scrim,
    "surfaceBright" to surfaceBright, "surfaceDim" to surfaceDim,
    "surfaceContainer" to surfaceContainer, "surfaceContainerHigh" to surfaceContainerHigh,
    "surfaceContainerHighest" to surfaceContainerHighest,
    "surfaceContainerLow" to surfaceContainerLow, "surfaceContainerLowest" to surfaceContainerLowest,
    "primaryFixed" to primaryFixed, "primaryFixedDim" to primaryFixedDim,
    "onPrimaryFixed" to onPrimaryFixed, "onPrimaryFixedVariant" to onPrimaryFixedVariant,
    "secondaryFixed" to secondaryFixed, "secondaryFixedDim" to secondaryFixedDim,
    "onSecondaryFixed" to onSecondaryFixed, "onSecondaryFixedVariant" to onSecondaryFixedVariant,
    "tertiaryFixed" to tertiaryFixed, "tertiaryFixedDim" to tertiaryFixedDim,
    "onTertiaryFixed" to onTertiaryFixed, "onTertiaryFixedVariant" to onTertiaryFixedVariant,
)

/** The [Activity] behind this context, unwrapping [android.content.ContextWrapper]s; null when there is none. */
internal tailrec fun Context.hostActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.hostActivity()
    else -> null
}

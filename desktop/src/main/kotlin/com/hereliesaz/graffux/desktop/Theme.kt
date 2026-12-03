package com.hereliesaz.graffux.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Desktop's own copy of the Android app's real color tokens (`core:design`'s `Color.kt`/
 * `Theme.kt`) — not invented independently. `core:design` is an `com.android.library` module
 * (Google-Fonts-provider + non-CMP AzNavRail dependencies), so it can't be depended on directly
 * from `:desktop`; these are the same literal values, copied by hand, rather than a from-scratch
 * palette. See DESKTOP.md's UI-parity section.
 *
 * Android's Roboto Condensed type scale (`Typography.kt`) is NOT replicated here: it's loaded via
 * `androidx.compose.ui.text.googlefonts.GoogleFont.Provider`, an Android-Google-Play-Services
 * mechanism with no desktop equivalent in this Compose Multiplatform version (1.12.1) — bundling
 * the TTFs directly would require wiring up `org.jetbrains.compose.resources`' font-resource
 * codegen (a new Gradle module convention, not just a dependency bump), which is out of scope for
 * this pass. Desktop text still renders in Compose's stock default font. See DESKTOP.md.
 *
 * [ThemeColorSyncTest] guards this copy against drifting from `core:design`: since no module can
 * see both files at compile time, it compares the brand tokens in `Color.kt` and the full
 * `DarkColorScheme` in `Theme.kt` (name by name, resolved to hex) as text instead of via the type
 * system. Keep it passing — don't edit the values here without also updating `Color.kt`,
 * or vice versa.
 */
@Suppress("MagicNumber") // a palette is literal colours
object GraffuxColors {
    val Black = Color(0xFF000000)
    val White = Color(0xFFFFFFFF)
    val Ink = Color(0xFFEDEDED)
    val Ash = Color(0xFF969696)
    val AshLight = Color(0xFFB4B4B4)
    val Ground = Color(0xFF0E0E0E)
    val Graphite900 = Color(0xFF121212)
    val Graphite800 = Color(0xFF1C1C1C)
    val Graphite700 = Color(0xFF2A2A2A)
    val Graphite600 = Color(0xFF3A3A3A)
    val Graphite500 = Color(0xFF5E5E5E)
    val Workspace = Color(0xFF2B2B2B)
    val CheckerLight = Color(0xFFCFCFCF)
    val CheckerDark = Color(0xFF9E9E9E)
}

// Mirrors core:design's DarkColorScheme (Theme.kt) entry for entry; ThemeColorSyncTest compares the
// two schemes' named arguments, so keep the argument names and values identical.
private val GraffuxDarkColorScheme = darkColorScheme(
    primary = GraffuxColors.Ink,
    onPrimary = GraffuxColors.Black,
    primaryContainer = GraffuxColors.Graphite800,
    onPrimaryContainer = GraffuxColors.Ink,
    inversePrimary = GraffuxColors.Black,
    secondary = GraffuxColors.Ink,
    onSecondary = GraffuxColors.Black,
    secondaryContainer = GraffuxColors.Graphite800,
    onSecondaryContainer = GraffuxColors.Ink,
    tertiary = GraffuxColors.Ink,
    onTertiary = GraffuxColors.Black,
    tertiaryContainer = GraffuxColors.Graphite800,
    onTertiaryContainer = GraffuxColors.Ink,
    background = GraffuxColors.Black,
    onBackground = GraffuxColors.Ink,
    surface = GraffuxColors.Black,
    onSurface = GraffuxColors.Ink,
    // Several call sites draw this at 40% over black, so it has to be light enough to survive that.
    surfaceVariant = GraffuxColors.Graphite700,
    onSurfaceVariant = GraffuxColors.Ash,
    // No tonal tint: elevated surfaces stay black.
    surfaceTint = GraffuxColors.Black,
    inverseSurface = GraffuxColors.Ink,
    inverseOnSurface = GraffuxColors.Black,
    // No red either. An error is said in words and drawn in ink.
    error = GraffuxColors.Ink,
    onError = GraffuxColors.Black,
    errorContainer = GraffuxColors.Graphite800,
    onErrorContainer = GraffuxColors.Ink,
    outline = GraffuxColors.Graphite500,
    outlineVariant = GraffuxColors.Graphite600,
    scrim = GraffuxColors.Black,
    surfaceBright = GraffuxColors.Graphite800,
    surfaceDim = GraffuxColors.Black,
    surfaceContainerLowest = GraffuxColors.Black,
    surfaceContainerLow = GraffuxColors.Black,
    surfaceContainer = GraffuxColors.Graphite900,
    surfaceContainerHigh = GraffuxColors.Graphite800,
    surfaceContainerHighest = GraffuxColors.Graphite700,
    primaryFixed = GraffuxColors.Ink,
    primaryFixedDim = GraffuxColors.AshLight,
    onPrimaryFixed = GraffuxColors.Black,
    onPrimaryFixedVariant = GraffuxColors.Graphite800,
    secondaryFixed = GraffuxColors.Ink,
    secondaryFixedDim = GraffuxColors.AshLight,
    onSecondaryFixed = GraffuxColors.Black,
    onSecondaryFixedVariant = GraffuxColors.Graphite800,
    tertiaryFixed = GraffuxColors.Ink,
    tertiaryFixedDim = GraffuxColors.AshLight,
    onTertiaryFixed = GraffuxColors.Black,
    onTertiaryFixedVariant = GraffuxColors.Graphite800,
)

/**
 * Desktop's equivalent of Android's `GraffitiXRTheme` — same color scheme, minus the Android-only
 * bits (status-bar styling, `Build.VERSION_CODES.S` dynamic color, the Roboto Condensed type
 * scale — see this file's doc comment) that have no desktop-window analog or an available port.
 */
@Composable
fun GraffuxDesktopTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GraffuxDarkColorScheme,
        content = content,
    )
}

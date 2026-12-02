package com.hereliesaz.graffitixr.design.components

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How far down the screen the editor's top bar reaches (its bottom edge, status-bar or cutout inset included),
 * for full-bleed content that has to sit below it. The app owns the one computation (the safe-area inset plus the
 * bar's gap and height) and provides it; modules that cannot see the app's chrome read it here instead of
 * carrying a number of their own. 0 where nothing provides it (a standalone screen or test).
 */
val LocalTopChromeBottom = compositionLocalOf { 0.dp }

/** The usual breathing room between the top bar and content hanging below it. */
val BelowTopChromeGap = Gx.Space.s16

/** Pads this element's top so it starts [extra] below the top bar ([LocalTopChromeBottom]). */
fun Modifier.belowTopChrome(extra: Dp = BelowTopChromeGap): Modifier = composed {
    padding(top = LocalTopChromeBottom.current + extra)
}

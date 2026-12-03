package com.hereliesaz.graffux

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.hereliesaz.graffitixr.design.theme.Gx

/**
 * The app-wide scale is tuned for compact toolbar chrome (12 to 14sp),
 * smaller than the prose and labels Settings is made of want. Settings re-scales
 * only the styles it uses, leaving every other screen and the rails untouched. Colours are not
 * changed: `onSurfaceVariant` and `primary` already clear WCAG AA on the black surface (checked
 * in SettingsTypographyTest).
 */
internal fun settingsTypography(base: Typography): Typography = base.copy(
    // The screen's own title: larger than the 16sp section titles it heads (it was the app-wide 10sp).
    headlineSmall = base.headlineSmall.sized(24.sp, 32.sp),
    titleMedium = base.titleMedium.sized(Gx.Type.Title, Gx.Type.TitleLine),
    titleSmall = base.titleSmall.sized(Gx.Type.Label, Gx.Type.LabelLine),
    bodyLarge = base.bodyLarge.sized(Gx.Type.Title, Gx.Type.TitleLine),
    bodyMedium = base.bodyMedium.sized(Gx.Type.Body, 20.sp),
    bodySmall = base.bodySmall.sized(Gx.Type.Label, 17.sp),
    labelSmall = base.labelSmall.sized(Gx.Type.Label, Gx.Type.LabelLine),
)

private fun TextStyle.sized(size: TextUnit, line: TextUnit) =
    copy(fontSize = size, lineHeight = line, letterSpacing = 0.2.sp)

/** Scopes [settingsTypography] to [content] (Settings and the dialogs it opens). */
@Suppress("FunctionNaming")
@Composable
internal fun SettingsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        shapes = MaterialTheme.shapes,
        typography = settingsTypography(MaterialTheme.typography),
        content = content,
    )
}

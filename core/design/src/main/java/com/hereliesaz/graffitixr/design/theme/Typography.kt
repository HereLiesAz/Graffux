package com.hereliesaz.graffitixr.design.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.hereliesaz.graffitixr.design.R

import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.text.googlefonts.Font as GoogleFontCompat

val provider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs
)

val RobotoCondensedFont = GoogleFont("Roboto Condensed")

val RobotoCondensedFamily = FontFamily(
    GoogleFontCompat(googleFont = RobotoCondensedFont, fontProvider = provider),
    GoogleFontCompat(googleFont = RobotoCondensedFont, fontProvider = provider, weight = FontWeight.Medium),
    GoogleFontCompat(googleFont = RobotoCondensedFont, fontProvider = provider, weight = FontWeight.Bold)
)

/**
 * Roboto Mono, for the menu's photo slider values (the mockup sets them in it). Downloaded like
 * Roboto Condensed; until it arrives (or with no Play services) the platform monospace stands in.
 */
val RobotoMonoFamily = FontFamily(
    GoogleFontCompat(googleFont = GoogleFont("Roboto Mono"), fontProvider = provider, weight = FontWeight.Medium),
)

// Three sizes carry the hierarchy (Gx.Type: Label 12, Body 14, Title 16). Caps labels keep the wide
// tracking that gives the app its look; body copy is set tight, because Roboto Condensed with wide
// tracking is just Roboto Condensed set wrong. No style is under 12sp (TypeScaleTest holds the
// floor). Display sizes are decorative and stay large.
private fun label(weight: FontWeight = FontWeight.Medium) = TextStyle(
    fontFamily = RobotoCondensedFamily,
    fontWeight = weight,
    fontSize = Gx.Type.Label,
    lineHeight = Gx.Type.LabelLine,
    letterSpacing = Gx.Type.LabelTracking
)

private fun body(weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = RobotoCondensedFamily,
    fontWeight = weight,
    fontSize = Gx.Type.Body,
    lineHeight = Gx.Type.BodyLine,
    letterSpacing = Gx.Type.BodyTracking
)

private fun title(weight: FontWeight = FontWeight.Medium) = TextStyle(
    fontFamily = RobotoCondensedFamily,
    fontWeight = weight,
    fontSize = Gx.Type.Title,
    lineHeight = Gx.Type.TitleLine,
    letterSpacing = Gx.Type.BodyTracking
)

private fun display(size: Int, line: Int, tracking: Double = 0.9) = TextStyle(
    fontFamily = RobotoCondensedFamily,
    fontWeight = FontWeight.Normal,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp
)

@Suppress("MagicNumber")
val Typography = Typography(
    displayLarge = display(26, 29, -0.25),
    displayMedium = display(20, 22),
    displaySmall = display(16, 19),
    headlineLarge = display(20, 24).copy(fontWeight = FontWeight.Medium),
    headlineMedium = title(FontWeight.Normal),
    headlineSmall = label(FontWeight.Normal),
    titleLarge = title(),
    titleMedium = body(FontWeight.Medium),
    titleSmall = label(),
    // AzNavRail's hidden-menu action labels use bodyMedium. Keep them readable without
    // enlarging the rail's titleLarge labels or the carousel's independently styled cards.
    bodyLarge = body(FontWeight.Medium),
    bodyMedium = body(),
    bodySmall = label(FontWeight.Normal).copy(letterSpacing = Gx.Type.BodyTracking),
    labelLarge = body(FontWeight.Medium).copy(letterSpacing = Gx.Type.LabelTracking),
    labelMedium = label(),
    labelSmall = label(),
)

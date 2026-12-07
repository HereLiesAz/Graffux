@file:Suppress("NestedBlockDepth")

package com.hereliesaz.graffitixr.design.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/** The palette is monochrome: every Material 3 role is set, and none of them carries a tint. */
class PaletteTest {
    /** Every colour role [ColorScheme] exposes, by reflection, so a role added by an upgrade is caught. */
    private fun allRoles(scheme: ColorScheme): Map<String, Color> =
        ColorScheme::class.java.declaredMethods
            .filter { it.parameterCount == 0 && it.returnType == java.lang.Long.TYPE && it.name.startsWith("get") }
            .associate { m ->
                m.isAccessible = true
                m.name.removePrefix("get").substringBefore('-').replaceFirstChar { it.lowercase() } to
                    Color((m.invoke(scheme) as Long).toULong())
            }

    private fun saturation(c: Color): Float {
        val hi = max(c.red, max(c.green, c.blue))
        val lo = min(c.red, min(c.green, c.blue))
        return if (hi == 0f) 0f else (hi - lo) / hi
    }

    @Test fun `the reflection sees the roles it should`() {
        val roles = allRoles(DarkColorScheme)
        assertTrue("saw ${roles.keys}", roles.size >= DarkColorScheme.roles().size)
        assertTrue(roles.keys.containsAll(DarkColorScheme.roles().keys))
    }

    @Test fun `no role is left at a Material default tint`() {
        val default = allRoles(darkColorScheme())
        for ((name, scheme) in mapOf("studio" to DarkColorScheme, "contrast" to HighContrastColorScheme)) {
            val ours = allRoles(scheme)
            val leaked = ours.filter { (role, colour) -> colour == default[role] && saturation(colour) > TINT }.keys
            assertTrue("$name leaves default tinted roles: $leaked", leaked.isEmpty())
        }
    }

    @Test fun `no role has chroma, so nothing purple, teal or lavender can show`() {
        for ((name, scheme) in mapOf("studio" to DarkColorScheme, "contrast" to HighContrastColorScheme)) {
            val tinted = allRoles(scheme).filter { saturation(it.value) > TINT }.mapValues { it.value.toString() }
            assertTrue("$name has tinted roles: $tinted", tinted.isEmpty())
        }
    }

    @Test fun `every role is specified`() {
        for (scheme in listOf(DarkColorScheme, HighContrastColorScheme)) {
            allRoles(scheme).forEach { (role, c) -> assertTrue("$role unspecified", c != Color.Unspecified) }
        }
    }

    @Test fun `the surface is black and the ink reads on it`() {
        assertEquals(Black, DarkColorScheme.surface)
        assertTrue(contrast(DarkColorScheme.onSurface, DarkColorScheme.surface) >= 12f)
        assertTrue(contrast(DarkColorScheme.onSurfaceVariant, DarkColorScheme.surface) >= 4.5f)
        assertTrue(contrast(DarkColorScheme.outline, DarkColorScheme.surface) >= 3f)
    }

    @Test fun `every text on surface pairing the app uses reads at 4_5 to 1`() {
        for ((name, s) in mapOf("studio" to DarkColorScheme, "contrast" to HighContrastColorScheme)) {
            val surfaces = mapOf(
                "surface" to s.surface, "surfaceVariant" to s.surfaceVariant, "background" to s.background,
                "container" to s.surfaceContainer, "containerHigh" to s.surfaceContainerHigh,
                "containerHighest" to s.surfaceContainerHighest, "bright" to s.surfaceBright,
            )
            val text = mapOf(
                "onSurface" to s.onSurface,
                "onSurfaceVariant" to s.onSurfaceVariant,
                "primary" to s.primary,
            )
            for ((sn, sc) in surfaces) for ((tn, tc) in text) {
                assertTrue("$name $tn on $sn = ${contrast(tc, sc)}", contrast(tc, sc) >= 4.5f)
            }
            val pairs = mapOf(
                "onPrimary/primary" to (s.onPrimary to s.primary),
                "onPrimaryContainer/primaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
                "onSecondaryContainer/secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
                "onTertiaryContainer/tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
                "onErrorContainer/errorContainer" to (s.onErrorContainer to s.errorContainer),
                "onError/error" to (s.onError to s.error),
                "inverseOnSurface/inverseSurface" to (s.inverseOnSurface to s.inverseSurface),
                "onSurfaceVariant on primaryContainer" to (s.onSurfaceVariant to s.primaryContainer),
                "AshLight on surfaceVariant" to (AshLight to s.surfaceVariant),
            )
            for ((pn, pair) in pairs) {
                val ratio = contrast(pair.first, pair.second)
                assertTrue("$name $pn = $ratio", ratio >= 4.5f)
            }
        }
    }

    @Test fun `high contrast is pure black and white`() {
        val s = HighContrastColorScheme
        listOf(s.surface, s.background, s.surfaceVariant).forEach { assertEquals(Black, it) }
        listOf(s.onSurface, s.onSurfaceVariant, s.primary, s.outline).forEach { assertEquals(White, it) }
        assertTrue(Gx.StrokesHighContrast.hair > Gx.Strokes.hair && Gx.StrokesHighContrast.heavy > Gx.Strokes.heavy)
    }

    /** [top] drawn over [bottom] at [alpha]: what a translucent fill actually puts on screen. */
    private fun over(top: Color, alpha: Float, bottom: Color): Color = Color(
        red = top.red * alpha + bottom.red * (1f - alpha),
        green = top.green * alpha + bottom.green * (1f - alpha),
        blue = top.blue * alpha + bottom.blue * (1f - alpha),
    )

    /** Every `primary.copy(alpha)` selected-state fill the chrome draws, with the ink that sits on it. */
    @Test fun `text on every translucent selected fill reads at 4_5 to 1`() {
        val alphas = listOf(0.16f, 0.18f, 0.22f, 0.26f, 0.28f)
        for ((name, s) in mapOf("studio" to DarkColorScheme, "contrast" to HighContrastColorScheme)) {
            val grounds = mapOf(
                "surface" to s.surface, "surfaceVariant" to s.surfaceVariant, "background" to s.background,
                "container" to s.surfaceContainer, "containerHigh" to s.surfaceContainerHigh,
            )
            for (alpha in alphas) for ((gn, ground) in grounds) {
                val fill = over(s.primary, alpha, ground)
                for ((tn, ink) in mapOf("onSurface" to s.onSurface, "primary" to s.primary)) {
                    val ratio = contrast(ink, fill)
                    assertTrue("$name $tn on primary@$alpha over $gn = $ratio", ratio >= 4.5f)
                }
            }
        }
    }

    /** Selection also carries a shape (bar or check), but the fill must still be told apart from the unselected row. */
    @Test fun `a selected fill is visibly lighter than the row it sits on`() {
        for (s in listOf(DarkColorScheme, HighContrastColorScheme)) {
            val fill = over(s.primary, 0.16f, s.surfaceVariant)
            assertTrue(contrast(fill, s.surfaceVariant) >= 1.1f)
        }
    }

    private fun lum(c: Color): Float {
        val l = c.convert(ColorSpaces.LinearSrgb)
        return 0.2126f * l.red + 0.7152f * l.green + 0.0722f * l.blue
    }

    private fun contrast(a: Color, b: Color): Float {
        val hi = max(lum(a), lum(b)); val lo = min(lum(a), lum(b))
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private companion object { const val TINT = 0.05f; }
}

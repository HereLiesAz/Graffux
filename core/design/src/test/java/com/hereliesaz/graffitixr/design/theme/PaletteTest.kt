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

    @Test fun `high contrast is pure black and white`() {
        val s = HighContrastColorScheme
        listOf(s.surface, s.background, s.surfaceVariant).forEach { assertEquals(Black, it) }
        listOf(s.onSurface, s.onSurfaceVariant, s.primary, s.outline).forEach { assertEquals(White, it) }
        assertTrue(Gx.StrokesHighContrast.hair > Gx.Strokes.hair && Gx.StrokesHighContrast.heavy > Gx.Strokes.heavy)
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

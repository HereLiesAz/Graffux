package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `MenuAvoidsRailsUiTest` wires the side rails' anchors through [toolRailAnchor] and [layersRailAnchor]; this fails
 * if `MainActivity` stops doing the same, so what the UI test checks is what ships: both rails report through the
 * shared modifiers, every menu that opens from a rail reads its anchor from [SideRailAnchors], and nothing rebuilds
 * the wiring by hand (an `onGloballyPositioned` that writes a rail's bounds).
 */
class SideRailAnchorsWiringTest {
    private fun source(name: String): String =
        listOf(
            File("src/main/java/com/hereliesaz/graffux/$name"),
            File("app/src/main/java/com/hereliesaz/graffux/$name"),
        ).first { it.isFile }.readText()
            .replace(Regex("(?s)/\\*.*?\\*/"), "")
            .replace(Regex("(?m)(?<!:)//.*$"), "")

    private val main get() = source("MainActivity.kt")

    @Test
    fun `MainActivity reports each side rail through the shared modifiers`() {
        assertEquals(1, Regex("""\.toolRailAnchor\(railAnchors\)""").findAll(main).count())
        assertEquals(1, Regex("""\.layersRailAnchor\(railAnchors\)""").findAll(main).count())
    }

    @Test
    fun `the menus beside a rail take their anchor from the shared holder`() {
        val tools = Regex("""anchor = railAnchors\.tools,""").findAll(main).count()
        val layers = Regex("""anchor = railAnchors\.layers,""").findAll(main).count()
        assertTrue("menus beside the tool rail: $tools", tools >= 3)
        assertTrue("menus beside the layers rail: $layers", layers >= 1)
    }

    @Test
    fun `MainActivity provides one registry at its root for the surfaces composed outside the chrome frame`() {
        assertEquals(1, Regex("""LocalChromeObstacles provides chromeObstacles""").findAll(main).count())
        assertTrue(source("TopBar.kt").contains("LocalChromeObstacles.current ?: remember"))
    }

    @Test
    fun `no hand-built copy of the wiring remains`() {
        assertFalse(Regex("""onGloballyPositioned\s*\{[^}]*(Rail|rail)[A-Za-z]*\s*=""").containsMatchIn(main))
        assertFalse(main.contains("LocalRailInset"))
    }

    @Test
    fun `the test and the app share one definition`() {
        val declaration = Regex("""fun Modifier\.(toolRailAnchor|layersRailAnchor)\(""")
        val defs = declaration.findAll(source("SideRailAnchors.kt")).count()
        assertEquals(2, defs)
    }
}

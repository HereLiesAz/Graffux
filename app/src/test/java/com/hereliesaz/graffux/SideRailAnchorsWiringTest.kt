@file:Suppress("MaxLineLength")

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
    fun `the rails report through the shared modifiers, and MainActivity draws them from one host`() {
        // The tool rail's anchor is applied by the host to whichever rail holds the brush size;
        // each control reports itself.
        val host = source("RailHost.kt")
        assertEquals(1, Regex("""\.toolRailAnchor\(anchors\)""").findAll(host).count())
        assertEquals(1, Regex("""Modifier\.railControlAnchor\(anchors, id\)""").findAll(host).count())
        assertEquals(0, Regex("""\.toolRailAnchor\(""").findAll(main).count())
        assertEquals(1, Regex("""anchors = railAnchors,""").findAll(main).count())
        assertEquals(1, Regex("""\.layersRailAnchor\(railAnchors\)""").findAll(main).count())
    }

    @Test
    fun `the menus take their anchor from the control they open from, wherever it was placed`() {
        assertEquals(1, Regex("""anchor = railAnchors\.anchorOf\(RailControls\.BRUSH_SIZE\),""").findAll(main).count())
        assertEquals(1, Regex("""anchor = railAnchors\.anchorOf\(RailControls\.GRID\),""").findAll(main).count())
        assertEquals(1, Regex("""anchor = railAnchors\.anchorOf\(RailControls\.AXIS\),""").findAll(main).count())
        val hardWired = Regex("""anchor = railAnchors\.tools""").findAll(main).count()
        assertEquals("no menu hangs from a hard-wired rail", 0, hardWired)
        val layers = Regex("""anchor = railAnchors\.layers,""").findAll(main).count()
        assertTrue("menus beside the layers rail: $layers", layers >= 1)
    }

    @Test
    fun `the menu hangs from its button through the shared modifier, and nothing refers to a removed adjust anchor`() {
        assertEquals(1, Regex("""Modifier\.menuButtonAnchor\(railAnchors\)""").findAll(main).count())
        assertEquals(1, Regex("""anchor = railAnchors\.menu,""").findAll(main).count())
        assertEquals(1, Regex("""fun Modifier\.menuButtonAnchor\(""").findAll(source("SideRailAnchors.kt")).count())
        assertFalse(Regex("""railAnchors\.adjust|adjustButtonAnchor|adjustAnchor""").containsMatchIn(main + source("RailHost.kt") + source("ToolRail.kt")))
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
        val declaration = Regex("""fun Modifier\.(toolRailAnchor|layersRailAnchor|railControlAnchor)\(""")
        val defs = declaration.findAll(source("SideRailAnchors.kt")).count()
        assertEquals(3, defs)
        assertEquals(4, Regex("""fun Modifier\.(toolRailAnchor|layersRailAnchor|railControlAnchor|menuButtonAnchor)\(""").findAll(source("SideRailAnchors.kt")).count())
    }
}

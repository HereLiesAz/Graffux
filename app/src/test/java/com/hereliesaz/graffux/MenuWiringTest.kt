@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The menu's UI tests compose [UnifiedMenuStack] (the production pieces, no view-model); this fails if MainActivity
 * stops composing the same pieces: the Layer knobs reach the sheet, a pick or another menu making the pages make way,
 * the old Adjust drop-down staying gone. Each rule has a mutation test that breaks that one piece of the real source.
 */
class MenuWiringTest {
    private fun file(name: String): File =
        listOf(File("src/main/java/com/hereliesaz/graffux/$name"), File("app/src/main/java/com/hereliesaz/graffux/$name"))
            .first { it.parentFile.isDirectory }.let { File(it.parentFile, name) }

    private fun source(name: String): String = file(name).readText()
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .replace(Regex("(?m)(?<!:)//.*$"), "")

    private fun problems(main: String): List<String> = buildList {
        if (!main.contains("val layerKnobActions = remember(vm) { vm.layerKnobActions() }")) add("the Layer knob actions are the view-model's")
        if (!Regex("""knobs = LayerKnobsContext\(.{0,200}?layerKnobActions""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(main)) {
            add("the Layer knobs reach the sheet's photo page")
        }
        if (!main.contains("LaunchedEffect(uiState.activeTool) { carouselUi = carouselUi.afterToolPicked(uiState.activeTool) }")) {
            add("a tool pick closes the menu's mode pages")
        }
        if (!Regex("""LaunchedEffect\([^)]*\bmenuOpen\b[^)]*\)\s*\{\s*if \(otherMenuOpen\) carouselUi = carouselUi\.afterOtherMenuOpened\(\)""").containsMatchIn(main)) {
            add("another menu opening closes the menu's mode pages")
        }
        if (!main.contains("if (carouselUi.onPhotoPage && uiState.activeTool != Tool.NONE) vm.setActiveTool(Tool.NONE)")) {
            add("opening the photo page puts the tool in hand down")
        }
        if (Regex("""AdjustHost|AdjustState|AdjustMenu|adjustButtonAnchor|railAnchors\.adjust""").containsMatchIn(main)) {
            add("the Adjust drop-down is gone from MainActivity")
        }
    }

    @Test
    fun `the real MainActivity wires the menu`() {
        assertEquals(emptyList<String>(), problems(source("MainActivity.kt")))
    }

    @Test
    fun `the Adjust drop-down's files are gone`() {
        assertFalse(file("AdjustMenu.kt").exists())
        assertFalse(file("AdjustState.kt").exists())
    }

    private fun mutate(from: String, to: String): List<String> {
        val real = source("MainActivity.kt")
        assertTrue("mutation target present: $from", real.contains(from))
        return problems(real.replace(from, to))
    }

    @Test
    fun `dropping the Layer knobs from the sheet is noticed`() {
        assertTrue(mutate("layerKnobActions,", "NoKnobs,").any { it.contains("Layer knobs reach") })
    }

    @Test
    fun `dropping the tool-pick close is noticed`() {
        assertTrue(mutate("carouselUi.afterToolPicked(uiState.activeTool)", "carouselUi").any { it.contains("tool pick") })
    }

    @Test
    fun `dropping the other-menu close is noticed`() {
        assertTrue(mutate("carouselUi.afterOtherMenuOpened()", "carouselUi").any { it.contains("another menu") })
    }

    @Test
    fun `bringing the Adjust host back is noticed`() {
        assertTrue(mutate("val photoActions =", "val x = AdjustHost\n    val photoActions =").any { it.contains("Adjust drop-down") })
    }
}

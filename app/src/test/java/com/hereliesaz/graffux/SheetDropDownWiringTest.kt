@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `SheetDropDownUiTest` composes the sheet's drop-down and its button the way MainActivity does; this fails if the
 * production call site stops doing the same. Each piece of wiring is a rule in [problems], and every rule has a
 * mutation test that breaks that one piece of the real source and expects the rule to notice.
 */
class SheetDropDownWiringTest {
    private fun source(name: String): String =
        listOf(
            File("src/main/java/com/hereliesaz/graffux/$name"),
            File("app/src/main/java/com/hereliesaz/graffux/$name"),
        ).first { it.isFile }.readText()
            .replace(Regex("(?s)/\\*.*?\\*/"), "")
            .replace(Regex("(?m)(?<!:)//.*$"), "")

    private class Sources(val main: String, val dropDown: String, val button: String, val topBar: String)

    private fun real() = Sources(source("MainActivity.kt"), source("SheetDropDown.kt"), source("SheetMenuButton.kt"), source("TopBar.kt"))

    @Suppress("CyclomaticComplexMethod")
    private fun problems(s: Sources): List<String> = buildList {
        if (Regex("""SheetDropDown\(\s*open = carouselUi\.sheetOpen,\s*anchor = sheetAnchor,""").findAll(s.main).count() != 1) {
            add("MainActivity hosts the sheet in SheetDropDown with the button's anchor")
        }
        if (!Regex("""SheetMenuButton\(.{0,1200}?onAnchor = \{ sheetAnchor = it \}""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(s.main)) {
            add("the button reports its anchor into sheetAnchor")
        }
        if (!Regex("""sheetButtonSlot = sheetButtonShown""").containsMatchIn(s.main)) add("the top bar keeps the button's slot")
        if (!Regex("""BackLayer\(carouselUi\.sheetOpen\)""").containsMatchIn(s.main)) add("back closes the sheet")
        if (!Regex("""carouselUi\.afterCanvasTouch\(""").containsMatchIn(s.main)) add("a canvas touch closes the sheet")
        if (!Regex("""AnchoredDropDown\(\s*anchor = anchor,""").containsMatchIn(s.dropDown) ||
            !s.dropDown.contains("preferredSide = DropSide.BELOW")
        ) {
            add("SheetDropDown places itself with AnchoredDropDown below its anchor")
        }
        if (!s.dropDown.contains("gap = RailEdgeGap") || !s.dropDown.contains("minWidth = MenuPanelMaxWidth")) {
            add("SheetDropDown keeps the shared gap and a menu-wide minimum")
        }
        if (!Regex("""onGloballyPositioned \{ onAnchor\(it\.screenBounds\(\)\) \}""").containsMatchIn(s.button)) {
            add("the button measures its anchor in screen pixels")
        }
        if (!Regex("""if \(sheetButtonSlot\) Spacer""").containsMatchIn(s.topBar)) add("the bar reserves the button's slot")
        if (!Regex("""\|\|\s*\(carouselOnScreen && carouselUi\.sheetOpen\)""").containsMatchIn(s.main.substringAfter("val otherMenuOpen =").substringBefore("val keysFocus"))) {
            add("the open sheet counts as another menu, so Adjust makes way for it")
        }
        if (!Regex("""if \(!sheetShown\) adjust\.close\(\)""").containsMatchIn(s.main)) add("the sheet button shuts Adjust when it opens")
        if (!s.main.substringAfter("val makeWayForAdjust: () -> Unit = {").substringBefore("val otherMenuOpen").contains("carouselUi = carouselUi.copy(sheetOpen = false, showingCarousel = false)")) {
            add("opening Adjust shuts the sheet")
        }
        if (Regex("""chromeHidden""").containsMatchIn(s.dropDown + s.main)) add("the sheet no longer takes a photo-drag flag")
        if (!Regex("""modifier = Modifier\.chromeObstacle\(\)""").containsMatchIn(s.main)) add("the gizmo registers as an obstacle")
        if (Regex("""\bCarouselSheet\(|sheetTopPx|ModalBottomSheet|bottomInset""").containsMatchIn(s.main + s.dropDown)) {
            add("the old bottom container is gone")
        }
    }

    private fun Sources.mutate(
        main: (String) -> String = { it },
        dropDown: (String) -> String = { it },
        button: (String) -> String = { it },
        topBar: (String) -> String = { it },
    ) = Sources(main(this.main), dropDown(this.dropDown), button(this.button), topBar(this.topBar))

    private fun assertBroken(expected: String, s: Sources) {
        val found = problems(s)
        assertTrue("expected a problem containing '$expected', got $found", found.any { it.contains(expected) })
    }

    @Test
    fun `the production wiring has no problems`() {
        assertEquals(emptyList<String>(), problems(real()))
    }

    @Test
    fun `mutation - the call site stops passing the anchor`() =
        assertBroken("button's anchor", real().mutate(main = { it.replace("anchor = sheetAnchor,", "") }))

    @Test
    fun `mutation - the button stops reporting where it is`() =
        assertBroken("reports its anchor", real().mutate(main = { it.replace("onAnchor = { sheetAnchor = it }", "onAnchor = { }") }))

    @Test
    fun `mutation - the top bar loses the button slot`() =
        assertBroken("keeps the button's slot", real().mutate(main = { it.replace("sheetButtonSlot = sheetButtonShown", "") }))

    @Test
    fun `mutation - back stops closing it`() =
        assertBroken("back closes", real().mutate(main = { it.replace("BackLayer(carouselUi.sheetOpen)", "BackLayer(false)") }))

    @Test
    fun `mutation - canvas touch stops closing it`() =
        assertBroken("canvas touch", real().mutate(main = { it.replace("carouselUi.afterCanvasTouch(", "carouselUi.copy(") }))

    @Test
    fun `mutation - the drop-down stops using the shared placement`() =
        assertBroken("AnchoredDropDown", real().mutate(dropDown = { it.replace("AnchoredDropDown(", "Box(") }))

    @Test
    fun `mutation - the drop-down hangs from the wrong side`() =
        assertBroken("below its anchor", real().mutate(dropDown = { it.replace("DropSide.BELOW", "DropSide.ABOVE") }))

    @Test
    fun `mutation - the button measures in window space`() =
        assertBroken("screen pixels", real().mutate(button = { it.replace("screenBounds()", "boundsInWindow()") }))

    @Test
    fun `mutation - the bar stops reserving the slot`() =
        assertBroken("reserves the button's slot", real().mutate(topBar = { it.replace("if (sheetButtonSlot) Spacer", "if (false) Spacer") }))

    @Test
    fun `mutation - the open sheet stops counting as another menu`() =
        assertBroken("another menu", real().mutate(main = { it.replace(" || (carouselOnScreen && carouselUi.sheetOpen)", "") }))

    @Test
    fun `mutation - the sheet button stops shutting Adjust`() =
        assertBroken("shuts Adjust", real().mutate(main = { it.replace("if (!sheetShown) adjust.close()", "") }))

    @Test
    fun `mutation - opening Adjust stops shutting the sheet`() =
        assertBroken("shuts the sheet", real().mutate(main = { it.replace("layerMenuFor = null\n        carouselUi = carouselUi.copy(sheetOpen = false, showingCarousel = false)\n    }", "layerMenuFor = null\n    }") }))

    @Test
    fun `mutation - the gizmo stops registering`() =
        assertBroken("gizmo", real().mutate(main = { it.replace("modifier = Modifier.chromeObstacle()", "modifier = Modifier") }))

    @Test
    fun `mutation - the old bottom container comes back`() =
        assertBroken("old bottom container", real().mutate(main = { it + "\nval x = sheetTopPx" }))

    @Test
    fun `the sheet is hosted in exactly one place and nothing else draws carousel sheet`() {
        assertEquals(1, Regex("""SheetDropDown\(""").findAll(source("MainActivity.kt")).count())
        assertFalse(source("MainActivity.kt").contains("CarouselSheet("))
    }
}

@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `SheetDropDownUiTest` composes the one menu's drop-down and its button the way MainActivity does; this fails if the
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

    private class Sources(
        val main: String, val dropDown: String, val button: String, val topBar: String, val anchors: String,
        val outside: String,
    )

    private fun real() = Sources(
        source("MainActivity.kt"), source("SheetDropDown.kt"), source("SheetMenuButton.kt"), source("TopBar.kt"),
        source("SideRailAnchors.kt"), source("OutsidePress.kt"),
    )

    @Suppress("CyclomaticComplexMethod")
    private fun problems(s: Sources): List<String> = buildList {
        if (Regex("""SheetDropDown\(\s*open = carouselUi\.sheetOpen,\s*anchor = railAnchors\.menu,""").findAll(s.main).count() != 1) {
            add("MainActivity hosts the menu in SheetDropDown hung from the menu button's anchor")
        }
        if (!Regex("""menuButton = \{.{0,900}?SheetMenuButton\(.{0,900}?Modifier\.menuButtonAnchor\(railAnchors\)""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(s.main)) {
            add("the button reports its anchor through menuButtonAnchor")
        }
        if (s.main.contains("sheetButtonSlot") || s.topBar.contains("sheetButtonSlot")) add("the top bar has no overlay slot for the button")
        if (!Regex("""BackLayer\(carouselUi\.sheetOpen\)""").containsMatchIn(s.main)) add("back closes the menu")
        if (!Regex("""carouselUi\.afterCanvasTouch\(""").containsMatchIn(s.main)) add("a canvas touch closes the menu")
        if (!Regex("""\.closeOnOutsidePress\(\s*isOpen = \{ carouselUi\.sheetOpen \},\s*inside = \{ listOf\(sheetCard, railAnchors\.menu\) \},\s*onOutside = \{ carouselUi = carouselUi\.afterCanvasTouch\(uiState\.activeTool\) \},""").containsMatchIn(s.main)) {
            add("a press outside the card and its button closes the menu")
        }
        if (!s.main.contains("onCardBounds = { sheetCard = it }")) add("the menu reports its card bounds to the outside-press close")
        if (!s.outside.contains("PointerEventPass.Initial") || s.outside.contains(".consume")) {
            add("the outside press is seen first and consumed by nobody")
        }
        if (!Regex("""AnchoredDropDown\(\s*anchor = anchor,""").containsMatchIn(s.dropDown) ||
            !s.dropDown.contains("preferredSide = DropSide.BELOW")
        ) {
            add("SheetDropDown places itself with AnchoredDropDown below its anchor")
        }
        if (!s.dropDown.contains("gap = RailEdgeGap") || !s.dropDown.contains("minWidth = MenuPanelMaxWidth")) {
            add("SheetDropDown keeps the shared gap and a menu-wide minimum")
        }
        if (!Regex("""onGloballyPositioned \{ anchors\.menu = it\.screenBounds\(\) \}""").containsMatchIn(s.anchors)) {
            add("the button measures its anchor in screen pixels")
        }
        if (s.button.contains("onAnchor")) add("the button no longer reports its anchor itself")
        if (s.main.substringAfter("val otherMenuOpen =").substringBefore("LaunchedEffect(otherMenuOpen)").contains("sheetOpen")) {
            add("the open menu is not counted as another menu")
        }
        if (!s.main.contains("LaunchedEffect(otherMenuOpen) { if (otherMenuOpen) carouselUi = carouselUi.afterOtherMenuOpened() }")) {
            add("another menu opening makes the mode pages make way")
        }
        if (!s.main.contains("LaunchedEffect(uiState.activeTool) { carouselUi = carouselUi.afterToolPicked(uiState.activeTool) }")) {
            add("a picked tool shuts the mode pages")
        }
        if (!s.main.substringAfter("menuButton = {").substringBefore("onBrush = openBrushSheet").contains("if (uiState.activePanel != EditorPanel.NONE) vm.onDismissPanel()")) {
            add("the menu button dismisses a docked panel when it opens")
        }
        if (!s.main.substringAfter("val openPhotoPage: () -> Unit = {").substringBefore("val otherMenuOpen").contains("menuOpen = false")) {
            add("opening the photo page makes the other menus make way")
        }
        if (Regex("""chromeHidden""").containsMatchIn(s.dropDown + s.main)) add("the menu no longer takes a photo-drag flag")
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
        anchors: (String) -> String = { it },
        outside: (String) -> String = { it },
    ) = Sources(main(this.main), dropDown(this.dropDown), button(this.button), topBar(this.topBar), anchors(this.anchors), outside(this.outside))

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
        assertBroken("menu button's anchor", real().mutate(main = { it.replace("anchor = railAnchors.menu,", "") }))

    @Test
    fun `mutation - the button stops reporting where it is`() =
        assertBroken("menuButtonAnchor", real().mutate(main = { it.replace("Modifier.menuButtonAnchor(railAnchors)", "Modifier") }))

    @Test
    fun `mutation - the overlay slot comes back`() =
        assertBroken("overlay slot", real().mutate(topBar = { it + "\nval sheetButtonSlot = true" }))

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
        assertBroken("screen pixels", real().mutate(anchors = { it.replace("screenBounds()", "boundsInWindow()") }))

    @Test
    fun `mutation - the outside press stops closing the menu`() =
        assertBroken("outside the card", real().mutate(main = { it.replace("onOutside = { carouselUi = carouselUi.afterCanvasTouch(uiState.activeTool) },", "onOutside = { },") }))

    @Test
    fun `mutation - the card and its button stop being inside`() =
        assertBroken("outside the card", real().mutate(main = { it.replace("inside = { listOf(sheetCard, railAnchors.menu) },", "inside = { emptyList() },") }))

    @Test
    fun `mutation - the outside press waits for the main pass`() =
        assertBroken("seen first", real().mutate(outside = { it.replace("PointerEventPass.Initial", "PointerEventPass.Main") }))

    @Test
    fun `mutation - the outside press eats the tap`() =
        assertBroken("consumed by nobody", real().mutate(outside = { it + "\nval x = down.consume()" }))

    @Test
    fun `mutation - the open menu counts as another menu`() =
        assertBroken("not counted", real().mutate(main = { it.replace("uiState.surfaceViewsMenuOpen || layerMenuFor != null", "uiState.surfaceViewsMenuOpen || layerMenuFor != null || carouselUi.sheetOpen") }))

    @Test
    fun `mutation - another menu stops making the mode pages make way`() =
        assertBroken("make way", real().mutate(main = { it.replace("carouselUi.afterOtherMenuOpened()", "carouselUi") }))

    @Test
    fun `mutation - a picked tool stops shutting the mode pages`() =
        assertBroken("picked tool", real().mutate(main = { it.replace("carouselUi.afterToolPicked(uiState.activeTool)", "carouselUi") }))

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

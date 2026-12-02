package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `AdjustMenuUiTest` composes [AdjustMenu] wired through [adjustButtonAnchor] as MainActivity does; this fails if the
 * production call site stops doing the same: the Adjust button reports its bounds through the shared modifier, the
 * menu is composed once from that anchor, back and the canvas touch close it, the rail button lights while it is
 * open, and the old sheet container for the photo tabs is gone.
 */
class AdjustMenuWiringTest {
    private fun source(name: String): String =
        listOf(
            File("src/main/java/com/hereliesaz/graffux/$name"),
            File("app/src/main/java/com/hereliesaz/graffux/$name"),
        ).first { it.isFile }.readText()
            .replace(Regex("(?s)/\\*.*?\\*/"), "")
            .replace(Regex("(?m)(?<!:)//.*$"), "")

    private val main get() = source("MainActivity.kt")

    @Test
    fun `the top bar Adjust button reports its bounds through the shared modifier`() {
        assertEquals(1, Regex("""adjustAnchor = Modifier\.adjustButtonAnchor\(railAnchors\)""").findAll(main).count())
        assertEquals(1, Regex("""fun Modifier\.adjustButtonAnchor\(""").findAll(source("SideRailAnchors.kt")).count())
        // The rail hands that modifier to the button itself, at both places the button can sit.
        assertEquals(2, Regex("""modifier = callbacks\.adjustAnchor""").findAll(source("ToolRail.kt")).count())
    }

    /** The text of the brace-balanced block that opens at the first `{` after [marker]. */
    private fun block(src: String, marker: String): String {
        val start = src.indexOf(marker)
        assertTrue("`$marker` not found", start >= 0)
        val open = src.indexOf('{', start + marker.length - 1)
        var depth = 0
        for (k in open until src.length) {
            if (src[k] == '{') depth++
            if (src[k] == '}' && --depth == 0) return src.substring(open, k + 1)
        }
        error("unbalanced after `$marker`")
    }

    @Test
    fun `the drop-down is composed once, from the production host, with the live inputs`() {
        assertEquals(1, Regex("""\bAdjustHost\(""").findAll(main).count())
        val dead = Regex("""if\s*\(\s*(false|true\s*&&\s*false)\s*\)\s*AdjustHost\(""")
        assertFalse("not a dead call", dead.containsMatchIn(main))
        val host = main.substringAfter("AdjustHost(").substringBefore("modifier = Modifier.zIndex(SHEET_Z)")
        assertTrue(host.contains("state = adjust,"))
        assertTrue("a picked tool shuts it", host.contains("activeTool = uiState.activeTool,"))
        assertTrue("another menu shuts it", host.contains("otherMenuOpen = otherMenuOpen,"))
        assertTrue("a capture hides it", host.contains("hideUiForCapture = uiState.hideUiForCapture,"))
        assertEquals(1, Regex("""anchor = railAnchors\.adjust,""").findAll(host).count())
        val menu = source("AdjustMenu.kt")
        assertEquals(1, Regex("""\bAnchoredDropDown\(""").findAll(menu).count())
        assertTrue("the host's gap", menu.contains("gap = RailEdgeGap,"))
        assertTrue(menu.contains("PhotoSheetBody("))
        assertTrue(source("AdjustState.kt").contains("AdjustMenu("))
        assertFalse("MainActivity no longer composes the menu itself", main.contains("AdjustMenu("))
    }

    @Test
    fun `the controls no rail holds are handed to the drop-down, and the rails are drawn from the layout`() {
        assertFalse("no hand-built rail section left", main.contains("ToolRailSection.COMBINED"))
        assertFalse("MainActivity no longer draws a rail by hand", main.contains("ToolRailSection."))
        // The rails: one host, given the stored layout, the live hand and the shared anchors.
        assertEquals(1, Regex("""\bConfiguredRails\(""").findAll(main).count())
        val rails = main.substringAfter("ConfiguredRails(").substringBefore("EditorTopBar(")
        assertTrue(rails.contains("layout = shownRailLayout,"))
        assertTrue("the surroundings are shared", rails.contains("around = railAround,"))
        val shown = Regex("""val shownRailLayout = visibleRailLayout\(railLayout, railAround\)""").findAll(main).count()
        assertEquals("one drawable layout", 1, shown)
        assertTrue(rails.contains("rightHanded = uiState.isRightHanded,"))
        assertTrue(rails.contains("anchors = railAnchors,"))
        assertEquals(1, Regex("""railSurroundings\(""").findAll(main).count())
        assertTrue(main.contains("panelDocked = panelDocked,"))
        assertTrue(main.contains("layersRailShown = showLayersRail,"))
        assertTrue("the host draws the section", source("RailHost.kt").contains("section = ToolRailSection.SIDE,"))
        // The drop-down: the tools it is handed are the layout's unassigned controls.
        val host = main.substringAfter("AdjustHost(").substringBefore("RotationGizmoDock(")
        assertTrue("the host is given the tools", host.contains("tools = {"))
        assertTrue("the tools are the layout's", host.contains("AdjustRailTools("))
        assertTrue("the drop-down gets the same layout the rails draw", host.contains("layout = shownRailLayout,"))
        val tools = source("RailHost.kt").substringAfter("internal fun AdjustRailTools(")
        assertTrue("the drop-down's tools are the unassigned ones", tools.contains("controls = layout.unassigned,"))
        assertTrue(tools.contains("section = ToolRailSection.MENU_TOOLS,"))
        assertTrue("the drop-down draws them", source("AdjustMenu.kt").contains("tools()"))
        assertTrue("the host passes them on", source("AdjustState.kt").contains("tools = tools,"))
    }

    @Test
    fun `the tab list starts at the card's top edge`() {
        assertTrue(source("PhotoSheet.kt").contains("topClearance = 0.dp,"))
    }

    @Test
    fun `back, a canvas touch and a tool group close it through the state`() {
        assertEquals(1, Regex("""BackLayer\(adjust\.open\)\s*\{\s*adjust\.close\(\)\s*\}""").findAll(main).count())
        val onTouch = main.substringAfter("rememberChromeVisibility(").substringBefore("carouselUi.afterCanvasTouch")
        assertTrue("the canvas touch closes it", onTouch.contains("adjust.close()"))
        assertTrue("picking a tool group closes it", block(main, "onToolGroup = {").contains("adjust.close()"))
    }

    @Test
    fun `the button toggles it and makes way for every other menu`() {
        val open = block(main, "val openAdjust: () -> Unit = {")
        assertTrue(open.contains("adjust.toggle(makeWayForAdjust)"))
        val makeWay = block(main, "val makeWayForAdjust: () -> Unit = {")
        listOf(
            "menuOpen = false", "showViewMenu = false", "showPosterMenu = false", "brushMenuOpen = false",
            "meshMenuOpen = false", "vm.onDismissSurfaceViews()", "layerMenuFor = null",
            "carouselUi = carouselUi.copy(sheetOpen = false, showingCarousel = false)",
        ).forEach { assertTrue("opening it must run `$it`", makeWay.contains(it)) }
        assertTrue(makeWay.contains("vm.setActiveTool(Tool.NONE)"))
        val definition = main.substringAfter("val otherMenuOpen =").substringBefore("val keysFocus")
        val another = "=" + definition.replace("\n", " ") + " "
        listOf(
            "menuOpen", "showViewMenu", "showPosterMenu", "brushMenuOpen", "meshMenuOpen",
            "uiState.surfaceViewsMenuOpen", "layerMenuFor != null", "(carouselOnScreen && carouselUi.sheetOpen)",
        ).forEach { term ->
            val counted = Regex("""(\|\||=)\s*${Regex.escape(term)}(\s|\|)""").containsMatchIn(another)
            assertTrue("another menu counts: $term", counted)
        }
        val beforeToggle = open.substringBefore("adjust.toggle(")
        assertTrue("it collapses the hero first", beforeToggle.contains("heroExpansion.collapse()"))
        assertTrue("onAdjust = openAdjust drives it", main.contains("onAdjust = openAdjust"))
    }

    @Test
    fun `an adjustment layer's tile opens it on that layer's tab`() {
        val tile = block(main, "uiState.layers.find { it.id == id }?.adjustment?.let {")
        assertTrue(tile.contains("adjust.openOn(PhotoTab.of(adjustment.tool))"))
        assertTrue(tile.contains("carouselUi = carouselUi.copy(sheetOpen = false, showingCarousel = false)"))
    }

    @Test
    fun `the layer menu's Adjust row opens this same drop-down on the targeted layer, not the docked panel`() {
        // Production wiring: the menu's env hands the row to the drop-down, through the same make-way as the button.
        val env = main.substringAfter("val env = LayerMenuEnv(").substringBefore("AnchoredMenuPanel(")
        assertTrue(env.contains("onAdjust = openAdjustForLayer"))
        val route = block(main, "val openAdjustForLayer: (Layer) -> Unit = {")
        assertTrue("it collapses the hero like the button", route.contains("heroExpansion.collapse()"))
        assertTrue(
            "an adjustment layer opens on its own tab, any other on the last one",
            route.contains("adjust.openForLayer(target.adjustment?.let { PhotoTab.of(it.tool) }, makeWayForAdjust)"),
        )
        // The row selects the layer first (the drop-down edits the active layer), then opens the drop-down.
        val menu = source("LayerMenu.kt")
        assertTrue(menu.contains("listItem(strings.nav.adjust, on { env.onAdjust(layer) })"))
        val activate = "fun on(action: () -> Unit): () -> Unit = { vm.onLayerActivated(layer.id); action() }"
        assertTrue("on() activates the menu's layer first", menu.contains(activate))
        // The docked panel is no longer reachable from it: no toggle, no panel, no knob callbacks.
        assertFalse(menu.contains("onAdjustClicked"))
        assertFalse(Regex("""EditorPanel\.ADJUST|ToggleAdjustPanel""").containsMatchIn(main))
    }

    @Test
    fun `the rail button is lit while it is open and the keyboard shortcut drives the same state`() {
        assertTrue(main.contains("if (adjust.open) add(PHOTO_RAIL_ID)"))
        assertTrue(main.contains("photoShortcut(e, photoOpen = adjust.open, openAdjust = openAdjust"))
        assertFalse("no second copy of the state", Regex("""\badjustOpen\b|\bphotoTab\b""").containsMatchIn(main))
    }

    @Test
    fun `the photo tabs are no longer hosted in the carousel sheet`() {
        assertFalse(main.contains("PhotoSheetBody"))
        assertFalse(Regex("""\bphoto\s*=""").containsMatchIn(source("BottomCarousel.kt")))
        assertFalse(Regex("""val photo\b""").containsMatchIn(source("BottomCarousel.kt")))
        assertFalse(source("SheetDropDown.kt").contains("PhotoSheetBody"))
        assertFalse(source("BrushSheet.kt").contains("photo"))
    }

    @Test
    fun `the menu hosts the controls unchanged`() {
        val menu = source("AdjustMenu.kt")
        assertTrue(menu.contains("verticalScroll(rememberScrollState(), enabled = !drag.active)"))
        assertTrue(menu.contains("""testTag("adjust.menu")"""))
        val host = main.substringAfter("AdjustHost(").substringBefore("modifier = Modifier.zIndex(SHEET_Z)")
        assertTrue(host.contains("actions = photoActions,"))
        assertTrue(host.contains("drag = photoDrag,"))
    }
}

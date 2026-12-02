@file:Suppress("MaxLineLength", "MagicNumber", "LongMethod", "CyclomaticComplexMethod", "NestedBlockDepth", "TooManyFunctions")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as UiRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalOpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.OpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.openSurfaceObserver
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The editor's one menu as a drop-down ([SheetDropDown], hung from [SheetMenuButton] in the top bar): it opens from its button, stays
 * clear of every rail, the top bar and anything else registered with the chrome registry, in portrait, landscape, a
 * tablet and a mirrored (left-handed) layout, with the status bar shown and hidden, with and without the tool rail and
 * with an extra rail registered where none of the built-in ones is. It scrolls when the room is shorter than its
 * body, and it dismisses on the first press anywhere outside it (the canvas, a rail, the top bar, another menu's button, which
 * still takes its tap) and on back. The chrome is composed as MainActivity composes it, and the
 * button's anchor is wired the way MainActivity wires it (`SheetDropDownWiringTest` fails if that stops being true).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetDropDownUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val actions = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) = Unit
        override fun onColorClicked() { colorTaps++ }
        override fun resetViewport() = Unit
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }
    private val layers = listOf(Layer(id = "a", name = "Bottom"), Layer(id = "b", name = "Top"))

    private var registry: ChromeObstacles? = null
    private var ui by mutableStateOf(CarouselUi(CarouselCategory.BRUSHES, sheetOpen = false, showingCarousel = false))
    private var card by mutableStateOf<DropRect?>(null)
    private var optionsTaps = 0
    private var colorTaps = 0
    private var logoOpen by mutableStateOf(false)
    private var rightHanded by mutableStateOf(true)
    private var leftRail by mutableStateOf(true)
    private var extraRail by mutableStateOf(false)
    private var tall by mutableStateOf(false)
    private var backs = 0

    private fun setUp() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val state = EditorUiState(undoCount = 1, layers = layers, activeLayerId = "b")
                val toolCorner = if (rightHanded) Alignment.TopStart else Alignment.TopEnd
                val layerCorner = if (rightHanded) Alignment.TopEnd else Alignment.TopStart
                val anchors = remember { SideRailAnchors() }
                val chrome = remember { ChromeObstacles() }
                SideEffect { registry = chrome }
                val callbacks = ToolRailCallbacks(
                    { optionsTaps++ }, {}, {},
                    menuButton = {
                        SheetMenuButton(
                            open = ui.sheetOpen,
                            onToggle = { ui = ui.copy(sheetOpen = !ui.sheetOpen, showingCarousel = false) },
                            modifier = Modifier.menuButtonAnchor(anchors),
                        )
                    },
                )
                val surfaces = remember { OpenSurfaceHost() }
                CompositionLocalProvider(
                    LocalChromeObstacles provides chrome,
                    LocalTopChromeBottom provides rememberTopChromeBottom(),
                    LocalOpenSurfaceHost provides surfaces,
                ) {
                    // As MainActivity wires it: the root observer sees the first press, and the open menu (an open
                    // surface with its button as the trigger) closes when it lands outside the card and the button.
                    Box(Modifier.fillMaxSize().openSurfaceObserver(surfaces)) {
                        // The canvas: a press on it is outside the card like any other.
                        Box(Modifier.fillMaxSize().testTag("canvas"))
                        BackHandler(enabled = ui.sheetOpen) {
                            backs++
                            ui = ui.copy(sheetOpen = false, showingCarousel = false)
                        }
                        if (ui.sheetOpen) {
                            Box(Modifier.fillMaxSize()) {
                                SheetDropDown(
                                    open = ui.sheetOpen,
                                    anchor = anchors.menu,
                                    surfaceKind = ui.menuSurfaceKind(Tool.FILL),
                                    onOpenChange = { ui = ui.copy(sheetOpen = it, showingCarousel = false) },
                                ) {
                                    Box(Modifier.fillMaxWidth().height(if (tall) 3000.dp else 120.dp)) {
                                        Box(Modifier.align(Alignment.BottomCenter).size(40.dp).testTag("sheet.last"))
                                    }
                                }
                            }
                        }
                        ChromeSafeArea {
                            if (leftRail) {
                                ToolRail(
                                    vm = actions, uiState = state, lit = emptySet(), secondary = emptySet(),
                                    callbacks = callbacks,
                                    modifier = Modifier.align(toolCorner).padding(horizontal = RailSideInset)
                                        .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                                        .toolRailAnchor(anchors),
                                    section = ToolRailSection.SIDE,
                                )
                            }
                            EditorTopBar(
                                vm = actions, uiState = state, lit = emptySet(), secondary = emptySet(),
                                callbacks = callbacks,
                                modifier = Modifier.align(Alignment.TopStart),
                            )
                            LogoMenu(logoOpen, { logoOpen = it }, emptyList(), Modifier.align(Alignment.TopEnd), fixedTopSlot = true)
                            LayersRail(
                                layers = layers, activeLayerId = "b", secondary = emptySet(), expansion = emptyMap(),
                                callbacks = LayersRailCallbacks({}, {}, { _, _ -> }, { _, _ -> }, {}),
                                historyActions = actions, undoCount = 1, redoCount = 0,
                                modifier = Modifier.align(layerCorner).padding(horizontal = RailSideInset)
                                    .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                                    .layersRailAnchor(anchors),
                            )
                            if (extraRail) {
                                // A rail the layout designer might put anywhere: here a column where the sheet would drop.
                                RailPill(
                                    Modifier.align(Alignment.TopStart)
                                        .padding(start = RailSideInset + RailWidth + RailSideInset * 2, top = LayersRailTopInset)
                                        .fillMaxHeight(0.5f)
                                        .testTag("rail.extra"),
                                ) { Box(Modifier.size(RailButtonSize)) }
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private val obstacleTags = listOf("rail.tools.pill", "rail.layers", "rail.history", "rail.topbar.pill", "rail.extra")

    private fun bounds(tag: String): List<UiRect> = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun UiRect.fmt(d: Float) = "[${(left / d).toInt()},${(top / d).toInt()} ${(right / d).toInt()},${(bottom / d).toInt()}]dp"

    private fun statusBar(dp: Int) {
        val px = (dp * rule.density.density).toInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
            .setVisible(WindowInsetsCompat.Type.statusBars(), dp > 0)
            .build()
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, insets) }
        rule.waitForIdle()
    }

    private fun open() {
        rule.onNodeWithTag("sheet.menu").performClick()
        rule.waitForIdle()
        rule.waitForIdle()
    }

    private fun sheet(): UiRect = bounds("carousel.sheet").single()

    private fun shown() = rule.onAllNodesWithTag("carousel.sheet").fetchSemanticsNodes().isNotEmpty()

    /** The sheet is on screen, inside the safe area, and touches no obstacle the layout has. */
    private fun assertClear(label: String): UiRect {
        val d = rule.density.density
        val card = sheet()
        val screen = rule.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot
        assertTrue("$label sheet ${card.fmt(d)} inside screen ${screen.fmt(d)}",
            card.left >= screen.left - 1f && card.right <= screen.right + 1f && card.top >= screen.top - 1f && card.bottom <= screen.bottom + 1f)
        val safe = registry!!.safeArea
        if (safe != null) {
            assertTrue("$label sheet ${card.fmt(d)} inside safe area $safe",
                card.left >= safe.left - 1f && card.right <= safe.right + 1f && card.top >= safe.top - 1f && card.bottom <= safe.bottom + 1f)
        }
        val overlaps = obstacleTags.flatMap { tag ->
            bounds(tag).filter { it.overlaps(card) }.map { "$label: sheet ${card.fmt(d)} overlaps $tag ${it.fmt(d)}" }
        }
        assertTrue(overlaps.toString(), overlaps.isEmpty())
        assertTrue("$label sheet has no size: ${card.fmt(d)}", card.width > 0f && card.height > 0f)
        return card
    }

    /** It hangs from its button: just below it, and starting at it (or the room next to it) rather than somewhere else. */
    private fun assertFromButton(label: String, card: UiRect) {
        val d = rule.density.density
        val button = bounds("sheet.menu").single()
        assertTrue("$label sheet ${card.fmt(d)} not under button ${button.fmt(d)}", card.top >= button.bottom - 1f)
        // A full-width sheet cannot hang through the left rail, which now holds only the brush chip: it drops below it
        // (room the rail used to fill), so the rail's own pill is allowed in the way.
        val railBottom = bounds("rail.tools.pill").maxOfOrNull { it.bottom } ?: button.bottom
        val allowed = maxOf(RailEdgeGap.value * d * 3f + 8f * d, railBottom - button.bottom + RailEdgeGap.value * d * 2f)
        assertTrue("$label sheet ${card.fmt(d)} too far from button ${button.fmt(d)}", card.top - button.bottom <= allowed)
    }

    private fun sweep(rightHand: Boolean = true, rail: Boolean = true, extra: Boolean = false, bar: Int = 24) {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        rightHanded = rightHand
        leftRail = rail
        extraRail = extra
        setUp()
        statusBar(bar)
        open()
        val label = "right=$rightHand rail=$rail extra=$extra bar=$bar"
        assertTrue("$label: the sheet opens from its button", shown())
        val card = assertClear(label)
        if (!extra) assertFromButton(label, card)
        // Tall: still clear, and its last row reachable by scrolling.
        rule.runOnIdle { ui = ui.copy(sheetOpen = false) }
        rule.waitForIdle()
        tall = true
        open()
        // open() toggled the button: it was closed by state above, so one click opens it.
        assertTrue("$label tall: shown", shown())
        assertClear("$label tall")
        rule.onNodeWithTag("sheet.last").performScrollTo().assertIsDisplayed()
        assertClear("$label tall scrolled")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `portrait phone opens clear of the rails`() = sweep()

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `portrait phone without a status bar opens clear of the rails`() = sweep(bar = 0)

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xxhdpi", application = Application::class)
    fun `landscape opens clear of the rails`() = sweep()

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xxhdpi", application = Application::class)
    fun `landscape without a status bar opens clear of the rails`() = sweep(bar = 0)

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-xhdpi", application = Application::class)
    fun `tablet opens clear of the rails`() = sweep()

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `mirrored portrait opens clear of the rails`() = sweep(rightHand = false)

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xxhdpi", application = Application::class)
    fun `mirrored landscape opens clear of the rails`() = sweep(rightHand = false)

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `without the left rail it still opens clear`() = sweep(rail = false)

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `an extra registered rail is avoided too`() = sweep(extra = true)

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xxhdpi", application = Application::class)
    fun `an extra registered rail is avoided in landscape`() = sweep(extra = true)

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the extra rail really is in the way - it is registered and measured`() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        extraRail = true
        setUp()
        statusBar(24)
        open()
        val extra = bounds("rail.extra").single()
        assertTrue("extra rail has size", extra.width > 0f && extra.height > 0f)
        val card = sheet()
        assertFalse("sheet $card must not cover the extra rail $extra", card.overlaps(extra))
        // The registry holds it: that is the only way the drop-down can know.
        assertTrue(registry!!.snapshot().any { it.left <= extra.left + 1f && it.right >= extra.right - 1f && it.top <= extra.top + 1f && it.bottom >= extra.bottom - 1f })
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `a tall body scrolls inside a card that fits the room`() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        tall = true
        setUp()
        statusBar(24)
        open()
        val d = rule.density.density
        val card = assertClear("tall")
        val screenH = rule.activity.resources.configuration.screenHeightDp * d
        assertTrue("card ${card.fmt(d)} fits the screen", card.height < screenH)
        val scroll = bounds("carousel.sheet.scroll").single()
        rule.onNodeWithTag("sheet.last").performScrollTo().assertIsDisplayed()
        assertTrue("scroller ${scroll.fmt(d)} fills the card ${card.fmt(d)}", scroll.height >= card.height - 2f)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `a tap on the canvas outside the sheet dismisses it`() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        setUp()
        statusBar(24)
        open()
        assertTrue(shown())
        val card = sheet()
        val screenW = rule.activity.resources.configuration.screenWidthDp * rule.density.density
        val screenH = rule.activity.resources.configuration.screenHeightDp * rule.density.density
        // Bottom centre of the screen: below the card, between the rails.
        val at = Offset(screenW / 2f, screenH - 24f * rule.density.density)
        assertFalse("the tap lands outside the card $card", card.contains(at))
        rule.onRoot().performTouchInput { down(at); up() }
        rule.waitForIdle()
        assertFalse("the sheet is gone after an outside tap", shown())
        assertFalse(ui.sheetOpen)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `a tap inside the sheet does not dismiss it`() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        setUp()
        statusBar(24)
        open()
        val card = sheet()
        rule.onRoot().performTouchInput { down(card.center); up() }
        rule.waitForIdle()
        assertTrue("an inside tap leaves it open", shown())
    }

    private fun phone411() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        setUp()
        statusBar(24)
        open()
        assertTrue(shown())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the first press on a rail closes it and still reaches the rail`() {
        phone411()
        val chip = bounds("rail.adj.brush").single()
        assertFalse("the chip is outside the card", sheet().overlaps(chip))
        rule.onNodeWithTag("rail.adj.brush").performClick()
        rule.waitForIdle()
        assertFalse("closed by the one press", shown())
        assertEquals("and the rail took its tap", 1, optionsTaps)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the first press on the top bar closes it and still reaches the control`() {
        phone411()
        rule.onNodeWithTag("rail.tool.color").performClick()
        rule.waitForIdle()
        assertFalse("closed by the one press", shown())
        assertEquals("the colour button took its tap", 1, colorTaps)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the first press on another menu's button closes it and opens that menu`() {
        phone411()
        rule.onNodeWithTag("logo.menu").performClick()
        rule.waitForIdle()
        assertFalse("closed by the one press", shown())
        assertTrue("and the logo menu took its tap", logoOpen)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the first press on the layers rail closes it at the pointer-down, before the press lifts`() {
        phone411()
        val layer = bounds("rail.layers").single()
        rule.onRoot().performTouchInput { down(Offset(layer.center.x, layer.center.y)) }
        rule.waitForIdle()
        assertFalse("gone on the down, with no lift and no second tap", shown())
        rule.onRoot().performTouchInput { up() }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the first press on its own button toggles it once rather than closing and reopening`() {
        phone411()
        rule.onNodeWithTag("sheet.menu").performClick()
        rule.waitForIdle()
        assertFalse(shown())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `back dismisses it`() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        setUp()
        statusBar(24)
        open()
        assertTrue(shown())
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertFalse("the sheet is gone after back", shown())
        assertEquals(1, backs)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `its button opens and closes it`() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        setUp()
        statusBar(24)
        assertFalse(shown())
        open()
        assertTrue(shown())
        rule.onNodeWithTag("sheet.menu").performClick()
        rule.waitForIdle()
        assertFalse("the button closes it", shown())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `a sheet that is not open draws nothing`() {
        setUp()
        assertTrue(bounds("carousel.sheet").isEmpty())
    }

    private fun UiRect.contains(p: Offset) = p.x in left..right && p.y in top..bottom
}

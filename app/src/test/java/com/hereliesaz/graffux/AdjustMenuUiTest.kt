@file:Suppress("MaxLineLength", "MagicNumber", "LongMethod")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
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
 * The Adjust drop-down ([AdjustMenu]) as MainActivity composes it: the real rails and top bar, the top bar's Adjust
 * button wired through [adjustButtonAnchor], and the menu anchored to it. It opens from that button, sits clear of every
 * rail and the top bar inside the safe area (portrait phone, landscape phone, tablet; mirrored; status bar shown and
 * hidden), scrolls when it is taller than its room, and closes on back and on the button.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdjustMenuUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val actions = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) = Unit
        override fun onColorClicked() = Unit
        override fun resetViewport() = Unit
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }
    private val photoActions = object : PhotoActions {
        override fun gestureStart(tool: PhotoTool) = Unit
        override fun slider(tool: PhotoTool, slider: PhotoSlider, value: Float) = Unit
        override fun gestureEnd() = Unit
        override fun resetSlider(tool: PhotoTool, slider: PhotoSlider) = Unit
        override fun reset(tool: PhotoTool) = Unit
        override fun compare(comparing: Boolean) = Unit
    }
    private val layers = listOf(Layer(id = "a", name = "Bottom"), Layer(id = "b", name = "Top"))

    private var registry: ChromeObstacles? = null
    private val adjust = AdjustState()
    private var rightHanded by mutableStateOf(true)
    private val drag = PhotoDrag()
    private val sheet = PhotoSheetState()

    private fun setUp() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val ui = EditorUiState(undoCount = 1, layers = layers, activeLayerId = "b")
                val toolCorner = if (rightHanded) Alignment.TopStart else Alignment.TopEnd
                val layerCorner = if (rightHanded) Alignment.TopEnd else Alignment.TopStart
                val anchors = remember { SideRailAnchors() }
                val chrome = remember { ChromeObstacles() }
                SideEffect { registry = chrome }
                val callbacks = ToolRailCallbacks(
                    {}, {}, {},
                    onAdjust = { adjust.toggle {} },
                    adjustAnchor = Modifier.adjustButtonAnchor(anchors),
                )
                BackHandler(enabled = adjust.open) { adjust.close() }
                CompositionLocalProvider(
                    LocalChromeObstacles provides chrome,
                    LocalTopChromeBottom provides rememberTopChromeBottom(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        ChromeSafeArea {
                            ToolRail(
                                vm = actions, uiState = ui, lit = if (adjust.open) setOf(PHOTO_RAIL_ID) else emptySet(), secondary = emptySet(),
                                callbacks = callbacks,
                                modifier = Modifier.align(toolCorner).padding(horizontal = RailSideInset)
                                    .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                                    .toolRailAnchor(anchors),
                                section = ToolRailSection.SIDE,
                            )
                            EditorTopBar(
                                vm = actions, uiState = ui, lit = if (adjust.open) setOf(PHOTO_RAIL_ID) else emptySet(), secondary = emptySet(),
                                callbacks = callbacks,
                                modifier = Modifier.align(Alignment.TopStart),
                            )
                            LayersRail(
                                layers = layers, activeLayerId = "b", secondary = emptySet(), expansion = emptyMap(),
                                callbacks = LayersRailCallbacks({}, {}, { _, _ -> }, { _, _ -> }, {}),
                                historyActions = actions, undoCount = 1, redoCount = 0,
                                modifier = Modifier.align(layerCorner).padding(horizontal = RailSideInset)
                                    .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                                    .layersRailAnchor(anchors),
                            )
                            AdjustHost(
                                state = adjust, activeTool = Tool.NONE, otherMenuOpen = false, hideUiForCapture = false,
                                anchor = anchors.adjust, adjustment = { null }, actions = photoActions,
                                drag = drag, sheet = sheet, crop = null, retouch = null,
                                // As MainActivity does: the left rail's tools, above the tabs.
                                tools = {
                                    ToolRail(
                                        vm = actions, uiState = ui, lit = emptySet(), secondary = emptySet(),
                                        callbacks = callbacks, section = ToolRailSection.MENU_TOOLS,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private val obstacleTags = listOf("rail.tools.pill", "rail.layers", "rail.history", "rail.topbar.pill")

    private fun bounds(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun fmt(r: androidx.compose.ui.geometry.Rect) = "[${r.left},${r.top} ${r.right},${r.bottom}]"

    /** A status bar of [dp] (0 hides it): the safe area, and so the menu's container, starts below it. */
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

    private fun openFromButton() {
        rule.onNodeWithTag("rail.$PHOTO_RAIL_ID").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("adjust.menu").assertIsDisplayed()
    }

    private fun assertPlaced(label: String): androidx.compose.ui.geometry.Rect {
        val menu = bounds("adjust.menu").single()
        val screen = rule.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot
        val overlaps = obstacleTags.flatMap { tag -> bounds(tag).filter { it.overlaps(menu) }.map { "$label: menu ${fmt(menu)} overlaps $tag ${fmt(it)}" } }
        assertTrue(overlaps.toString(), overlaps.isEmpty())
        val safe = registry?.safeArea
        if (safe != null) {
            assertTrue(
                "$label menu ${fmt(menu)} inside safe area $safe",
                menu.left >= safe.left - 1f && menu.right <= safe.right + 1f && menu.top >= safe.top - 1f && menu.bottom <= safe.bottom + 1f,
            )
        }
        assertTrue("$label menu ${fmt(menu)} inside the screen", menu.left >= screen.left && menu.right <= screen.right && menu.top >= screen.top && menu.bottom <= screen.bottom + 1f)
        // Anchored to its button, not floating anywhere: never over it.
        val button = bounds("rail.$PHOTO_RAIL_ID").first()
        assertFalse("$label menu ${fmt(menu)} covers its own button ${fmt(button)}", button.overlaps(menu))
        // The rail's tools open the card, and the tab list follows them with none of the sheet's clearance kept.
        val tools = bounds("adjust.tools").single()
        assertEquals("$label tools start at the card's top edge", menu.top, tools.top, 1f)
        val tabs = bounds("carousel.tabs").first()
        assertEquals("$label tab list follows the tools", tools.bottom, tabs.top, 1f)
        // Hung from its button, one rail gap (the host's gap) below the bar's pill that holds it, not touching it
        // and not further off.
        val pill = bounds("rail.topbar.pill").first()
        if (menu.top >= pill.bottom) {
            assertEquals("$label gap below the top bar", RailEdgeGap.value * rule.density.density, menu.top - pill.bottom, 1.5f)
        }
        return menu
    }

    private fun sweep() {
        setUp()
        for (hand in listOf(true, false)) for (bar in listOf(24, 0)) {
            rightHanded = hand
            statusBar(bar)
            rule.runOnUiThread { adjust.close() }
            rule.waitForIdle()
            rule.onNodeWithTag("adjust.menu").assertDoesNotExistCompat()
            openFromButton()
            assertPlaced("right=$hand status=$bar tabs")
            // The tab list opens its controls, and the larger body is placed clear too.
            rule.runOnUiThread { adjust.tab = PhotoTab.LIGHT }
            rule.waitForIdle()
            assertPlaced("right=$hand status=$bar light")
        }
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() = assertDoesNotExist()

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `portrait phone - opens from its button and clears every rail and the top bar`() = sweep()

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xxhdpi", application = Application::class)
    fun `landscape phone - opens from its button and clears every rail and the top bar`() = sweep()

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-xhdpi", application = Application::class)
    fun `tablet - opens from its button and clears every rail and the top bar`() = sweep()

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xxhdpi", application = Application::class)
    fun `a menu taller than its room scrolls to every control`() {
        setUp()
        statusBar(24)
        adjust.tab = PhotoTab.LIGHT
        openFromButton()
        val menu = assertPlaced("landscape light")
        val range = rule.onNodeWithTag("adjust.menu").fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        assertTrue("the menu is a vertical scroll container", range != null)
        assertTrue("its content is taller than the room: ${range?.maxValue?.invoke()}", (range?.maxValue?.invoke() ?: 0f) > 0f)
        rule.onNodeWithTag("photo.reset").performScrollTo().assertIsDisplayed()
        val c = rule.onNodeWithTag("photo.reset").fetchSemanticsNode().boundsInRoot.center
        assertTrue("the last control is inside the menu", c.x in menu.left..menu.right && c.y in menu.top..menu.bottom)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `back and the button close it`() {
        setUp()
        statusBar(24)
        openFromButton()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag("adjust.menu").assertDoesNotExist()
        openFromButton()
        rule.onNodeWithTag("rail.$PHOTO_RAIL_ID").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("adjust.menu").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `an outside tap leaves the menu to the host and the menu does not swallow the taps beside it`() {
        setUp()
        statusBar(24)
        openFromButton()
        val menu = bounds("adjust.menu").single()
        // The menu draws and hit-tests only its own rectangle: a touch outside it reaches what is beneath.
        val outside = androidx.compose.ui.geometry.Offset(menu.left / 2f, (menu.top + menu.bottom) / 2f)
        assertTrue(!menu.contains(outside))
        rule.onRoot().performTouchInput { down(outside); up() }
        rule.waitForIdle()
        assertTrue(adjust.open)
        rule.onNodeWithTag("adjust.menu").assertIsDisplayed()
    }
}

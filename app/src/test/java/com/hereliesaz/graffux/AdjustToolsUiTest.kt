package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The left rail keeps the brush size; every other tool is in the Adjust drop-down. Composes the real rail section
 * (`SIDE`), the real tools section (`MENU_TOOLS`) and the production [AdjustState]/[AdjustHost], wired as
 * MainActivity wires them (`AdjustMenuWiringTest` checks the source for that).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class AdjustToolsUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val picked = mutableListOf<Tool>()
    private val groups = mutableListOf<CarouselCategory>()
    private val actions = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) { picked += tool; activeTool = tool }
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
    private val adjust = AdjustState()
    private var activeTool by mutableStateOf(Tool.NONE)
    private var lit by mutableStateOf(emptySet<String>())
    private val drag = PhotoDrag()
    private val sheet = PhotoSheetState()

    private fun setUp() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val ui = EditorUiState(
                    layers = listOf(Layer(id = "a", name = "A")), activeLayerId = "a",
                    activeTool = activeTool,
                )
                val anchors = remember { SideRailAnchors() }
                val callbacks = ToolRailCallbacks(
                    {}, { groups += it },  {},
                    onAdjust = { adjust.toggle {} },
                    adjustAnchor = Modifier.adjustButtonAnchor(anchors),
                )
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalChromeObstacles provides remember { ChromeObstacles() },
                ) {
                    Box(Modifier.fillMaxSize()) {
                        ToolRail(
                            actions, ui, lit, emptySet(), callbacks,
                            modifier = Modifier.align(Alignment.TopStart).padding(top = LayersRailTopInset)
                                .toolRailAnchor(anchors),
                            section = ToolRailSection.SIDE,
                        )
                        EditorTopBar(
                            vm = actions, uiState = ui, lit = emptySet(), secondary = emptySet(), callbacks = callbacks,
                            modifier = Modifier.align(Alignment.TopEnd),
                        )
                        AdjustHost(
                            state = adjust, activeTool = ui.activeTool, otherMenuOpen = false, hideUiForCapture = false,
                            anchor = anchors.adjust, adjustment = { null }, actions = photoActions,
                            drag = drag, sheet = sheet, crop = null, retouch = null,
                            tools = {
                                ToolRail(actions, ui, lit, emptySet(), callbacks, section = ToolRailSection.MENU_TOOLS)
                            },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private val moved = listOf(
        "rail.tool.fill", "rail.tool.text", "rail.grp.vector", "rail.grp.select",
        "rail.grp.transform", "rail.$RETOUCH_RAIL_ID",
    )

    private fun count(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    @Test
    fun `the rail keeps only the brush size`() {
        setUp()
        assertEquals(1, count("rail.adj.brush"))
        for (tag in moved) assertEquals("$tag left the rail", 0, count(tag))
        assertEquals("nothing but the chip is on the rail pill", 0, count("rail.tool.fill"))
        // No empty gutter: the pill is one button tall (plus its padding), not the length the tools made it.
        val pill = rule.onNodeWithTag("rail.tools.pill").fetchSemanticsNode().boundsInRoot
        val chip = rule.onNodeWithTag("rail.adj.brush").fetchSemanticsNode().boundsInRoot
        assertTrue("pill ${pill.height} hugs the chip ${chip.height}", pill.height < chip.height * 2f)
    }

    @Test
    fun `the Adjust drop-down holds every moved tool, once, above the tabs`() {
        setUp()
        for (tag in moved) assertEquals("$tag not shown before it opens", 0, count(tag))
        rule.onNodeWithTag("rail.$PHOTO_RAIL_ID").performClick()
        rule.waitForIdle()
        val menu = rule.onNodeWithTag("adjust.menu").fetchSemanticsNode().boundsInRoot
        for (tag in moved) {
            assertEquals("$tag in the drop-down", 1, count(tag))
            val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val inside = b.left >= menu.left - 1f && b.right <= menu.right + 1f && b.top >= menu.top - 1f
            assertTrue("$tag inside the menu", inside)
        }
        val tools = rule.onNodeWithTag("adjust.tools").fetchSemanticsNode().boundsInRoot
        val tabs = rule.onNodeWithTag("carousel.tabs").fetchSemanticsNode().boundsInRoot
        assertTrue("tools above tabs", tools.bottom <= tabs.top + 1f)
    }

    @Test
    fun `a group button keeps its behaviour and its label`() {
        setUp()
        rule.onNodeWithTag("rail.$PHOTO_RAIL_ID").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rail.grp.vector").assertIsDisplayed().performClick()
        assertEquals(listOf(CarouselCategory.VECTOR), groups)
        val node = rule.onNodeWithTag("rail.grp.vector").fetchSemanticsNode()
        assertTrue(node.config.getOrNull(SemanticsProperties.ContentDescription)?.isNotEmpty() == true)
    }

    @Test
    fun `picking a tool runs it and shuts the drop-down`() {
        setUp()
        rule.onNodeWithTag("rail.$PHOTO_RAIL_ID").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rail.tool.fill").performClick()
        rule.waitForIdle()
        assertEquals(listOf(Tool.FILL), picked)
        rule.onNodeWithTag("adjust.menu").assertDoesNotExist()
        assertTrue(!adjust.open)
    }

    @Test
    fun `the selection highlight follows the lit set`() {
        setUp()
        lit = setOf("tool.fill")
        rule.onNodeWithTag("rail.$PHOTO_RAIL_ID").performClick()
        rule.waitForIdle()
        fun selected(tag: String) =
            rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)
        val on = selected("rail.tool.fill")
        val off = selected("rail.tool.text")
        assertEquals(true, on)
        assertEquals(false, off)
    }
}

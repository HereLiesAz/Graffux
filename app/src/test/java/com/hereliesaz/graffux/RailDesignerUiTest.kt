@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.hereliesaz.graffitixr.common.model.RailAlign
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailEdge
import com.hereliesaz.graffitixr.common.model.RailLayout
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
 * The real [RailDesigner] and the real rails ([RailTestHarness]: [ConfiguredRails], the one menu through the
 * production host) on one shared layout, as MainActivity shares them through the settings view-model: an edit made
 * in the designer, by button or chip alone, moves the real rails. Every control is a button or a chip of at least
 * 48dp with a spoken label; nothing here is a drag.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class RailDesignerUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val h = RailTestHarness()
    private var closed = 0
    private var stored: RailLayout? = null
    private var resetTo: RailLayout? = null
    private var ready by androidx.compose.runtime.mutableStateOf(true)
    private var saveFailed by androidx.compose.runtime.mutableStateOf(false)
    private var loadFailed by androidx.compose.runtime.mutableStateOf(false)

    private fun show() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                h.Content {
                    RailDesigner(
                        layout = h.layout,
                        rightHanded = h.rightHanded,
                        onChange = { h.layout = it; stored = it },
                        onReset = { h.layout = RailLayout.DEFAULT; resetTo = RailLayout.DEFAULT },
                        onClose = { closed++ },
                        modifier = Modifier,
                        ready = ready,
                        saveFailed = saveFailed,
                        loadFailed = loadFailed,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun click(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
    }

    // The preview and the real rails' parts live under clearAndSetSemantics, so look in the unmerged tree.
    private fun bounds(tag: String): Rect =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun toolsRow(key: String) = "tool.swipeLibrary.entry.$key"
    private fun openToolsPage() {
        h.menu.ui = CarouselUi(CarouselCategory.TOOLS, sheetOpen = true, tab = "group.TOOLS", showingCarousel = true)
        rule.waitForIdle()
    }
    private fun closeMenu() { h.menu.ui = h.menu.ui.copy(sheetOpen = false); rule.waitForIdle() }
    private fun px(dp: androidx.compose.ui.unit.Dp): Float = with(rule.density) { dp.toPx() }

    @Test
    fun `the designer starts on the default layout and offers every control one place`() {
        show()
        for (control in RailControls.ALL) {
            // Exactly one of its location choices is the chosen one.
            val where = listOf(RailDesignerTags.TO_MENU, "tools")
            val selected = where.count { rule.onNodeWithTag(RailDesignerTags.location(control, it)).fetchSemanticsNode()
                .config.getOrNull(SemanticsProperties.Selected) == true }
            assertEquals(control, 1, selected)
        }
        rule.onNodeWithTag(RailDesignerTags.location(RailControls.BRUSH_SIZE, "tools")).assertIsEnabled()
        assertEquals(1, count(RailDesignerTags.preview("tools")))
    }

    @Test
    fun `Add a rail builds up to the cap and then is disabled, with the real rails following`() {
        show()
        click(RailDesignerTags.ADD)
        assertEquals(2, h.layout.rails.size)
        click(RailDesignerTags.ADD)
        click(RailDesignerTags.ADD)
        assertEquals(RailLayout.MAX_RAILS, h.layout.rails.size)
        rule.onNodeWithTag(RailDesignerTags.ADD).performScrollTo().assertIsNotEnabled()
        // Each new rail is in the preview.
        for (rail in h.layout.rails) assertEquals(1, count(RailDesignerTags.preview(rail.id)))
        // Removing one frees the button.
        click(RailDesignerTags.remove("r3"))
        assertEquals(3, h.layout.rails.size)
        rule.onNodeWithTag(RailDesignerTags.ADD).performScrollTo().assertIsEnabled()
    }

    @Test
    fun `choosing a rail for a control puts it on the real rail and takes it out of the menu`() {
        show()
        click(RailDesignerTags.ADD)
        click(RailDesignerTags.location(RailControls.FILL, "r1"))
        assertEquals("r1", h.layout.railOf(RailControls.FILL)?.id)
        // On the real rail (new rails start on the bottom edge), not in the menu.
        val pill = bounds("rail.r1.pill")
        assertTrue(pill.contains(bounds("rail.tool.fill").center))
        openToolsPage()
        assertEquals("not a row of the menu while a rail holds it", 0, count(toolsRow("tool.fill")))
        // And back: the Menu choice returns it.
        closeMenu()
        click(RailDesignerTags.location(RailControls.FILL, RailDesignerTags.TO_MENU))
        assertEquals(null, h.layout.railOf(RailControls.FILL))
        assertEquals(0, count("rail.r1"))
    }

    @Test
    fun `the edge and position chips move the real rail`() {
        show()
        click(RailDesignerTags.ADD)
        click(RailDesignerTags.location(RailControls.FILL, "r1"))
        click(RailDesignerTags.edge("r1", RailEdge.RIGHT))
        click(RailDesignerTags.align("r1", RailAlign.END))
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val right = bounds("rail.r1.pill")
        assertTrue("on the right", right.center.x > root.center.x)
        assertTrue("at the bottom end", right.center.y > root.center.y)
        click(RailDesignerTags.edge("r1", RailEdge.LEFT))
        click(RailDesignerTags.align("r1", RailAlign.START))
        val left = bounds("rail.r1.pill")
        assertTrue("on the left", left.center.x < root.center.x)
        assertTrue("below the top inset, under the hand rail it shares the edge with", left.top >= px(LayersRailTopInset))
        assertTrue("stacked under the tool rail", left.top >= bounds("rail.tools.pill").bottom - 1f)
        click(RailDesignerTags.edge("r1", RailEdge.TOP))
        click(RailDesignerTags.align("r1", RailAlign.CENTER))
        val top = bounds("rail.r1.pill")
        assertTrue("a row along the top", top.width > top.height && top.center.y < root.center.y)
        assertEquals(RailEdge.TOP, h.layout.rails.last().edge)
        // The hand chip goes back to following the drawing hand.
        click(RailDesignerTags.edge("r1", RailEdge.HAND))
        assertEquals(RailEdge.HAND, h.layout.rails.last().edge)
    }

    @Test
    fun `the arrows reorder a rail's controls on the real rail, and the end ones are disabled`() {
        show()
        click(RailDesignerTags.location(RailControls.FILL, "tools"))
        click(RailDesignerTags.location(RailControls.TEXT, "tools"))
        assertEquals(listOf("brush.size", "tool.fill", "tool.text"), h.layout.rails[0].controls)
        rule.onNodeWithTag(RailDesignerTags.earlier(RailControls.BRUSH_SIZE)).performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag(RailDesignerTags.later(RailControls.TEXT)).performScrollTo().assertIsNotEnabled()
        val order = { listOf("rail.adj.brush", "rail.tool.fill", "rail.tool.text").sortedBy { bounds(it).top } }
        assertEquals(listOf("rail.adj.brush", "rail.tool.fill", "rail.tool.text"), order())
        click(RailDesignerTags.earlier(RailControls.TEXT))
        assertEquals(listOf("brush.size", "tool.text", "tool.fill"), h.layout.rails[0].controls)
        assertEquals(listOf("rail.adj.brush", "rail.tool.text", "rail.tool.fill"), order())
        click(RailDesignerTags.later(RailControls.BRUSH_SIZE))
        assertEquals(listOf("tool.text", "brush.size", "tool.fill"), h.layout.rails[0].controls)
        assertEquals(listOf("rail.tool.text", "rail.adj.brush", "rail.tool.fill"), order())
    }

    @Test
    fun `taking a control off its rail sends it back to the menu, the brush size included`() {
        show()
        click(RailDesignerTags.location(RailControls.BRUSH_SIZE, RailDesignerTags.TO_MENU))
        assertTrue(RailControls.BRUSH_SIZE in h.layout.unassigned)
        // The rail it left is empty, so it is not drawn; the chip is a row of the menu.
        assertEquals(0, count("rail.tools"))
        openToolsPage()
        assertEquals(1, count(toolsRow("ctl.brush.size")))
        assertEquals(0, count("rail.adj.brush"))
    }

    @Test
    fun `removing a rail returns its controls to the menu`() {
        show()
        click(RailDesignerTags.remove("tools"))
        assertEquals(0, h.layout.rails.size)
        assertEquals(RailControls.ALL, h.layout.unassigned)
        assertEquals(0, count("rail.tools"))
        // The designer says so, and Add a rail still works from nothing.
        click(RailDesignerTags.ADD)
        assertEquals(1, h.layout.rails.size)
    }

    @Test
    fun `reset brings back the default layout and the old rail`() {
        show()
        click(RailDesignerTags.ADD)
        click(RailDesignerTags.location(RailControls.VECTOR, "r1"))
        click(RailDesignerTags.edge("tools", RailEdge.RIGHT))
        assertFalse(h.layout.isDefault)
        click(RailDesignerTags.RESET)
        assertEquals(RailLayout.DEFAULT, h.layout)
        assertEquals(RailLayout.DEFAULT, resetTo)
        assertEquals(1, count("rail.tools"))
        assertEquals(0, count("rail.r1"))
    }

    @Test
    fun `the preview follows the layout and the hand`() {
        show()
        click(RailDesignerTags.ADD)
        click(RailDesignerTags.edge("r1", RailEdge.BOTTOM))
        val frame = bounds(RailDesignerTags.PREVIEW)
        val tools = bounds(RailDesignerTags.preview("tools"))
        val bottom = bounds(RailDesignerTags.preview("r1"))
        assertTrue("the hand rail is on the left for a right hand", tools.center.x < frame.center.x)
        assertTrue("the bottom rail is along the bottom", bottom.center.y > frame.center.y && bottom.width > bottom.height)
        h.rightHanded = false
        rule.waitForIdle()
        assertTrue("and on the right for a left hand", bounds(RailDesignerTags.preview("tools")).center.x > frame.center.x)
    }

    @Test
    fun `every button and chip is at least 48dp, and says what it does`() {
        show()
        click(RailDesignerTags.ADD)
        click(RailDesignerTags.location(RailControls.FILL, "r1"))
        click(RailDesignerTags.location(RailControls.TEXT, "r1"))
        val inDesigner = hasAnyAncestor(hasTestTag(RailDesignerTags.PAGE)) and hasClickAction()
        val nodes = rule.onAllNodes(inDesigner).fetchSemanticsNodes()
        assertTrue("controls found: ${nodes.size}", nodes.size > 40)
        val min = px(androidx.compose.ui.unit.Dp(48f)) - 1f
        for (node in nodes) {
            // Size, not bounds: a node scrolled out of view has no bounds in the root, but keeps its size.
            val w = node.size.width.toFloat()
            val hgt = node.size.height.toFloat()
            val b = "${w}x$hgt"
            val label = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
                ?: node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
            assertTrue("a label on $b", !label.isNullOrBlank())
            assertTrue("$label is ${b}px, under 48dp", w >= min && hgt >= min)
        }
        // The page is a pane with a heading, and the close button works.
        click(RailDesignerTags.CLOSE)
        assertEquals(1, closed)
    }

    @Test
    fun `the control choices read out their control and their place`() {
        show()
        val node = rule.onNodeWithTag(RailDesignerTags.location(RailControls.FILL, RailDesignerTags.TO_MENU))
            .fetchSemanticsNode()
        val said = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull().orEmpty()
        assertTrue(said, said.contains("Fill") && said.contains("Menu"))
        assertTrue(node.config.contains(SemanticsProperties.Role))
    }

    @Test
    fun `when the store could not be read the line says so instead of loading, and the controls stay off`() {
        ready = false
        loadFailed = true
        show()
        assertEquals(1, count(RailDesignerTags.LOAD_FAILED))
        assertEquals(0, count(RailDesignerTags.LOADING))
        rule.onNodeWithTag(RailDesignerTags.ADD).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `until the store has answered every control is off and a line says why, instead of taps being dropped`() {
        ready = false
        show()
        assertEquals(1, count(RailDesignerTags.LOADING))
        val inDesigner = hasAnyAncestor(hasTestTag(RailDesignerTags.PAGE)) and hasClickAction()
        val nodes = rule.onAllNodes(inDesigner).fetchSemanticsNodes()
        // Everything but the close button is disabled.
        val enabled = nodes.filter { SemanticsProperties.Disabled !in it.config }
        assertEquals("only Close is live: ${enabled.size}", 1, enabled.size)
        rule.onNodeWithTag(RailDesignerTags.ADD).performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag(RailDesignerTags.RESET).performScrollTo().assertIsNotEnabled()
        assertEquals(RailLayout.DEFAULT, h.layout)
        ready = true
        rule.waitForIdle()
        assertEquals(0, count(RailDesignerTags.LOADING))
        rule.onNodeWithTag(RailDesignerTags.ADD).performScrollTo().assertIsEnabled()
    }

    @Test
    fun `a failed save is announced, and goes when the host clears it`() {
        show()
        assertEquals(0, count(RailDesignerTags.SAVE_FAILED))
        saveFailed = true
        rule.waitForIdle()
        assertEquals(1, count(RailDesignerTags.SAVE_FAILED))
        val node = rule.onNodeWithTag(RailDesignerTags.SAVE_FAILED, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(SemanticsProperties.LiveRegion in node.config)
        saveFailed = false
        rule.waitForIdle()
        assertEquals(0, count(RailDesignerTags.SAVE_FAILED))
    }
}

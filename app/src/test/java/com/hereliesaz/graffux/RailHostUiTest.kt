@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.LayerType
import com.hereliesaz.graffitixr.common.model.Rail
import com.hereliesaz.graffitixr.common.model.RailAlign
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailEdge
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.scene.SurfaceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real [ConfiguredRails], top bar, layers rail and the one menu ([RailTestHarness]: MainActivity's assembly,
 * with the production [UnifiedMenuStack]) driven by a [RailLayout]: the default is the old
 * fixed layout exactly; a control moved to a rail leaves the menu and shows on the rail; rails sit on their edge
 * and place, stack without overlapping, register as chrome obstacles so the drop-down clears them, and the menus'
 * anchors follow the control wherever it was put. The 3D and conditional controls (axis, grid, Fit, the View pad,
 * Retouch) and the close-on-pick are covered here, not only the flat 2D tools.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class RailHostUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val h = RailTestHarness()

    private fun show(extra: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) {
        rule.setContent { MaterialTheme(colorScheme = darkColorScheme()) { h.Content(extra) } }
        rule.waitForIdle()
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun count(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun px(dp: Dp): Float = with(rule.density) { dp.toPx() }
    private fun menuOpen() = h.menu.ui.sheetOpen
    private fun closeMenu() { h.menu.ui = h.menu.ui.copy(sheetOpen = false); rule.waitForIdle() }
    private fun row(key: String) = "tool.swipeLibrary.entry.$key"

    /** Opens the menu from its button, then (with [set]) selects that set, scrolling the set column to it. */
    private fun openMenu(set: String? = null) {
        rule.onNodeWithTag("sheet.menu").performClick()
        rule.waitForIdle()
        if (set != null) selectSet(set)
    }

    /** Whether the set column lists [key]: it is lazy, so the answer is scrolling to it. */
    private fun hasSet(key: String): Boolean {
        val column = listOf("brush.swipeLibrary.sets", "tool.swipeLibrary.sets").first { count(it) > 0 }
        return runCatching {
            rule.onNodeWithTag(column).performScrollToNode(hasTestTag("carousel.set.$key"))
            count("carousel.set.$key") == 1
        }.getOrDefault(false)
    }

    private fun selectSet(key: String) {
        val column = listOf("brush.swipeLibrary.sets", "tool.swipeLibrary.sets").first { count(it) > 0 }
        rule.onNodeWithTag(column).performScrollToNode(hasTestTag("carousel.set.$key"))
        rule.onNodeWithTag("carousel.set.$key").performClick()
        rule.waitForIdle()
    }

    private val floor = SurfaceProfile(listOf(0f, 800f, 0f, 600f, 800f, 0f))
    private val flat = listOf(Layer("a", "A"))
    private val threeD = listOf(Layer("a", "A", positionZ = 40f))
    private val surfaceProject = listOf(Layer("g", "G", surface = floor, type = LayerType.GROUP), Layer("a", "A", parentId = "g"))

    private fun rail(id: String, edge: RailEdge, align: RailAlign, vararg controls: String) =
        Rail(id, edge, align, controls.toList())

    // ── the default is the old layout ──

    @Test
    fun `the default layout is where the fixed tool rail was, in both hands, with and without a docked panel`() =
        assertDefaultStandsWhereTheFixedRailDid()

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun `the default layout is where the fixed tool rail was in landscape`() = assertDefaultStandsWhereTheFixedRailDid()

    @Test
    @Config(qualifiers = "w800dp-h1280dp-xhdpi")
    fun `the default layout is where the fixed tool rail was on a tablet`() = assertDefaultStandsWhereTheFixedRailDid()

    /**
     * The old fixed tool rail, composed as MainActivity did before the designer, beside the new default: the same place
     * exactly, in both hands, with and without a docked panel (which moves the layers rail, never the tool rail).
     */
    private fun assertDefaultStandsWhereTheFixedRailDid() {
        show(extra = {
            val toolCorner = if (h.rightHanded) Alignment.TopStart else Alignment.TopEnd
            ToolRail(
                vm = h.actions, uiState = h.ui, lit = emptySet(), secondary = emptySet(),
                callbacks = ToolRailCallbacks({}, {}, {}),
                modifier = Modifier.align(toolCorner).padding(horizontal = RailSideInset)
                    .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2),
                section = ToolRailSection.SIDE,
                railId = "legacy",
            )
        })
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        for (docked in listOf(false, true)) {
            for (right in listOf(true, false)) {
                h.panelDocked = docked
                h.rightHanded = right
                rule.waitForIdle()
                val now = bounds("rail.tools.pill")
                val old = bounds("rail.legacy.pill")
                val where = "docked=$docked right-handed=$right"
                assertEquals("pill, $where", old, now)
                assertEquals(px(RailWidth), now.width, 1f)
                assertEquals(px(LayersRailTopInset), now.top, 1f)
                if (right) {
                    assertEquals(where, px(RailSideInset), now.left, 1f)
                } else {
                    assertEquals(where, px(RailSideInset), root.right - now.right, 1f)
                }
            }
        }
        assertEquals(1, count("rail.tools.pill"))
        // The old rail held the brush size and nothing else.
        for (tag in listOf("rail.tool.fill", "rail.tool.text", "rail.grp.vector", "rail.grp.effects")) {
            assertEquals(tag, 0, count(tag))
        }
    }

    @Test
    fun `the default menu holds Fill and Text as Tools rows and every group as a set, the brush size staying on the rail`() {
        h.ui = h.ui.copy(layers = threeD, activeLayerId = "a")
        show()
        openMenu("group.TOOLS")
        assertEquals("the brush size is on the rail, once", 1, count("rail.adj.brush"))
        assertEquals("and not also a row of the menu", 0, count(row("ctl.brush.size")))
        for (key in listOf("tool.fill", "tool.text")) assertEquals("$key once", 1, count(row(key)))
        for (set in listOf("group.VECTOR", "group.SELECTION", "group.TRANSFORM", "fx.tools", "group.VIEW")) {
            assertTrue("set $set listed", hasSet(set))
        }
        // Reading order: Fill then Text.
        assertTrue(bounds(row("tool.fill")).top <= bounds(row("tool.text")).top)
        selectSet("group.VIEW")
        assertEquals("the axis on a 3D layer", 1, count(row("ctl.view.axis")))
        assertEquals("the grid on any layer", 1, count(row("ctl.view.grid")))
    }

    // ── a control moved to a rail ──

    @Test
    fun `a tool moved to a rail shows there and no longer in the menu, and runs and shuts the menu`() {
        h.layout = LegacyRails.addRail().place(RailControls.FILL, "r1").withEdge("r1", RailEdge.RIGHT)
        show()
        assertEquals("on the rail", 1, count("rail.tool.fill"))
        openMenu("group.TOOLS")
        assertTrue(menuOpen())
        assertEquals("not also a row of the menu", 0, count(row("tool.fill")))
        assertEquals("on the rail only", 1, count("rail.tool.fill"))
        assertEquals(1, count(row("tool.text")))
        // Picking the rail's tool runs it and shuts the menu from its Tools page (afterToolPicked).
        rule.onNodeWithTag("rail.tool.fill").performClick()
        rule.waitForIdle()
        assertEquals(listOf(Tool.FILL), h.picked)
        assertFalse("the menu shut on the pick", menuOpen())
        rule.onNodeWithTag("carousel.sheet").assertDoesNotExist()
    }

    @Test
    fun `picking a tool row in the menu runs it and shuts the menu`() {
        show()
        openMenu("group.TOOLS")
        rule.onNodeWithTag(row("tool.text")).performClick()
        rule.waitForIdle()
        assertEquals(listOf(Tool.TEXT), h.picked)
        assertFalse(menuOpen())
    }

    @Test
    fun `with no rails everything is in the menu, the brush size too, and nothing is drawn on an edge`() {
        h.layout = RailLayout(emptyList())
        show()
        assertEquals(0, count("rail.tools"))
        assertEquals(0, count("rail.adj.brush"))
        assertEquals(0, count("rail.tools.pill"))
        openMenu("group.TOOLS")
        assertEquals(1, count(row("ctl.brush.size")))
        assertEquals(1, count(row("tool.fill")))
        assertTrue(hasSet("fx.tools"))
    }

    @Test
    fun `the brush size on a second rail is the tool rail, and the first rail is empty and not drawn`() {
        h.layout = LegacyRails.addRail().place(RailControls.BRUSH_SIZE, "r1")
        show()
        assertEquals("the emptied rail draws nothing", 0, count("rail.tools"))
        assertEquals(1, count("rail.r1"))
        assertEquals(1, count("rail.adj.brush"))
        assertNotNull(h.anchors.tools)
        assertEquals(bounds("rail.r1"), h.anchors.tools!!.let { Rect(it.left, it.top, it.right, it.bottom) })
    }

    // ── edges, places, stacking ──

    @Test
    fun `each edge and place puts the rail where it says`() {
        h.layout = RailLayout(
            listOf(
                rail("a", RailEdge.LEFT, RailAlign.START, RailControls.FILL),
                rail("b", RailEdge.LEFT, RailAlign.CENTER, RailControls.TEXT),
                rail("c", RailEdge.LEFT, RailAlign.END, RailControls.VECTOR),
                rail("d", RailEdge.TOP, RailAlign.CENTER, RailControls.SELECTION),
                rail("e", RailEdge.BOTTOM, RailAlign.START, RailControls.TRANSFORM),
                rail("f", RailEdge.BOTTOM, RailAlign.END, RailControls.RETOUCH),
            ),
        )
        show()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val a = bounds("rail.a.pill"); val b = bounds("rail.b.pill"); val c = bounds("rail.c.pill")
        assertEquals(px(RailSideInset), a.left, 1f)
        assertEquals(px(RailSideInset), c.left, 1f)
        assertTrue("start is above middle above end", a.bottom <= b.top && b.bottom <= c.top)
        assertEquals("middle is centred in the free height", (a.top + c.bottom) / 2f, (b.top + b.bottom) / 2f, px(60.dp))
        val d = bounds("rail.d.pill")
        assertEquals("top rail is horizontal and below the bar", px(LayersRailTopInset), d.top, 1f)
        assertTrue(d.width > d.height)
        // Centred in the row between the side rails, which reserves one rail more on the layers rail's edge (#980).
        val around = railSurroundings(rightHanded = true, layersRailShown = true, panelDocked = false, gizmoClearance = 0.dp)
        val rowCentre = root.center.x +
            (px(railRowClearance(RailSlot.START, around)) - px(railRowClearance(RailSlot.END, around))) / 2f
        assertEquals("top centre is centred in its row", rowCentre, d.center.x, 2f)
        val e = bounds("rail.e.pill"); val f = bounds("rail.f.pill")
        assertTrue("bottom rails sit on the bottom edge", e.bottom > root.bottom - px(RailEdgeGap * 2) - 1f && f.bottom == e.bottom)
        assertTrue("start is before end", e.right <= f.left)
        assertTrue("bottom rails stay between the side rails", e.left >= px(RailSideInset * 2 + RailWidth) - 1f &&
            f.right <= root.right - px(RailSideInset * 2 + RailWidth) + 1f)
    }

    @Test
    fun `rails sharing a place stack in order and never overlap`() {
        h.layout = RailLayout(
            listOf(
                rail("a", RailEdge.RIGHT, RailAlign.START, RailControls.FILL),
                rail("b", RailEdge.RIGHT, RailAlign.START, RailControls.TEXT),
            ),
        )
        show()
        val a = bounds("rail.a.pill"); val b = bounds("rail.b.pill")
        assertTrue("b is below a", a.bottom <= b.top)
        assertEquals(a.left, b.left, 0.5f)
    }

    @Test
    fun `a rail on the layers rail's edge stands beside it, not on it, and beside a docked panel`() {
        h.layout = RailLayout(listOf(rail("a", RailEdge.RIGHT, RailAlign.START, RailControls.FILL)))
        show()
        val mine = bounds("rail.a.pill")
        val layers = h.anchors.layers!!
        assertTrue("clear of the layers rail", mine.right <= layers.left || mine.left >= layers.right)
        // Hidden layers rail: the rail takes the edge.
        h.showLayersRail = false
        rule.waitForIdle()
        assertEquals(px(RailSideInset), rule.onRoot().fetchSemanticsNode().boundsInRoot.right - bounds("rail.a.pill").right, 1f)
        // A docked panel takes the edge instead: the rail stays in front of it.
        h.panelDocked = true
        rule.waitForIdle()
        val inner = railInnerInset(RailSlot.END, railSurroundings(true, false, true, 0.dp))
        assertEquals(PropertiesPanelWidth + RailSideInset, inner)
        assertEquals(px(RailSideInset + inner), rule.onRoot().fetchSemanticsNode().boundsInRoot.right - bounds("rail.a.pill").right, 1f)
    }

    @Test
    fun `a top row keeps clear of the layers rail that stands beside the tool rail while a panel is docked`() {
        // The phone is too narrow to also show a row beside a docked panel, so check the clearance against where the
        // production layers rail really stands: the row's start must be at or past that rail's far edge, both hands.
        h.panelDocked = true
        show()
        for (right in listOf(true, false)) {
            h.rightHanded = right
            rule.waitForIdle()
            val layers = h.anchors.layers!!
            val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
            val around = railSurroundings(right, layersRailShown = true, panelDocked = true, gizmoClearance = 0.dp)
            val side = if (right) RailSlot.START else RailSlot.END
            assertEquals(side, around.layersBesideSlot)
            val reach = if (right) layers.right else root.right - layers.left
            assertTrue(
                "clearance ${px(railRowClearance(side, around))} reaches the layers rail at $reach",
                px(railRowClearance(side, around)) >= reach,
            )
        }
    }

    @Test
    fun `a top row with no room beside a docked panel is in the menu instead, and back when the panel goes`() {
        h.layout = RailLayout(listOf(rail("a", RailEdge.TOP, RailAlign.START, RailControls.FILL)))
        h.panelDocked = true
        show()
        // The phone is too narrow for a row beside a docked panel: not drawn, not an obstacle, and FILL is reachable.
        assertEquals(0, count("rail.a.pill"))
        openMenu("group.TOOLS")
        assertEquals(1, count(row("tool.fill")))
        assertTrue(bounds("carousel.sheet").contains(bounds(row("tool.fill")).center))
        closeMenu()
        h.panelDocked = false
        rule.waitForIdle()
        assertEquals(1, count("rail.a.pill"))
        assertEquals(1, count("rail.tool.fill"))
    }

    @Test
    fun `places that share an edge get their own share of it, and a crowded one scrolls instead of covering the other`() {
        val many = listOf(
            RailControls.FILL, RailControls.TEXT, RailControls.VECTOR, RailControls.SELECTION,
            RailControls.TRANSFORM, RailControls.GRID, RailControls.BRUSH_SIZE, RailControls.VIEW,
        )
        h.layout = RailLayout(
            listOf(
                Rail("a", RailEdge.RIGHT, RailAlign.START, many.take(4)),
                Rail("b", RailEdge.RIGHT, RailAlign.START, many.drop(4)),
                Rail("c", RailEdge.RIGHT, RailAlign.END, emptyList()),
            ),
        )
        h.layout = h.layout.place(RailControls.RETOUCH, "c")
        h.showLayersRail = false
        show()
        val a = bounds("rail.a.pill"); val b = bounds("rail.b.pill"); val c = bounds("rail.c.pill")
        assertTrue("every rail keeps a real size", a.height > 0f && b.height > 0f && c.height > 0f)
        assertTrue("the start group stays above the end group", b.bottom <= c.top)
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(
            "the end group sits at the end of the edge",
            px(RailWidth + RailEdgeGap * 2), root.bottom - c.bottom, 2f,
        )
        assertEquals("the brush size is still the tool rail", 1, count("rail.b"))
        assertTrue(h.anchors.tools != null)
    }

    @Test
    fun `handedness mirrors the hand edge and leaves left and right alone`() {
        h.layout = RailLayout(
            listOf(
                rail("hand", RailEdge.HAND, RailAlign.START, RailControls.FILL),
                rail("left", RailEdge.LEFT, RailAlign.END, RailControls.TEXT),
            ),
        )
        show()
        val mid = rule.onRoot().fetchSemanticsNode().boundsInRoot.center.x
        assertTrue(bounds("rail.hand.pill").center.x < mid)
        assertTrue(bounds("rail.left.pill").center.x < mid)
        h.rightHanded = false
        rule.waitForIdle()
        assertTrue("the hand rail went to the right", bounds("rail.hand.pill").center.x > mid)
        assertTrue("the left rail stayed left", bounds("rail.left.pill").center.x < mid)
    }

    // ── obstacles: the drop-down clears every rail wherever it is ──

    @Test
    fun `every rail is a registered obstacle and the menu is placed clear of them all`() {
        val layouts = listOf(
            LegacyRails.addRail().place(RailControls.FILL, "r1").place(RailControls.TEXT, "r1"),
            RailLayout(listOf(
                rail("a", RailEdge.LEFT, RailAlign.START, RailControls.FILL, RailControls.TEXT, RailControls.VECTOR),
                rail("b", RailEdge.RIGHT, RailAlign.CENTER, RailControls.SELECTION),
                rail("c", RailEdge.TOP, RailAlign.START, RailControls.TRANSFORM),
                rail("d", RailEdge.BOTTOM, RailAlign.CENTER, RailControls.RETOUCH),
            )),
        )
        show()
        for (layout in layouts) {
            h.layout = layout
            rule.waitForIdle()
            val pills = layout.rails.filter { r -> visibleRailControls(r.controls, h.ui).isNotEmpty() }
                .map { bounds("rail.${it.id}.pill") }
            val registered = h.registry.snapshot()
            for (p in pills) {
                assertTrue("rail $p registered", registered.any {
                    kotlin.math.abs(it.left - p.left) < 2f && kotlin.math.abs(it.top - p.top) < 2f &&
                        kotlin.math.abs(it.right - p.right) < 2f && kotlin.math.abs(it.bottom - p.bottom) < 2f
                })
            }
            if (!menuOpen()) openMenu()
            val menu = bounds("carousel.sheet")
            for (p in pills) {
                val apart = menu.right <= p.left || menu.left >= p.right || menu.bottom <= p.top || menu.top >= p.bottom
                assertTrue("menu $menu clear of rail $p", apart)
            }
            closeMenu()
        }
    }

    @Test
    fun `an emptied rail is not an obstacle`() {
        h.layout = RailLayout(listOf(rail("a", RailEdge.LEFT, RailAlign.START)))
        show()
        val before = h.registry.snapshot().size
        h.layout = RailLayout(emptyList())
        rule.waitForIdle()
        assertEquals(before, h.registry.snapshot().size)
    }

    // ── anchors follow the control ──

    @Test
    fun `the menus' anchors resolve to the control wherever it was placed, else to the menu button`() {
        h.layout = LegacyRails.addRail().place(RailControls.GRID, "r1").withEdge("r1", RailEdge.BOTTOM)
        show()
        // The grid is a 2D layer's control: on its rail. Its menu hangs from it.
        val grid = bounds("rail.${CANVAS_GRID_RAIL_ID}")
        val at = h.anchors.anchorOf(RailControls.GRID)!!
        assertEquals(grid, Rect(at.left, at.top, at.right, at.bottom))
        // The brush size is on the default rail.
        val chip = h.anchors.anchorOf(RailControls.BRUSH_SIZE)!!
        assertEquals(bounds("rail.adj.brush"), Rect(chip.left, chip.top, chip.right, chip.bottom))
        // The axis was never placed: its menu hangs from the menu button, whose menu holds it.
        val axis = h.anchors.anchorOf(RailControls.AXIS)
        assertEquals(h.anchors.menu, axis)
        assertNotNull(axis)
        // Moving the grid to the drop-down withdraws its anchor at once.
        h.layout = h.layout.unplace(RailControls.GRID)
        rule.waitForIdle()
        assertNull(h.anchors.controls[RailControls.GRID])
        assertEquals(h.anchors.menu, h.anchors.anchorOf(RailControls.GRID))
        // And the brush size moved off every rail: the tool rail anchor goes, the menu button takes over.
        h.layout = h.layout.unplace(RailControls.BRUSH_SIZE)
        rule.waitForIdle()
        assertNull(h.anchors.tools)
        assertEquals(h.anchors.menu, h.anchors.anchorOf(RailControls.BRUSH_SIZE))
    }

    // ── 3D and conditional controls, anywhere ──

    /** Whether a node tagged [tag] sits inside rail [railId]'s pill (the top bar draws some of the same buttons). */
    private fun onRail(tag: String, railId: String): Boolean {
        val pill = bounds("rail.$railId.pill")
        return rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { pill.contains(it.boundsInRoot.center) }
    }

    @Test
    fun `the axis slot and the grid are drawn on a rail on any layer, wherever they are placed`() {
        h.layout = LegacyRails.addRail().place(RailControls.AXIS, "r1").place(RailControls.GRID, "r1")
        show()
        // A flat layer: the top bar holds Copy, so both are the rail's.
        assertTrue(onRail("rail.$CANVAS_GRID_RAIL_ID", "r1"))
        assertTrue(onRail("rail.$AXIS_RAIL_ID", "r1"))
        // A 3D layer: the axis slot is still there, and the grid is the group's wire mesh.
        h.ui = h.ui.copy(layers = threeD)
        rule.waitForIdle()
        assertTrue(onRail("rail.$AXIS_RAIL_ID", "r1"))
        // Neither a row of the menu while a rail holds it: with both on rails the View page has no rows, so no set.
        openMenu()
        assertFalse("the View set is empty and left out", hasSet("group.VIEW"))
    }

    // ── the shipped default: the 3D tools rail under the brush size ──

    @Test
    fun `the shipped default stacks the 3D tools rail under the brush size, in both hands`() {
        h.layout = RailLayout.DEFAULT
        h.ui = h.ui.copy(layers = threeD)
        show()
        for (right in listOf(true, false)) {
            h.rightHanded = right
            rule.waitForIdle()
            val tools = bounds("rail.tools.pill")
            val threeDRail = bounds("rail.${RailLayout.TOOLS_3D_ID}.pill")
            assertTrue("under the brush size", threeDRail.top >= tools.bottom - 1f)
            assertEquals("same edge", tools.left, threeDRail.left, 1f)
            assertEquals("same width", tools.width, threeDRail.width, 1f)
            assertTrue("the axis slot is on it", onRail("rail.$AXIS_RAIL_ID", RailLayout.TOOLS_3D_ID))
        }
    }

    @Test
    fun `the axis slot heads the 3D tools rail on a flat project too, above the grid and Guides`() {
        h.layout = RailLayout.DEFAULT
        show()
        assertEquals(1, count("rail.${RailLayout.TOOLS_3D_ID}"))
        assertTrue(onRail("rail.$AXIS_RAIL_ID", RailLayout.TOOLS_3D_ID))
        assertTrue(onRail("rail.$GUIDES_RAIL_ID", RailLayout.TOOLS_3D_ID))
        val axisTop = rule.onNodeWithTag("rail.$AXIS_RAIL_ID").fetchSemanticsNode().boundsInRoot.top
        val guidesTop = rule.onNodeWithTag("rail.$GUIDES_RAIL_ID").fetchSemanticsNode().boundsInRoot.top
        assertTrue("the axis slot is the rail's first button", axisTop < guidesTop)
    }

    @Test
    fun `the Guides button opens the panel through the view-model`() {
        h.layout = RailLayout.DEFAULT
        show()
        rule.onNodeWithTag("rail.$GUIDES_RAIL_ID").performClick()
        rule.waitForIdle()
        assertEquals(1, h.guideToggles)
    }

    @Test
    fun `the View pad is on the 3D tools rail in a 3D-group project`() {
        h.layout = RailLayout.DEFAULT
        h.ui = h.ui.copy(layers = surfaceProject, activeLayerId = "a")
        show()
        // The rail scrolls (the axis slot and the grid head it now), so the View pad is in it, not necessarily in view.
        assertEquals(1, count("rail.view"))
        assertEquals("Fit is not also a menu row", 0, count(row("ctl.view.fit")))
        // Curve copy follows the View pad, so it is the one a short rail scrolls to.
        assertEquals(1, count("rail.$CURVE_COPY_RAIL_ID"))
    }

    @Test
    fun `a rail with nothing that applies draws nothing and is no obstacle`() {
        h.layout = LegacyRails.addRail().place(RailControls.VIEW, "r1")
        show()
        val registered = h.registry.snapshot().size
        assertEquals("flat layer, view untouched: Fit is off", 0, count("rail.r1"))
        h.ui = h.ui.copy(viewportZoom = 2f)
        rule.waitForIdle()
        assertEquals(1, count("rail.r1"))
        assertEquals(registered + 1, h.registry.snapshot().size)
        h.ui = h.ui.copy(viewportZoom = 1f)
        rule.waitForIdle()
        assertEquals(0, count("rail.r1"))
        assertEquals(registered, h.registry.snapshot().size)
    }

    @Test
    fun `Fit on a rail shows once the view has moved, resets it, and goes again`() {
        h.layout = LegacyRails.addRail().place(RailControls.VIEW, "r1").withEdge("r1", RailEdge.BOTTOM)
        show()
        assertEquals(0, count("rail.view.fit"))
        h.ui = h.ui.copy(viewportZoom = 2f)
        rule.waitForIdle()
        assertTrue(onRail("rail.view.fit", "r1"))
        rule.onNodeWithTag("rail.view.fit").performClick()
        rule.waitForIdle()
        assertEquals(1, h.resets)
        assertEquals(0, count("rail.view.fit"))
        // The same control, a row of the menu's View page, when no rail holds it.
        h.layout = LegacyRails
        h.ui = h.ui.copy(viewportZoom = 3f)
        rule.waitForIdle()
        openMenu("group.VIEW")
        assertEquals(1, count(row("ctl.view.fit")))
        rule.onNodeWithTag(row("ctl.view.fit")).performClick()
        assertEquals(2, h.resets)
    }

    @Test
    fun `the View pad on a rail is always there in a 3D-group project and opens its orbit pad`() {
        h.ui = h.ui.copy(layers = surfaceProject, activeLayerId = "a")
        h.layout = LegacyRails.addRail().place(RailControls.VIEW, "r1").withEdge("r1", RailEdge.LEFT)
        show()
        assertTrue("there with the view untouched", onRail("rail.view", "r1"))
        rule.onNodeWithTag("rail.view").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rail.view.pad").assertExists()
        // The pad is placed clear of the rail it opened from (and every other).
        val pad = bounds("rail.view.pad")
        val rail = bounds("rail.r1.pill")
        assertTrue(pad.right <= rail.left || pad.left >= rail.right || pad.bottom <= rail.top || pad.top >= rail.bottom)
    }

    @Test
    fun `Retouch on a rail opens the Effects page, and is a set of the menu when no rail holds it`() {
        h.layout = LegacyRails.addRail().place(RailControls.RETOUCH, "r1").withEdge("r1", RailEdge.TOP)
        show()
        rule.onNodeWithTag("rail.$RETOUCH_RAIL_ID").performClick()
        rule.waitForIdle()
        assertEquals(listOf(CarouselCategory.EFFECTS), h.groups)
        h.layout = LegacyRails
        rule.waitForIdle()
        openMenu("fx.tools")
        assertEquals(CarouselCategory.EFFECTS, h.menu.ui.category)
        assertTrue("the menu stays up on a group page", menuOpen())
    }

    @Test
    fun `every control id the model has is reachable, on a rail or in the menu`() {
        h.ui = h.ui.copy(layers = surfaceProject, activeLayerId = "a", viewportZoom = 2f)
        show()
        // The default layout on a 3D-group project with the view moved: the brush size on its rail, the rest in the menu.
        h.layout = LegacyRails
        rule.waitForIdle()
        openMenu("group.TOOLS")
        assertEquals(1, count("rail.adj.brush"))
        for (key in listOf("tool.fill", "tool.text")) assertEquals(key, 1, count(row(key)))
        for (set in listOf("group.VECTOR", "group.SELECTION", "group.TRANSFORM", "fx.tools", "group.VIEW")) {
            assertTrue("set $set listed", hasSet(set))
        }
        selectSet("group.VIEW")
        assertEquals("the View pad of a 3D-group project", 1, count(row("ctl.view.fit")))
        // And with no rails at all, still every one: the brush size is a row too.
        h.layout = RailLayout(emptyList())
        rule.waitForIdle()
        selectSet("group.TOOLS")
        assertEquals(1, count(row("ctl.brush.size")))
        assertEquals(0, count("rail.adj.brush"))
    }
}

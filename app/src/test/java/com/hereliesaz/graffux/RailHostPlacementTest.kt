@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Rail
import com.hereliesaz.graffitixr.common.model.RailAlign
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailEdge
import com.hereliesaz.graffitixr.common.model.RailLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure rules the rail host places rails by: slots, insets, clearances and which controls apply. */
class RailHostPlacementTest {

    @Test
    fun `an edge resolves against the hand and the layout direction`() {
        assertEquals(RailSlot.START, RailEdge.HAND.slot(rightHanded = true, ltr = true))
        assertEquals(RailSlot.END, RailEdge.HAND.slot(rightHanded = false, ltr = true))
        assertEquals(RailSlot.START, RailEdge.LEFT.slot(rightHanded = false, ltr = true))
        assertEquals(RailSlot.END, RailEdge.RIGHT.slot(rightHanded = true, ltr = true))
        // The screen's left is the layout's end in a right-to-left layout.
        assertEquals(RailSlot.END, RailEdge.LEFT.slot(rightHanded = true, ltr = false))
        assertEquals(RailSlot.START, RailEdge.RIGHT.slot(rightHanded = true, ltr = false))
        assertEquals(RailSlot.TOP, RailEdge.TOP.slot(true, true))
        assertEquals(RailSlot.BOTTOM, RailEdge.BOTTOM.slot(false, false))
    }

    @Test
    fun `rails are grouped by slot and place, in layout order`() {
        val a = Rail("a", RailEdge.LEFT, RailAlign.START, emptyList())
        val b = Rail("b", RailEdge.HAND, RailAlign.START, emptyList())
        val c = Rail("c", RailEdge.BOTTOM, RailAlign.CENTER, emptyList())
        val grouped = railsBySlot(RailLayout(listOf(a, b, c)), rightHanded = true, ltr = true)
        assertEquals(listOf(a, b), grouped[RailSlot.START]?.get(RailAlign.START))
        assertEquals(listOf(c), grouped[RailSlot.BOTTOM]?.get(RailAlign.CENTER))
        assertEquals(null, grouped[RailSlot.END])
        // Left-handed: the hand edge moves to the end, the screen-left rail stays.
        val flipped = railsBySlot(RailLayout(listOf(a, b, c)), rightHanded = false, ltr = true)
        assertEquals(listOf(a), flipped[RailSlot.START]?.get(RailAlign.START))
        assertEquals(listOf(b), flipped[RailSlot.END]?.get(RailAlign.START))
    }

    @Test
    fun `the layers rail, the panel and the gizmo all take the brush hand's side`() {
        val right = railSurroundings(rightHanded = true, layersRailShown = true, panelDocked = false, gizmoClearance = 80.dp)
        assertEquals(RailSlot.END, right.layersSlot)
        assertEquals(null, right.panelSlot)
        assertEquals(RailSlot.END, right.gizmoSlot)
        val left = railSurroundings(rightHanded = false, layersRailShown = true, panelDocked = true, gizmoClearance = 0.dp)
        assertEquals(null, left.layersSlot)
        assertEquals(RailSlot.START, left.panelSlot)
        assertEquals(RailSlot.START, left.gizmoSlot)
        assertEquals(null, railSurroundings(true, layersRailShown = false, panelDocked = false, gizmoClearance = 0.dp).layersSlot)
    }

    @Test
    fun `a rail steps in past what stands on its edge`() {
        val around = RailSurroundings(layersSlot = RailSlot.END, panelSlot = null)
        assertEquals(RailWidth + RailSideInset, railInnerInset(RailSlot.END, around))
        assertEquals(0.dp, railInnerInset(RailSlot.START, around))
        assertEquals(0.dp, railInnerInset(RailSlot.TOP, around))
        val docked = RailSurroundings(layersSlot = null, panelSlot = RailSlot.START)
        assertEquals(PropertiesPanelWidth + RailSideInset, railInnerInset(RailSlot.START, docked))
        assertEquals(0.dp, railInnerInset(RailSlot.END, docked))
    }

    @Test
    fun `top and bottom rows clear the side rails, and a docked panel too`() {
        val plain = RailSurroundings()
        assertEquals(RailSideInset * 2 + RailWidth, railRowClearance(RailSlot.START, plain))
        val docked = RailSurroundings(panelSlot = RailSlot.START)
        assertEquals(
            railRowClearance(RailSlot.END, docked) + PropertiesPanelWidth,
            railRowClearance(RailSlot.START, docked),
        )
    }

    @Test
    fun `a row clears the layers rail and the tool rail standing inside it on the same edge`() {
        val around = RailSurroundings(layersSlot = RailSlot.END)
        assertEquals(
            railRowClearance(RailSlot.START, around) + RailWidth + RailSideInset,
            railRowClearance(RailSlot.END, around),
        )
        // A tool rail on that edge starts at railInnerInset; the row must start at or past its far side.
        assertTrue(railRowClearance(RailSlot.END, around) >= railInnerInset(RailSlot.END, around) + RailSideInset + RailWidth)
    }

    @Test
    fun `top and bottom rails are left to the drop-down when no usable room is left beside the chrome`() {
        val top = Rail("t", RailEdge.TOP, RailAlign.START, listOf(RailControls.FILL))
        val side = Rail("s", RailEdge.HAND, RailAlign.START, listOf(RailControls.BRUSH_SIZE))
        val layout = RailLayout(listOf(side, top))
        val plain = RailSurroundings()
        val docked = railSurroundings(rightHanded = true, layersRailShown = true, panelDocked = true, gizmoClearance = 0.dp)
        // A phone with nothing docked: room for the row.
        assertEquals(layout, layout.fittingRows(411.dp, plain))
        // A tablet at 600dp with a docked panel and the layers rail beside the tool rail: 64dp, too little.
        assertEquals(64.dp, railRowRoom(600.dp, docked))
        assertEquals(RailLayout(listOf(side)), layout.fittingRows(600.dp, docked))
        assertTrue(RailControls.FILL in layout.fittingRows(600.dp, docked).unassigned)
        // A phone with a docked panel: nothing left at all.
        assertTrue(railRowRoom(411.dp, docked) < 0.dp)
        assertEquals(RailLayout(listOf(side)), layout.fittingRows(411.dp, docked))
        // A wider tablet fits it again, and the stored layout is never edited.
        assertEquals(layout, layout.fittingRows(800.dp, docked))
        assertEquals(2, layout.rails.size)
        // The threshold itself.
        val edge = RailRowMinRoom + 600.dp - railRowRoom(600.dp, docked) + 0.dp
        assertEquals(layout, layout.fittingRows(edge, docked))
        assertEquals(RailLayout(listOf(side)), layout.fittingRows(edge - 1.dp, docked))
    }

    @Test
    fun `a bottom rail lifts above the gizmo, and never below the usual gap`() {
        assertEquals(RailEdgeGap, railBottomLift(RailSurroundings(gizmoClearance = 0.dp)))
        assertEquals(200.dp, railBottomLift(RailSurroundings(gizmoClearance = 200.dp)))
    }

    @Test
    fun `the conditional controls follow the layer and the view, wherever they are placed`() {
        val flat = RailControlContext(active3D = false, hasThreeDGroup = false, viewMoved = false)
        assertTrue(flat.shows(RailControls.GRID))
        assertTrue(!flat.shows(RailControls.AXIS))
        assertTrue(!flat.shows(RailControls.VIEW))
        val moved = flat.copy(viewMoved = true)
        assertTrue(moved.shows(RailControls.VIEW))
        val threeD = RailControlContext(active3D = true, hasThreeDGroup = true, viewMoved = false)
        assertTrue(threeD.shows(RailControls.AXIS))
        assertTrue(!threeD.shows(RailControls.GRID))
        assertTrue("the View pad is there in a 3D project even unmoved", threeD.shows(RailControls.VIEW))
        // The combined preview shows both toggles.
        assertTrue(flat.shows(RailControls.AXIS, combined = true) && threeD.shows(RailControls.GRID, combined = true))
        for (id in listOf(RailControls.BRUSH_SIZE, RailControls.FILL, RailControls.TEXT, RailControls.VECTOR,
            RailControls.SELECTION, RailControls.TRANSFORM, RailControls.RETOUCH)) {
            assertTrue(id, flat.shows(id) && threeD.shows(id))
        }
    }

    @Test
    fun `visible controls keep the rail's order and drop what does not apply`() {
        val ids = listOf(RailControls.GRID, RailControls.AXIS, RailControls.VIEW, RailControls.FILL)
        assertEquals(listOf(RailControls.GRID, RailControls.FILL), visibleRailControls(ids, EditorUiState()))
        assertEquals(
            listOf(RailControls.GRID, RailControls.AXIS, RailControls.FILL),
            visibleRailControls(ids, EditorUiState(), combined = true).filter { it != RailControls.VIEW },
        )
    }
}

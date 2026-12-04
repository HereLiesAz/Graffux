package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.PoseHud
import com.hereliesaz.graffitixr.common.model.PoseHudKind
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.scene.AxisReading
import com.hereliesaz.graffitixr.common.scene.RotationTriangle
import com.hereliesaz.graffitixr.common.scene.TriangleEdge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The corner triangle's pure plan: which sides are usable, how they are drawn, what the readout says. */
class GizmoPlanTest {

    private val live = AxisReading(edgeOn = false, unitsPerPx = 1f)
    private val flat = AxisReading(edgeOn = true, unitsPerPx = 0f)

    private fun panel(
        tool: Tool = Tool.MOVE,
        hud: PoseHud? = null,
        idle: List<Int> = emptyList(),
        edgeOn: List<RotationAxis> = emptyList(),
    ) = GizmoPanel(tool, hud, idle, edgeOn, worldFrame = false, eachInPlace = false, severalLayers = false)

    @Test
    fun `only an edge-on axis under Move disables its side`() {
        val readings = listOf(live, live, flat)
        assertEquals(setOf(TriangleEdge.DIAGONAL), gizmoDisabledEdges(Tool.MOVE, readings))
        assertTrue(gizmoDisabledEdges(Tool.TRANSFORM, readings).isEmpty())
        assertTrue(gizmoDisabledEdges(Tool.MOVE, null).isEmpty())
        assertTrue(gizmoDisabledEdges(Tool.MOVE, listOf(live, live, live)).isEmpty())
    }

    @Test
    fun `the side in use thickens and the others dim, a disabled one dimmer still`() {
        val off = setOf(TriangleEdge.DIAGONAL)
        assertEquals(1f, gizmoEdgeAlpha(TriangleEdge.BOTTOM, null, emptySet()), 0f)
        assertEquals(1f, gizmoEdgeAlpha(TriangleEdge.BOTTOM, TriangleEdge.BOTTOM, off), 0f)
        assertEquals(0.4f, gizmoEdgeAlpha(TriangleEdge.SIDE, TriangleEdge.BOTTOM, off), 0f)
        assertEquals(0.25f, gizmoEdgeAlpha(TriangleEdge.DIAGONAL, null, off), 0f)
        assertEquals(2f, gizmoEdgeWidthFactor(TriangleEdge.BOTTOM, TriangleEdge.BOTTOM), 0f)
        assertEquals(1f, gizmoEdgeWidthFactor(TriangleEdge.SIDE, TriangleEdge.BOTTOM), 0f)
        assertEquals(1f, gizmoEdgeWidthFactor(TriangleEdge.SIDE, null), 0f)
    }

    @Test
    fun `slide travel is the inverse of the drag angle`() {
        val triangle = RotationTriangle(300f, 200f, 96f)
        val length = triangle.length(TriangleEdge.BOTTOM)
        // Dragging the whole bottom side is 180 degrees and exactly its length in pixels.
        assertEquals(length, gizmoSlideTravelPx(RotationTriangle.FULL_EDGE_DEGREES, length), 1e-3f)
        assertEquals(-length / 2f, gizmoSlideTravelPx(-90f, length), 1e-3f)
        val drag = triangle.beginDrag(0f, 200f)!!
        val delta = drag.moveTo(150f, 200f)
        assertEquals(150f, gizmoSlideTravelPx(delta, length), 1e-2f)
    }

    @Test
    fun `the readout is the live drag first, then an edge-on notice, then the idle values`() {
        val slide = PoseHud(PoseHudKind.SLIDE, RotationAxis.X, 24.4f)
        assertEquals(GizmoReadout.Slide(RotationAxis.X, 24), gizmoReadout(panel(hud = slide, idle = listOf(1, 2, 3))))
        val turn = PoseHud(PoseHudKind.TURN, RotationAxis.Y, 36.6f)
        assertEquals(GizmoReadout.Turn(RotationAxis.Y, 37), gizmoReadout(panel(Tool.TRANSFORM, turn)))
        val scale = PoseHud(PoseHudKind.SCALE, null, 1.2f)
        assertEquals(GizmoReadout.Scale(120), gizmoReadout(panel(Tool.TRANSFORM, scale)))
        assertEquals(
            GizmoReadout.EdgeOn(RotationAxis.Z),
            gizmoReadout(panel(idle = listOf(1, 2, 3), edgeOn = listOf(RotationAxis.Z))),
        )
        assertEquals(GizmoReadout.IdleMove(1, 2, 3), gizmoReadout(panel(idle = listOf(1, 2, 3))))
        assertEquals(GizmoReadout.IdleTurn(4, 5, 6), gizmoReadout(panel(Tool.TRANSFORM, idle = listOf(4, 5, 6))))
        assertEquals(GizmoReadout.None, gizmoReadout(panel()))
    }

    @Test
    fun `the each-in-place chip is offered under Transform with several layers only`() {
        val several = panel(Tool.TRANSFORM).copy(severalLayers = true)
        assertTrue(several.offersEachInPlace)
        assertTrue(!several.copy(tool = Tool.MOVE).offersEachInPlace)
        assertTrue(!several.copy(severalLayers = false).offersEachInPlace)
    }

    @Test
    fun `an empty document has nothing to read out`() {
        val empty = gizmoPanel(EditorUiState(activeTool = Tool.MOVE))
        assertTrue(empty.idle.isEmpty())
        assertTrue(empty.edgeOn.isEmpty())
        assertEquals(GizmoReadout.None, gizmoReadout(empty))
    }
}

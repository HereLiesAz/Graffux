package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.PoseHud
import com.hereliesaz.graffitixr.common.model.PoseHudKind
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.model.effectiveSelectedLayerIds
import com.hereliesaz.graffitixr.common.scene.AxisReading
import com.hereliesaz.graffitixr.common.scene.RotationTriangle
import com.hereliesaz.graffitixr.common.scene.ScaleAxis
import com.hereliesaz.graffitixr.common.scene.TriangleEdge
import com.hereliesaz.graffitixr.feature.editor.moveAxisReadings
import com.hereliesaz.graffitixr.feature.editor.moveReadout
import com.hereliesaz.graffitixr.feature.editor.rotateReadout
import com.hereliesaz.graffitixr.feature.editor.scaleReadout
import kotlin.math.roundToInt

// The corner triangle's pure planning (spec/3d-plane-layers.md, "The corner triangle"): no Compose, no resources.

/** The share of full strength the two sides not being dragged are drawn at. */
internal const val GIZMO_DIM_ALPHA = 0.4f

/** The share of full strength a side that is edge-on (it cannot move the selection) is drawn at. */
internal const val GIZMO_DISABLED_ALPHA = 0.25f

/** The dragged side's width as a multiple of its resting width (`Gx.Strokes.heavy` over `Gx.Strokes.hair`). */
internal const val GIZMO_ACTIVE_WIDTH_FACTOR = 2f

private const val PERCENT = 100

/** What the triangle is for right now: the tool, and the sides that cannot be used. */
internal data class GizmoView(
    val tool: Tool = Tool.TRANSFORM,
    val disabled: Set<TriangleEdge> = emptySet(),
)

/** Whether the triangle's sides slide the selection (Move) rather than turn it (Transform). */
internal val GizmoView.slides: Boolean get() = tool == Tool.MOVE

/** The sides Move cannot use: those whose axis is edge-on. Transform and no selection disable none. */
internal fun gizmoDisabledEdges(tool: Tool, readings: List<AxisReading>?): Set<TriangleEdge> =
    if (tool != Tool.MOVE || readings == null) {
        emptySet()
    } else {
        TriangleEdge.entries.filterTo(LinkedHashSet()) { readings.getOrNull(it.axis.ordinal)?.edgeOn == true }
    }

/** How strongly [edge] is drawn: a disabled side dims most, the sides not in use dim while one is being dragged. */
internal fun gizmoEdgeAlpha(edge: TriangleEdge, active: TriangleEdge?, disabled: Set<TriangleEdge>): Float = when {
    edge in disabled -> GIZMO_DISABLED_ALPHA
    active != null && edge != active -> GIZMO_DIM_ALPHA
    else -> 1f
}

/** How much wider [edge] is drawn than at rest: the side being dragged doubles. */
internal fun gizmoEdgeWidthFactor(edge: TriangleEdge, active: TriangleEdge?): Float =
    if (edge == active) GIZMO_ACTIVE_WIDTH_FACTOR else 1f

/**
 * The finger travel along [edgeLengthPx] a drag of [degrees] stands for (the inverse of `RotationTriangle.angle`):
 * what `onMoveGizmoSlide` takes, in screen pixels, signed as the side is.
 */
internal fun gizmoSlideTravelPx(degrees: Float, edgeLengthPx: Float): Float =
    degrees / RotationTriangle.FULL_EDGE_DEGREES * edgeLengthPx

/** What is shown beside the triangle: the tool, its live drag, the idle values and the chips' state. */
internal data class GizmoPanel(
    val tool: Tool,
    val hud: PoseHud?,
    /** The selection's X, Y, Z in the tool's unit (px under Move, degrees under Transform); empty when unknown. */
    val idle: List<Int>,
    /** The axes the Move tool cannot move along from here. */
    val edgeOn: List<RotationAxis>,
    val worldFrame: Boolean,
    val eachInPlace: Boolean,
    /** Several layers are selected, so "each in place" means something under Transform. */
    val severalLayers: Boolean,
    /** The selection's uniform scale as a percent (Transform); null when unknown or under another tool. */
    val scalePercent: Int? = null,
) {
    /** The "each in place" chip is offered under Transform with more than one layer. */
    val offersEachInPlace: Boolean get() = tool == Tool.TRANSFORM && severalLayers
}

/** The panel for [state]; the triangle's view model reads the same state, so the two cannot disagree. */
internal fun gizmoPanel(state: EditorUiState): GizmoPanel {
    val tool = state.activeTool
    val readings = if (tool == Tool.MOVE) state.moveAxisReadings() else null
    val idle = when (tool) {
        Tool.MOVE -> RotationAxis.entries.map { state.moveReadout(it.ordinal) }
        Tool.TRANSFORM -> RotationAxis.entries.map { state.rotateReadout(it) }
        else -> emptyList()
    }
    return GizmoPanel(
        tool = tool,
        hud = state.poseHud,
        idle = if (idle.any { it == null }) emptyList() else idle.map { it?.roundToInt() ?: 0 },
        edgeOn = RotationAxis.entries.filter { readings?.getOrNull(it.ordinal)?.edgeOn == true },
        worldFrame = state.moveFrameWorld,
        eachInPlace = state.scaleEachInPlace,
        severalLayers = state.effectiveSelectedLayerIds.size > 1,
        scalePercent = if (tool == Tool.TRANSFORM) {
            state.scaleReadout(ScaleAxis.UNIFORM)?.let { (it * PERCENT).roundToInt() }
        } else {
            null
        },
    )
}

/** The one line the panel reads out, before it is put into words. */
internal sealed interface GizmoReadout {
    data object None : GizmoReadout
    data class Slide(val axis: RotationAxis, val pixels: Int) : GizmoReadout
    data class Turn(val axis: RotationAxis, val degrees: Int) : GizmoReadout
    data class Scale(val percent: Int) : GizmoReadout
    data class EdgeOn(val axis: RotationAxis) : GizmoReadout
    data class IdleMove(val x: Int, val y: Int, val z: Int) : GizmoReadout
    data class IdleTurn(val x: Int, val y: Int, val z: Int) : GizmoReadout
}

/**
 * What [panel] says: the live drag first (its axis and running total), else, under Move, that an axis is edge-on, else
 * the selection's three values. The live drag and the edge-on notice are text; the three values are ScrubFields
 * (`GizmoReadoutFields`).
 */
internal fun gizmoReadout(panel: GizmoPanel): GizmoReadout {
    val hud = panel.hud
    val axis = hud?.axis
    return when {
        hud != null && hud.kind == PoseHudKind.SCALE -> GizmoReadout.Scale((hud.value * PERCENT).roundToInt())
        hud != null && axis != null && hud.kind == PoseHudKind.SLIDE -> GizmoReadout.Slide(axis, hud.value.roundToInt())
        hud != null && axis != null -> GizmoReadout.Turn(axis, hud.value.roundToInt())
        panel.tool == Tool.MOVE && panel.edgeOn.isNotEmpty() -> GizmoReadout.EdgeOn(panel.edgeOn.last())
        panel.idle.size == RotationAxis.entries.size && panel.tool == Tool.MOVE ->
            GizmoReadout.IdleMove(panel.idle[0], panel.idle[1], panel.idle[2])
        panel.idle.size == RotationAxis.entries.size ->
            GizmoReadout.IdleTurn(panel.idle[0], panel.idle[1], panel.idle[2])
        else -> GizmoReadout.None
    }
}

@file:Suppress("TooManyFunctions")

package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.PoseHud
import com.hereliesaz.graffitixr.common.model.PoseHudKind
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.model.firstSelectedLayerId
import com.hereliesaz.graffitixr.common.scene.AxisProjection
import com.hereliesaz.graffitixr.common.scene.AxisReading
import com.hereliesaz.graffitixr.common.scene.PoseDrag
import com.hereliesaz.graffitixr.common.scene.PoseOps
import com.hereliesaz.graffitixr.common.scene.SceneMath
import com.hereliesaz.graffitixr.common.scene.ScaleAxis
import com.hereliesaz.graffitixr.common.scene.planePose
import com.hereliesaz.graffitixr.common.scene.withPose

/**
 * One live Move or Transform drag as the editor holds it: the pure [PoseDrag], the layers as it began (what a
 * cancel restores), the undo entry it pushed (dropped on cancel or when nothing moved) and the live readout. Poses
 * are written over the CURRENT layers, never over the start list, so a bitmap that lands mid-drag is not undone.
 */
internal class PoseDragSession private constructor(
    val startLayers: List<Layer>,
    private val drag: PoseDrag,
    private val tool: com.hereliesaz.graffitixr.common.model.Tool,
    private val canvas: Pair<Float, Float>,
) {
    private var pushed = false
    private var undoCountAfterPush = 0
    private var readout = 0f
    private var scaleTotal = 1f
    private var kind = PoseHudKind.SLIDE

    /** Nothing has changed yet. */
    val isIdle: Boolean get() = drag.isIdentity

    /**
     * Pushes the one undo entry of this drag, now, before any pose is written. [push] must set the redo stack aside
     * ([EditHistory.pushPropertyAside]), so a drag that is then cancelled ([dropEntry]) gets Redo back and one that is
     * kept ([commitEntry]) discards it, as any edit does.
     */
    fun pushEntry(push: () -> Boolean, history: EditHistory) {
        pushed = push()
        undoCountAfterPush = history.undoCount
    }

    /**
     * Takes that entry back off the undo stack (when it is still the newest), so the drag leaves none, and gives
     * back the redo stack the push set aside: a drag that changed nothing must leave history exactly as it found it.
     */
    fun dropEntry(history: EditHistory, updateCounts: () -> Unit) {
        if (pushed && history.undoCount == undoCountAfterPush) {
            history.dropTopUndo()
        }
        history.restoreAsideRedo()
        updateCounts()
        pushed = false
    }

    /** The drag is kept: its undo entry stands and the redo stack set aside at the push is gone for good. */
    fun commitEntry(history: EditHistory) {
        history.commitAside()
        pushed = false
    }

    /** How axis [axisIndex] looks now, at the pivot as the drag has moved it. */
    fun moveReading(state: EditorUiState, axisIndex: Int): AxisReading {
        val camera = SceneMath.frame(state.sceneCamera, canvas.first, canvas.second)
        return AxisProjection.read(camera, drag.currentPivot, drag.axes[axisIndex])
    }

    fun slide(axisIndex: Int, units: Float) {
        drag.slide(axisIndex, units)
        kind = PoseHudKind.SLIDE
        readout += units
    }

    fun turn(axisIndex: Int, degrees: Float) {
        drag.turn(axisIndex, degrees)
        kind = PoseHudKind.TURN
        readout += degrees
    }

    fun stretch(factor: Float, axis: ScaleAxis) {
        drag.stretch(factor, axis)
        kind = PoseHudKind.SCALE
        scaleTotal *= factor
    }

    /** [current] with the drag's poses written over the layers it edits. */
    fun layersOver(current: List<Layer>): List<Layer> = withPoses(current, drag.layers())

    /** [current] with the layers it edits put back to the poses they had when the drag began. */
    fun startOver(current: List<Layer>): List<Layer> = withPoses(current, startLayers)

    private fun withPoses(current: List<Layer>, source: List<Layer>): List<Layer> {
        val ids = drag.targetIds.toSet()
        val byId = source.associateBy { it.id }
        return current.map { l -> if (l.id in ids) byId[l.id]?.let { l.withPose(it.planePose) } ?: l else l }
    }

    /** The readout the triangle shows: the running total, and for Move the projected axis line. */
    fun hud(state: EditorUiState, axis: RotationAxis?): PoseHud {
        val line = if (tool == com.hereliesaz.graffitixr.common.model.Tool.MOVE && axis != null) {
            moveReading(state, axis.ordinal).takeUnless { it.edgeOn }?.let {
                val x = it.originX + it.screenDx * AXIS_LINE_PX
                val y = it.originY + it.screenDy * AXIS_LINE_PX
                listOf(it.originX, it.originY, x, y)
            }
        } else {
            null
        }
        val value = if (kind == PoseHudKind.SCALE) scaleTotal else readout
        return PoseHud(kind, axis, value, line.orEmpty())
    }

    companion object {
        /** Length of the projected-axis line drawn at the pivot while a Move side is dragged, canvas pixels. */
        const val AXIS_LINE_PX = 64f

        /** A drag over the current selection with the frame held from now; null when nothing can be edited. */
        fun begin(state: EditorUiState): PoseDragSession? {
            val extent = state.poseExtent()
            val ids = state.poseTargets()
            val pivot = if (extent.isUsable) PoseOps.pivot(state.layers, ids, extent) else null
            if (pivot == null || ids.isEmpty()) return null
            val axes = PoseOps.frameAxes(state.layers, state.firstSelectedLayerId, state.moveFrameWorld, extent)
            val drag = PoseDrag(state.layers, ids, pivot, axes, extent, state.scaleEachInPlace)
            return PoseDragSession(
                state.layers, drag, state.activeTool,
                state.canvasSize.width.toFloat() to state.canvasSize.height.toFloat(),
            )
        }
    }
}

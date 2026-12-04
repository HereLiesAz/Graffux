package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.model.effectiveSelectedLayerIds
import com.hereliesaz.graffitixr.common.model.firstSelectedLayerId
import com.hereliesaz.graffitixr.common.model.isPoseTool
import com.hereliesaz.graffitixr.common.scene.AxisProjection
import com.hereliesaz.graffitixr.common.scene.AxisReading
import com.hereliesaz.graffitixr.common.scene.LayerExtent
import com.hereliesaz.graffitixr.common.scene.PoseOps
import com.hereliesaz.graffitixr.common.scene.SceneMath
import com.hereliesaz.graffitixr.common.scene.ScaleAxis
import com.hereliesaz.graffitixr.common.scene.planePose

/** The layers a Move or Transform edit reaches: the selection, unlocked, a group standing for its subtree. */
internal fun EditorUiState.poseTargets(): List<String> = PoseOps.targets(layers, effectiveSelectedLayerIds)

/** The box every pose is relative to: the canvas. */
internal fun EditorUiState.poseExtent(): LayerExtent = LayerExtent.of(canvasSize.width, canvasSize.height)

/** Move or Transform is the active tool and there is something an edit can reach: the corner triangle is up. */
internal fun EditorUiState.poseToolReady(): Boolean = activeTool.isPoseTool && poseTargets().isNotEmpty()

/** The pivot, frame axes and extent of the current selection, or null when there is nothing to edit. */
private class PoseFrame(val pivot: FloatArray, val axes: List<FloatArray>)

private fun EditorUiState.poseFrame(): PoseFrame? {
    val extent = poseExtent()
    val ids = poseTargets()
    val pivot = if (extent.isUsable) PoseOps.pivot(layers, ids, extent) else null
    return pivot?.let { PoseFrame(it, PoseOps.frameAxes(layers, firstSelectedLayerId, moveFrameWorld, extent)) }
}

/**
 * How each frame axis (X, Y, Z in that order) looks from the scene camera at the selection's pivot: the triangle
 * dims and disables a Move side whose reading is [AxisReading.edgeOn] and says "Turn the view to move along Z".
 * Null when there is nothing to move. Pure of the drag: it follows the live camera and pose.
 */
fun EditorUiState.moveAxisReadings(): List<AxisReading>? {
    val frame = poseFrame() ?: return null
    val camera = SceneMath.frame(sceneCamera, canvasSize.width.toFloat(), canvasSize.height.toFloat())
    return frame.axes.map { AxisProjection.read(camera, frame.pivot, it) }
}

/** The Move readout of frame axis [axisIndex] (0 X, 1 Y, 2 Z): the pivot's scene position along it, in pixels. */
fun EditorUiState.moveReadout(axisIndex: Int): Float? =
    poseFrame()?.let { SceneMath.dot(it.pivot, it.axes[axisIndex]) }

/** The Transform readout of [axis]: the first selected layer's body-fixed angle about it, in degrees. */
fun EditorUiState.rotateReadout(axis: RotationAxis): Float? =
    layers.firstOrNull { it.id == firstSelectedLayerId }?.let { SceneMath.bodyAngle(it.planePose, axis) }

/** The scale readout of [axis]: the first editable layer's uniform scale, or its own x or y stretch. */
fun EditorUiState.scaleReadout(axis: ScaleAxis): Float? {
    val pose = layers.firstOrNull { it.id == poseTargets().firstOrNull() }?.planePose ?: return null
    return when (axis) {
        ScaleAxis.UNIFORM -> pose.scale
        ScaleAxis.X -> pose.scaleX
        ScaleAxis.Y -> pose.scaleY
    }
}

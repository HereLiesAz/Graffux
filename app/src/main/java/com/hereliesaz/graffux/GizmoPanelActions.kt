package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.RotationAxis

/**
 * What the panel's controls call: the two chips, and the ScrubFields' setters. Each setter is a view-model entry that
 * is one undo entry ([EditorViewModel.onMoveReadoutSet], `onTransformReadoutSet`, `onScaleReadoutSet`).
 */
internal data class GizmoPanelActions(
    val onWorldFrame: (Boolean) -> Unit,
    val onEachInPlace: (Boolean) -> Unit,
    /** Move: put the pivot at this scene-pixel position along the axis. */
    val onMoveSet: (RotationAxis, Float) -> Unit,
    /** Transform: turn until the body angle about the axis reads these degrees. */
    val onTurnSet: (RotationAxis, Float) -> Unit,
    /** Transform: set the uniform scale to this factor (1 = 100%). */
    val onScaleSet: (Float) -> Unit,
)

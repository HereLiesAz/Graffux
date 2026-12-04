package com.hereliesaz.graffitixr.common.scene

import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.isContainer

/**
 * One Move or Transform drag over the layers [targetIds] (spec/3d-plane-layers.md, section 4), as a pure value: the
 * layers as the drag began ([start]), the pivot and the three frame [axes] taken then, and the running totals. Poses
 * are always rebuilt from [start] and the totals ([layers]), never nudged frame by frame, so a long drag does not
 * drift and a cancel is just "show [start] again". The frame is held for the whole drag: a turn does not change the
 * axes the next slide follows.
 *
 * [eachInPlace] is the multi-layer scale variant: every layer scales about its own centre instead of the shared pivot.
 */
class PoseDrag(
    private val start: List<Layer>,
    val targetIds: List<String>,
    val pivot: FloatArray,
    val axes: List<FloatArray>,
    private val extent: LayerExtent,
    private val eachInPlace: Boolean,
) {
    private val shift = FloatArray(AXES)
    private val turns = FloatArray(AXES)
    private var factor = 1f
    private var scaleAxis = ScaleAxis.UNIFORM

    /** A single plain layer may stretch one axis; a group or several layers scale uniformly only. */
    private val perAxisScale: Boolean =
        targetIds.size == 1 && start.firstOrNull { it.id == targetIds.single() }?.isContainer == false

    /** Where the pivot is now, after the slides. */
    val currentPivot: FloatArray get() = FloatArray(AXES) { pivot[it] + shift[it] }

    /** Whether the drag has changed anything yet. */
    val isIdentity: Boolean get() = shift.all { it == 0f } && turns.all { it == 0f } && factor == 1f

    /** Moves the selection [units] scene units along frame axis [axisIndex] (0 X, 1 Y, 2 Z). */
    fun slide(axisIndex: Int, units: Float) {
        if (!units.isFinite()) return
        for (i in 0 until AXES) shift[i] += axes[axisIndex][i] * units
    }

    /** Turns the selection [degrees] more about frame axis [axisIndex] through the pivot. */
    fun turn(axisIndex: Int, degrees: Float) {
        if (degrees.isFinite()) turns[axisIndex] += degrees
    }

    /** Multiplies the scale by [multiplier] (uniform, or one axis for a single plain layer). */
    fun stretch(multiplier: Float, axis: ScaleAxis) {
        if (!multiplier.isFinite() || multiplier <= 0f) return
        if (axis != ScaleAxis.UNIFORM && !perAxisScale) return
        if (axis != scaleAxis && factor != 1f) factor = 1f
        scaleAxis = axis
        factor = PoseOps.clampScale(factor * multiplier)
    }

    /** The layers with the whole drag applied to [start]. */
    fun layers(): List<Layer> {
        var out = start
        for (i in 0 until AXES) {
            if (turns[i] == 0f) continue
            out = PoseOps.rotated(out, targetIds, WorldMaps.rotationAbout(axes[i], turns[i], pivot), extent)
        }
        if (factor != 1f) out = scaled(out)
        if (shift.any { it != 0f }) out = PoseOps.translated(out, targetIds, shift, extent)
        return out
    }

    private fun scaled(layers: List<Layer>): List<Layer> {
        val inPlace = scaleAxis != ScaleAxis.UNIFORM || perAxisScale || eachInPlace
        return if (inPlace) {
            PoseOps.scaledInPlace(layers, targetIds, factor, scaleAxis)
        } else {
            PoseOps.scaledAbout(layers, targetIds, factor, pivot, extent)
        }
    }

    private companion object {
        const val AXES = 3
    }
}

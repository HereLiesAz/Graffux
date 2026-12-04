package com.hereliesaz.graffitixr.common.scene

import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * What one scene axis looks like from the camera at a pivot (spec/3d-plane-layers.md, "Move tool: sliding along a
 * triangle side"). Lengths are canvas pixels; [screenDx]/[screenDy] is the unit screen direction of the axis's
 * positive end and [originX]/[originY] the pivot's place on the canvas, which is what the projected-axis line draws
 * from and along.
 */
data class AxisReading(
    /** The axis is within [AxisProjection.EDGE_ON_DEGREES] of the view direction (or not in front of the camera). */
    val edgeOn: Boolean,
    /** Scene units per canvas pixel of travel along the axis; 0 while [edgeOn]. Already capped. */
    val unitsPerPx: Float,
    val screenDx: Float = 0f,
    val screenDy: Float = 0f,
    val originX: Float = 0f,
    val originY: Float = 0f,
) {
    /** The scene distance [travelPx] canvas pixels of finger travel along the axis stand for; 0 while edge-on. */
    fun units(travelPx: Float): Float = if (edgeOn || !travelPx.isFinite()) 0f else travelPx * unitsPerPx
}

/**
 * Pixels of finger travel to scene units along an axis, with the edge-on rule pinned down (the spec says "about 3
 * degrees" loosely).
 *
 * Let `L` be the screen length of one scene unit along the axis at the pivot `P` (project `P` and `P + axis`, both
 * through the scene camera), and `L0 = focal / depth(P)` the screen length of one unit along an axis square to the
 * view at that depth. An axis at angle `a` from the view direction has `L / L0 = sin(a)`, so:
 *
 * - **Edge-on** (the side is disabled) exactly when `L / L0 < sin(EDGE_ON_DEGREES)`, [EDGE_ON_DEGREES] = 3, or an end
 *   of the unit step is not in front of the near plane.
 * - **Units per pixel** is `min(1 / L, MAX_SPEEDUP / L0)`: one to one with the finger in perspective, never more than
 *   [MAX_SPEEDUP] times what an axis square to the view has at that pivot (`1 / L0`), so an axis just short of
 *   edge-on cannot jump. "The value at the camera's default" is read as that square-on value at the pivot.
 */
object AxisProjection {
    /** An axis closer than this to the view direction is edge-on. */
    const val EDGE_ON_DEGREES = 3f

    /** The most a pixel of travel may stand for, relative to an axis square to the view. */
    const val MAX_SPEEDUP = 4f

    /** `sin(EDGE_ON_DEGREES)`: the smallest `L / L0` that is not edge-on. */
    val edgeOnRatio: Float = sin(Math.toRadians(EDGE_ON_DEGREES.toDouble())).toFloat()

    private val UNAVAILABLE = AxisReading(edgeOn = true, unitsPerPx = 0f)

    /** [axis] (a unit vector, scene space) through [pivot] as [camera] sees it. */
    fun read(camera: CameraFrame, pivot: FloatArray, axis: FloatArray): AxisReading {
        val tipPoint = FloatArray(AXES) { pivot[it] + axis[it] }
        val from = camera.project(pivot)
        val to = camera.project(tipPoint)
        if (from == null || to == null) return UNAVAILABLE
        val dx = to.first - from.first
        val dy = to.second - from.second
        val length = hypot(dx, dy)
        val squareOn = camera.focal / camera.toCamera(pivot)[2]
        val edgeOn = !length.isFinite() || length / squareOn < edgeOnRatio
        return if (edgeOn) {
            UNAVAILABLE.copy(originX = from.first, originY = from.second)
        } else {
            AxisReading(
                edgeOn = false,
                unitsPerPx = min(1f / length, MAX_SPEEDUP / squareOn),
                screenDx = dx / length, screenDy = dy / length,
                originX = from.first, originY = from.second,
            )
        }
    }

    private const val AXES = 3
}

package com.hereliesaz.graffitixr.common.util

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The bounding box of a filled region, in pixels, edges inclusive. */
data class Bounds(val minX: Int, val minY: Int, val maxX: Int, val maxY: Int)

/**
 * A linear colour ramp for the paint bucket: the filled region runs from [startArgb] to [endArgb] along
 * [angleDeg] (0 = left to right, 90 = top to bottom, y grows down), edge to edge of the region's bounding box.
 * Pure arithmetic on packed ARGB ints, so the ramp is JVM-tested without Android's `Color`.
 */
data class GradientFill(
    val startArgb: Int,
    val endArgb: Int,
    val angleDeg: Float = DEFAULT_ANGLE,
) {
    /** Position of pixel ([x], [y]) along the ramp (0 start edge, 1 end edge) for a region with [bounds]. */
    fun t(x: Int, y: Int, bounds: Bounds): Float {
        val minX = bounds.minX
        val minY = bounds.minY
        val maxX = bounds.maxX
        val maxY = bounds.maxY
        val r = angleDeg * (PI.toFloat() / HALF_TURN)
        val dx = cos(r)
        val dy = sin(r)
        val corners = floatArrayOf(
            minX * dx + minY * dy, maxX * dx + minY * dy, minX * dx + maxY * dy, maxX * dx + maxY * dy,
        )
        val lo = corners.min()
        val hi = corners.max()
        if (hi - lo < EPSILON) return 0f
        return ((x * dx + y * dy - lo) / (hi - lo)).coerceIn(0f, 1f)
    }

    /** The colour [t] (0..1) of the way from [startArgb] to [endArgb], channel by channel. */
    fun colorAt(t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(shift: Int): Int {
            val a = (startArgb ushr shift) and CHANNEL
            val b = (endArgb ushr shift) and CHANNEL
            return (a + (b - a) * k + ROUND).toInt() and CHANNEL
        }
        return (ch(ALPHA) shl ALPHA) or (ch(RED) shl RED) or (ch(GREEN) shl GREEN) or ch(0)
    }

    companion object {
        const val DEFAULT_ANGLE = 90f
        private const val HALF_TURN = 180f
        private const val CHANNEL = 0xFF
        private const val ROUND = 0.5f
        private const val ALPHA = 24
        private const val RED = 16
        private const val GREEN = 8
        private const val EPSILON = 1e-3f
    }
}

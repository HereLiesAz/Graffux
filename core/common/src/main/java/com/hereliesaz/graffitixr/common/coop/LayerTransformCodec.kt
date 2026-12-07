@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.common.coop

import com.hereliesaz.graffitixr.common.model.Layer

/**
 * The `Op.LayerTransform` wire encoding, in one place for every sender and the receiver.
 *
 * Sixteen floats: `[scale, offsetX, offsetY, rotX, rotY, rotZ, positionZ, scaleX, scaleY, 0 x 7]`. Slots 0-5 are
 * what every build has always sent; slot 6, the plane's depth in the 3D space (spec/3d-space.md),
 * was always written as 0, which is exactly the depth of a layer from a build that predates depth.
 * So an old peer's message decodes to depth 0, and an old peer reading ours ignores slot 6.
 * Slots 7 and 8 are the plane's per-axis scale (spec/3d-plane-layers.md, P3), also written as 0 by every older build:
 * a stretch is never 0 (it is clamped to at least 0.01), so a 0, a non-finite value or a missing slot decodes to 1,
 * the uniform scale, and an older peer reading ours ignores the slots.
 * Together slots 0-8 are a layer's whole plane placement.
 */
object LayerTransformCodec {
    const val SIZE = 16
    private const val SLOT_DEPTH = 6
    private const val SLOT_SCALE_X = 7
    private const val SLOT_SCALE_Y = 8
    private const val LEGACY_SIZE = 6

    data class Transform(
        val scale: Float,
        val offsetX: Float,
        val offsetY: Float,
        val rotationX: Float,
        val rotationY: Float,
        val rotationZ: Float,
        val positionZ: Float,
        val scaleX: Float = 1f,
        val scaleY: Float = 1f,
    )

    fun encode(layer: Layer): List<Float> = List(SIZE) { i ->
        when (i) {
            0 -> layer.scale
            1 -> layer.offset.x
            2 -> layer.offset.y
            3 -> layer.rotationX
            4 -> layer.rotationY
            5 -> layer.rotationZ
            SLOT_DEPTH -> layer.positionZ
            SLOT_SCALE_X -> layer.scaleX
            SLOT_SCALE_Y -> layer.scaleY
            else -> 0f
        }
    }

    /** Null for a message too short to carry a transform at all. */
    fun decode(matrix: List<Float>): Transform? {
        if (matrix.size < LEGACY_SIZE) return null
        val depth = matrix.getOrNull(SLOT_DEPTH)?.takeIf { it.isFinite() } ?: 0f
        // Slots 0-5 are sanitised like the rest: a peer's NaN/Infinity must not reach the layer state.
        return Transform(
            finiteAt(matrix, 0, 1f), finiteAt(matrix, 1, 0f), finiteAt(matrix, 2, 0f),
            finiteAt(matrix, 3, 0f), finiteAt(matrix, 4, 0f), finiteAt(matrix, 5, 0f), depth,
            stretchAt(matrix, SLOT_SCALE_X), stretchAt(matrix, SLOT_SCALE_Y),
        )
    }

    /** A slot's value when finite, else [default] (the identity value for that slot). */
    private fun finiteAt(matrix: List<Float>, slot: Int, default: Float): Float =
        matrix[slot].takeIf { it.isFinite() } ?: default

    /** A per-axis scale slot: a positive finite value, else 1 (what an older peer's 0 or a short message means). */
    private fun stretchAt(matrix: List<Float>, slot: Int): Float =
        matrix.getOrNull(slot)?.takeIf { it.isFinite() && it > 0f } ?: 1f
}

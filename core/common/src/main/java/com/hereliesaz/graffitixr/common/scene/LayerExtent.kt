package com.hereliesaz.graffitixr.common.scene

/**
 * The box a layer's 3D pose is relative to: the world-space [width] x [height] of the layer (or of the content a
 * surface is built around), not of a canvas. There is no canvas in the infinite workspace (spec/infinite-workspace.md),
 * so every 3D function that used to take "the canvas size" takes this instead. A layer with no extent of its own
 * (nothing painted yet) borrows the view's.
 */
data class LayerExtent(val width: Float, val height: Float) {
    /** True when both sides are finite and positive. */
    val isUsable: Boolean get() = width > 0f && height > 0f && width.isFinite() && height.isFinite()

    companion object {
        /** An extent from whole pixels. */
        fun of(width: Int, height: Int) = LayerExtent(width.toFloat(), height.toFloat())
    }
}

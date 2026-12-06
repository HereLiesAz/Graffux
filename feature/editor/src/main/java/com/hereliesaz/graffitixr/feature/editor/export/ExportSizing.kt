package com.hereliesaz.graffitixr.feature.editor.export

import com.hereliesaz.graffitixr.common.model.ExportRect

/** Pure size arithmetic for [ExportManager], kept free of android.graphics so JVM tests can reach it. */
internal object ExportSizing {

    /**
     * [width] x [height] scaled down so neither side exceeds [maxDim], keeping the aspect ratio, with
     * every side at least 1 px. The truncating `toInt()` of an extreme aspect (a 4096 x 1 strip capped
     * to 2048 gives a height of 0.5) used to yield 0, which `Bitmap.createBitmap` rejects.
     */
    fun capped(width: Int, height: Int, maxDim: Int?): Pair<Int, Int> {
        if (maxDim == null || (width <= maxDim && height <= maxDim)) return width to height
        val aspect = width.toFloat() / height.toFloat()
        return if (aspect > 1f) {
            maxDim to (maxDim / aspect).toInt().coerceAtLeast(1)
        } else {
            (maxDim * aspect).toInt().coerceAtLeast(1) to maxDim
        }
    }

    /**
     * [region]'s rectangle in the pixels of a raster whose top-left sits at ([rasterLeft], [rasterTop])
     * in world space, as `[left, top, right, bottom]`. The crop's fractions are of this rectangle, not of
     * the (floor/ceil padded) raster that covers it.
     */
    fun regionInRaster(region: ExportRect, rasterLeft: Int, rasterTop: Int): FloatArray {
        val l = region.left - rasterLeft
        val t = region.top - rasterTop
        return floatArrayOf(l, t, l + region.width, t + region.height)
    }
}

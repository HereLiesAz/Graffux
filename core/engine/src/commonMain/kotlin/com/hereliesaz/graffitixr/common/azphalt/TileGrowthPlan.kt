package com.hereliesaz.graffitixr.common.azphalt

/**
 * What a stroke window needs from a [SparseRaster] (phase 2 of the sparse tile store).
 *
 * [window] is tile-aligned pixel bounds of [tiles]; [newTiles] are the members of [tiles] not yet
 * stored (the ones a windowed stroke would allocate); [clamped] is true when the visible rect was
 * larger than the per-window budget and was cut down around the anchor.
 */
data class TileGrowthPlan(
    val window: DirtyRegion,
    val tiles: List<TileCoord>,
    val newTiles: List<TileCoord>,
    val clamped: Boolean,
)

/** A world-space pixel position (e.g. the stroke pointer). */
data class PixelPoint(val x: Int, val y: Int)

/**
 * Pure planner replacing `LayerGrowth.coverage`'s squeeze for sparse layers. The dense path must
 * fit the *whole* layer bounding rectangle under one global cap, so a far-apart second stroke
 * squeezes the first. Here the budget is per stroke window ([maxWindow] pixels per axis, default
 * 4096 around the anchor) and there is no global canvas cap: tiles outside the window are simply
 * not touched.
 *
 * Plug-in sketch (phase 3+): the stroke handler passes the visible/dab rect, the pointer as
 * anchor and `raster.nonEmptyTiles()`; it then uploads/allocates only `plan.tiles` to the GPU
 * stroke buffer, paints inside `plan.window`, and writes the result back with `writeRegion`.
 */
object TileGrowthPlanner {
    const val DEFAULT_MAX_WINDOW = 4096

    fun plan(
        visible: DirtyRegion,
        existing: Set<TileCoord>,
        anchor: PixelPoint,
        tileSize: Int = SparseRaster.DEFAULT_TILE_SIZE,
        maxWindow: Int = DEFAULT_MAX_WINDOW,
    ): TileGrowthPlan {
        require(tileSize > 0 && maxWindow > 0) { "tileSize and maxWindow must be positive" }
        if (visible.isEmpty) return TileGrowthPlan(DirtyRegion(0, 0, 0, 0), emptyList(), emptyList(), false)
        val maxTiles = maxOf(maxWindow / tileSize, 1)
        val fx = SparseRasterOps.floorDiv(visible.left, tileSize)
        val lx = SparseRasterOps.floorDiv(visible.right - 1, tileSize)
        val fy = SparseRasterOps.floorDiv(visible.top, tileSize)
        val ly = SparseRasterOps.floorDiv(visible.bottom - 1, tileSize)
        val xs = span(fx, lx, SparseRasterOps.floorDiv(anchor.x, tileSize), maxTiles)
        val ys = span(fy, ly, SparseRasterOps.floorDiv(anchor.y, tileSize), maxTiles)
        val range = TileGrid.TileRange(xs.first, ys.first, xs.last, ys.last)
        val all = range.indices().map { (tx, ty) -> TileCoord(tx, ty) }
        val window = DirtyRegion(
            xs.first * tileSize, ys.first * tileSize, (xs.last + 1) * tileSize, (ys.last + 1) * tileSize,
        )
        val clamped = xs.first != fx || xs.last != lx || ys.first != fy || ys.last != ly
        return TileGrowthPlan(window, all, all.filterNot { it in existing }, clamped)
    }

    /** At most [maxCount] tiles out of `first..last`, centred on [anchor] and kept inside the range. */
    private fun span(first: Int, last: Int, anchor: Int, maxCount: Int): IntRange {
        if (last - first + 1 <= maxCount) return first..last
        val start = (anchor - maxCount / 2).coerceIn(first, last - maxCount + 1)
        return start until start + maxCount
    }
}

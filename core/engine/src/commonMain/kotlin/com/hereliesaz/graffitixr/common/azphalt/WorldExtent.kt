package com.hereliesaz.graffitixr.common.azphalt

/**
 * The world-space rectangle a layer has storage for: `[originX, originX + width) x
 * [originY, originY + height)`. The host-side view of the engine's growable extent
 * (spec/infinite-workspace.md): there is no bounded canvas, only storage that grows to cover what
 * is painted. Local pixel `(0, 0)` sits at world `(originX, originY)`.
 *
 * A fixed-size layer is just `WorldExtent.sized(w, h)`, so callers that never grow keep their
 * behaviour, and [TileGrid]`(w, h, tileSize)` is unchanged.
 */
data class WorldExtent(val originX: Int, val originY: Int, val width: Int, val height: Int) {

    /** The extent as a world-space [DirtyRegion]. */
    val region: DirtyRegion get() = DirtyRegion(originX, originY, originX + width, originY + height)

    /** True when the non-empty world [region] lies wholly inside this extent. */
    fun contains(region: DirtyRegion): Boolean {
        val extent = this.region
        return region.left >= extent.left && region.top >= extent.top &&
            region.right <= extent.right && region.bottom <= extent.bottom
    }

    /**
     * The extent after growing to cover the world [region]. Only the sides [region] crosses move,
     * each outward to a multiple of [step] (a [step] of 1 or less grows exactly to [region]).
     * Unchanged when [region] is empty or already covered. Null when the result would be wider or
     * taller than [maxDimension], or would overflow an Int: the caller then keeps clamping.
     */
    fun grownToCover(region: DirtyRegion, step: Int, maxDimension: Int): WorldExtent? {
        if (region.isEmpty || contains(region)) return this
        val unit = maxOf(step, 1).toLong()
        val current = this.region
        val left = if (region.left < current.left) floorTo(region.left.toLong(), unit) else current.left.toLong()
        val top = if (region.top < current.top) floorTo(region.top.toLong(), unit) else current.top.toLong()
        val right = if (region.right > current.right) ceilTo(region.right.toLong(), unit) else current.right.toLong()
        val bottom = if (region.bottom > current.bottom) {
            ceilTo(region.bottom.toLong(), unit)
        } else {
            current.bottom.toLong()
        }
        val fits = right - left <= maxDimension && bottom - top <= maxDimension &&
            listOf(left, top, right, bottom).all { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }
        return if (fits) {
            WorldExtent(left.toInt(), top.toInt(), (right - left).toInt(), (bottom - top).toInt())
        } else {
            null
        }
    }

    /** A world-space [region] in this extent's local pixel space (`world - origin`). */
    fun toLocal(region: DirtyRegion): DirtyRegion = shift(region, -originX, -originY)

    /** A local-space [region] in world space (`local + origin`). */
    fun toWorld(region: DirtyRegion): DirtyRegion = shift(region, originX, originY)

    /** A [TileGrid] over this extent's local space. */
    fun tileGrid(tileSize: Int): TileGrid = TileGrid(width, height, tileSize)

    private fun shift(region: DirtyRegion, dx: Int, dy: Int): DirtyRegion =
        DirtyRegion(region.left + dx, region.top + dy, region.right + dx, region.bottom + dy)

    companion object {
        /** The extent of a fixed-size layer: origin `(0, 0)`. */
        fun sized(width: Int, height: Int): WorldExtent = WorldExtent(0, 0, width, height)

        private fun floorTo(value: Long, unit: Long): Long = value.floorDiv(unit) * unit

        private fun ceilTo(value: Long, unit: Long): Long = -floorTo(-value, unit)
    }
}

package com.hereliesaz.graffitixr.common.azphalt

/** Tile-key, tile-range and blit helpers shared by [SparseRaster] and its codec. Pure, commonMain. */
internal object SparseRasterOps {
    private const val ALPHA_SHIFT = 24
    private const val KEY_MASK = 0xFFFFFFFFL
    private const val KEY_SHIFT = 32

    /** A window onto an array: `array[(y - originY) * stride + (x - originX)]` is world pixel `(x, y)`. */
    class Plane(val array: IntArray, val stride: Int, val originX: Int, val originY: Int) {
        fun index(x: Int, y: Int): Int = (y - originY) * stride + (x - originX)
    }

    fun tileKey(tx: Int, ty: Int): Long = (tx.toLong() shl KEY_SHIFT) or (ty.toLong() and KEY_MASK)

    fun tileCoordOf(key: Long) = TileCoord((key shr KEY_SHIFT).toInt(), key.toInt())

    /** Floor division, correct for negative [a] (Kotlin's `/` truncates toward zero). */
    fun floorDiv(a: Int, b: Int): Int {
        val q = a / b
        return if (a % b != 0 && (a xor b) < 0) q - 1 else q
    }

    fun plane(tile: IntArray, tileSize: Int, tx: Int, ty: Int) = Plane(tile, tileSize, tx * tileSize, ty * tileSize)

    /** Pixel overlap of [region] with tile `(tx, ty)`. */
    fun overlap(region: DirtyRegion, tileSize: Int, tx: Int, ty: Int): DirtyRegion {
        val l = tx * tileSize
        val t = ty * tileSize
        return DirtyRegion(
            maxOf(region.left, l), maxOf(region.top, t),
            minOf(region.right, l + tileSize), minOf(region.bottom, t + tileSize),
        )
    }

    /** Every `(tx, ty)` whose tile intersects the non-empty [region], row-major. */
    fun tilesTouching(region: DirtyRegion, tileSize: Int): List<TileCoord> {
        val range = TileGrid.TileRange(
            floorDiv(region.left, tileSize), floorDiv(region.top, tileSize),
            floorDiv(region.right - 1, tileSize), floorDiv(region.bottom - 1, tileSize),
        )
        return range.indices().map { (tx, ty) -> TileCoord(tx, ty) }
    }

    fun blit(dst: Plane, src: Plane, part: DirtyRegion) {
        for (y in part.top until part.bottom) {
            val s = src.index(part.left, y)
            src.array.copyInto(dst.array, dst.index(part.left, y), s, s + part.width)
        }
    }

    fun isZero(src: Plane, part: DirtyRegion): Boolean {
        for (y in part.top until part.bottom) {
            val s = src.index(part.left, y)
            for (i in s until s + part.width) if (src.array[i] != 0) return false
        }
        return true
    }

    /** Bounds (right/bottom exclusive, world space) of alpha != 0 pixels in one tile, or null. */
    fun alphaBounds(tile: IntArray, tileSize: Int, originX: Int, originY: Int): DirtyRegion? {
        var l = tileSize
        var t = tileSize
        var r = -1
        var b = -1
        for (i in tile.indices) {
            if (tile[i] ushr ALPHA_SHIFT == 0) continue
            val x = i % tileSize
            val y = i / tileSize
            l = minOf(l, x)
            r = maxOf(r, x)
            t = minOf(t, y)
            b = maxOf(b, y)
        }
        return if (r < 0) null else DirtyRegion(originX + l, originY + t, originX + r + 1, originY + b + 1)
    }
}

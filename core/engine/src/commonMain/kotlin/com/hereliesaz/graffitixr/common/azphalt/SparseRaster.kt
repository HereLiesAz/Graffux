package com.hereliesaz.graffitixr.common.azphalt

/** Tile coordinate in a [SparseRaster]; tile `(tx, ty)` covers `[tx*s, (tx+1)*s) x [ty*s, (ty+1)*s)`. */
data class TileCoord(val tx: Int, val ty: Int)

/**
 * A world-anchored, unbounded, sparse ARGB raster (infinite-workspace "sparse tile store", phase 1).
 *
 * Unlike [TileGrid] (anchored at 0, clamped to a canvas), pixel coordinates here are any `Int`,
 * negative included, and only tiles that hold at least one non-zero pixel are stored. Absent tiles
 * read as transparent (`0`).
 *
 * Invariant (the *empty-tile invariant*): no stored tile is entirely `0`. [writeRegion] and
 * [putTile] drop tiles that become all-zero, so two rasters with the same pixels always hold the
 * same tile set and [equals] is a plain content comparison.
 *
 * Not thread-safe. Pure Kotlin so it can live in commonMain; no Android types.
 */
@Suppress("TooManyFunctions") // one cohesive store API: 10 public operations plus the tile writer
class SparseRaster(val tileSize: Int = DEFAULT_TILE_SIZE) {
    init {
        require(tileSize > 0) { "tileSize must be positive, was $tileSize" }
    }

    private val tiles = HashMap<Long, IntArray>()

    /** Number of stored (non-empty) tiles. */
    val tileCount: Int get() = tiles.size

    /** The tile's pixels (row-major, `tileSize * tileSize`) or null when empty. Read-only: do not mutate. */
    fun getTile(tx: Int, ty: Int): IntArray? = tiles[SparseRasterOps.tileKey(tx, ty)]

    /**
     * Stores a copy of [pixels] as tile `(tx, ty)`; an all-zero tile removes it instead.
     * [pixels] must hold exactly `tileSize * tileSize` entries.
     */
    fun putTile(tx: Int, ty: Int, pixels: IntArray) {
        require(pixels.size == tileSize * tileSize) { "tile must hold ${tileSize * tileSize} pixels" }
        val key = SparseRasterOps.tileKey(tx, ty)
        if (pixels.all { it == 0 }) tiles.remove(key) else tiles[key] = pixels.copyOf()
    }

    /** Every stored tile coordinate. */
    fun nonEmptyTiles(): Set<TileCoord> = tiles.keys.mapTo(HashSet(tiles.size)) { SparseRasterOps.tileCoordOf(it) }

    /**
     * Reads `[left, right) x [top, bottom)` into [out], row-major with stride `right - left`;
     * pixels with no tile read as `0`. [out] must hold at least `width * height` entries.
     */
    fun readRegion(left: Int, top: Int, right: Int, bottom: Int, out: IntArray) {
        val region = DirtyRegion(left, top, right, bottom)
        if (region.isEmpty) return
        require(out.size >= region.width * region.height) { "out too small" }
        out.fill(0, 0, region.width * region.height)
        val dst = SparseRasterOps.Plane(out, region.width, left, top)
        for ((tx, ty) in SparseRasterOps.tilesTouching(region, tileSize)) {
            val tile = tiles[SparseRasterOps.tileKey(tx, ty)] ?: continue
            val part = SparseRasterOps.overlap(region, tileSize, tx, ty)
            SparseRasterOps.blit(dst, SparseRasterOps.plane(tile, tileSize, tx, ty), part)
        }
    }

    /**
     * Writes the `w x h` row-major [src] with its top-left at `(left, top)`. Tiles are allocated
     * lazily (a tile whose source slice is all zero and which is absent is not created) and any
     * tile that ends up all-zero is dropped.
     */
    fun writeRegion(left: Int, top: Int, w: Int, h: Int, src: IntArray) {
        if (w <= 0 || h <= 0) return
        require(src.size >= w * h) { "src too small" }
        val region = DirtyRegion(left, top, left + w, top + h)
        val srcPlane = SparseRasterOps.Plane(src, w, left, top)
        for ((tx, ty) in SparseRasterOps.tilesTouching(region, tileSize)) {
            writeTile(srcPlane, tx, ty, SparseRasterOps.overlap(region, tileSize, tx, ty))
        }
    }

    /**
     * Tight bounds (right/bottom exclusive) of pixels with alpha != 0, or null when there are none.
     * Same semantics as the dense `ContentBounds.of(bitmap)`; cost is O(pixels in stored tiles).
     */
    fun contentBounds(): DirtyRegion? {
        var acc: DirtyRegion? = null
        for ((key, tile) in tiles) {
            val c = SparseRasterOps.tileCoordOf(key)
            val b = SparseRasterOps.alphaBounds(tile, tileSize, c.tx * tileSize, c.ty * tileSize) ?: continue
            acc = acc?.union(b) ?: b
        }
        return acc
    }

    /** Deep copy. */
    fun copy(): SparseRaster = SparseRaster(tileSize).also { c ->
        tiles.forEach { (k, v) -> c.tiles[k] = v.copyOf() }
    }

    /** Dense row-major copy of [region] (transparent where no tile). */
    fun toDense(region: DirtyRegion): IntArray {
        val out = IntArray(maxOf(region.width, 0) * maxOf(region.height, 0))
        readRegion(region.left, region.top, region.right, region.bottom, out)
        return out
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SparseRaster || other.tileSize != tileSize || other.tiles.size != tiles.size) return false
        return tiles.all { (k, v) -> other.tiles[k]?.contentEquals(v) == true }
    }

    override fun hashCode(): Int {
        var h = tileSize
        for ((k, v) in tiles) h += k.hashCode() xor v.contentHashCode() // order-independent sum
        return h
    }

    private fun writeTile(src: SparseRasterOps.Plane, tx: Int, ty: Int, part: DirtyRegion) {
        val key = SparseRasterOps.tileKey(tx, ty)
        var tile = tiles[key]
        if (tile == null) {
            if (SparseRasterOps.isZero(src, part)) return
            tile = IntArray(tileSize * tileSize)
            tiles[key] = tile
        }
        SparseRasterOps.blit(SparseRasterOps.plane(tile, tileSize, tx, ty), src, part)
        if (tile.all { it == 0 }) tiles.remove(key)
    }

    companion object {
        const val DEFAULT_TILE_SIZE = 64

        /**
         * Legacy bridge: slices a dense `width x height` ARGB buffer placed at `(originX, originY)`
         * into a default-tile-size raster. For another tile size build `SparseRaster(size)` and
         * call [writeRegion].
         */
        fun fromDense(width: Int, height: Int, pixels: IntArray, originX: Int = 0, originY: Int = 0): SparseRaster =
            SparseRaster().also { it.writeRegion(originX, originY, width, height, pixels) }
    }
}

package com.hereliesaz.graffitixr.common.azphalt

/**
 * Byte container for the non-empty tiles of a [SparseRaster] (phase 1 of the sparse tile store;
 * nothing persists with it yet). All integers are little-endian 32-bit:
 *
 * ~~~
 * version(1) tileSize tileCount  then tileCount x ( tx ty pixels[tileSize*tileSize] )
 * ~~~
 *
 * Tiles are written sorted by `(ty, tx)` so equal rasters encode to identical bytes. Empty tiles
 * are never stored (see the empty-tile invariant), so no run-length of zero tiles is needed.
 */
object SparseRasterCodec {
    const val VERSION = 1
    private const val INT_BYTES = 4
    private const val HEADER_INTS = 3
    private const val BYTE_MASK = 0xFF
    private const val BITS_PER_BYTE = 8

    fun encode(raster: SparseRaster): ByteArray {
        val coords = raster.nonEmptyTiles().sortedWith(compareBy({ it.ty }, { it.tx }))
        val tilePixels = raster.tileSize * raster.tileSize
        val out = ByteArray(INT_BYTES * (HEADER_INTS + coords.size * (2 + tilePixels)))
        var pos = writeInt(out, 0, VERSION)
        pos = writeInt(out, pos, raster.tileSize)
        pos = writeInt(out, pos, coords.size)
        for (c in coords) {
            pos = writeInt(out, pos, c.tx)
            pos = writeInt(out, pos, c.ty)
            for (p in checkNotNull(raster.getTile(c.tx, c.ty))) pos = writeInt(out, pos, p)
        }
        return out
    }

    /** @throws IllegalArgumentException on an unknown version, bad sizes or a truncated/overlong buffer. */
    fun decode(bytes: ByteArray): SparseRaster {
        require(bytes.size >= INT_BYTES * HEADER_INTS) { "truncated header" }
        require(readInt(bytes, 0) == VERSION) { "unsupported tile container version ${readInt(bytes, 0)}" }
        val tileSize = readInt(bytes, INT_BYTES)
        val count = readInt(bytes, 2 * INT_BYTES)
        require(tileSize > 0 && count >= 0) { "bad header" }
        val tileInts = tileSize.toLong() * tileSize
        val expected = INT_BYTES * (HEADER_INTS + count * (2 + tileInts))
        require(expected == bytes.size.toLong()) { "size mismatch: expected $expected, was ${bytes.size}" }
        val raster = SparseRaster(tileSize)
        var pos = INT_BYTES * HEADER_INTS
        repeat(count) {
            val tx = readInt(bytes, pos)
            val ty = readInt(bytes, pos + INT_BYTES)
            pos += 2 * INT_BYTES
            val pixels = IntArray(tileSize * tileSize) { i -> readInt(bytes, pos + i * INT_BYTES) }
            pos += pixels.size * INT_BYTES
            raster.putTile(tx, ty, pixels)
        }
        return raster
    }

    private fun writeInt(out: ByteArray, pos: Int, v: Int): Int {
        for (i in 0 until INT_BYTES) out[pos + i] = ((v ushr (i * BITS_PER_BYTE)) and BYTE_MASK).toByte()
        return pos + INT_BYTES
    }

    private fun readInt(b: ByteArray, pos: Int): Int {
        var v = 0
        for (i in 0 until INT_BYTES) v = v or ((b[pos + i].toInt() and BYTE_MASK) shl (i * BITS_PER_BYTE))
        return v
    }
}

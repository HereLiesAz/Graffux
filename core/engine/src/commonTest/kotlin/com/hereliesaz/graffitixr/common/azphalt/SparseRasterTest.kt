package com.hereliesaz.graffitixr.common.azphalt

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SparseRasterTest {

    /** Dense oracle over `[ORIGIN, ORIGIN+SIZE)^2`, so negative coordinates are exercised. */
    private class Oracle(val size: Int, val origin: Int) {
        val px = IntArray(size * size)
        fun write(left: Int, top: Int, w: Int, h: Int, src: IntArray) {
            for (y in 0 until h) {
                for (x in 0 until w) px[(top - origin + y) * size + (left - origin + x)] = src[y * w + x]
            }
        }
    }

    private fun randomPatch(rnd: Random, w: Int, h: Int): IntArray =
        IntArray(w * h) { if (rnd.nextInt(3) == 0) 0 else rnd.nextInt() }

    @Test
    fun `randomized writes match a dense oracle at negative and positive coordinates`() {
        for (tileSize in intArrayOf(4, 16, 64)) {
            val rnd = Random(7 + tileSize)
            val raster = SparseRaster(tileSize)
            val oracle = Oracle(SIZE, ORIGIN)
            repeat(200) {
                val w = rnd.nextInt(1, 40)
                val h = rnd.nextInt(1, 40)
                val left = ORIGIN + rnd.nextInt(SIZE - w)
                val top = ORIGIN + rnd.nextInt(SIZE - h)
                val patch = randomPatch(rnd, w, h)
                raster.writeRegion(left, top, w, h, patch)
                oracle.write(left, top, w, h, patch)
            }
            val out = IntArray(SIZE * SIZE)
            raster.readRegion(ORIGIN, ORIGIN, ORIGIN + SIZE, ORIGIN + SIZE, out)
            assertContentEquals(oracle.px, out, "tileSize=$tileSize")
            assertContentEquals(oracle.px, raster.toDense(DirtyRegion(ORIGIN, ORIGIN, ORIGIN + SIZE, ORIGIN + SIZE)))
        }
    }

    @Test
    fun `random sub-region reads match the oracle`() {
        val rnd = Random(11)
        val raster = SparseRaster(16)
        val oracle = Oracle(SIZE, ORIGIN)
        repeat(60) {
            val patch = randomPatch(rnd, 30, 30)
            val left = ORIGIN + rnd.nextInt(SIZE - 30)
            val top = ORIGIN + rnd.nextInt(SIZE - 30)
            raster.writeRegion(left, top, 30, 30, patch)
            oracle.write(left, top, 30, 30, patch)
        }
        repeat(50) {
            val w = rnd.nextInt(1, 50)
            val h = rnd.nextInt(1, 50)
            val l = ORIGIN + rnd.nextInt(SIZE - w)
            val t = ORIGIN + rnd.nextInt(SIZE - h)
            val got = IntArray(w * h)
            raster.readRegion(l, t, l + w, t + h, got)
            val want = IntArray(w * h) { oracle.px[(t - ORIGIN + it / w) * SIZE + (l - ORIGIN + it % w)] }
            assertContentEquals(want, got)
        }
    }

    @Test
    fun `negative coordinates land in negative tiles`() {
        val raster = SparseRaster(8)
        raster.writeRegion(-1, -1, 1, 1, intArrayOf(0xFF112233.toInt()))
        assertEquals(setOf(TileCoord(-1, -1)), raster.nonEmptyTiles())
        assertEquals(0xFF112233.toInt(), assertNotNull(raster.getTile(-1, -1))[63])
    }

    @Test
    fun `tiles that become fully transparent are dropped`() {
        val raster = SparseRaster(8)
        raster.writeRegion(3, 3, 2, 2, IntArray(4) { 0xFFFFFFFF.toInt() })
        assertEquals(1, raster.tileCount)
        raster.writeRegion(3, 3, 2, 2, IntArray(4))
        assertEquals(0, raster.tileCount)
        assertNull(raster.getTile(0, 0))
        assertNull(raster.contentBounds())
    }

    @Test
    fun `writing zeros to absent tiles allocates nothing and putTile of zeros removes`() {
        val raster = SparseRaster(8)
        raster.writeRegion(-100, -100, 50, 50, IntArray(2500))
        assertEquals(0, raster.tileCount)
        raster.putTile(2, 2, IntArray(64) { 1 })
        assertEquals(1, raster.tileCount)
        raster.putTile(2, 2, IntArray(64))
        assertEquals(0, raster.tileCount)
        assertFailsWith<IllegalArgumentException> { raster.putTile(0, 0, IntArray(3)) }
    }

    @Test
    fun `far apart paint stays at most four tiles`() {
        val raster = SparseRaster(64)
        // Opaque white: contentBounds counts alpha, and a bare 1 has none.
        raster.writeRegion(0, 0, 2, 2, IntArray(4) { -1 })
        raster.writeRegion(100_000, -100_000, 2, 2, IntArray(4) { -1 })
        assertTrue(raster.tileCount <= 4, "tileCount=${raster.tileCount}")
        assertEquals(DirtyRegion(0, -100_000, 100_002, 2), raster.contentBounds())
    }

    @Test
    fun `contentBounds equals a naive scan on alpha`() {
        val rnd = Random(3)
        val raster = SparseRaster(16)
        val oracle = Oracle(SIZE, ORIGIN)
        repeat(8) {
            val patch = IntArray(25) { if (rnd.nextInt(4) == 0) rnd.nextInt() else 0 }
            val left = ORIGIN + rnd.nextInt(SIZE - 5)
            val top = ORIGIN + rnd.nextInt(SIZE - 5)
            raster.writeRegion(left, top, 5, 5, patch)
            oracle.write(left, top, 5, 5, patch)
        }
        var l = Int.MAX_VALUE
        var t = Int.MAX_VALUE
        var r = Int.MIN_VALUE
        var b = Int.MIN_VALUE
        for (i in oracle.px.indices) {
            if (oracle.px[i] ushr 24 == 0) continue
            val x = ORIGIN + i % SIZE
            val y = ORIGIN + i / SIZE
            l = minOf(l, x); r = maxOf(r, x + 1); t = minOf(t, y); b = maxOf(b, y + 1)
        }
        val want = if (r == Int.MIN_VALUE) null else DirtyRegion(l, t, r, b)
        assertEquals(want, raster.contentBounds())
    }

    @Test
    fun `pixels with zero alpha but colour do not count for bounds`() {
        val raster = SparseRaster(8)
        raster.writeRegion(5, 5, 1, 1, intArrayOf(0x00FF0000))
        assertEquals(1, raster.tileCount)
        assertNull(raster.contentBounds())
    }

    @Test
    fun `fromDense and toDense round trip with an origin`() {
        val rnd = Random(5)
        val dense = randomPatch(rnd, 150, 90)
        val raster = SparseRaster.fromDense(150, 90, dense, originX = -70, originY = -33)
        assertContentEquals(dense, raster.toDense(DirtyRegion(-70, -33, 80, 57)))
    }

    @Test
    fun `copy is deep and equality is by content`() {
        val a = SparseRaster(8)
        a.writeRegion(-9, 4, 3, 3, IntArray(9) { it + 1 })
        val b = a.copy()
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        b.writeRegion(-9, 4, 1, 1, intArrayOf(99))
        assertFalse(a == b)
        assertEquals(1, assertNotNull(a.getTile(-2, 0))[4 * 8 + 7])
        assertFalse(SparseRaster(8) == SparseRaster(16))
    }

    @Test
    fun `codec round trips and is deterministic`() {
        val rnd = Random(9)
        val raster = SparseRaster(8)
        repeat(30) {
            raster.writeRegion(rnd.nextInt(-200, 200), rnd.nextInt(-200, 200), 6, 6, randomPatch(rnd, 6, 6))
        }
        val bytes = SparseRasterCodec.encode(raster)
        assertEquals(raster, SparseRasterCodec.decode(bytes))
        assertContentEquals(bytes, SparseRasterCodec.encode(raster.copy()))
        assertEquals(raster.tileCount, SparseRasterCodec.decode(bytes).tileCount)
    }

    @Test
    fun `codec handles empty rasters and rejects bad input`() {
        val empty = SparseRasterCodec.encode(SparseRaster(8))
        assertEquals(12, empty.size)
        assertEquals(SparseRaster(8), SparseRasterCodec.decode(empty))
        assertFailsWith<IllegalArgumentException> { SparseRasterCodec.decode(ByteArray(3)) }
        assertFailsWith<IllegalArgumentException> { SparseRasterCodec.decode(empty.copyOf(13)) }
        val badVersion = empty.copyOf().also { it[0] = 9 }
        assertFailsWith<IllegalArgumentException> { SparseRasterCodec.decode(badVersion) }
    }

    private companion object {
        const val ORIGIN = -150
        const val SIZE = 300
    }
}

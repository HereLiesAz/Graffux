package com.hereliesaz.graffitixr.feature.editor

import android.graphics.Bitmap
import com.hereliesaz.graffitixr.common.azphalt.PaintMedium
import io.mockk.mockk
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialGrowthTest {

    /** The obvious per-pixel oracle for a shift. */
    private fun naive(old: FloatArray, s: GrowthShift): FloatArray {
        val out = FloatArray(s.newWidth * s.newHeight)
        for (y in 0 until s.newHeight) for (x in 0 until s.newWidth) {
            val ox = x - s.dx
            val oy = y - s.dy
            if (ox in 0 until s.oldWidth && oy in 0 until s.oldHeight) {
                out[y * s.newWidth + x] = old[oy * s.oldWidth + ox]
            }
        }
        return out
    }

    private fun ramp(n: Int) = FloatArray(n) { (it + 1) / (n + 1f) }

    @Test
    fun `shiftFloats matches the naive oracle`() {
        val s = GrowthShift(5, 3, 12, 9, 4, 5)
        val old = ramp(15)
        assertArrayEquals(naive(old, s), MaterialGrowth.shiftFloats(old, s), 0f)
    }

    @Test
    fun `shiftFloats margin is zero and an identity shift copies`() {
        val s = GrowthShift(4, 4, 8, 8, 2, 2)
        val out = MaterialGrowth.shiftFloats(FloatArray(16) { 1f }, s)
        assertEquals(16f, out.sum(), 0f)
        assertEquals(0f, out[0], 0f)
        val same = GrowthShift(4, 4, 4, 4, 0, 0)
        val old = ramp(16)
        val copy = MaterialGrowth.shiftFloats(old, same)
        assertArrayEquals(old, copy, 0f)
        assertFalse(old === copy)
    }

    @Test
    fun `shiftInts matches the float oracle and leaves a transparent margin`() {
        val s = GrowthShift(3, 2, 7, 6, 1, 3)
        val old = IntArray(6) { 0xFF000000.toInt() or (it + 1) }
        val out = MaterialGrowth.shiftInts(old, s)
        for (y in 0 until 6) for (x in 0 until 7) {
            val ox = x - 1
            val oy = y - 3
            val expected = if (ox in 0 until 3 && oy in 0 until 2) old[oy * 3 + ox] else 0
            assertEquals(expected, out[y * 7 + x])
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a shift that leaves the new bitmap is rejected`() {
        GrowthShift(4, 4, 6, 6, 3, 0)
    }

    @Test
    fun `wetness moves with the pixels keeps its clock and leaves the margin dry`() {
        val state = WetnessReplayState.empty(4, 4, tileSize = 2)
        state.field.addWetness(1, 2, 0.5f)
        state.markThrough(900L)
        val s = GrowthShift(4, 4, 8, 12, 2, 6)
        val grown = MaterialGrowth.wetness(state, s)
        assertEquals(8, grown.field.width)
        assertEquals(12, grown.field.height)
        assertEquals(2, grown.field.tileSize)
        assertEquals(900L, grown.lastUptimeMillis)
        assertEquals(0.5f, grown.field.wetnessAt(3, 8), 0f)
        assertEquals(0.5f, grown.snapshot().sum(), 1e-6f)
        assertFalse(grown.field.isIdle)
    }

    @Test
    fun `a dry wetness field stays idle after growth`() {
        val grown = MaterialGrowth.wetness(WetnessReplayState.empty(4, 4), GrowthShift(4, 4, 6, 6, 1, 1))
        assertTrue(grown.field.isIdle)
    }

    private fun tile(tx: Int, ty: Int, weight: Float, viscosity: Float) =
        ImpastoMaterialReplayState.TileMediumSnapshot(tx, ty, weight, PaintMedium(viscosity = viscosity))

    @Test
    fun `impasto raw colour shifts and tiles move whole when the shift is tile aligned`() {
        val raw = IntArray(16) { 0xFF112233.toInt() }
        val state = ImpastoMaterialReplayState.fromRaw(
            4, 4, raw, tileSize = 2, tileMedia = listOf(tile(1, 0, 2f, 0.4f), tile(0, 1, 3f, 0.8f)),
        )
        val s = GrowthShift(4, 4, 12, 8, 4, 2)
        val grown = MaterialGrowth.impasto(state, s)
        assertEquals(12, grown.width)
        assertEquals(8, grown.height)
        assertArrayEquals(MaterialGrowth.shiftInts(raw, s), grown.rawColor)
        assertEquals(0, grown.rawColor[0])
        val snaps = grown.tileSnapshots().associateBy { it.tx to it.ty }
        assertEquals(setOf(3 to 1, 2 to 2), snaps.keys)
        assertEquals(2f, snaps.getValue(3 to 1).weight, 0f)
        assertEquals(0.8f, snaps.getValue(2 to 2).medium.viscosity, 1e-6f)
        assertEquals(0.4f, grown.mediumAt(6, 2, PaintMedium()).viscosity, 1e-6f)
    }

    @Test
    fun `every old pixel keeps a medium when the shift is not tile aligned`() {
        val tiles = listOf(tile(0, 0, 1f, 0.1f), tile(1, 0, 5f, 0.9f))
        val state = ImpastoMaterialReplayState.fromRaw(8, 4, IntArray(32), tileSize = 4, tileMedia = tiles)
        val s = GrowthShift(8, 4, 16, 12, 3, 5)
        val grown = MaterialGrowth.impasto(state, s)
        val fallback = PaintMedium(viscosity = 0.55f)
        for (y in 0 until 4) for (x in 0 until 8) {
            val old = state.mediumAt(x, y, fallback)
            // The pixel's grown tile may blend in the heavier neighbour, but is never unowned.
            val now = grown.mediumAt(x + 3, y + 5, fallback)
            assertTrue("pixel ($x,$y)", now.viscosity != 0.55f || old.viscosity == 0.55f)
        }
        // A tile over pure margin has no medium.
        assertEquals(0.55f, grown.mediumAt(0, 0, fallback).viscosity, 1e-6f)
    }

    @Test
    fun `remapTiles picks the heaviest overlapping source tile`() {
        val tiles = listOf(tile(0, 0, 1f, 0.1f), tile(1, 0, 5f, 0.9f))
        val s = GrowthShift(8, 4, 16, 8, 2, 0)
        val out = MaterialGrowth.remapTiles(tiles, 4, s).associateBy { it.tx to it.ty }
        // New tile 0 covers new x 0..3 = old x -2..1: only old tile 0. New tile 1 = old x 2..5: tiles 0 and 1.
        assertEquals(1f, out.getValue(0 to 0).weight, 0f)
        assertEquals(5f, out.getValue(1 to 0).weight, 0f)
        assertNull(out[3 to 0])
        assertNotNull(out[2 to 0])
    }

    @Test
    fun `resize regrows every part and drops stale ones`() {
        val wet = WetnessReplayState.empty(4, 4, tileSize = 2).also { it.field.addWetness(0, 0, 0.3f) }
        val stale = WetnessReplayState.empty(2, 2, tileSize = 2)
        val imp = ImpastoMaterialReplayState.fromRaw(4, 4, IntArray(16) { 7 }, tileSize = 2)
        val state = LayerStore.MaterialState(FloatArray(16) { 1f }, wet, stale, imp, null)
        val out = MaterialGrowth.resize(state, GrowthShift(4, 4, 8, 8, 2, 2))!!
        assertEquals(64, out.heightBase!!.size)
        assertEquals(8, out.wetnessBase!!.field.width)
        assertNull(out.liveWetness)
        assertEquals(64, out.impastoBase!!.rawColor.size)
        assertNull(out.liveImpasto)
        assertEquals(16f, out.heightBase!!.sum(), 0f)
    }

    @Test
    fun `putGrownBase swaps base and material together and clears absent parts`() {
        val store = LayerStore()
        val oldBase = mockk<Bitmap>(relaxed = true)
        store.putBase("a", oldBase)
        store.putHeightBase("a", FloatArray(16))
        store.putWetnessBase("a", WetnessReplayState.empty(4, 4))
        store.putLiveWetness("a", WetnessReplayState.empty(4, 4))
        val newBase = mockk<Bitmap>(relaxed = true)
        val grown = MaterialGrowth.resize(store.materialState("a"), GrowthShift(4, 4, 8, 8, 0, 0))!!
        store.putGrownBase("a", newBase, grown)
        assertTrue(store.base("a") === newBase)
        assertEquals(64, store.heightBaseCopyOrNull("a")!!.size)
        assertEquals(8, store.wetnessBaseCopy("a", 8, 8).field.width)
        assertTrue(store.hasWetnessBase("a"))
        assertFalse(store.hasImpastoMaterialState("a"))
        store.putGrownBase("a", newBase, LayerStore.MaterialState(null, null, null, null, null))
        assertNull(store.heightBaseCopyOrNull("a"))
        assertFalse(store.hasWetnessState("a"))
    }
}

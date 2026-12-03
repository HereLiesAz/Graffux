package com.hereliesaz.graffitixr.common.azphalt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldExtentTest {

    private val extent = WorldExtent.sized(width = 100, height = 80)

    @Test
    fun `covered or empty regions leave the extent alone`() {
        assertEquals(extent, extent.grownToCover(DirtyRegion(10, 10, 30, 30), STEP, CAP))
        assertEquals(extent, extent.grownToCover(DirtyRegion(0, 0, 100, 80), STEP, CAP))
        assertEquals(extent, extent.grownToCover(DirtyRegion(500, 500, 500, 600), STEP, CAP))
    }

    @Test
    fun `growing right and down keeps the origin and rounds to the step`() {
        val grown = extent.grownToCover(DirtyRegion(90, 70, 120, 100), STEP, CAP)

        assertEquals(WorldExtent(0, 0, 128, 128), grown)
    }

    @Test
    fun `growing left and up moves the origin by whole steps and keeps old pixels covered`() {
        val painted = DirtyRegion(-5, -70, 5, -60)
        val grown = extent.grownToCover(painted, STEP, CAP)

        assertEquals(WorldExtent(-64, -128, 164, 208), grown)
        assertTrue(grown!!.contains(painted))
        assertTrue(grown.contains(extent.region))
    }

    @Test
    fun `a step of one or less grows exactly to the region`() {
        val grown = WorldExtent.sized(10, 10).grownToCover(DirtyRegion(-3, 4, 17, 6), 0, CAP)

        assertEquals(WorldExtent(-3, 0, 20, 10), grown)
    }

    @Test
    fun `the cap and Int overflow refuse growth`() {
        assertNull(extent.grownToCover(DirtyRegion(0, 0, 5000, 10), STEP, 4096))
        assertNull(extent.grownToCover(DirtyRegion(Int.MAX_VALUE - 10, 0, Int.MAX_VALUE, 10), STEP, Int.MAX_VALUE))
    }

    @Test
    fun `local and world round trip`() {
        val grown = WorldExtent(-64, 32, 10, 10)
        val world = DirtyRegion(-60, 40, -56, 44)

        assertEquals(DirtyRegion(4, 8, 8, 12), grown.toLocal(world))
        assertEquals(world, grown.toWorld(grown.toLocal(world)))
    }

    @Test
    fun `a fixed size extent builds the same tile grid as before`() {
        assertEquals(TileGrid(100, 80, TILE), extent.tileGrid(TILE))
        assertFalse(extent.contains(DirtyRegion(-1, 0, 5, 5)))
    }

    private companion object {
        const val STEP = 64
        const val CAP = 1 shl 16
        const val TILE = 32
    }
}

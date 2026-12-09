package com.hereliesaz.graffitixr.common.azphalt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TileGrowthPlannerTest {

    @Test
    fun `small window lists its tiles and reports only the missing ones as new`() {
        val existing = setOf(TileCoord(0, 0))
        val plan = TileGrowthPlanner.plan(DirtyRegion(10, 10, 100, 60), existing, PixelPoint(50, 50), tileSize = 64)
        assertEquals(listOf(TileCoord(0, 0), TileCoord(1, 0)), plan.tiles)
        assertEquals(listOf(TileCoord(1, 0)), plan.newTiles)
        assertEquals(DirtyRegion(0, 0, 128, 64), plan.window)
        assertFalse(plan.clamped)
    }

    @Test
    fun `negative regions use floor division`() {
        val plan = TileGrowthPlanner.plan(DirtyRegion(-65, -1, -63, 1), emptySet(), PixelPoint(0, 0), tileSize = 64)
        assertEquals(4, plan.tiles.size)
        assertEquals(DirtyRegion(-128, -64, 0, 64), plan.window)
    }

    @Test
    fun `a huge visible rect is bounded by the window budget around the anchor`() {
        val plan = TileGrowthPlanner.plan(
            DirtyRegion(-1_000_000, -1_000_000, 1_000_000, 1_000_000), emptySet(), PixelPoint(300, -200),
        )
        assertTrue(plan.clamped)
        assertTrue(plan.window.width <= TileGrowthPlanner.DEFAULT_MAX_WINDOW)
        assertTrue(plan.window.height <= TileGrowthPlanner.DEFAULT_MAX_WINDOW)
        assertEquals(64 * 64, plan.tiles.size)
        assertTrue(300 in plan.window.left until plan.window.right)
        assertTrue(-200 in plan.window.top until plan.window.bottom)
    }

    @Test
    fun `anchor outside the visible rect still yields a window inside it`() {
        val visible = DirtyRegion(0, 0, 100_000, 64)
        val plan = TileGrowthPlanner.plan(visible, emptySet(), PixelPoint(-500_000, 0), tileSize = 64, maxWindow = 640)
        assertEquals(10, plan.tiles.size)
        assertEquals(0, plan.window.left)
    }

    @Test
    fun `empty visible rect plans nothing`() {
        val plan = TileGrowthPlanner.plan(DirtyRegion(5, 5, 5, 9), emptySet(), PixelPoint(0, 0))
        assertTrue(plan.tiles.isEmpty() && plan.newTiles.isEmpty() && !plan.clamped)
    }
}

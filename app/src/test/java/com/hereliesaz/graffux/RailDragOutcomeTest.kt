package com.hereliesaz.graffux

import org.junit.Assert.assertEquals
import org.junit.Test

/** What a finished layer-tile drag does (LayersRail), and where a tile's centre is measured. */
class RailDragOutcomeTest {
    @Test
    fun `a cancelled drag does nothing, over the trash or not`() {
        assertEquals(RailDragOutcome.NOTHING, railDragOutcome(completed = false, trashed = true, moved = true))
        assertEquals(RailDragOutcome.NOTHING, railDragOutcome(completed = false, trashed = false, moved = true))
        assertEquals(RailDragOutcome.NOTHING, railDragOutcome(completed = false, trashed = false, moved = false))
    }

    @Test
    fun `a finished drag deletes over the trash, relocates when moved, else opens the menu`() {
        assertEquals(RailDragOutcome.DELETE, railDragOutcome(completed = true, trashed = true, moved = true))
        assertEquals(RailDragOutcome.RELOCATE, railDragOutcome(completed = true, trashed = false, moved = true))
        assertEquals(RailDragOutcome.MENU, railDragOutcome(completed = true, trashed = false, moved = false))
    }

    @Test
    fun `a tile scrolled above the viewport keeps its real centre, not zero`() {
        assertEquals(-60f, railCenterY(top = -100f, height = 80))
    }
}

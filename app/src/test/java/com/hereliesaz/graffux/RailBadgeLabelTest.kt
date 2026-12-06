package com.hereliesaz.graffux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The badge reads the number up to MAX_COUNT (99), and `99+` only above it (Tokens.kt KDoc agrees). */
class RailBadgeLabelTest {
    @Test fun labels() {
        assertNull(railBadgeLabel(0))
        assertEquals("99", railBadgeLabel(99))
        assertEquals("99+", railBadgeLabel(100))
    }
}

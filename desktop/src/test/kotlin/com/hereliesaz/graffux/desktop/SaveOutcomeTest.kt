package com.hereliesaz.graffux.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SaveOutcomeTest {

    @Test
    fun `two identical failures are distinct outcomes so the toast shows both`() {
        val first = SaveOutcome.failed("No space left on device")
        val second = SaveOutcome.failed("No space left on device")

        assertEquals(first.text, second.text)
        // Compose state and remember() keys compare with equals(): equal outcomes would leave the
        // second failure invisible.
        assertNotEquals(first, second)
    }

    @Test
    fun `text names the failure or the path`() {
        assertEquals("Save failed: disk full", SaveOutcome.failed("disk full").text)
        assertEquals("Saved to /tmp/a.png", SaveOutcome.saved("/tmp/a.png").text)
        assertNull(SaveOutcome.saved(null).text)
    }
}

package com.hereliesaz.graffux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression: the overflow eviction must not drop a message that waits for OK before transient notices. */
class MessageEvictionTest {
    @Test
    fun warningSurvivesNoticeOverflow() {
        val c = MessageController()
        c.show(MessageKind.WARNING, message = "save failed")
        c.show(message = "a"); c.show(message = "b"); c.show(message = "c")
        assertEquals(3, c.messages.size)
        assertTrue(c.messages.any { it.text == "save failed" })
        assertTrue(c.messages.none { it.text == "a" })
    }

    @Test
    fun allImportantEvictsOldest() {
        val c = MessageController()
        listOf("w1", "w2", "w3", "w4").forEach { c.show(MessageKind.WARNING, message = it) }
        assertEquals(listOf("w2", "w3", "w4"), c.messages.map { it.text })
    }
}

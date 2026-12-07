package com.hereliesaz.graffitixr.common.util

import org.junit.Assert.assertEquals
import org.junit.Test

class CurveTrailTest {
    @Test fun `since returns only the layer's curves recorded after begin`() {
        val t = CurveTrail<String>()
        t.record("a", "old")
        t.begin()
        t.record("a", "one")
        t.record("b", "other")
        t.record("a", "two")
        assertEquals(listOf("one", "two"), t.since("a"))
        assertEquals(listOf("other"), t.since("b"))
    }

    @Test fun `a new begin starts over`() {
        val t = CurveTrail<String>()
        t.begin()
        t.record("a", "x")
        t.begin()
        assertEquals(emptyList<String>(), t.since("a"))
    }

    @Test fun `the oldest curves fall off past the capacity`() {
        val t = CurveTrail<Int>(capacity = 3)
        t.begin()
        for (i in 1..5) t.record("a", i)
        assertEquals(listOf(3, 4, 5), t.since("a"))
    }

    @Test fun `forget removes by identity`() {
        val t = CurveTrail<StringBuilder>()
        val a = StringBuilder("same")
        val b = StringBuilder("same")
        t.begin()
        t.record("l", a)
        t.record("l", b)
        t.forget(a)
        assertEquals(1, t.since("l").size)
        assertEquals(true, t.since("l")[0] === b)
    }

    @Test fun `clear empties the trail`() {
        val t = CurveTrail<Int>()
        t.record("a", 1)
        t.clear()
        t.record("a", 2)
        assertEquals(listOf(2), t.since("a"))
    }
}

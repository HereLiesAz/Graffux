package com.hereliesaz.graffux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Regression: a pasted "NaN" must not reach the layer model (NaN.roundToInt() throws on the next composition). */
class DesignNumberParseTest {
    @Test fun rejectsNonFinite() {
        listOf("NaN", "Infinity", "-Infinity", "abc", "").forEach { assertNull(it, parseDesignNumber(it)) }
    }

    @Test fun parsesNumbers() {
        assertEquals(1.5f, parseDesignNumber(" 1,5 ")!!, 0f)
        assertEquals(-3f, parseDesignNumber("-3")!!, 0f)
    }
}

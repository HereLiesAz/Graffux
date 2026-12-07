package com.hereliesaz.graffitixr.data.figma

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FigmaTokenRejectionTest {
    @Test
    fun `only a token refusal signs the person out`() {
        assertTrue(isTokenRejection("""{"status":403,"err":"Invalid token"}"""))
        assertFalse(isTokenRejection("""{"status":403,"err":"Forbidden"}"""))
        assertFalse(isTokenRejection(""))
    }
}

package com.hereliesaz.graffitixr.feature.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrushAssetIdTest {
    @Test fun `a well-formed id splits into extension and asset index`() =
        assertEquals("ext.a" to 2, parseBrushAssetId("ext.a::2"))

    @Test fun `only the last separator splits`() =
        assertEquals("a::b" to 0, parseBrushAssetId("a::b::0"))

    @Test fun `a malformed id is not found rather than asset 0`() {
        assertNull(parseBrushAssetId("ext.a"))
        assertNull(parseBrushAssetId("ext.a::x"))
        assertNull(parseBrushAssetId("ext.a::-1"))
        assertNull(parseBrushAssetId("::1"))
    }
}

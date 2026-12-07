package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.Layer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A menu or editor opened for a layer closes when the layer is gone (MainActivity's stale-id sweep). */
class StaleLayerRefTest {
    private val layers = listOf(Layer(id = "a", name = "a"), Layer(id = "b", name = "b"))

    @Test
    fun `a layer that is still there keeps its reference`() {
        assertEquals("a", staleLayerRef("a", layers))
    }

    @Test
    fun `a layer that vanished, or no reference at all, reads null`() {
        assertNull(staleLayerRef("gone", layers))
        assertNull(staleLayerRef(null, layers))
        assertNull(staleLayerRef("a", emptyList()))
    }
}

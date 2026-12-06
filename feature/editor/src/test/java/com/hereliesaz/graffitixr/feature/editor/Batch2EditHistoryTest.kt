package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.unit.IntSize
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tier B batch 2: the layers a tentative push set aside are still referenced by history. */
class Batch2EditHistoryTest {
    private fun dot() = StrokeCommand(
        path = emptyList(),
        canvasSize = IntSize(1, 1),
        tool = Tool.BRUSH,
        brushSize = 1f,
        brushColor = 0,
        intensity = 1f,
    )

    @Test
    fun `referencedLayerIds keeps the layers of a redo entry a tentative push set aside`() {
        val h = EditHistory()
        h.pushProperty(listOf(Layer(id = "gone-from-ui", name = "x")))
        h.popUndo { it } // the entry is now redoable
        assertTrue("gone-from-ui" in h.referencedLayerIds())

        val tentative = dot()
        h.pushDraw("d", tentative, nowMs = 0, tentative = true)
        assertEquals("the push set the redo entry aside", 0, h.redoCount)
        // Without this the layer cache sweep would evict the layer a cancelled tentative push brings back.
        assertEquals(setOf("gone-from-ui", "d"), h.referencedLayerIds())

        assertTrue(h.cancelTentative(tentative) { h.popUndo { it }; h.dropTopRedo() })
        assertEquals(1, h.redoCount)
        assertEquals(setOf("gone-from-ui"), h.referencedLayerIds())
    }

    @Test
    fun `a set-aside redo that is made final no longer pins its layers`() {
        val h = EditHistory()
        h.pushProperty(listOf(Layer(id = "old", name = "x")))
        h.popUndo { it }
        h.pushDraw("d", dot(), nowMs = 0, tentative = true)
        h.pushProperty(listOf(Layer(id = "new", name = "y"))) // any other edit makes the dot final
        assertTrue("old" !in h.referencedLayerIds())
    }
}

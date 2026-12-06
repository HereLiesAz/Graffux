package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.unit.IntSize
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tier B batch 1: the pure history pieces behind the undo/async fixes (invariant 2). */
class Batch1EditHistoryTest {

    private fun layer(id: String) = Layer(id = id, name = id)
    private fun stroke() = StrokeCommand(
        path = emptyList(),
        canvasSize = IntSize(1, 1),
        tool = Tool.NONE,
        brushSize = 1f,
        brushColor = 0,
        intensity = 0.5f,
    )

    // --- cancelled Move/Transform drag: the redo stack survives the dropped entry ---------------

    @Test
    fun `a cancelled aside push gives Redo back`() {
        val h = EditHistory()
        h.pushProperty(listOf(layer("a")))
        h.pushProperty(listOf(layer("b")))
        h.popUndo { it }                                   // undo=[a], redo=[b]
        assertEquals(1, h.redoCount)

        val pushed = h.pushPropertyAside(listOf(layer("c")))
        assertTrue(pushed)
        assertEquals("redo is set aside during the drag", 0, h.redoCount)

        h.dropTopUndo()                                    // the drag is cancelled
        h.restoreAsideRedo()
        assertEquals(1, h.undoCount)
        assertEquals(1, h.redoCount)
    }

    @Test
    fun `a deduplicated aside push still sets Redo aside and restores it`() {
        val h = EditHistory()
        h.pushProperty(listOf(layer("a")))
        h.pushProperty(listOf(layer("b")))
        h.popUndo { it }                                   // undo=[a], redo=[b]

        assertFalse(h.pushPropertyAside(listOf(layer("a"))))
        assertEquals(0, h.redoCount)
        h.restoreAsideRedo()
        assertEquals(1, h.redoCount)
        assertEquals(1, h.undoCount)
    }

    @Test
    fun `a kept aside push discards Redo for good`() {
        val h = EditHistory()
        h.pushProperty(listOf(layer("a")))
        h.popUndo { it }                                   // redo=[a]
        h.pushPropertyAside(listOf(layer("b")))
        h.commitAside()
        h.restoreAsideRedo()                               // nothing left to restore
        assertEquals(0, h.redoCount)
        assertEquals(1, h.undoCount)
    }

    @Test
    fun `another edit after an aside push makes it final`() {
        val h = EditHistory()
        h.pushProperty(listOf(layer("a")))
        h.popUndo { it }
        h.pushPropertyAside(listOf(layer("b")))
        h.pushProperty(listOf(layer("c")))                 // clears redo, aside included
        h.restoreAsideRedo()
        assertEquals(0, h.redoCount)
    }

    // --- base replaced wholesale: the layer's stroke entries must leave history ------------------

    @Test
    fun `dropLayerDraws removes only that layer's strokes from both stacks`() {
        val h = EditHistory()
        h.pushDraw("a", stroke())
        h.pushDraw("b", stroke())
        h.pushProperty(listOf(layer("a")))
        h.pushDraw("a", stroke())
        h.popUndo { it }                                   // the last "a" stroke is now redoable
        assertEquals(3, h.undoCount)
        assertEquals(1, h.redoCount)

        h.dropLayerDraws("a")

        assertEquals("b's stroke and the property entry stay", 2, h.undoCount)
        assertEquals(0, h.redoCount)
        assertEquals(1, h.undoDrawCommandsForTest().size)
    }

    @Test
    fun `dropLayerDraws unchains the partner of a removed chained stroke`() {
        val h = EditHistory()
        h.pushDraw("a", stroke())
        h.pushDraw("b", stroke(), chainedToPrevious = true)   // a (chainedNext) + b (chainedToPrevious)
        h.pushDraw("c", stroke())
        h.pushDraw("d", stroke(), chainedToPrevious = true)

        h.dropLayerDraws("b")

        // "a" is no longer chained to anything: undoing the stroke above it must not take "a" along.
        val top = h.undoStackTopForTest() as EditCommand.Draw
        assertEquals("d", top.layerId)
        h.popUndo { it }                                   // d
        val c = h.undoStackTopForTest() as EditCommand.Draw
        assertEquals("c", c.layerId)
        assertTrue("c is still chained to d", c.chainedNext)
        h.popUndo { it }                                   // c
        val a = h.undoStackTopForTest() as EditCommand.Draw
        assertEquals("a", a.layerId)
        assertFalse("a lost its chain flag with b", a.chainedNext)
    }
}

package com.hereliesaz.graffux.desktop

import java.awt.image.BufferedImage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for the undo-during-a-stroke loss (GLEE slice 8 D12a). */
class CanvasStateStrokeTest {
    private fun image() = BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB)

    @Test
    fun `undo while a stroke is in progress is refused and history survives the commit`() {
        val state = CanvasState()
        val a = image()
        val b = image()
        state.commitStroke(a)
        state.commitStroke(b) // undo stack [a], committed b

        state.beginStroke()
        state.undo() // Ctrl+Z with the pointer still down
        assertSame("the committed image must not change under a live stroke", b, state.committed)

        val stroked = image()
        state.commitStroke(stroked)
        assertFalse(state.strokeInProgress)
        state.undo()
        assertSame("undo after the stroke steps back to b, not to a", b, state.committed)
        state.undo()
        assertSame(a, state.committed)
    }

    @Test
    fun `redo and clear are also refused mid-stroke and endStroke releases the lock`() {
        val state = CanvasState()
        val a = image()
        state.commitStroke(a)
        state.commitStroke(image())
        state.undo()
        assertTrue(state.canRedo)

        state.beginStroke()
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)
        state.redo()
        state.clear()
        assertSame(a, state.committed)

        state.endStroke() // gesture cancelled with no commit
        assertTrue(state.canRedo)
        state.redo()
        assertTrue(state.committed !== a)
    }
}

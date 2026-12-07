@file:Suppress("MaxLineLength", "SwallowedException")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.ExportRect
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.feature.editor.export.ExportSizing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Tier B batch 4: gesture brackets in finally, NaN-proof clamps, export size arithmetic. */
class Batch4GestureNanExportTest {

    // -- gestureBracket ------------------------------------------------------------------------

    @Test
    fun `gestureBracket ends after a normal body`() {
        val log = mutableListOf<String>()
        val r = gestureBracket({ log += "start" }, { log += "end" }) { log += "body"; 7 }
        assertEquals(7, r)
        assertEquals(listOf("start", "body", "end"), log)
    }

    @Test
    fun `gestureBracket still ends when the body throws`() {
        val log = mutableListOf<String>()
        try {
            gestureBracket({ log += "start" }, { log += "end" }) {
                throw kotlinx.coroutines.CancellationException("pointer scope cancelled")
            }
            fail("expected cancellation")
        } catch (e: kotlinx.coroutines.CancellationException) {
            // expected
        }
        assertEquals(listOf("start", "end"), log)
    }

    @Test
    fun `gestureBracket does not end a bracket that never opened`() {
        val log = mutableListOf<String>()
        try {
            gestureBracket({ throw IllegalStateException("no") }, { log += "end" }) { log += "body" }
        } catch (e: IllegalStateException) {
            // expected
        }
        assertTrue(log.isEmpty())
    }

    // -- NaN clamps ----------------------------------------------------------------------------

    @Test
    fun `coerceInFinite clamps finite values and replaces non-finite ones`() {
        assertEquals(10f, 50f.coerceInFinite(0f, 10f), 0f)
        assertEquals(0f, (-1f).coerceInFinite(0f, 10f), 0f)
        assertEquals(3f, Float.NaN.coerceInFinite(0f, 10f, 3f), 0f)
        assertEquals(10f, Float.POSITIVE_INFINITY.coerceInFinite(0f, 10f, 99f), 0f) // fallback clamped
        assertEquals(0f, Float.NaN.coerceInFinite(0f, 10f), 0f)
        assertEquals(1f, Float.NaN.coerceInFinite(1f, 2f, Float.NaN), 0f)
    }

    @Test
    fun `reducer keeps the previous viewport zoom and brush size on NaN`() {
        val s = EditorUiState(viewportZoom = 2f, brushSize = 40f, viewportRotation = 0.5f)
        val v = EditorReducer.reduce(s, EditorIntent.SetViewport(Offset.Zero, Float.NaN, Float.NaN))
        assertEquals(2f, v.viewportZoom, 0f)
        assertEquals(0.5f, v.viewportRotation, 0f)
        val b = EditorReducer.reduce(s, EditorIntent.SetBrushSize(Float.NaN))
        assertEquals(40f, b.brushSize, 0f)
        assertEquals(200f, EditorReducer.reduce(s, EditorIntent.SetBrushSize(1e9f)).brushSize, 0f)
    }

    @Test
    fun `SetScale ignores a non-finite value`() {
        val s = EditorUiState(layers = listOf(Layer(id = "a", name = "a", scale = 1.5f)), activeLayerId = "a")
        assertEquals(1.5f, EditorReducer.reduce(s, EditorIntent.SetScale(Float.NaN)).layers.single().scale, 0f)
        assertEquals(2f, EditorReducer.reduce(s, EditorIntent.SetScale(2f)).layers.single().scale, 0f)
    }

    // -- export sizing -------------------------------------------------------------------------

    @Test
    fun `capped never truncates a side to zero`() {
        assertEquals(2048 to 1, ExportSizing.capped(4096 * 4, 1, 2048))
        assertEquals(1 to 2048, ExportSizing.capped(1, 8192, 2048))
        assertEquals(2048 to 1024, ExportSizing.capped(4096, 2048, 2048))
        assertEquals(100 to 50, ExportSizing.capped(100, 50, 2048))
        assertEquals(100 to 50, ExportSizing.capped(100, 50, null))
    }

    @Test
    fun `regionInRaster is the region's rectangle in the padded raster's pixels`() {
        val region = ExportRect(10.4f, 20.6f, 100f, 50f, 200, 100, false)
        val r = ExportSizing.regionInRaster(region, 10, 20)
        assertEquals(0.4f, r[0], 1e-4f)
        assertEquals(0.6f, r[1], 1e-4f)
        assertEquals(100.4f, r[2], 1e-4f)
        assertEquals(50.6f, r[3], 1e-4f)
    }

    @Test
    fun `reducer ignores non-finite pan and layer transforms`() {
        val l = Layer(id = "a", name = "a", offset = Offset(1f, 2f), scale = 2f, rotationX = 3f, rotationY = 4f, rotationZ = 5f)
        val s = EditorUiState(layers = listOf(l), activeLayerId = "a", viewportOffset = Offset(7f, 8f))
        assertEquals(Offset(7f, 8f), EditorReducer.reduce(s, EditorIntent.SetViewport(Offset(Float.NaN, 0f), 1f, 0f)).viewportOffset)
        val off = EditorReducer.reduce(s, EditorIntent.AddOffset(Offset(Float.NaN, 1f))).layers.first()
        assertEquals(Offset(1f, 2f), off.offset)
        assertEquals(5f, EditorReducer.reduce(s, EditorIntent.SetRotationZ(Float.NaN)).layers.first().rotationZ, 0f)
        val t = EditorReducer.reduce(s, EditorIntent.SetLayerTransform(Float.NaN, Offset(Float.NaN, 0f), Float.NaN, 9f, Float.NaN)).layers.first()
        assertEquals(2f, t.scale, 0f)
        assertEquals(Offset(1f, 2f), t.offset)
        assertEquals(3f, t.rotationX, 0f)
        assertEquals(9f, t.rotationY, 0f)
        assertEquals(5f, t.rotationZ, 0f)
    }
}

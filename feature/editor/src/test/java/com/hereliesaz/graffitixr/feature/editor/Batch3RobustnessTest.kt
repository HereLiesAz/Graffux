@file:Suppress("MaxLineLength")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.azphalt.Dab
import com.hereliesaz.graffitixr.feature.editor.strokedata.HeatmapRecord
import com.hereliesaz.graffitixr.feature.editor.strokedata.HeatmapRecordReader
import com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Tier B batch 3: pure-logic regressions for the leaks/robustness items. */
class Batch3RobustnessTest {

    // --- StrokeDabs.batches: a negative recorded count must not run a range backwards ---------

    private fun dabs(n: Int) = List(n) { Dab(x = it.toFloat(), y = 0f, radius = 1f, alpha = 1f) }

    @Test
    fun `negative recorded counts are treated as zero instead of throwing`() {
        val movement = dabs(4)
        val held = dabs(2)
        // pair 0: (2 movement, 1 held); pair 1: (-3, -1) corrupt; pair 2: (1, 0)
        val batches = StrokeDabs.batches(movement, held, listOf(2, 1, -3, -1, 1, 0))
        assertEquals(3 + 1, batches.size) // three recorded pairs + the leftover batch
        assertEquals(2, batches[0].first.size)
        assertEquals(1, batches[0].second.size)
        assertEquals(0, batches[1].first.size)
        assertEquals(0, batches[1].second.size)
        assertEquals(1, batches[2].first.size)
        // Nothing is lost: the remainder lands in the final batch.
        assertEquals(movement.size, batches.sumOf { it.first.size })
        assertEquals(held.size, batches.sumOf { it.second.size })
    }

    // --- HeatmapRecordReader: bound the cell count before allocating ---------------------------

    private fun frameRecord(width: Int, height: Int, payloadBytes: Int = 28): ByteArray {
        val payload = ByteBuffer.allocate(payloadBytes).order(ByteOrder.LITTLE_ENDIAN)
        payload.put(0, 1) // source v4l2
        payload.put(1, 1) // dtype int16
        payload.putShort(2, width.toShort())
        payload.putShort(4, height.toShort())
        val out = ByteBuffer.allocate(12 + payloadBytes).order(ByteOrder.LITTLE_ENDIAN)
        out.put("GHM1".toByteArray(Charsets.US_ASCII))
        out.put(2) // frame
        out.put(1) // version
        out.putShort(0)
        out.putInt(payloadBytes)
        out.put(payload.array())
        return out.array()
    }

    @Test
    fun `a frame header claiming a huge grid is corrupt, not a giant allocation`() {
        val reader = HeatmapRecordReader(ByteArrayInputStream(frameRecord(0xFFFF, 0xFFFF)))
        try {
            reader.next()
            fail("expected IOException")
        } catch (expected: IOException) {
            // a corrupt stream, reported as one
        }
    }

    @Test
    fun `a frame whose cells fit its payload still reads`() {
        val bytes = frameRecord(2, 2, payloadBytes = 28 + 2 * 4)
        val record = HeatmapRecordReader(ByteArrayInputStream(bytes)).next()
        assertTrue(record is HeatmapRecord.Frame)
        assertEquals(4, (record as HeatmapRecord.Frame).cells.size)
    }

    // --- MaterialStateCodec.encode refuses what decode would reject ----------------------------

    @Test
    fun `encode refuses a slot table decode could not read back`() {
        fun snapshot(slots: List<MaterialStateCodec.SlotEntry>) = MaterialStateCodec.Snapshot(
            width = 8, height = 8, tileSize = 8,
            heightMap = FloatArray(64).also { it[3] = 0.5f }, slotTable = slots,
        )
        val tooMany = List(65) { MaterialStateCodec.SlotEntry("p$it", 1) }
        val tooLong = listOf(MaterialStateCodec.SlotEntry("x".repeat(201), 1))
        for (bad in listOf(tooMany, tooLong)) {
            try {
                MaterialStateCodec.encode(snapshot(bad))
                fail("expected IllegalArgumentException")
            } catch (expected: IllegalArgumentException) {
                // refused at save time rather than written unloadable
            }
        }
        val limit = List(64) { MaterialStateCodec.SlotEntry("x".repeat(200), it) }
        val decoded = MaterialStateCodec.decode(MaterialStateCodec.encode(snapshot(limit)))
        assertNotNull("a table at the limits must round trip", decoded)
        assertEquals(limit, decoded!!.slotTable)
    }

    // --- ColorSmudgeEngine: charge decay follows arc length, not dab count ---------------------

    @Test
    fun `charge decay uses real arc length when input points are dense`() {
        val settings = ColorSmudgeEngine.Settings(
            radiusPx = 8f, // step 4
            colorRate = 0.8f,
            chargeDecayRate = 0.05f,
            pickupRate = 0.5f,
        )
        // 1 px apart: each segment yields one dab 1 px from the last, not 4.
        val stroke = List(21) { Offset(it.toFloat(), 0f) }
        val dabs = ColorSmudgeEngine.resolvePlans(stroke, 64, 8, settings).single().dabs
        assertEquals(stroke.size, dabs.size)
        dabs.drop(1).forEach { assertEquals(1f, it.distanceDeltaPx, 1e-4f) }
        dabs.forEachIndexed { i, d ->
            val expected = (0.8f * exp(-0.05f * i)).coerceIn(0f, 1f)
            assertTrue("dab $i: ${d.colorRate} vs $expected", abs(expected - d.colorRate) < 1e-4f)
        }
    }

    @Test
    fun `charge decay is the same however finely the same path is sampled`() {
        val settings = ColorSmudgeEngine.Settings(radiusPx = 8f, colorRate = 0.9f, chargeDecayRate = 0.03f)
        val coarse = ColorSmudgeEngine.resolvePlans(listOf(Offset(0f, 0f), Offset(20f, 0f)), 64, 8, settings)
            .single().dabs
        val fine = ColorSmudgeEngine.resolvePlans(List(21) { Offset(it.toFloat(), 0f) }, 64, 8, settings)
            .single().dabs
        // Both end 20 px along the path: the last dab's charge must agree.
        assertEquals(coarse.last().colorRate, fine.last().colorRate, 1e-4f)
    }

    // --- ExtensionParamsPanel helpers ----------------------------------------------------------

    @Test
    fun `slider bounds survive an inverted or non finite schema range`() {
        assertEquals(0f to 1f, sliderBounds(null, null))
        assertEquals(2f to 5f, sliderBounds(2.0, 5.0))
        assertEquals(2f to 5f, sliderBounds(5.0, 2.0)) // min > max would throw in coerceIn
        assertEquals(0f to 1f, sliderBounds(Double.NaN, Double.POSITIVE_INFINITY))
        val (lo, hi) = sliderBounds(9.0, 1.0)
        assertEquals(3f, 3f.coerceIn(lo, hi), 0f) // must not throw
    }

    @Test
    fun `number field keeps what is being typed until it parses to something else`() {
        assertEquals("1.", reconcileNumberText("1.", 1.0)) // "1." parses to 1.0 == param
        assertEquals("-", reconcileNumberText("-", 0.0)) // not a number yet
        assertEquals("", reconcileNumberText("", 3.0))
        assertEquals("1.234", reconcileNumberText("1.234", 1.234))
        assertEquals("7", reconcileNumberText("1", 7.0)) // param changed from outside
    }

    // --- ShapeSizeDialog: untouched fields confirm nothing -------------------------------------

    @Test
    fun `an untouched shape size dialog confirms nothing`() {
        assertNull(shapeSizeToConfirm("150", "80", false, 150.7f, 80.2f))
        assertNull(shapeSizeToConfirm("150", "999", true, 150.7f, 80.2f)) // line: height field ignored
    }

    @Test
    fun `an edited shape size dialog confirms the parsed values`() {
        assertEquals(200f to 80.2f, shapeSizeToConfirm("200", "80", false, 150.7f, 80.2f)!!.let { it.first to it.second })
        assertEquals(150.7f to 40f, shapeSizeToConfirm("", "40", false, 150.7f, 80.2f))
        assertEquals(300f to 80.2f, shapeSizeToConfirm("300", "", true, 150.7f, 80.2f))
    }

    // --- TextTypingCoalescer -------------------------------------------------------------------

    @Test
    fun `a typing burst on one layer pushes one history entry`() {
        val c = TextTypingCoalescer(windowMs = 1000)
        val entry = Any()
        assertTrue(c.needsPush("a", null, 0))
        c.recordPush("a", entry, 0)
        assertFalse(c.needsPush("a", entry, 300))
        assertFalse(c.needsPush("a", entry, 900)) // window slides with each keystroke
        assertFalse(c.needsPush("a", entry, 1800))
    }

    @Test
    fun `the burst ends on a pause, another layer, or any other history change`() {
        val c = TextTypingCoalescer(windowMs = 1000)
        val entry = Any()
        c.recordPush("a", entry, 0)
        assertTrue("pause", c.needsPush("a", entry, 2500))
        c.recordPush("a", entry, 2500)
        assertTrue("other layer", c.needsPush("b", entry, 2600))
        c.recordPush("a", entry, 2600)
        assertTrue("a stroke or undo changed the top", c.needsPush("a", Any(), 2700))
        c.recordPush("a", entry, 2700)
        assertTrue("empty stack", c.needsPush("a", null, 2800))
        c.recordPush("a", entry, 2800)
        c.reset()
        assertTrue(c.needsPush("a", entry, 2850))
    }
}

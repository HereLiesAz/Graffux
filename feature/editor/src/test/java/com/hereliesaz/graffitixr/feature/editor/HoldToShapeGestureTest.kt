package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.hereliesaz.graffitixr.common.model.Tool
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hold-to-shape in [DrawingCanvas] (spec/hold-to-shape.md): a Brush stroke that rests at its end for
 * [HOLD_TO_SHAPE_MS] is replaced, on lift, by the shape it was guessed to be, as one stroke; a stroke
 * lifted before the hold, or moved on from it, is untouched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp")
class HoldToShapeGestureTest {

    @get:Rule
    val rule = createComposeRule()

    private class Log {
        var starts = 0
        var ends = 0
        var cancels = 0
        var cancelAt = 0
        val points = mutableListOf<Offset>()
    }

    private fun show(log: Log, holdToShape: Boolean = true) = rule.setContent {
        DrawingCanvas(
            activeTool = Tool.BRUSH,
            brushSize = 20f,
            activeColor = Color.Red,
            layerBitmapKey = null,
            gate = StrokeGate(),
            modifier = Modifier.fillMaxSize(),
            onStrokeStart = { s, _ -> log.starts++; log.points += Offset(s.x, s.y) },
            onStrokePoint = { s -> log.points += Offset(s.x, s.y) },
            onStrokeEnd = { log.ends++ },
            onStrokeCancel = { log.cancels++; log.cancelAt = log.points.size },
            onFillTap = { _, _ -> },
            holdToShape = holdToShape,
        )
    }

    /** A wobbly loop around (200, 400), r = 90, drawn as touch moves; the finger stays down. */
    private fun androidx.compose.ui.test.TouchInjectionScope.drawLoop() {
        val n = 40
        down(0, Offset(290f, 400f))
        for (i in 1..n) {
            val t = 2f * PI.toFloat() * i / n
            moveTo(0, Offset(200f + 90f * cos(t) + 2f * sin(i * 2.3f), 400f + 90f * sin(t) + 2f * sin(i * 1.7f)))
        }
    }

    /** Rests a beat past the hold: pointer time moves on and the pen jitters inside the slop. */
    private fun androidx.compose.ui.test.TouchInjectionScope.rest() {
        advanceEventTime(HOLD_TO_SHAPE_MS + 200)
        moveBy(0, Offset(1f, 0f))
    }

    @Test
    fun `a loop held at its end is replaced by one clean circle`() {
        val log = Log()
        show(log)
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            drawLoop()
            rest()
            up(0)
        }
        rule.waitForIdle()

        assertEquals("the drawn stroke gives way", 1, log.cancels)
        assertEquals("the shape is one stroke", 2, log.starts)
        assertEquals("and it ends once", 1, log.ends)
        val shape = log.points.drop(log.cancelAt)
        val cx = shape.map { it.x }.average().toFloat()
        val cy = shape.map { it.y }.average().toFloat()
        val radii = shape.map { hypot(it.x - cx, it.y - cy) }
        assertTrue("the circle is round: ${radii.min()}..${radii.max()}", radii.max() - radii.min() < 4f)
    }

    @Test
    fun `lifting before the hold leaves the stroke as drawn`() {
        val log = Log()
        show(log)
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            drawLoop()
            up(0)
        }
        rule.waitForIdle()

        assertEquals(0, log.cancels)
        assertEquals(1, log.starts)
        assertEquals(1, log.ends)
    }

    @Test
    fun `moving on during the hold keeps drawing instead of snapping`() {
        val log = Log()
        show(log)
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            drawLoop()
            rest()
            moveTo(0, Offset(330f, 520f))
            moveTo(0, Offset(360f, 600f))
            up(0)
        }
        rule.waitForIdle()

        assertEquals(0, log.cancels)
        assertEquals(1, log.starts)
        assertEquals(1, log.ends)
    }

    @Test
    fun `with hold-to-shape off a held stroke is never replaced`() {
        val log = Log()
        show(log, holdToShape = false)
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            drawLoop()
            rest()
            up(0)
        }
        rule.waitForIdle()

        assertEquals(0, log.cancels)
        assertEquals(1, log.starts)
    }
}

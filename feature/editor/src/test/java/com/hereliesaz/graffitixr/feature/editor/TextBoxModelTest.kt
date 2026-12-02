package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.TextBoxAlign
import com.hereliesaz.graffitixr.common.model.TextLayerParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The text box model: [TextMetrics], the tight [TextRasterizer] bitmap and the layer's local box. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TextBoxModelTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun setUp() = RenderTestBase.stubNativeLibs()
    }

    private val long = "the quick brown fox jumps over the lazy dog"

    @Test
    fun `auto width never wraps and the box is as wide as the widest line`() {
        val m = TextMetrics.measure(TextLayerParams(text = long, fontSizeDp = 30f), 1f)
        assertEquals(1, m.lineCount)
        assertEquals(m.boxWidthPx, m.bitmapWidthPx)
        val two = TextMetrics.measure(TextLayerParams(text = "ab\n$long", fontSizeDp = 30f), 1f)
        assertEquals(2, two.lineCount)
        assertEquals(m.boxWidthPx, two.boxWidthPx)
    }

    @Test
    fun `a box width wraps the text and is the box width exactly`() {
        val auto = TextMetrics.measure(TextLayerParams(text = long, fontSizeDp = 30f), 1f)
        val wrapped = TextMetrics.measure(TextLayerParams(text = long, fontSizeDp = 30f, boxWidthDp = 200f), 1f)
        assertEquals(200, wrapped.boxWidthPx)
        assertTrue(wrapped.lineCount > 1)
        assertTrue(wrapped.boxHeightPx > auto.boxHeightPx)
        for (i in 0 until wrapped.lineCount) assertTrue(wrapped.lineRight(i) <= 200.5f)
    }

    @Test
    fun `box width is dp so it scales with density`() {
        val m = TextMetrics.measure(TextLayerParams(text = long, boxWidthDp = 100f), 2f)
        assertEquals(200, m.boxWidthPx)
    }

    @Test
    fun `alignment places the short line left centre or right`() {
        fun shortLine(a: TextBoxAlign): Pair<Float, Float> {
            val m = TextMetrics.measure(
                TextLayerParams(text = "a very long first line\nb", fontSizeDp = 30f, align = a), 1f,
            )
            return m.lineLeft(1) to m.lineRight(1)
        }
        val (l0, _) = shortLine(TextBoxAlign.LEFT)
        val (lc, rc) = shortLine(TextBoxAlign.CENTER)
        val (lr, rr) = shortLine(TextBoxAlign.RIGHT)
        val w = TextMetrics.measure(TextLayerParams(text = "a very long first line\nb", fontSizeDp = 30f), 1f).boxWidthPx
        assertEquals(0f, l0, 0.5f)
        assertEquals(w / 2f, (lc + rc) / 2f, 1f)
        assertEquals(w.toFloat(), rr, 0.5f)
        assertTrue(lr > lc && lc > l0)
    }

    @Test
    fun `the bitmap is tight to the box, not the screen`() {
        val params = TextLayerParams(text = "Hi", fontSizeDp = 40f)
        val bmp = TextRasterizer.rasterize(params, 1f)
        val m = TextMetrics.measure(params, 1f)
        assertEquals(m.boxWidthPx, bmp.width)
        assertEquals(m.boxHeightPx, bmp.height)
        assertTrue(bmp.width < 1080 && bmp.height < 1920)
    }

    @Test
    fun `outline and shadow pad the bitmap so they are not clipped`() {
        val plain = TextMetrics.measure(TextLayerParams(text = "Hi", fontSizeDp = 40f), 1f)
        val fx = TextLayerParams(text = "Hi", fontSizeDp = 40f, hasOutline = true, outlineWidthDp = 10f)
        val m = TextMetrics.measure(fx, 1f)
        assertEquals(5, m.paddingPx)
        assertEquals(plain.boxWidthPx + 10, m.bitmapWidthPx)
        val bmp = TextRasterizer.rasterize(fx, 1f)
        assertEquals(m.bitmapWidthPx, bmp.width)
    }

    @Test
    fun `an oversized no-wrap line is capped`() {
        val m = TextMetrics.measure(TextLayerParams(text = "W".repeat(500), fontSizeDp = 100f), 1f)
        assertEquals(TextMetrics.MAX_SIDE_PX, m.bitmapWidthPx)
    }

    @Test
    fun `frameFor centres the bitmap in the canvas, negative origin when larger`() {
        val f = TextMetrics.frameFor(200, 100, 1080, 1920)
        assertEquals(1080, f.width); assertEquals(1920, f.height)
        assertEquals(440, f.originX); assertEquals(910, f.originY)
        assertEquals(-460, TextMetrics.frameFor(2000, 100, 1080, 1920).originX)
    }

    @Test
    fun `localBox of a text layer is the tight bitmap, via the selection corners`() {
        val params = TextLayerParams(text = "Hi", fontSizeDp = 40f)
        val bmp = TextRasterizer.rasterize(params, 1f)
        val f = TextMetrics.frameFor(bmp.width, bmp.height, 1000, 1000)
        val layer = Layer(
            id = "t", name = "t", bitmap = bmp, textParams = params,
            frameWidth = f.width, frameHeight = f.height, originX = f.originX, originY = f.originY,
        )
        val c = CanvasHitTest.layerScreenCorners(layer, 1000f, 1000f)!!
        val xs = c.map { it.x }; val ys = c.map { it.y }
        assertEquals(500f - bmp.width / 2f, xs.min(), 1f)
        assertEquals(500f + bmp.width / 2f, xs.max(), 1f)
        assertEquals(500f - bmp.height / 2f, ys.min(), 1f)
        assertEquals(500f + bmp.height / 2f, ys.max(), 1f)
        assertEquals("t", CanvasHitTest.topHit(listOf(layer), Offset(500f, 500f), 1000f, 1000f))
        assertNull(CanvasHitTest.topHit(listOf(layer), Offset(500f + bmp.width, 500f), 1000f, 1000f))
        assertNotNull(c)
    }
}

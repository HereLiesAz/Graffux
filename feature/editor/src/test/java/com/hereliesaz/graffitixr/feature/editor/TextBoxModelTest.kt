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
        // Independent of measure(): each wrapped line is as tall as the one line of the auto box.
        val expectedHeight = wrapped.lineCount * auto.boxHeightPx.toFloat()
        assertEquals(expectedHeight, wrapped.boxHeightPx.toFloat(), wrapped.lineCount.toFloat())
        for (i in 0 until wrapped.lineCount) assertTrue(wrapped.lineRight(i) <= 200.5f)
    }

    @Test
    fun `box width is dp so it scales with density`() {
        val m = TextMetrics.measure(TextLayerParams(text = long, boxWidthDp = 100f), 2f)
        assertEquals(200, m.boxWidthPx)
        // 100.3dp x 2 = 200.6px rounds to 201, it is not truncated.
        assertEquals(201, TextMetrics.measure(TextLayerParams(text = long, boxWidthDp = 100.3f), 2f).boxWidthPx)
    }

    @Test
    fun `font size, padding and shadow scale with density`() {
        val p = TextLayerParams(
            text = "Hi", fontSizeDp = 20f, hasOutline = true, outlineWidthDp = 6f,
            hasDropShadow = true, shadowRadiusDp = 4f, shadowDxDp = 3f, shadowDyDp = 2f,
        )
        val one = TextMetrics.measure(p, 1f)
        val two = TextMetrics.measure(p, 2f)
        assertEquals(one.paddingPx * 2, two.paddingPx)
        assertEquals(9, one.paddingPx) // 1.5 x radius 4 + max offset 3 beats the outline's 3
        assertEquals(one.boxWidthPx * 2f, two.boxWidthPx.toFloat(), 3f)
        assertEquals(one.boxHeightPx * 2f, two.boxHeightPx.toFloat(), 3f)
        val bmp = TextRasterizer.rasterize(p, 2f)
        assertEquals(two.bitmapWidthPx, bmp.width)
        assertEquals(two.bitmapHeightPx, bmp.height)
    }

    /** The bounding box of every non-transparent pixel; [right] and [bottom] are -1 when there is none. */
    private data class Ink(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private fun inkBounds(b: android.graphics.Bitmap): Ink {
        val xs = mutableListOf<Int>()
        val ys = mutableListOf<Int>()
        for (y in 0 until b.height) {
            for (x in 0 until b.width) {
                if (android.graphics.Color.alpha(b.getPixel(x, y)) > 0) {
                    xs += x
                    ys += y
                }
            }
        }
        return Ink(xs.minOrNull() ?: b.width, ys.minOrNull() ?: b.height, xs.maxOrNull() ?: -1, ys.maxOrNull() ?: -1)
    }

    @Test
    fun `ink is never clipped by the tight bitmap`() {
        val cases = listOf(
            TextLayerParams(text = "fjgy", fontSizeDp = 90f, isItalic = true),
            TextLayerParams(text = "fjgy", fontSizeDp = 90f, isItalic = true, isBold = true),
            TextLayerParams(text = "WAVE", fontSizeDp = 90f, letterSpacingEm = -0.15f),
            TextLayerParams(text = "Qgjpy|", fontSizeDp = 90f),
            TextLayerParams(text = "fjgy", fontSizeDp = 90f, hasOutline = true, outlineWidthDp = 12f, isItalic = true),
            TextLayerParams(text = "fjgy", fontSizeDp = 60f, hasDropShadow = true, shadowRadiusDp = 10f),
        )
        for (params in cases) {
            val bmp = TextRasterizer.rasterize(params, 1f)
            val ink = inkBounds(bmp)
            val msg = "ink $ink touches the edge of ${bmp.width}x${bmp.height} for $params"
            assertTrue(msg, ink.left > 0 && ink.top > 0 && ink.right < bmp.width - 1 && ink.bottom < bmp.height - 1)
        }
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
        val w = TextMetrics.measure(
            TextLayerParams(text = "a very long first line\nb", fontSizeDp = 30f), 1f,
        ).boxWidthPx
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

    private data class Rect4(val left: Float, val top: Float, val right: Float, val bottom: Float)

    private fun corners(layer: Layer, w: Float, h: Float): Rect4 {
        val c = CanvasHitTest.layerScreenCorners(layer, w, h)!!
        val xs = c.map { it.x }
        val ys = c.map { it.y }
        return Rect4(xs.min(), ys.min(), xs.max(), ys.max())
    }

    @Test
    fun `localBox with a frame that is not the canvas is fitted to it like any layer`() {
        // A portrait 540x960 frame on a 1000x1000 canvas: fit = min(1000/540, 1000/960) = 1.0417.
        val params = TextLayerParams(text = "Hi", fontSizeDp = 40f)
        val bmp = TextRasterizer.rasterize(params, 1f)
        val f = TextMetrics.frameFor(bmp.width, bmp.height, 540, 960)
        val layer = Layer(
            id = "t", name = "t", bitmap = bmp, textParams = params,
            frameWidth = f.width, frameHeight = f.height, originX = f.originX, originY = f.originY,
        )
        val fit = 1000f / 960f
        val box = corners(layer, 1000f, 1000f)
        assertEquals(500f + (f.originX - 270f) * fit, box.left, 0.5f)
        assertEquals(500f + (f.originY - 480f) * fit, box.top, 0.5f)
        assertEquals(bmp.width * fit, box.right - box.left, 0.5f)
        assertEquals(bmp.height * fit, box.bottom - box.top, 0.5f)
    }

    @Test
    fun `localBox of a legacy full-canvas text layer is the whole canvas`() {
        val bmp = android.graphics.Bitmap.createBitmap(1000, 1000, android.graphics.Bitmap.Config.ARGB_8888)
        val layer = Layer(id = "t", name = "t", bitmap = bmp, textParams = TextLayerParams(text = "Hi"))
        val box = corners(layer, 1000f, 1000f)
        assertEquals(0f, box.left, 0.5f)
        assertEquals(0f, box.top, 0.5f)
        assertEquals(1000f, box.right, 0.5f)
        assertEquals(1000f, box.bottom, 0.5f)
    }

    @Test
    fun `a real rasterized layer is framed consistently (what the view model stores)`() {
        val params = TextLayerParams(text = long, fontSizeDp = 30f, boxWidthDp = 200f)
        val bmp = TextRasterizer.rasterize(params, 2.625f)
        val f = TextMetrics.frameFor(bmp.width, bmp.height, 1080, 1920)
        assertEquals(1080, f.width); assertEquals(1920, f.height)
        assertEquals(Math.floorDiv(1080 - bmp.width, 2), f.originX)
        assertEquals(Math.floorDiv(1920 - bmp.height, 2), f.originY)
        assertEquals(525, bmp.width - 2 * TextMetrics.effectPaddingPx(params, 2.625f)) // 200dp x 2.625
    }
}

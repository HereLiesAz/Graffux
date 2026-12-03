package com.hereliesaz.graffitixr.common.model

import androidx.compose.ui.geometry.Rect
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportRegionTest {
    private val world = ExportSources(1000, 2000, content = Rect(100f, 200f, 600f, 500f))

    @Test
    fun `explicit is the centred fit and writes its own size`() {
        val r = ExportRegions.resolve(ExportRegion.Explicit(500, 500), world)
        assertTrue(r.fitsWorld)
        assertEquals(listOf(0f, 500f, 1000f, 1000f), r.toArray().toList())
        assertEquals(500 to 500, r.outWidth to r.outHeight)
    }

    @Test
    fun `content bounds is the painted box, wherever it lies`() {
        val r = ExportRegions.resolve(ExportRegion.ContentBounds, world)
        assertFalse(r.fitsWorld)
        assertEquals(listOf(100f, 200f, 500f, 300f), r.toArray().toList())
        assertEquals(500 to 300, r.outWidth to r.outHeight)
    }

    @Test
    fun `content outside the display is kept`() {
        val far = ExportSources(1000, 2000, content = Rect(-4000f, -300f, -3000f, 0f))
        val r = ExportRegions.resolve(ExportRegion.ContentBounds, far)
        assertEquals(-4000f, r.left)
        assertEquals(1000, r.outWidth)
    }

    @Test
    fun `frame selection and content fall back in order`() {
        assertEquals(500, ExportRegions.resolve(ExportRegion.Frame("gone"), world).outWidth)
        assertEquals(500, ExportRegions.resolve(ExportRegion.SelectionBounds, world).outWidth)
        val sel = ExportSources(1000, 2000, selection = Rect(0f, 0f, 40f, 30f), content = world.content)
        assertEquals(40, ExportRegions.resolve(ExportRegion.SelectionBounds, sel).outWidth)
        val framed = ExportSources(1000, 2000, frame = { Rect(10f, 10f, 110f, 60f) }, content = world.content)
        val boxed = ExportRegions.resolve(ExportRegion.Frame("f"), framed)
        assertEquals(100 to 50, boxed.outWidth to boxed.outHeight)
    }

    @Test
    fun `nothing painted exports the world`() {
        val r = ExportRegions.resolve(ExportRegion.ContentBounds, ExportSources(800, 600))
        assertEquals(listOf(0f, 0f, 800f, 600f), r.toArray().toList())
    }

    @Test
    fun `a huge region is scaled down to the maximum edge`() {
        val big = ExportSources(10, 10, content = Rect(0f, 0f, 20000f, 10000f))
        val r = ExportRegions.resolve(ExportRegion.ContentBounds, big)
        assertEquals(ExportRegion.MAX_EDGE, r.outWidth)
        assertEquals(ExportRegion.MAX_EDGE / 2, r.outHeight)
    }

    @Test
    fun `explicit clamps and legacy edges derive from the region`() {
        assertEquals(ExportRegion.Explicit(1, ExportRegion.MAX_EDGE), ExportRegion.explicit(-5, 99999))
        assertEquals(ExportRegion.LEGACY_EDGE, ExportRegion.ContentBounds.legacyWidth)
        assertEquals(300, ExportRegion.Explicit(300, 200).legacyWidth)
    }

    @Test
    fun `every region survives json`() {
        val json = Json { encodeDefaults = true }
        listOf(
            ExportRegion.Frame("x"),
            ExportRegion.SelectionBounds,
            ExportRegion.ContentBounds,
            ExportRegion.Explicit(3, 4),
        ).forEach {
            val text = json.encodeToString(ExportRegion.serializer(), it)
            assertEquals(it, json.decodeFromString(ExportRegion.serializer(), text))
        }
    }

    @Test
    fun `fitCentred pillarboxes a square document in a landscape world`() {
        assertArrayEquals(floatArrayOf(500f, 0f, 1000f, 1000f), ExportRegions.fitCentred(2000, 1000, 1000, 1000), 1e-3f)
    }

    @Test
    fun `fitCentred letterboxes a wide document in a tall world`() {
        assertArrayEquals(floatArrayOf(0f, 750f, 1000f, 500f), ExportRegions.fitCentred(1000, 2000, 1000, 500), 1e-3f)
    }

    @Test
    fun `fitCentred of a matching aspect fills the world`() {
        assertArrayEquals(floatArrayOf(0f, 0f, 1000f, 1000f), ExportRegions.fitCentred(1000, 1000, 500, 500), 1e-3f)
    }

    @Test
    fun `fitCentred of a degenerate document falls back to the world`() {
        assertArrayEquals(floatArrayOf(0f, 0f, 800f, 600f), ExportRegions.fitCentred(800, 600, 0, 600), 1e-3f)
    }
}

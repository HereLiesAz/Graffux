package com.hereliesaz.graffitixr.common.model

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectSessionTest {
    private val paintable = Layer(id = "a", name = "a")
    private fun s(tool: String = "BRUSH", zoom: Float = 2f, ox: Float = 10f, oy: Float = 20f) =
        ProjectSession(tool, 80f, zoom, ox, oy, 15f)

    @Test fun roundTrips() {
        assertEquals(s(), ProjectSessionCodec.decode(ProjectSessionCodec.encode(s())))
    }

    @Test fun corruptEntriesDecodeToNull() {
        listOf(null, "", "v2|BRUSH|1|1|1|1|1", "v1|BRUSH|x|1|1|1|1", "v1|BRUSH|1|1", "v1|BRUSH|NaN|1|1|1|1")
            .forEach { assertNull(it, ProjectSessionCodec.decode(it)) }
    }

    @Test fun restoresValidToolAndView() {
        val r = resolveSession(s(), listOf(paintable), "a", 1000, 1000, 800, 600)
        assertEquals(Tool.BRUSH, r.tool)
        assertEquals(Offset(10f, 20f), r.offset)
        assertEquals(2f, r.zoom)
    }

    @Test fun unknownToolFallsBack() {
        assertEquals(Tool.NONE, resolveSession(s("GONE"), listOf(paintable), "a", 1000, 1000).tool)
    }

    @Test fun paintToolWithoutPaintableLayerFallsBack() {
        assertEquals(Tool.NONE, resolveSession(s(), emptyList(), null, 1000, 1000).tool)
        assertEquals(Tool.NONE, resolveSession(s(), listOf(paintable.copy(isVisible = false)), "a", 1000, 1000).tool)
        assertEquals(Tool.FRAME, resolveSession(s("FRAME"), emptyList(), null, 1000, 1000).tool)
    }

    @Test fun offscreenViewIsClamped() {
        val r = resolveSession(s(zoom = 1f, ox = 99999f, oy = -99999f), listOf(paintable), "a", 1000, 1000, 800, 600)
        assertEquals(800f - 48f, r.offset.x)
        assertEquals(48f - 1000f, r.offset.y)
    }
}

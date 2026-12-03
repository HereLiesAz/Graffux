package com.hereliesaz.graffitixr.common.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectSessionTest {
    private val paintable = Layer(id = "a", name = "a")
    private fun s(tool: String = "BRUSH", zoom: Float = 2f, ox: Float = 10f, oy: Float = 20f) =
        ProjectSession(tool, 80f, zoom, ox, oy, 15f)

    private fun resolve(
        session: ProjectSession,
        layers: List<Layer>,
        active: String?,
        canvas: Size = Size.Zero,
    ) = resolveSession(
        session, layers.firstOrNull { it.id == active }.takesPaint(), Size(1000f, 1000f), canvas,
    )

    @Test fun roundTrips() {
        assertEquals(s(), ProjectSessionCodec.decode(ProjectSessionCodec.encode(s())))
    }

    @Test fun corruptEntriesDecodeToNull() {
        listOf(null, "", "v2|BRUSH|1|1|1|1|1", "v1|BRUSH|x|1|1|1|1", "v1|BRUSH|1|1", "v1|BRUSH|NaN|1|1|1|1")
            .forEach { assertNull(it, ProjectSessionCodec.decode(it)) }
    }

    @Test fun restoresValidToolAndView() {
        val r = resolve(s(), listOf(paintable), "a", Size(800f, 600f))
        assertEquals(Tool.BRUSH, r.tool)
        assertEquals(Offset(10f, 20f), r.offset)
        assertEquals(2f, r.zoom)
    }

    @Test fun unknownToolFallsBack() {
        assertEquals(Tool.NONE, resolve(s("GONE"), listOf(paintable), "a").tool)
    }

    @Test fun paintToolWithoutPaintableLayerFallsBack() {
        assertEquals(Tool.NONE, resolve(s(), emptyList(), null).tool)
        assertEquals(Tool.NONE, resolve(s(), listOf(paintable.copy(isVisible = false)), "a").tool)
        assertEquals(Tool.FRAME, resolve(s("FRAME"), emptyList(), null).tool)
    }

    @Test fun offscreenViewIsClamped() {
        val r = resolve(s(zoom = 1f, ox = 99999f, oy = -99999f), listOf(paintable), "a", Size(800f, 600f))
        assertEquals(800f - 48f, r.offset.x)
        assertEquals(48f - 1000f, r.offset.y)
    }
}

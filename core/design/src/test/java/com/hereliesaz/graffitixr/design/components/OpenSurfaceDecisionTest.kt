package com.hereliesaz.graffitixr.design.components

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

/** [surfacesToClose]: the pure rule behind "click away from something open and it closes". */
class OpenSurfaceDecisionTest {
    private val box = DropRect(100f, 100f, 200f, 200f)
    private val trigger = DropRect(0f, 0f, 50f, 50f)
    private val inside = Offset(150f, 150f)
    private val outside = Offset(400f, 400f)

    private fun light(id: String, vararg bounds: DropRect, outsideCloses: Boolean = true) =
        SurfaceFacts(id, OpenSurfaceKind.LightDismiss, bounds.toList(), outsideCloses)

    @Test fun `an outside press closes a light-dismiss surface`() =
        assertEquals(listOf<Any>("a"), surfacesToClose(listOf(light("a", box)), outside))

    @Test fun `a press inside leaves it open`() =
        assertEquals(emptyList<Any>(), surfacesToClose(listOf(light("a", box)), inside))

    @Test fun `a press on the trigger leaves it open`() =
        assertEquals(emptyList<Any>(), surfacesToClose(listOf(light("a", box, trigger)), Offset(10f, 10f)))

    @Test fun `stacked surfaces close top-most first`() =
        assertEquals(listOf<Any>("c", "b", "a"), surfacesToClose(listOf(light("a", box), light("b", box), light("c", box)), outside))

    @Test fun `only the surfaces the press is outside of close`() =
        assertEquals(
            listOf<Any>("a"),
            surfacesToClose(listOf(light("a", trigger), light("b", box)), inside),
        )

    @Test fun `a modal blocks closing the surfaces below it and is not closed itself`() {
        val modal = SurfaceFacts("m", OpenSurfaceKind.Modal, listOf(box))
        assertEquals(listOf<Any>("top"), surfacesToClose(listOf(light("low", box), modal, light("top", box)), outside))
        assertEquals(emptyList<Any>(), surfacesToClose(listOf(light("low", box), modal), outside))
    }

    @Test fun `an unregistered modal blocks everything`() =
        assertEquals(emptyList<Any>(), surfacesToClose(listOf(light("a", box)), outside, modalActive = true))

    @Test fun `a persistent surface is skipped and does not block the ones below`() {
        val docked = SurfaceFacts("p", OpenSurfaceKind.Persistent, listOf(box))
        assertEquals(listOf<Any>("a"), surfacesToClose(listOf(light("a", box), docked), outside))
    }

    @Test fun `closeOnOutsidePress false keeps it open`() =
        assertEquals(emptyList<Any>(), surfacesToClose(listOf(light("a", box, outsideCloses = false)), outside))

    @Test fun `rect edges are left and top inclusive, right and bottom exclusive`() {
        assertEquals(emptyList<Any>(), surfacesToClose(listOf(light("a", box)), Offset(100f, 100f)))
        assertEquals(listOf<Any>("a"), surfacesToClose(listOf(light("a", box)), Offset(200f, 150f)))
    }
}

package com.hereliesaz.graffitixr.common.scene

import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.LayerType
import com.hereliesaz.graffitixr.common.model.RotationAxis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class PoseDragTest {
    private val extent = LayerExtent(400f, 600f)
    private val eps = 1e-2f
    private val centre = floatArrayOf(200f, 300f, 0f)

    private fun layer(id: String, parent: String? = null) = Layer(id = id, name = id, parentId = parent)

    private fun drag(
        layers: List<Layer>,
        ids: List<String>,
        world: Boolean = false,
        inPlace: Boolean = false,
    ): PoseDrag {
        val pivot = PoseOps.pivot(layers, ids, extent)!!
        val axes = PoseOps.frameAxes(layers, ids.first(), world, extent)
        return PoseDrag(layers, ids, pivot, axes, extent, inPlace)
    }

    private fun Layer.pose() = planePose

    @Test
    fun `targets skip locked layers and children of a selected group`() {
        val layers = listOf(
            layer("g").copy(type = LayerType.GROUP), layer("c", "g"), layer("l").copy(isImageLocked = true), layer("x"),
        )
        assertEquals(listOf("g", "x"), PoseOps.targets(layers, setOf("g", "c", "l", "x")))
    }

    @Test
    fun `own axes follow the plane and world axes do not`() {
        val tilted = listOf(layer("a").copy(rotationZ = 90f))
        val own = PoseOps.frameAxes(tilted, "a", world = false, extent = extent)
        assertEquals(0f, own[0][0], 1e-4f)
        assertEquals(1f, own[0][1], 1e-4f)
        val world = PoseOps.frameAxes(tilted, "a", world = true, extent = extent)
        assertEquals(1f, world[0][0], 0f)
    }

    @Test
    fun `a mixed selection takes the first layer's axes`() {
        val layers = listOf(layer("a").copy(rotationZ = 90f), layer("b"))
        val axes = PoseOps.frameAxes(layers, "a", false, extent)
        assertEquals(1f, axes[0][1], 1e-4f)
    }

    @Test
    fun `sliding along an own axis moves along the turned plane`() {
        val layers = listOf(layer("a").copy(rotationZ = 90f))
        val d = drag(layers, listOf("a"))
        d.slide(0, 10f)
        val moved = d.layers().single()
        assertEquals(0f, moved.offset.x, eps)
        assertEquals(10f, moved.offset.y, eps)
    }

    @Test
    fun `sliding along Z changes depth and world frame ignores the tilt`() {
        val layers = listOf(layer("a").copy(rotationZ = 90f))
        val d = drag(layers, listOf("a"), world = true)
        d.slide(0, 10f)
        d.slide(2, 5f)
        val moved = d.layers().single()
        assertEquals(10f, moved.offset.x, eps)
        assertEquals(5f, moved.positionZ, eps)
    }

    @Test
    fun `a child of a group moves by the same world delta, expressed in the group's space`() {
        val layers = listOf(layer("g").copy(type = LayerType.GROUP, scale = 2f), layer("c", "g"))
        val d = drag(layers, listOf("c"), world = true)
        d.slide(0, 20f)
        val c = d.layers().first { it.id == "c" }
        assertEquals(10f, c.offset.x, eps)
        val inScene = SceneMath.chainModel(planeChain(d.layers(), "c"), extent).apply(200f, 300f, 0f)
        assertEquals(220f, inScene[0], eps)
    }

    @Test
    fun `rotation about the own axis equals the body-fixed turn`() {
        val start = layer("a").copy(rotationX = 20f, rotationY = 30f, rotationZ = 10f)
        val d = drag(listOf(start), listOf("a"))
        d.turn(RotationAxis.Y.ordinal, 25f)
        val got = d.layers().single().pose()
        val want = SceneMath.rotatePoseAbout(start.pose(), RotationAxis.Y, 25f, centre, 400f, 600f)
        assertEquals(want.rotationX, got.rotationX, eps)
        assertEquals(want.rotationY, got.rotationY, eps)
        assertEquals(want.rotationZ, got.rotationZ, eps)
        assertEquals(0f, got.offsetX, eps)
    }

    @Test
    fun `two layers turn rigidly about their shared pivot`() {
        val layers = listOf(layer("a").copy(offset = androidx.compose.ui.geometry.Offset(-100f, 0f)),
            layer("b").copy(offset = androidx.compose.ui.geometry.Offset(100f, 0f)))
        val d = drag(layers, listOf("a", "b"), world = true)
        d.turn(RotationAxis.Z.ordinal, 90f)
        val out = d.layers()
        assertEquals(90f, out[0].rotationZ, eps)
        assertEquals(0f, out[0].offset.x, eps)
        assertEquals(-100f, out[0].offset.y, eps)
        assertEquals(100f, out[1].offset.y, eps)
    }

    @Test
    fun `uniform scale of several layers is about the shared pivot, each in place keeps offsets`() {
        val layers = listOf(layer("a").copy(offset = androidx.compose.ui.geometry.Offset(-100f, 0f)),
            layer("b").copy(offset = androidx.compose.ui.geometry.Offset(100f, 0f)))
        val shared = drag(layers, listOf("a", "b"))
        shared.stretch(2f, ScaleAxis.UNIFORM)
        assertEquals(-200f, shared.layers()[0].offset.x, eps)
        assertEquals(2f, shared.layers()[0].scale, 1e-4f)
        val inPlace = drag(layers, listOf("a", "b"), inPlace = true)
        inPlace.stretch(2f, ScaleAxis.UNIFORM)
        assertEquals(-100f, inPlace.layers()[0].offset.x, eps)
        assertEquals(2f, inPlace.layers()[0].scale, 1e-4f)
    }

    @Test
    fun `a single layer stretches one axis, several or a group refuse it`() {
        val one = drag(listOf(layer("a")), listOf("a"))
        one.stretch(3f, ScaleAxis.X)
        assertEquals(3f, one.layers().single().scaleX, 1e-4f)
        assertEquals(1f, one.layers().single().scaleY, 0f)
        val many = drag(listOf(layer("a"), layer("b")), listOf("a", "b"))
        many.stretch(3f, ScaleAxis.X)
        assertTrue(many.isIdentity)
        val group = drag(listOf(layer("g").copy(type = LayerType.GROUP)), listOf("g"))
        group.stretch(3f, ScaleAxis.Y)
        assertTrue(group.isIdentity)
    }

    @Test
    fun `scale is clamped and a drag is rebuilt from the start, not accumulated`() {
        val d = drag(listOf(layer("a")), listOf("a"))
        d.stretch(1000f, ScaleAxis.UNIFORM)
        assertEquals(PoseOps.MAX_SCALE, d.layers().single().scale, 1e-3f)
        val e = drag(listOf(layer("a")), listOf("a"))
        e.slide(0, 5f)
        e.slide(0, 5f)
        assertEquals(10f, e.layers().single().offset.x, eps)
        assertFalse(e.isIdentity)
    }

    @Test
    fun `a sheared result leaves the layer as it was`() {
        val layers = listOf(layer("g").copy(type = LayerType.GROUP, scaleX = 3f), layer("c", "g").copy(rotationZ = 30f))
        val d = drag(layers, listOf("c"), world = true)
        d.turn(RotationAxis.Z.ordinal, 20f)
        assertEquals(30f, d.layers().first { it.id == "c" }.rotationZ, eps)
    }
}

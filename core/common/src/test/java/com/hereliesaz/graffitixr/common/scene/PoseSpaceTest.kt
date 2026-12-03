package com.hereliesaz.graffitixr.common.scene

import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.LayerType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseSpaceTest {
    private val extent = LayerExtent(400f, 600f)
    private val eps = 1e-2f

    private fun assertPose(expected: PlanePose, actual: PlanePose?) {
        assertNotNull(actual)
        actual!!
        assertEquals(expected.offsetX, actual.offsetX, eps)
        assertEquals(expected.offsetY, actual.offsetY, eps)
        assertEquals(expected.positionZ, actual.positionZ, eps)
        assertEquals(expected.rotationX, actual.rotationX, eps)
        assertEquals(expected.rotationY, actual.rotationY, eps)
        assertEquals(expected.rotationZ, actual.rotationZ, eps)
        assertEquals(expected.scale, actual.scale, 1e-4f)
        assertEquals(expected.scaleX, actual.scaleX, 1e-4f)
        assertEquals(expected.scaleY, actual.scaleY, 1e-4f)
    }

    private fun assertSameModel(a: Affine3, b: Affine3) {
        for (i in 0 until 12) assertEquals("m[$i]", a.m[i], b.m[i], eps)
    }

    @Test
    fun `per-axis scale stretches the plane's own x and y only`() {
        val pose = PlanePose(scale = 2f, scaleX = 3f, scaleY = 0.5f)
        val m = SceneMath.model(pose, extent)
        val c0 = m.column(0)
        val c1 = m.column(1)
        val c2 = m.column(2)
        assertEquals(6f, SceneMath.dot(c0, c0).let { kotlin.math.sqrt(it) }, 1e-4f)
        assertEquals(1f, SceneMath.dot(c1, c1).let { kotlin.math.sqrt(it) }, 1e-4f)
        assertEquals(2f, SceneMath.dot(c2, c2).let { kotlin.math.sqrt(it) }, 1e-4f)
        assertEquals(6f, pose.totalScaleX, 0f)
        assertEquals(1f, pose.totalScaleY, 0f)
    }

    @Test
    fun `a uniform pose is unchanged by the default stretches`() {
        val pose = PlanePose(10f, 20f, 30f, 15f, -20f, 40f, 1.7f)
        assertSameModel(SceneMath.model(pose.copy(scaleX = 1f, scaleY = 1f), extent), SceneMath.model(pose, extent))
        val back = SceneMath.decompose(SceneMath.model(pose, extent), extent.width, extent.height)
        assertPose(pose, back)
        assertEquals(1f, back!!.scaleX, 0f)
        assertEquals(1f, back.scaleY, 0f)
    }

    @Test
    fun `decompose inverts model for a turned pose with per-axis scale`() {
        val pose = PlanePose(-35f, 12f, 80f, 25f, -40f, 70f, 1.3f, 2f, 0.6f)
        assertPose(pose, SceneMath.decompose(SceneMath.model(pose, extent), extent.width, extent.height))
    }

    @Test
    fun `decompose refuses a shear and a mirror`() {
        val sheared = SceneMath.model(PlanePose(rotationZ = 30f, scaleX = 2f), extent)
        val parent = SceneMath.model(PlanePose(scaleX = 3f), extent)
        assertNull(SceneMath.decompose(parent * sheared, extent.width, extent.height))
        val mirror = Affine3(floatArrayOf(-1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f))
        assertNull(SceneMath.decompose(mirror, extent.width, extent.height))
    }

    @Test
    fun `a pose put in scene space and back under the same parent is the same pose`() {
        val parent = listOf(PlanePose(40f, -10f, 25f, 10f, 20f, 30f, 1.5f))
        val own = PlanePose(5f, 6f, 7f, 0f, 0f, 15f, 0.8f)
        val world = own.inScene(parent, extent)
        assertNotNull(world)
        assertPose(own, world!!.inParent(parent, extent))
    }

    @Test
    fun `inParent with no parent returns the pose itself`() {
        val pose = PlanePose(1f, 2f, 3f, 4f, 5f, 6f, 7f)
        assertTrue(pose === pose.inParent(emptyList(), extent))
    }

    @Test
    fun `a world pose placed under a new parent keeps its world model`() {
        val world = PlanePose(100f, 50f, 20f, 15f, 25f, 35f, 1.2f)
        val parent = listOf(PlanePose(30f, 40f, 10f, 0f, 0f, 20f, 2f), PlanePose(-5f, 5f, 0f, 10f, 0f, 0f, 0.5f))
        val local = world.inParent(parent, extent)
        assertNotNull(local)
        assertSameModel(SceneMath.model(world, extent), SceneMath.chainModel(parent + local!!, extent))
    }

    @Test
    fun `reparented moves a pose between chains without moving it in the scene`() {
        val from = listOf(PlanePose(60f, -20f, 15f, 0f, 10f, 45f, 1.4f))
        val to = listOf(PlanePose(-10f, 30f, 5f, 20f, 0f, 0f, 0.7f), PlanePose())
        val own = PlanePose(12f, 8f, -6f, 5f, 0f, 10f, 0.9f)
        val moved = own.reparented(from, to, extent)
        assertNotNull(moved)
        assertSameModel(SceneMath.chainModel(from + own, extent), SceneMath.chainModel(to + moved!!, extent))
    }

    @Test
    fun `reparented from a stretched group to the identity keeps the stretch on the pose`() {
        val from = listOf(PlanePose(scaleX = 2f, scaleY = 3f))
        val moved = PlanePose(offsetX = 10f).reparented(from, listOf(PlanePose()), extent)
        assertNotNull(moved)
        assertEquals(2f, moved!!.scaleX, 1e-4f)
        assertEquals(3f, moved.scaleY, 1e-4f)
    }

    @Test
    fun `layer planePose carries per-axis scale`() {
        val layer = Layer(id = "a", name = "a", scale = 2f, scaleX = 3f, scaleY = 4f, offset = Offset(1f, 2f))
        assertEquals(PlanePose(1f, 2f, 0f, 0f, 0f, 0f, 2f, 3f, 4f), layer.planePose)
    }

    @Test
    fun `per-axis scale round trips and an old layer without the keys reads as uniform`() {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val layer = Layer(id = "a", name = "a", scaleX = 1.5f, scaleY = 0.25f)
        val back = json.decodeFromString<Layer>(json.encodeToString(layer))
        assertEquals(1.5f, back.scaleX, 0f)
        assertEquals(0.25f, back.scaleY, 0f)
        val old = json.decodeFromString<Layer>("""{"id":"a","name":"a","scale":2.0}""")
        assertEquals(1f, old.scaleX, 0f)
        assertEquals(1f, old.scaleY, 0f)
        assertEquals(2f, old.scale, 0f)
    }

    @Test
    fun `a non-finite stretch is saved as 1`() {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val layer = Layer(id = "a", name = "a", scaleX = Float.NaN, scaleY = Float.POSITIVE_INFINITY)
        val text = json.encodeToString(layer)
        val back = json.decodeFromString<Layer>(text)
        assertEquals(1f, back.scaleX, 0f)
        assertEquals(1f, back.scaleY, 0f)
    }

    // ── SceneBounds ──

    private fun group(id: String, parent: String? = null, pose: PlanePose = PlanePose()) = Layer(
        id = id, name = id, type = LayerType.GROUP, parentId = parent,
        offset = Offset(pose.offsetX, pose.offsetY), positionZ = pose.positionZ, rotationX = pose.rotationX,
        rotationY = pose.rotationY, rotationZ = pose.rotationZ, scale = pose.scale,
        scaleX = pose.scaleX, scaleY = pose.scaleY,
    )

    private fun leaf(id: String, parent: String? = null, pose: PlanePose = PlanePose()) =
        group(id, parent, pose).copy(type = LayerType.RASTER)

    @Test
    fun `bounds of a flat layer are its box`() {
        val layers = listOf(leaf("a", pose = PlanePose(offsetX = 10f, offsetY = 20f)))
        val box = SceneBounds.of(layers, setOf("a"), extent)!!
        assertEquals(10f, box.minX, eps)
        assertEquals(410f, box.maxX, eps)
        assertEquals(20f, box.minY, eps)
        assertEquals(620f, box.maxY, eps)
        assertEquals(210f, box.centerX, eps)
    }

    @Test
    fun `a layer inside posed groups is bounded through every group`() {
        val layers = listOf(
            group("outer", pose = PlanePose(offsetX = 100f, scale = 2f)),
            group("inner", parent = "outer", pose = PlanePose(offsetY = 50f)),
            leaf("a", parent = "inner"),
        )
        val own = SceneBounds.of(layers, setOf("a"), extent)!!
        // Own pose alone would give 0..400; the chain scales it about the extent centre by 2 and offsets it.
        assertEquals(100f + (0f - 200f) * 2f + 200f, own.minX, eps)
        assertEquals(100f + (400f - 200f) * 2f + 200f, own.maxX, eps)
        assertEquals((0f - 300f) * 2f + 300f + 2f * 50f, own.minY, eps)
        assertEquals(800f, own.width, eps)
    }

    @Test
    fun `a group is bounded by its descendants, each counted once`() {
        val layers = listOf(
            group("g"),
            leaf("a", parent = "g", pose = PlanePose(offsetX = -100f)),
            leaf("b", parent = "g", pose = PlanePose(offsetX = 100f, positionZ = 40f)),
        )
        val viaGroup = SceneBounds.of(layers, setOf("g"), extent)!!
        val both = SceneBounds.of(layers, setOf("g", "a", "b"), extent)!!
        assertEquals(viaGroup, both)
        assertEquals(-100f, viaGroup.minX, eps)
        assertEquals(500f, viaGroup.maxX, eps)
        assertEquals(0f, viaGroup.minZ, eps)
        assertEquals(40f, viaGroup.maxZ, eps)
    }

    @Test
    fun `bounds use the content box when given and are null for nothing`() {
        val layers = listOf(leaf("a"))
        val box = SceneBounds.of(layers, setOf("a"), extent) { floatArrayOf(10f, 20f, 30f, 60f) }!!
        assertEquals(10f, box.minX, eps)
        assertEquals(30f, box.maxX, eps)
        assertEquals(60f, box.maxY, eps)
        assertNull(SceneBounds.of(layers, setOf("zzz"), extent))
        assertNull(SceneBounds.of(layers, setOf("a"), LayerExtent(0f, 0f)))
        assertNull(SceneBounds.of(listOf(group("empty")), setOf("empty"), extent))
    }

    // ── ArtSheet through a chain ──

    @Test
    fun `an art sheet is the art as seen through its groups`() {
        val box = floatArrayOf(100f, 100f, 200f, 300f)
        val own = PlanePose(offsetX = 10f)
        val group = PlanePose(offsetX = 50f, scale = 2f)
        val plain = ArtSheet.plan(box, own, extent)!!.rect
        val nested = ArtSheet.plan(box, listOf(group, own), extent)!!.rect
        val expected = SceneMath.chainModel(listOf(group, own), extent).apply(100f, 100f, 0f)
        assertEquals(expected[0] - ArtSheet.EDGE_PAD, nested.x, eps)
        assertEquals(expected[1] - ArtSheet.EDGE_PAD, nested.y, eps)
        assertEquals(2f * (plain.width - 2 * ArtSheet.EDGE_PAD) + 2 * ArtSheet.EDGE_PAD, nested.width, eps)
    }

    @Test
    fun `an art sheet through a chain refuses a group placed in 3D and a one-pose chain matches the single pose`() {
        val box = floatArrayOf(0f, 0f, 100f, 100f)
        assertNull(ArtSheet.plan(box, listOf(PlanePose(positionZ = 5f), PlanePose()), extent))
        assertNull(ArtSheet.plan(box, emptyList<PlanePose>(), extent))
        val pose = PlanePose(offsetX = 3f, scale = 1.5f, scaleX = 2f)
        assertEquals(ArtSheet.plan(box, pose, extent), ArtSheet.plan(box, listOf(pose), extent))
    }

    @Test
    fun `an art sheet honours per-axis scale`() {
        val box = floatArrayOf(0f, 0f, 100f, 100f)
        val rect = ArtSheet.plan(box, PlanePose(scaleX = 2f, scaleY = 0.5f), extent)!!.rect
        assertEquals(200f + 2 * ArtSheet.EDGE_PAD, rect.width, eps)
        assertEquals(50f + 2 * ArtSheet.EDGE_PAD, rect.height, eps)
    }
}

@file:Suppress("MaxLineLength")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.ShapeKind
import com.hereliesaz.graffitixr.common.model.VectorShape
import com.hereliesaz.graffitixr.common.scene.SceneCamera
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Geometry checks for [CanvasHitTest.topHit]. Canvas is 1000×1000 → centre (500, 500). Vector
 * layers are used so the local content bounds are exact (no bitmap / ContentScale.Fit needed).
 */
class CanvasHitTestTest {

    private val W = 1000f
    private val H = 1000f

    private fun vlayer(
        id: String,
        w: Float = 400f,
        h: Float = 400f,
        offset: Offset = Offset.Zero,
        scale: Float = 1f,
        rotationZ: Float = 0f,
        visible: Boolean = true,
    ) = Layer(
        id = id,
        name = id,
        shapes = listOf(VectorShape(kind = ShapeKind.RECTANGLE, width = w, height = h)),
        offset = offset,
        scale = scale,
        rotationZ = rotationZ,
        isVisible = visible,
    )

    @Test
    fun `tap at centre hits a centred shape`() {
        assertEquals("a", CanvasHitTest.topHit(listOf(vlayer("a")), Offset(500f, 500f), W, H))
    }

    @Test
    fun `tap inside the 400x400 box hits`() {
        // half-extent 200 → screen box [300, 700] on both axes
        assertEquals("a", CanvasHitTest.topHit(listOf(vlayer("a")), Offset(690f, 310f), W, H))
    }

    @Test
    fun `tap outside the box misses`() {
        // x = 750 → local 250 > 200
        assertNull(CanvasHitTest.topHit(listOf(vlayer("a")), Offset(750f, 500f), W, H))
    }

    @Test
    fun `offset shifts the hit box`() {
        val l = vlayer("a", offset = Offset(100f, 0f)) // box centre → (600, 500)
        assertEquals("a", CanvasHitTest.topHit(listOf(l), Offset(780f, 500f), W, H)) // local x 180
        assertNull(CanvasHitTest.topHit(listOf(l), Offset(350f, 500f), W, H))         // local x -250
    }

    @Test
    fun `scale grows the hit box`() {
        val l = vlayer("a", scale = 2f) // effective screen half-extent 400
        assertEquals("a", CanvasHitTest.topHit(listOf(l), Offset(880f, 500f), W, H)) // local x 190
    }

    @Test
    fun `90 degree rotation swaps the axes`() {
        // 400×200 box: halfW 200, halfH 100. Rotated 90°, screen-y maps to local-x and vice versa.
        val l = vlayer("a", w = 400f, h = 200f, rotationZ = 90f)
        assertEquals("a", CanvasHitTest.topHit(listOf(l), Offset(500f, 680f), W, H)) // dy180 → localX
        assertNull(CanvasHitTest.topHit(listOf(l), Offset(650f, 500f), W, H))         // dx150 → localY
    }

    @Test
    fun `topmost layer wins`() {
        val out = CanvasHitTest.topHit(listOf(vlayer("bottom"), vlayer("top")), Offset(500f, 500f), W, H)
        assertEquals("top", out)
    }

    @Test
    fun `invisible layers are skipped`() {
        assertEquals(
            "shown",
            CanvasHitTest.topHit(listOf(vlayer("shown"), vlayer("hidden", visible = false)), Offset(500f, 500f), W, H),
        )
        assertNull(CanvasHitTest.topHit(listOf(vlayer("hidden", visible = false)), Offset(500f, 500f), W, H))
    }

    @Test
    fun `empty layer list misses`() {
        assertNull(CanvasHitTest.topHit(emptyList(), Offset(500f, 500f), W, H))
    }

    @Test
    fun `zero-size canvas misses`() {
        assertNull(CanvasHitTest.topHit(listOf(vlayer("a")), Offset(0f, 0f), 0f, 0f))
    }

    @Test
    fun `screen corners of a centred unrotated box`() {
        val corners = CanvasHitTest.layerScreenCorners(vlayer("a"), W, H)!!
        assertEquals(4, corners.size)
        assertEquals(300f, corners[0].x, 0.01f) // TL
        assertEquals(300f, corners[0].y, 0.01f)
        assertEquals(700f, corners[2].x, 0.01f) // BR
        assertEquals(700f, corners[2].y, 0.01f)
    }

    @Test
    fun `screen corners rotate about the centre`() {
        // TL local (-200,-200) maps to (700, 300) at +90°.
        val corners = CanvasHitTest.layerScreenCorners(vlayer("a", rotationZ = 90f), W, H)!!
        assertEquals(700f, corners[0].x, 0.01f)
        assertEquals(300f, corners[0].y, 0.01f)
    }

    @Test
    fun `nearest corner within radius picks the closest handle`() {
        // corners: TL(300,300) TR(700,300) BR(700,700) BL(300,700)
        val corners = CanvasHitTest.layerScreenCorners(vlayer("a"), W, H)!!
        assertEquals(1, CanvasHitTest.nearestCornerIndex(Offset(705f, 305f), corners, 30f)) // TR
        assertEquals(3, CanvasHitTest.nearestCornerIndex(Offset(295f, 690f), corners, 30f)) // BL
    }

    @Test
    fun `nearest corner returns null when nothing is within radius`() {
        val corners = CanvasHitTest.layerScreenCorners(vlayer("a"), W, H)!!
        assertNull(CanvasHitTest.nearestCornerIndex(Offset(500f, 500f), corners, 30f)) // centre, far
    }

    @Test
    fun `box centre is the average of the corners`() {
        val bc = CanvasHitTest.boxCenter(CanvasHitTest.layerScreenCorners(vlayer("a"), W, H)!!)
        assertEquals(500f, bc.x, 0.01f)
        assertEquals(500f, bc.y, 0.01f)
    }



    @Test
    fun `angle delta measures signed rotation about the centre`() {
        val c = Offset(500f, 500f)
        assertEquals(-90f, CanvasHitTest.angleDeltaDegrees(c, Offset(600f, 500f), Offset(500f, 400f)), 0.01f)
        assertEquals(90f, CanvasHitTest.angleDeltaDegrees(c, Offset(600f, 500f), Offset(500f, 600f)), 0.01f)
    }

    // ── Infinite-canvas camera composition ──────────────────────────────────────

    @Test
    fun `viewport zoom scales screen corners about the top-left`() {
        // zoom 2, no pan: world corner (300,300) → screen (600,600); (700,700) → (1400,1400)
        val corners = CanvasHitTest.layerScreenCorners(vlayer("a"), W, H, Offset.Zero, 2f)!!
        assertEquals(600f, corners[0].x, 0.01f)
        assertEquals(600f, corners[0].y, 0.01f)
        assertEquals(1400f, corners[2].x, 0.01f)
        assertEquals(1400f, corners[2].y, 0.01f)
    }

    @Test
    fun `viewport offset translates screen corners`() {
        // pan (100,50), zoom 1: world corner (300,300) → screen (400,350)
        val corners = CanvasHitTest.layerScreenCorners(vlayer("a"), W, H, Offset(100f, 50f), 1f)!!
        assertEquals(400f, corners[0].x, 0.01f)
        assertEquals(350f, corners[0].y, 0.01f)
    }

    @Test
    fun `topHit undoes the camera before testing`() {
        val l = listOf(vlayer("a"))
        // zoom 2: the layer's world centre (500,500) sits at screen (1000,1000).
        assertEquals("a", CanvasHitTest.topHit(l, Offset(1000f, 1000f), W, H, Offset.Zero, 2f))
        // screen (600,600) → world (300,300) = TL corner → hit
        assertEquals("a", CanvasHitTest.topHit(l, Offset(600f, 600f), W, H, Offset.Zero, 2f))
        // screen (500,500) → world (250,250) → local x -250 outside ±200 → miss
        assertNull(CanvasHitTest.topHit(l, Offset(500f, 500f), W, H, Offset.Zero, 2f))
        // pan (200,200), zoom 1: world centre (500,500) → screen (700,700)
        assertEquals("a", CanvasHitTest.topHit(l, Offset(700f, 700f), W, H, Offset(200f, 200f), 1f))
    }

    @Test
    fun `camera rotation round-trips between corners and hit-test`() {
        // For any camera (pan/zoom/rotate), the screen centre of the projected box must hit the
        // layer, and a point pushed past a corner must miss — layerScreenCorners and topHit invert
        // each other exactly, including the camera rotation.
        val layer = vlayer("a", offset = Offset(60f, -40f))
        val off = Offset(120f, 30f)
        val zoom = 1.5f
        val rot = 37f
        val corners = CanvasHitTest.layerScreenCorners(layer, W, H, off, zoom, rot)!!
        val center = CanvasHitTest.boxCenter(corners)
        assertEquals("a", CanvasHitTest.topHit(listOf(layer), center, W, H, off, zoom, rot))
        val outside = center + (corners[2] - center) * 1.3f // past the bottom-right corner
        assertNull(CanvasHitTest.topHit(listOf(layer), outside, W, H, off, zoom, rot))
    }

    @Test
    fun `camera rotation moves where a layer projects`() {
        val layer = vlayer("a", offset = Offset(150f, 0f)) // off-centre so a spin actually moves it
        val at = CanvasHitTest.boxCenter(CanvasHitTest.layerScreenCorners(layer, W, H)!!)
        assertEquals("a", CanvasHitTest.topHit(listOf(layer), at, W, H)) // no camera → hits
        // A 90° canvas spin moves the layer off that screen point.
        assertNull(CanvasHitTest.topHit(listOf(layer), at, W, H, Offset.Zero, 1f, 90f))
    }

    @Test
    fun `allHits returns overlapping layers in top-to-bottom order`() {
        val bottom = vlayer("bottom", w = 600f, h = 600f)
        val middle = vlayer("middle", w = 400f, h = 400f)
        val top = vlayer("top", w = 200f, h = 200f)
        val layers = listOf(bottom, middle, top)

        // At (500, 500), all three layers overlap.
        val hits = CanvasHitTest.allHits(layers, Offset(500f, 500f), W, H)
        assertEquals(listOf("top", "middle", "bottom"), hits)

        // At (650, 500), only middle and bottom overlap (top is 200x200 around 500,500).
        val hitsOuter = CanvasHitTest.allHits(layers, Offset(650f, 500f), W, H)
        assertEquals(listOf("middle", "bottom"), hitsOuter)
    }
    // ── The transform frame: what you can pick a layer up by ───────────────────────────────────
    //
    // Two of the box's four corners carry no handle, and none of its four edges did either, so a
    // drag that began on them did nothing at all — the frame looked grabbable the whole way round
    // and answered in two places. These pin the geometry the move grip is built on.

    @Test
    fun `nearBoxEdge catches a point on an edge and not one well inside the box`() {
        val corners = listOf(
            Offset(100f, 100f), Offset(300f, 100f), Offset(300f, 300f), Offset(100f, 300f),
        )
        // On the top edge, midway along it.
        assertTrue(CanvasHitTest.nearBoxEdge(corners, Offset(200f, 104f), tolerancePx = 14f))
        // On the left edge.
        assertTrue(CanvasHitTest.nearBoxEdge(corners, Offset(96f, 200f), tolerancePx = 14f))
        // The middle of the box is the artwork, not the frame.
        assertFalse(CanvasHitTest.nearBoxEdge(corners, Offset(200f, 200f), tolerancePx = 14f))
        // Well outside it.
        assertFalse(CanvasHitTest.nearBoxEdge(corners, Offset(200f, 60f), tolerancePx = 14f))
    }

    @Test
    fun `nearBoxEdge follows the box when it is rotated`() {
        // The same square turned 45 degrees about (200, 200): the corners move to the axis points.
        val corners = listOf(
            Offset(200f, 60f), Offset(340f, 200f), Offset(200f, 340f), Offset(60f, 200f),
        )
        // Midpoint of the top-right edge is on the frame...
        assertTrue(CanvasHitTest.nearBoxEdge(corners, Offset(270f, 130f), tolerancePx = 14f))
        // ...and the point that WOULD be on an edge if the box were still axis-aligned is not.
        assertFalse(CanvasHitTest.nearBoxEdge(corners, Offset(70f, 70f), tolerancePx = 14f))
    }

    @Test
    fun `distanceToSegment measures to the nearer end beyond a segment, not to the infinite line`() {
        val a = Offset(0f, 0f)
        val b = Offset(100f, 0f)
        // Alongside the segment: the perpendicular distance.
        assertEquals(5f, CanvasHitTest.distanceToSegment(Offset(50f, 5f), a, b), 1e-3f)
        // Past the end: measured to the end, NOT 5f down the infinite line the segment sits on.
        assertEquals(
            kotlin.math.hypot(50f, 5f),
            CanvasHitTest.distanceToSegment(Offset(150f, 5f), a, b),
            1e-3f,
        )
        // A degenerate edge is a point.
        assertEquals(10f, CanvasHitTest.distanceToSegment(Offset(0f, 10f), a, a), 1e-3f)
    }

    @Test
    fun `screenDeltaToWorld undoes the camera zoom`() {
        // At 2x, a 20px drag on screen is 10px of world - the layer must not outrun the finger.
        val world = CanvasHitTest.screenDeltaToWorld(Offset(20f, -40f), viewportZoom = 2f, viewportRotation = 0f)
        assertEquals(10f, world.x, 1e-3f)
        assertEquals(-20f, world.y, 1e-3f)
    }

    @Test
    fun `screenDeltaToWorld undoes the camera rotation`() {
        // Camera turned 90 degrees: a drag straight down the screen is a drag along world +x.
        val world = CanvasHitTest.screenDeltaToWorld(Offset(0f, 10f), viewportZoom = 1f, viewportRotation = 90f)
        assertEquals(10f, world.x, 1e-3f)
        assertEquals(0f, world.y, 1e-3f)
    }

    @Test
    fun `screenDeltaToWorld is the identity for an untouched camera, and survives a zero zoom`() {
        val d = Offset(7f, -3f)
        assertEquals(d, CanvasHitTest.screenDeltaToWorld(d, viewportZoom = 1f, viewportRotation = 0f))
        // A degenerate zoom must not produce infinities on the drag path.
        assertEquals(d, CanvasHitTest.screenDeltaToWorld(d, viewportZoom = 0f, viewportRotation = 0f))
    }

    // ── The camera map the Distort/Warp handle overlay rides on ──────────────────────────────────

    @Test
    fun `worldToScreen is the identity under an identity camera`() {
        val p = Offset(120f, -37f)
        val there = CanvasHitTest.worldToScreen(p)
        assertEquals(p.x, there.x, 1e-3f)
        assertEquals(p.y, there.y, 1e-3f)
    }

    @Test
    fun `screenToWorld undoes worldToScreen under pan, zoom and rotation`() {
        val offset = Offset(-140f, 260f)
        val zoom = 2.35f
        val rotation = 37f
        listOf(Offset.Zero, Offset(10f, 10f), Offset(640f, 1480f), Offset(-90f, 55f)).forEach { world ->
            val screen = CanvasHitTest.worldToScreen(world, offset, zoom, rotation)
            val back = CanvasHitTest.screenToWorld(screen, offset, zoom, rotation)
            assertEquals(world.x, back.x, 1e-2f)
            assertEquals(world.y, back.y, 1e-2f)
        }
    }

    @Test
    fun `worldToScreen agrees with the corner map the selection outline draws`() {
        // layerScreenCorners already bakes the camera in; a handle pushed through worldToScreen has
        // to land in exactly the same place or the grid and the selection box disagree on screen.
        val layer = vlayer("l", w = 200f, h = 100f)
        val offset = Offset(64f, -18f)
        val zoom = 1.7f
        val rotation = -22f
        val camCorners = CanvasHitTest.layerScreenCorners(layer, W, H, offset, zoom, rotation)!!
        val worldCorners = CanvasHitTest.layerScreenCorners(layer, W, H)!!
        worldCorners.forEachIndexed { i, world ->
            val viaCamera = CanvasHitTest.worldToScreen(world, offset, zoom, rotation)
            assertEquals(camCorners[i].x, viaCamera.x, 1e-2f)
            assertEquals(camCorners[i].y, viaCamera.y, 1e-2f)
        }
    }

    @Test
    fun `screenToWorld survives a degenerate zoom`() {
        val p = Offset(12f, 34f)
        assertEquals(p, CanvasHitTest.screenToWorld(p, viewportZoom = 0f))
    }

    // ── The finger-sized grab padding of a thin vector shape (a line): MIN_GRAB_DP at the given density ──

    private fun line(scale: Float = 1f, rotationZ: Float = 0f) =
        vlayer("line", w = 300f, h = 6f, scale = scale, rotationZ = rotationZ)

    private fun grabs(layer: Layer, x: Float, y: Float, zoom: Float = 1f, density: Float = 1f): Boolean =
        CanvasHitTest.topHit(listOf(layer), Offset(x, y), W, H, Offset.Zero, zoom, 0f, SceneCamera(), density) != null

    @Test
    fun `a thin line is grabbed within half the minimum either side of it, not beyond`() {
        // 24dp at density 1 is 24 px: 12 px each side of the 6 px box's centre line.
        assertTrue(grabs(line(), 500f, 500f + 11f))
        assertTrue(grabs(line(), 500f, 500f - 11f))
        assertFalse(grabs(line(), 500f, 500f + 14f))
        assertFalse(grabs(line(), 500f, 500f - 14f))
        assertFalse(grabs(line(), 500f + 200f, 500f))
    }

    @Test
    fun `the minimum is dp, so it grows with density`() {
        // At 3x it is 72 px, 36 each side.
        assertTrue(grabs(line(), 500f, 500f + 35f, density = 3f))
        assertFalse(grabs(line(), 500f, 500f + 38f, density = 3f))
        // At 1x the same touch misses.
        assertFalse(grabs(line(), 500f, 500f + 35f, density = 1f))
    }

    @Test
    fun `the pad is a screen size, so zooming in shrinks it in layer units and zooming out grows it`() {
        // Zoom 2 (screen = 2 x world): 12 px each side on screen is 6 layer units.
        assertTrue(grabs(line(), 1000f, 1000f + 2f * 5f, zoom = 2f))
        assertFalse(grabs(line(), 1000f, 1000f + 2f * 8f, zoom = 2f))
        // Zoom 0.5: 12 px on screen is 24 layer units.
        assertTrue(grabs(line(), 250f, 250f + 0.5f * 23f, zoom = 0.5f))
        assertFalse(grabs(line(), 250f, 250f + 0.5f * 26f, zoom = 0.5f))
    }

    @Test
    fun `the pad follows the layer's own scale`() {
        // Scale 2: the 6 unit box is 12 px thick on screen, still padded to 24: 6 layer units each side.
        assertTrue(grabs(line(scale = 2f), 500f, 500f + 2f * 5f))
        assertFalse(grabs(line(scale = 2f), 500f, 500f + 2f * 8f))
        // Scale 4 and zoom 2 together: a layer unit is 8 px, so the pad is 12 / 8 = 1.5 units: below the box (3).
        assertTrue(grabs(line(scale = 4f), 1000f, 1000f + 8f * 2.9f, zoom = 2f))
        assertFalse(grabs(line(scale = 4f), 1000f, 1000f + 8f * 3.2f, zoom = 2f))
    }

    @Test
    fun `a rotated line is padded across its own thickness, not the screen's`() {
        val turned = line(rotationZ = 90f)
        // Turned a quarter, the line runs up and down; its thin axis is now screen x.
        assertTrue(grabs(turned, 500f + 11f, 500f))
        assertFalse(grabs(turned, 500f + 14f, 500f))
        assertTrue(grabs(turned, 500f, 500f + 100f))
        assertFalse(grabs(turned, 500f, 500f + 200f))
    }

    @Test
    fun `a shape bigger than the minimum is not grown`() {
        val big = vlayer("big", w = 400f, h = 400f)
        assertTrue(grabs(big, 500f + 199f, 500f, density = 3f))
        assertFalse(grabs(big, 500f + 205f, 500f, density = 3f))
    }

    @Test
    fun `a child is hit where its parent's transform renders it`() {
        val parent = vlayer("p", offset = Offset(300f, 0f)).copy(shapes = emptyList(), type = com.hereliesaz.graffitixr.common.model.LayerType.GROUP)
        val child = vlayer("c", w = 100f, h = 100f).copy(parentId = "p")
        // Parent shifted +300 x: the child draws around (800, 500), not (500, 500).
        assertEquals("c", CanvasHitTest.topHit(listOf(parent, child), Offset(800f, 500f), W, H))
        assertNull(CanvasHitTest.topHit(listOf(parent, child), Offset(500f, 500f), W, H))
    }

    @Test
    fun `a child of a hidden parent is not hit`() {
        val parent = vlayer("p", visible = false).copy(shapes = emptyList(), type = com.hereliesaz.graffitixr.common.model.LayerType.GROUP)
        val child = vlayer("c", w = 100f, h = 100f).copy(parentId = "p")
        assertNull(CanvasHitTest.topHit(listOf(parent, child), Offset(500f, 500f), W, H))
    }

    @Test
    fun `allHits skips a child of a hidden parent`() {
        val parent = vlayer("p", visible = false).copy(shapes = emptyList(), type = com.hereliesaz.graffitixr.common.model.LayerType.GROUP)
        val child = vlayer("c", w = 100f, h = 100f).copy(parentId = "p")
        assertTrue(CanvasHitTest.allHits(listOf(parent, child), Offset(500f, 500f), W, H).isEmpty())
    }

    @Test
    fun `allHits finds a child where its parent's transform renders it`() {
        val parent = vlayer("p", offset = Offset(300f, 0f)).copy(shapes = emptyList(), type = com.hereliesaz.graffitixr.common.model.LayerType.GROUP)
        val child = vlayer("c", w = 100f, h = 100f).copy(parentId = "p")
        assertEquals(listOf("c"), CanvasHitTest.allHits(listOf(parent, child), Offset(800f, 500f), W, H))
        assertTrue(CanvasHitTest.allHits(listOf(parent, child), Offset(500f, 500f), W, H).isEmpty())
    }
}

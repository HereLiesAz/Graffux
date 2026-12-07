@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.common.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The revolve guide (lathe, torus) and the built-in primitives: both must yield valid, insertable payloads. */
class SurfaceRevolveTest {
    private fun ok(r: SurfaceParse) = (r as SurfaceParse.Ok).payload

    @Test fun latheOfASlantedLineIsASymmetricClosedOutline() {
        val p = ok(SurfaceRevolve.lathe("Vase", listOf(0.5f to 0.1f, 0.8f to 0.9f), 0.5f))
        val f = p.front
        assertEquals(f.first(), f.last())
        assertTrue(SurfacePayload.isClosedOutline(f))
        assertEquals(f.maxOf { it.first } - 0.5f, 0.5f - f.minOf { it.first }, 1e-4f)
    }

    @Test fun latheProducesAProfileThatBuilds() {
        val p = ok(SurfaceRevolve.lathe("Vase", listOf(0.5f to 0.1f, 0.8f to 0.9f), 0.5f))
        assertNotNull(p.toProfile(1000f, 800f))
    }

    @Test fun latheWithOffAxisProfileUsesDistanceFromAxis() {
        val left = ok(SurfaceRevolve.lathe("A", listOf(0.2f to 0.1f, 0.2f to 0.9f), 0.5f))
        val right = ok(SurfaceRevolve.lathe("B", listOf(0.8f to 0.1f, 0.8f to 0.9f), 0.5f))
        assertEquals(left.front.map { it.first }, right.front.map { it.first })
    }

    @Test fun flatOrAxisProfileIsRejected() {
        assertTrue(SurfaceRevolve.lathe("x", listOf(0.1f to 0.5f, 0.9f to 0.5f), 0.5f) is SurfaceParse.Rejected)
        assertTrue(SurfaceRevolve.lathe("x", listOf(0.5f to 0.1f, 0.5f to 0.9f), 0.5f) is SurfaceParse.Rejected)
        assertTrue(SurfaceRevolve.lathe("x", listOf(0.5f to 0.1f), 0.5f) is SurfaceParse.Rejected)
    }

    @Test fun longProfileIsThinnedWithinLimit() {
        val prof = (0..600).map { (0.5f + 0.3f * it / 600f) to (0.1f + 0.8f * it / 600f) }
        val p = ok(SurfaceRevolve.lathe("Long", prof, 0.5f))
        assertTrue(p.front.size <= SurfacePayload.MAX_POINTS)
    }

    private fun inside(poly: List<Pair<Float, Float>>, x: Float, y: Float): Boolean {
        var c = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val (xi, yi) = poly[i]
            val (xj, yj) = poly[j]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    @Test fun torusHasAHoleInItsTopViewAndAFilledSilhouette() {
        val p = ok(SurfaceRevolve.torus("Donut", 0.3f, 0.1f))
        val top = p.top!!
        assertTrue(SurfacePayload.isClosedOutline(top))
        assertTrue("the hole", !inside(top, 0.5f, 0.5f))
        val outer = top.maxOf { it.first } - 0.5f
        assertTrue("the ring", inside(top, 0.5f - outer * 0.9f, 0.5f))
        assertTrue("seen from the side the hole is hidden", inside(p.front, 0.5f, 0.5f))
        assertTrue(SurfaceRevolve.torus("x", 0f, 0.1f) is SurfaceParse.Rejected)
        assertTrue(SurfaceRevolve.torus("x", 0.1f, 0.3f) is SurfaceParse.Rejected)
    }

    @Test fun aSolidProfileHasNoHole() {
        val p = ok(SurfaceRevolve.lathe("Vase", listOf(0.5f to 0.1f, 0.8f to 0.9f), 0.5f))
        assertTrue(inside(p.top!!, 0.5f, 0.5f))
    }

    @Test fun silhouetteOfACircleProfileIsASmoothBulge() {
        val p = SurfacePrimitives.of(SurfacePrimitives.Kind.SPHERE)
        val widths = p.front.filter { it.second in 0.45f..0.55f }.map { it.first }
        assertTrue(widths.max() - widths.min() > 0.8f)
    }

    @Test fun everyPrimitiveIsValidAndBuilds() {
        SurfacePrimitives.Kind.values().forEach {
            val p = SurfacePrimitives.of(it)
            assertEquals(it.label, p.name)
            assertNotNull(it.name, p.toProfile(1000f, 800f))
        }
    }

    @Test fun nameQuotesCannotBreakTheJson() {
        assertTrue(SurfaceRevolve.lathe("a\"b", listOf(0.5f to 0.1f, 0.8f to 0.9f), 0.5f) is SurfaceParse.Ok)
    }
}

/** The revolve sketch: screen points to the unit box, thinning, and the lathe it builds. */
class RevolveSketchTest {
    @Test fun squareIsCentredInAWideArea() {
        val p = RevolveSketch.toUnitBox(listOf(500f to 0f, 500f to 1000f, 0f to 500f), 1000f, 1000f)
        assertEquals(listOf(0.5f to 0f, 0.5f to 1f, 0f to 0.5f), p)
        val wide = RevolveSketch.toUnitBox(listOf(1000f to 500f), 2000f, 1000f)
        assertEquals(0.5f to 0.5f, wide.single())
        assertEquals(0.5f, RevolveSketch.axisToUnit(1000f, 2000f, 1000f), 1e-6f)
    }

    @Test fun pointsOutsideTheAreaAreClamped() {
        assertEquals(listOf(0f to 1f), RevolveSketch.toUnitBox(listOf(-50f to 5000f), 1000f, 1000f))
    }

    @Test fun thinningKeepsEndsAndDropsCrowdedPoints() {
        val dense = (0..100).map { 0.5f + it * 0.001f to it * 0.001f }
        val t = RevolveSketch.thin(dense)
        assertEquals(dense.first(), t.first())
        assertEquals(dense.last(), t.last())
        assertTrue(t.size < 20)
    }

    @Test fun aSketchedBowlBuildsAndAFlatOneIsRejected() {
        val arc = (0..20).map { 600f + 300f * kotlin.math.sin(it * 0.15f) to 100f + it * 40f }
        assertTrue(RevolveSketch.build("Bowl", arc, 500f, 1000f, 1000f) is SurfaceParse.Ok)
        val flat = RevolveSketch.build("Flat", listOf(100f to 500f, 900f to 500f), 500f, 1000f, 1000f)
        assertTrue(flat is SurfaceParse.Rejected)
    }
}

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

    @Test fun torusIsAValidOuterDisc() {
        val p = ok(SurfaceRevolve.torus("Donut", 0.3f, 0.1f))
        assertTrue(SurfacePayload.isClosedOutline(p.front))
        assertTrue(SurfaceRevolve.torus("x", 0f, 0.1f) is SurfaceParse.Rejected)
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

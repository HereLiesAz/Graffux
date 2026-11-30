@file:Suppress("MagicNumber", "MaxLineLength")

package com.hereliesaz.graffitixr.design.components

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** [clearRun]: the widest stretch of width the obstacles leave across a vertical band. */
class ClearRunTest {
    private val screen = DropRect(0f, 0f, 400f, 800f)
    private val gap = 8f

    private fun run(vararg obstacles: DropRect, top: Float = 400f, bottom: Float = 700f, near: Float = 200f) =
        clearRun(screen, obstacles.toList(), gap, top, bottom, near)

    @Test
    fun `no obstacles leaves the whole width`() {
        assertEquals(DropRect(0f, 400f, 400f, 700f), run())
    }

    @Test
    fun `a rail on each side leaves what is between them, each kept the gap away`() {
        val r = run(DropRect(0f, 0f, 60f, 800f), DropRect(340f, 0f, 400f, 800f))!!
        assertEquals(68f, r.left, 0.01f)
        assertEquals(332f, r.right, 0.01f)
    }

    @Test
    fun `a rail on one side only moves that side`() {
        val r = run(DropRect(340f, 0f, 400f, 800f))!!
        assertEquals(0f, r.left, 0.01f)
        assertEquals(332f, r.right, 0.01f)
    }

    @Test
    fun `an obstacle outside the band does not narrow it`() {
        // The top bar, above the band.
        assertEquals(400f, run(DropRect(0f, 0f, 400f, 60f))!!.width, 0.01f)
        // The band's own edge touches nothing: an obstacle ending exactly gap above it is clear.
        assertEquals(400f, run(DropRect(0f, 300f, 400f, 392f))!!.width, 0.01f)
    }

    @Test
    fun `an obstacle overlapping the band narrows it however high it is`() {
        val r = run(DropRect(0f, 0f, 400f, 401f))
        assertNull(r)
    }

    @Test
    fun `a toolbox in the middle leaves the wider side`() {
        val r = run(DropRect(150f, 450f, 200f, 500f))!!
        assertEquals(208f, r.left, 0.01f)
        assertEquals(400f, r.right, 0.01f)
    }

    @Test
    fun `equally wide stretches go to the one nearest the target`() {
        val box = DropRect(180f, 450f, 220f, 500f)
        val nearLeft = run(box, near = 10f)!!
        val nearRight = run(box, near = 390f)!!
        assertEquals(0f, nearLeft.left, 0.01f)
        assertEquals(nearLeft.width, nearRight.width, 0.01f)
        assertEquals(400f, nearRight.right, 0.01f)
    }

    @Test
    fun `nothing free is null`() {
        assertNull(run(DropRect(0f, 0f, 400f, 800f)))
    }

    @Test
    fun `an empty band is null`() {
        assertNull(clearRun(screen, emptyList(), gap, 500f, 500f))
    }

    @Test
    fun `obstacle order does not matter`() {
        val a = DropRect(0f, 0f, 60f, 800f)
        val b = DropRect(340f, 0f, 400f, 800f)
        val c = DropRect(150f, 450f, 200f, 500f)
        assertEquals(run(a, b, c), run(c, b, a))
    }

    @Test
    fun `fuzz - the run is free of every obstacle in the band, inside the container and as wide as any gap`() {
        val rnd = Random(20260101)
        repeat(2000) { n ->
            val obstacles = List(rnd.nextInt(0, 6)) {
                val l = rnd.nextFloat() * 380f
                val t = rnd.nextFloat() * 780f
                DropRect(l, t, l + 5f + rnd.nextFloat() * 120f, t + 5f + rnd.nextFloat() * 400f)
            }
            val top = rnd.nextFloat() * 700f
            val bottom = top + 1f + rnd.nextFloat() * (799f - top)
            val near = rnd.nextFloat() * 400f
            val r = clearRun(screen, obstacles, gap, top, bottom, near)
            val band = DropRect(0f, top, 400f, bottom)
            val blocking = obstacles.map { it.inflate(gap) }.filter { it.overlaps(band) }
            if (r == null) {
                // Nothing free: the obstacles must cover the whole width.
                var cursor = 0f
                for (o in blocking.sortedBy { it.left }) {
                    assertFalse("seed $n: a free gap before ${o.left}", o.left > cursor + 0.001f)
                    cursor = maxOf(cursor, o.right)
                }
                assertTrue("seed $n: covered only to $cursor", cursor >= 400f - 0.001f)
            } else {
                assertTrue("seed $n: outside the container $r", r.left >= 0f && r.right <= 400f && r.width > 0f)
                blocking.forEach { assertFalse("seed $n: $r overlaps $it", r.overlaps(it)) }
                // No wider free stretch exists: probe every pair of edges.
                val edges = (listOf(0f, 400f) + blocking.flatMap { listOf(it.left, it.right) }).filter { it in 0f..400f }.sorted()
                for (i in edges.indices) for (j in i + 1 until edges.size) {
                    val probe = DropRect(edges[i], top, edges[j], bottom)
                    if (!probe.isEmpty && blocking.none { it.overlaps(probe) }) {
                        assertTrue("seed $n: $probe is wider than $r", probe.width <= r.width + 0.001f)
                    }
                }
                assertNotNull(r)
            }
        }
    }
}

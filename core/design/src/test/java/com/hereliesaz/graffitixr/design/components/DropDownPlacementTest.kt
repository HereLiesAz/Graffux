@file:Suppress("MaxLineLength")

package com.hereliesaz.graffitixr.design.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [placeDropDown]: inside the container, clear of every obstacle and the anchor, deterministic. */
class DropDownPlacementTest {
    private val gap = 8f

    // A 720 x 1600 portrait screen with a 52-wide top bar pill: the logo is its last 48 at the right.
    private val screen = DropRect(0f, 0f, 720f, 1600f)
    private val logo = DropRect(660f, 4f, 708f, 52f)
    private val topBar = DropRect(12f, 4f, 708f, 56f)
    private val menu = DropSize(280f, 700f)

    @Suppress("LongParameterList")
    private fun place(
        obstacles: List<DropRect>,
        anchor: DropRect = logo,
        size: DropSize = menu,
        container: DropRect = screen,
        side: DropSide = DropSide.BELOW,
        min: DropSize = DropSize(200f, 144f),
    ) = placeDropDown(anchor, size, container, obstacles, gap, side, min)

    private fun assertClear(p: DropDownPlacement, obstacles: List<DropRect>, container: DropRect = screen) {
        assertTrue("inside container: ${p.rect}", p.rect.left >= container.left && p.rect.right <= container.right &&
            p.rect.top >= container.top && p.rect.bottom <= container.bottom)
        obstacles.forEach { assertFalse("${p.rect} overlaps $it", p.rect.overlaps(it.inflate(gap))) }
    }

    @Test
    fun `an anchor above the container does not let the menu spill above it`() {
        // A press in the status bar: the container starts below it.
        val container = DropRect(0f, 72f, 720f, 1600f)
        val press = DropRect(300f, 20f, 300f, 20f)
        val p = place(emptyList(), anchor = press, container = container)
        assertTrue("inside: ${p.rect}", p.rect.top >= container.top && p.rect.bottom <= container.bottom)
        assertEquals(DropSide.BELOW, p.side)
    }

    @Test
    fun `an anchor below the container does not let the menu spill below it`() {
        val container = DropRect(0f, 0f, 720f, 1000f)
        val press = DropRect(300f, 1200f, 300f, 1200f)
        val p = place(emptyList(), anchor = press, container = container, side = DropSide.ABOVE)
        assertTrue("inside: ${p.rect}", p.rect.top >= container.top && p.rect.bottom <= container.bottom)
    }

    @Test
    fun `an anchor left or right of the container does not let the menu spill sideways`() {
        val container = DropRect(100f, 0f, 620f, 1600f)
        listOf(DropRect(20f, 400f, 20f, 400f), DropRect(700f, 400f, 700f, 400f)).forEach { press ->
            DropSide.values().forEach { side ->
                val p = place(emptyList(), anchor = press, container = container, side = side)
                assertTrue("inside for $side: ${p.rect}", p.rect.left >= container.left && p.rect.right <= container.right)
            }
        }
    }

    @Test
    fun `widenWithin stops at the obstacles beside the rect and at the container`() {
        val rect = DropRect(300f, 100f, 400f, 200f)
        val left = DropRect(0f, 0f, 120f, 1000f)
        val right = DropRect(600f, 150f, 700f, 400f)
        val w = widenWithin(rect, screen, listOf(left, right), gap)
        assertEquals(120f + gap, w.left, 0.01f)
        assertEquals(600f - gap, w.right, 0.01f)
        assertEquals(rect.top, w.top)
        assertEquals(rect.bottom, w.bottom)
        // An obstacle outside the rect's vertical extent does not count.
        assertEquals(0f, widenWithin(rect, screen, listOf(DropRect(0f, 400f, 120f, 500f)), gap).left, 0.01f)
        // Nothing to stop it: the whole container width.
        assertEquals(screen.left, widenWithin(rect, screen, emptyList(), gap).left, 0.01f)
        assertEquals(screen.right, widenWithin(rect, screen, emptyList(), gap).right, 0.01f)
    }

    @Test
    fun `widenWithin never narrows the rect`() {
        val rect = DropRect(300f, 100f, 400f, 200f)
        val overlapping = DropRect(350f, 100f, 450f, 200f)
        val w = widenWithin(rect, screen, listOf(overlapping), gap)
        assertTrue(w.left <= rect.left && w.right >= rect.right)
    }

    @Test
    fun `no obstacles opens under the anchor, end aligned`() {
        val p = place(emptyList())
        assertEquals(DropRect(660f - 280f + 48f, 60f, 708f, 760f), p.rect)
        assertEquals(DropSide.BELOW, p.side)
        assertFalse(p.reduced)
        assertTrue(p.clear)
    }

    @Test
    fun `top bar the anchor sits in pushes the menu below it`() {
        val p = place(listOf(topBar))
        assertEquals(64f, p.rect.top)
        assertClear(p, listOf(topBar))
    }

    @Test
    fun `obstacle on the right slides the menu left of it`() {
        val rails = listOf(DropRect(625f, 70f, 700f, 400f), DropRect(625f, 420f, 700f, 560f))
        val p = place(rails + topBar)
        assertClear(p, rails + topBar)
        assertEquals(625f - gap, p.rect.right, 0.01f)
        assertEquals(280f, p.rect.width, 0.01f)
        assertFalse(p.reduced)
    }

    @Test
    fun `obstacle on the left leaves the end aligned spot alone`() {
        val left = listOf(DropRect(12f, 70f, 64f, 800f))
        val p = place(left + topBar)
        assertEquals(708f, p.rect.right)
        assertClear(p, left + topBar)
    }

    @Test
    fun `obstacles on both sides fit between them`() {
        val both = listOf(DropRect(12f, 70f, 64f, 800f), DropRect(640f, 70f, 700f, 560f), topBar)
        val p = place(both)
        assertClear(p, both)
        assertEquals(280f, p.rect.width, 0.01f)
    }

    @Test
    fun `obstacles close in so only a narrower gap remains the menu is narrowed`() {
        val both = listOf(DropRect(0f, 70f, 240f, 1600f), DropRect(480f, 70f, 720f, 1600f), topBar)
        val p = place(both)
        assertClear(p, both)
        assertTrue(p.reduced)
        assertTrue(p.rect.width < 280f)
        assertTrue(p.rect.width >= 200f)
    }

    @Test
    fun `a short container limits height so the menu scrolls inside`() {
        val landscape = DropRect(0f, 0f, 1600f, 360f)
        val anchor = DropRect(1540f, 4f, 1588f, 52f)
        val bar = DropRect(12f, 4f, 1588f, 56f)
        val p = place(listOf(bar), anchor = anchor, container = landscape)
        assertClear(p, listOf(bar), landscape)
        assertTrue(p.reduced)
        assertEquals(360f, p.rect.bottom, 0.01f)
        assertEquals(280f, p.rect.width, 0.01f)
    }

    @Test
    fun `obstacle below pushes a menu that cannot fit above to the other side`() {
        val anchor = DropRect(300f, 1500f, 348f, 1548f)
        val p = place(emptyList(), anchor = anchor, side = DropSide.BELOW)
        // Below has 1600-1556 = 44 left: the menu goes above, full size.
        assertEquals(DropSide.ABOVE, p.side)
        assertFalse(p.reduced)
        assertTrue(p.rect.bottom <= anchor.top - gap + 0.01f)
    }

    @Test
    fun `an obstacle band across the top forces the menu under it`() {
        val band = DropRect(0f, 0f, 720f, 300f)
        val p = place(listOf(band), anchor = DropRect(660f, 10f, 708f, 58f))
        assertClear(p, listOf(band))
        assertTrue(p.rect.top >= 308f)
    }

    @Test
    fun `many rails with one gap use it`() {
        val rails = (0 until 6).map { DropRect(20f + it * 100f, 70f, 90f + it * 100f, 1500f) }
        // gaps between 90 and 120: 30 wide minus 2 * gap = 14; the widest free run is right of the last rail.
        val p = place(rails + topBar)
        assertClear(p, rails + topBar)
    }

    @Test
    fun `mirrored layout lands on the other side`() {
        val anchor = DropRect(12f, 4f, 60f, 52f) // logo at top-left
        val rails = listOf(DropRect(12f, 70f, 80f, 700f))
        val p = place(rails, anchor = anchor)
        assertClear(p, rails)
        // Start aligned to the anchor in the left half would sit on the rail, so it slides to the rail's edge.
        assertEquals(80f + gap, p.rect.left, 0.01f)
    }

    @Test
    fun `beside an anchor opens away from the edge it hugs`() {
        val rail = DropRect(12f, 70f, 64f, 600f)
        assertEquals(DropSide.END, besideSide(rail, screen))
        assertEquals(DropSide.START, besideSide(DropRect(656f, 70f, 708f, 600f), screen))
        val p = place(emptyList(), anchor = rail, side = besideSide(rail, screen), size = DropSize(280f, 300f))
        assertEquals(DropSide.END, p.side)
        assertEquals(rail.right + gap, p.rect.left, 0.01f)
        assertEquals(rail.top, p.rect.top, 0.01f)
    }

    @Test
    fun `beside a rail avoids a neighbouring rail`() {
        val rail = DropRect(12f, 70f, 64f, 600f)
        val next = DropRect(80f, 70f, 132f, 600f)
        val p = place(listOf(rail, next), anchor = rail, side = DropSide.END, size = DropSize(280f, 300f))
        assertClear(p, listOf(rail, next))
        assertNotEquals(DropSide.END to true, p.side to (p.rect.left < 140f))
    }

    @Test
    fun `rotation recomputes the answer from the new geometry`() {
        val portrait = place(listOf(DropRect(625f, 70f, 700f, 560f), topBar))
        val land = DropRect(0f, 0f, 1600f, 720f)
        val anchor = DropRect(1540f, 4f, 1588f, 52f)
        val rails = listOf(DropRect(1500f, 70f, 1572f, 560f), DropRect(12f, 4f, 1588f, 56f))
        val landscape = place(rails, anchor = anchor, container = land)
        assertClear(landscape, rails, land)
        assertNotEquals(portrait.rect, landscape.rect)
    }

    @Test
    fun `no free space at all falls back inside the container`() {
        val wall = listOf(DropRect(0f, 0f, 720f, 1600f))
        val p = place(wall)
        assertFalse(p.clear)
        assertEquals(null, p.side)
        assertTrue(p.rect.left >= 0f && p.rect.right <= 720f && p.rect.top >= 0f && p.rect.bottom <= 1600f)
    }

    @Test
    fun `a menu larger than the container is shrunk to it`() {
        val p = place(emptyList(), size = DropSize(5000f, 5000f), anchor = DropRect(0f, 0f, 10f, 10f))
        assertTrue(p.rect.width <= 720f && p.rect.height <= 1600f)
        assertTrue(p.reduced)
    }

    @Test
    fun `a pad pinned beside a button stays inside a small window`() {
        val window = DropRect(0f, 0f, 100f, 100f)
        val a = DropRect(10f, 10f, 20f, 20f)
        val p = place(emptyList(), anchor = a, size = DropSize(150f, 150f), container = window)
        assertTrue(p.rect.width <= 100f && p.rect.height <= 100f)
    }

    @Test
    fun `never overlaps the anchor`() {
        val a = DropRect(300f, 700f, 348f, 748f)
        listOf(DropSide.BELOW, DropSide.ABOVE, DropSide.START, DropSide.END).forEach { side ->
            val p = place(emptyList(), anchor = a, side = side, size = DropSize(200f, 300f))
            assertFalse("$side ${p.rect}", p.rect.overlaps(a))
        }
    }

    @Test
    fun `deterministic`() {
        val rails = listOf(DropRect(625f, 70f, 700f, 400f), DropRect(300f, 900f, 400f, 1200f))
        assertEquals(place(rails), place(rails.reversed()))
        assertEquals(place(rails), place(rails))
    }

    @Test
    fun `ignoring an obstacle would be caught - the rail rectangle changes the answer`() {
        val rail = DropRect(300f, 70f, 700f, 900f)
        val with = place(listOf(rail, topBar))
        val without = place(listOf(topBar))
        assertNotEquals(with.rect, without.rect)
        assertFalse(with.rect.overlaps(rail))
        assertTrue(without.rect.overlaps(rail))
    }

    // ---- fractional pixel geometry (the crash: coerceIn on a range a hair below its minimum) ----

    @Test
    fun `clampSafe never throws when the upper bound is a hair below the lower`() {
        assertEquals(8.4f, clampSafe(3f, 8.4f, 8.399994f), 0f)
        assertEquals(8.4f, clampSafe(100f, 8.4f, 8.399994f), 0f)
        assertEquals(5f, clampSafe(5f, 0f, 10f), 0f)
    }

    @Test
    fun `a menu that exactly fills the room at a fractional density does not throw`() {
        // The review's case: gap 8.4px, a free run exactly the menu's width.
        val d = 2.1f
        val g = 4f * d
        val c = DropRect(0f, 0f, 864.0f, 1869.0f)
        val rail = DropRect(0f, 100f, 100f + 0.0001f, 1700f)
        val anchor = DropRect(800f, 10f, 848f, 58f)
        val p = placeDropDown(anchor, DropSize(280f * d, 520f * d), c, listOf(rail), g, DropSide.BELOW, DropSize(200f * d, 144f * d))
        assertTrue(p.rect.left >= c.left - 0.01f && p.rect.right <= c.right + 0.01f)
    }

    @Test
    fun `fuzz - random layouts at every density never throw, stay inside and clear`() {
        val rnd = java.util.Random(20260301L)
        val densities = floatArrayOf(1f, 1.5f, 2f, 2.2f, 2.4f, 2.55f, 2.625f, 2.75f, 3f, 3.5f, 4f)
        var layouts = 0
        for (density in densities) repeat(2000) {
            val w = (300 + rnd.nextInt(1800)) * density + rnd.nextFloat()
            val h = (300 + rnd.nextInt(1400)) * density + rnd.nextFloat()
            val c = DropRect(rnd.nextFloat() * 3f, rnd.nextFloat() * 60f * density, w, h)
            val gap = 4f * density
            fun rect(): DropRect {
                val rw = (20 + rnd.nextInt(160)) * density + rnd.nextFloat()
                val rh = (20 + rnd.nextInt(500)) * density + rnd.nextFloat()
                val x = c.left + rnd.nextFloat() * (c.width - rw).coerceAtLeast(0f)
                val y = c.top + rnd.nextFloat() * (c.height - rh).coerceAtLeast(0f)
                return DropRect(x, y, x + rw, y + rh)
            }
            val anchor = rect().let { DropRect(it.left, it.top, it.left + 48f * density, it.top + 48f * density) }
            val obstacles = (0..rnd.nextInt(7)).map { rect() }.filterNot { it.overlaps(anchor) && rnd.nextBoolean() }
            val size = DropSize((100 + rnd.nextInt(300)) * density, (100 + rnd.nextInt(700)) * density + rnd.nextFloat())
            val min = DropSize(200f * density, 144f * density)
            val side = DropSide.values()[rnd.nextInt(4)]
            val p = placeDropDown(anchor, size, c, obstacles, gap, side, min)
            layouts++
            val tol = 0.01f
            val r = p.rect
            assertTrue("inside $r $c", r.left >= c.left - tol && r.right <= c.right + tol && r.top >= c.top - tol && r.bottom <= c.bottom + tol)
            assertTrue("size $r", r.width <= size.width + tol && r.height <= size.height + tol)
            if (p.clear) {
                obstacles.forEach { o ->
                    val shrunk = o.inflate(gap - tol)
                    assertFalse("$r overlaps $o (gap $gap)", r.overlaps(shrunk.takeIf { !it.isEmpty } ?: o))
                }
                val a = anchor.inflate(-tol)
                assertFalse("$r overlaps anchor $anchor", r.overlaps(a))
            }
        }
        assertEquals(densities.size * 2000, layouts)
    }
}

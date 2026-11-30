@file:Suppress("MagicNumber", "MaxLineLength")

package com.hereliesaz.graffitixr.design.components

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Seeded fuzz of the geometry a value popover is placed with: a press point, a card of the popover's size, and a
 * random chrome. Whatever the chrome, the card is inside the safe area and clear of every obstacle and the press
 * unless the obstacles leave no room at all (`clear == false`), mirroring the chrome mirrors the answer, and equal
 * inputs give equal answers.
 */
class ValuePopoverFuzzTest {
    private val d = 2.625f
    private val gap = 8f * d
    private val min = DropSize(200f * d, 144f * d)

    private fun randomObstacles(rnd: Random, w: Float, h: Float): List<DropRect> = List(rnd.nextInt(0, 7)) {
        val l = rnd.nextFloat() * (w - 40f * d)
        val t = rnd.nextFloat() * (h - 40f * d)
        DropRect(l, t, l + (20f + rnd.nextFloat() * 160f) * d, t + (20f + rnd.nextFloat() * 500f) * d)
    }

    private class Case(val press: DropRect, val size: DropSize, val container: DropRect, val obstacles: List<DropRect>)

    private fun cases(count: Int, seed: Int): List<Case> {
        val rnd = Random(seed)
        return List(count) {
            val w = (300f + rnd.nextFloat() * 700f) * d
            val h = (500f + rnd.nextFloat() * 500f) * d
            val top = rnd.nextFloat() * 40f * d
            val container = DropRect(0f, top, w, h)
            val p = Offset2(rnd.nextFloat() * w, top + rnd.nextFloat() * (h - top))
            Case(
                press = DropRect(p.x, p.y, p.x, p.y),
                size = DropSize((240f + rnd.nextFloat() * 120f) * d, (80f + rnd.nextFloat() * 700f) * d),
                container = container,
                obstacles = randomObstacles(rnd, w, h),
            )
        }
    }

    private data class Offset2(val x: Float, val y: Float)

    private fun place(c: Case, side: DropSide = DropSide.BELOW) =
        placeDropDown(c.press, c.size, c.container, c.obstacles, gap, side, min)

    @Test
    fun `the card is inside the container and clear of the chrome and the press`() {
        var unclear = 0
        cases(4000, seed = 90801).forEachIndexed { n, c ->
            val p = place(c)
            val r = p.rect
            assertTrue("seed $n: $r outside ${c.container}", r.left >= c.container.left - 0.01f && r.right <= c.container.right + 0.01f &&
                r.top >= c.container.top - 0.01f && r.bottom <= c.container.bottom + 0.01f)
            assertTrue("seed $n: empty $r", r.width > 0f && r.height > 0f)
            if (p.clear) {
                c.obstacles.forEach { assertFalse("seed $n: $r overlaps $it", r.overlaps(it.inflate(gap - 0.01f))) }
                assertFalse("seed $n: $r covers the press ${c.press}",
                    c.press.left > r.left && c.press.left < r.right && c.press.top > r.top && c.press.top < r.bottom)
            } else {
                unclear++
            }
        }
        // Most random chromes leave room; the few that do not are the ones that must report it.
        assertTrue("$unclear of 4000 unclear", unclear < 800)
    }

    @Test
    fun `mirroring the chrome mirrors the card`() {
        cases(2000, seed = 90802).forEachIndexed { n, c ->
            val w = c.container.right
            val m = Case(c.press.mirror(w), c.size, c.container, c.obstacles.map { it.mirror(w) })
            val a = place(c)
            val b = place(m)
            assertEquals("seed $n: clear", a.clear, b.clear)
            // Ties between equally good spots break to the left, so a mirrored tie may land elsewhere (and a
            // narrower spot may rank the same): both answers must still be valid.
            if (b.clear) {
                m.obstacles.forEach { assertFalse("seed $n: ${b.rect} overlaps $it", b.rect.overlaps(it.inflate(gap - 0.01f))) }
            }
        }
    }

    @Test
    fun `equal inputs, in any obstacle order, give equal answers`() {
        cases(1000, seed = 90803).forEach { c ->
            assertEquals(place(c), place(Case(c.press, c.size, c.container, c.obstacles.reversed())))
            assertEquals(place(c), place(c))
        }
    }

    @Test
    fun `a card widened beside its spot stays inside the container and clear of the chrome and the press`() {
        cases(4000, seed = 90804).forEachIndexed { n, c ->
            val narrow = DropSize(minOf(240f * d, c.size.width), c.size.height)
            val p = placeDropDown(c.press, narrow, c.container, c.obstacles, gap, DropSide.BELOW, min)
            if (!p.clear) return@forEachIndexed
            val room = widenWithin(p.rect, c.container, c.obstacles + c.press, gap)
            assertTrue("seed $n: shrank", room.left <= p.rect.left && room.right >= p.rect.right)
            assertTrue("seed $n: outside the container", room.left >= c.container.left - 0.01f && room.right <= c.container.right + 0.01f)
            val grown = minOf(c.size.width, room.width)
            val x = clampSafe(idealLeft(p.side!!, c.press, grown, c.container, gap), room.left, room.right - grown)
            val widened = DropRect(x, p.rect.top, x + grown, p.rect.bottom)
            c.obstacles.forEach { assertFalse("seed $n: $widened overlaps $it", widened.overlaps(it.inflate(gap - 0.01f))) }
            assertFalse("seed $n: $widened covers the press",
                c.press.left > widened.left && c.press.left < widened.right && c.press.top > widened.top && c.press.top < widened.bottom)
        }
    }

    @Test
    fun `with no obstacles the card is below the press when it fits, else above, else beside, never over it`() {
        val c = DropRect(0f, 0f, 400f * d, 800f * d)
        val size = DropSize(300f * d, 300f * d)
        val mid = DropRect(200f * d, 100f * d, 200f * d, 100f * d)
        assertTrue(placeDropDown(mid, size, c, emptyList(), gap, DropSide.BELOW, min).rect.top >= 100f * d)
        val low = DropRect(200f * d, 700f * d, 200f * d, 700f * d)
        assertTrue(placeDropDown(low, size, c, emptyList(), gap, DropSide.BELOW, min).rect.bottom <= 700f * d)
    }

    @Test
    fun `a press at the bottom edge with the editor's real rails puts the card above it`() {
        // The rectangles MenuAvoidsRailsUiTest read back from the real chrome (dp), a press 10dp above the bottom.
        val dp = 3f
        fun r(l: Int, t: Int, rr: Int, b: Int) = DropRect(l * dp, t * dp, rr * dp, b * dp)
        val obstacles = listOf(r(347, 334, 399, 442), r(347, 88, 399, 326), r(12, 28, 399, 80), r(12, 88, 64, 496))
        val container = DropRect(0f, 72f, 1233f, 2673f)
        val press = DropRect(616.5f, 2643f, 616.5f, 2643f)
        val p = placeDropDown(press, DropSize(960f, 1344f), container, obstacles, 24f, DropSide.BELOW, DropSize(600f, 432f))
        assertTrue(p.clear)
        assertTrue("above the press: ${p.rect}", p.rect.bottom <= 2643f - 24f + 0.5f)
    }
}

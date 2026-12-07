@file:Suppress("MagicNumber", "ReturnCount")

package com.hereliesaz.graffitixr.common.scene

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * One oval ring across a front outline (spec/guided-surface.md, "Rings"): where it sits up the outline ([y], in the
 * outline's own units) and how deep the section is there ([halfDepth], half the oval's height as drawn). The ring's
 * width is not stored: it is whatever the outline's width is at [y].
 */
data class LoftRing(val y: Float, val halfDepth: Float) {
    companion object {
        /** The ring an oval stroke makes: centred on the oval's vertical middle, as deep as half its height. */
        fun fromOval(minY: Float, maxY: Float): LoftRing? =
            if (minY.isFinite() && maxY.isFinite() && maxY > minY) {
                LoftRing((minY + maxY) / 2f, (maxY - minY) / 2f)
            } else {
                null
            }
    }
}

/**
 * Loft authoring, pure: a closed front outline plus rings drawn across it give the solid's SIDE outline, so the
 * existing hull ([SurfaceHull]) turns "outline and ovals" into a volume. The depth between two rings is linear; beyond
 * the first or last ring it holds that ring's depth. No rings, no side.
 */
object RingLoft {
    /** The vertical samples of the side outline's two edges. */
    const val STEPS = 24

    /** Half the depth at height [y]: linear between the rings (sorted by height), held at the ends. 0 for none. */
    fun halfDepthAt(rings: List<LoftRing>, y: Float): Float {
        if (rings.isEmpty()) return 0f
        val s = rings.sortedBy { it.y }
        if (y <= s.first().y) return s.first().halfDepth
        if (y >= s.last().y) return s.last().halfDepth
        for (i in 1 until s.size) {
            val a = s[i - 1]
            val b = s[i]
            if (y <= b.y) {
                val span = b.y - a.y
                return if (span <= 0f) b.halfDepth else a.halfDepth + (b.halfDepth - a.halfDepth) * (y - a.y) / span
            }
        }
        return s.last().halfDepth
    }

    /**
     * The closed side outline of [front] (a closed outline in the front view) with [rings]: up the near edge, down the
     * far one, over the outline's own height, placed at the outline's middle x and in the front's plane. Null when the
     * front is not closed, has no height, or [rings] is empty or all flat.
     */
    fun sideOutline(front: SurfaceProfile, rings: List<LoftRing>): SurfaceProfile? {
        if (rings.isEmpty() || rings.all { abs(it.halfDepth) <= 0f } || !SurfaceGuide.isClosed(front)) return null
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        var xLo = Float.MAX_VALUE
        var xHi = -Float.MAX_VALUE
        for (i in 0 until front.count) {
            val p = front.point(i)
            lo = min(lo, p[1]); hi = max(hi, p[1])
            xLo = min(xLo, p[0]); xHi = max(xHi, p[0])
        }
        if (!(hi > lo)) return null
        val x = (xLo + xHi) / 2f
        val z = front.point(0)[2]
        val ys = List(STEPS + 1) { lo + (hi - lo) * it / STEPS }
        val near = ys.map { it to z + abs(halfDepthAt(rings, it)) }
        val far = ys.asReversed().map { it to z - abs(halfDepthAt(rings, it)) }
        val ring = near + far + near.first()
        val pts = ring.flatMap { (y, zz) -> listOf(x, y, zz) }
        return SurfaceProfile(points = pts, sweepX = 1f, sweepY = 0f, sweepZ = 0f)
    }
}

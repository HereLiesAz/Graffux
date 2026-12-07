@file:Suppress(
    "MagicNumber", "ReturnCount", "TooManyFunctions", "LongMethod", "CyclomaticComplexMethod", "MaxLineLength",
    "NestedBlockDepth", "LoopWithTooManyJumpStatements",
)

package com.hereliesaz.graffitixr.common.util

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A point in screen pixels. Plain data so the recognizer needs no UI types. */
data class Pt(val x: Float, val y: Float)

/**
 * Hold-to-shape (spec/hold-to-shape.md): what a freehand stroke was meant to be. Given the stroke's points, [guess]
 * decides between a line, an arc, a circle, an ellipse, a polygon, a polyline of straight runs, and, when it is none
 * of those, a smoothed version of the freehand curve. The answer is the points to paint instead, so replacing the
 * stroke is replaying them as a stroke; it never fails once the stroke has [MIN_POINTS].
 *
 * Pure geometry, deterministic, no allocation tricks: the same stroke always gives the same shape.
 */
object ShapeGuess {
    enum class Kind { LINE, ARC, CIRCLE, ELLIPSE, POLYGON, POLYLINE, SMOOTH }

    /** The verdict: what it was taken for, the points to paint, and the corners when it has them. */
    data class Guess(val kind: Kind, val points: List<Pt>, val corners: List<Pt> = emptyList())

    const val MIN_POINTS = 8

    /** Spacing of the points the replacement is painted with, in pixels. */
    const val SPACING = 4f

    private const val RESAMPLE = 96
    private const val LINE_TOLERANCE = 0.035f
    private const val LINE_MIN_TOLERANCE = 6f
    private const val CLOSED_GAP = 0.16f
    private const val ELLIPSE_RMS = 0.07f
    private const val ELLIPSE_LOOSE_RMS = 0.15f
    private const val CIRCLE_RATIO = 0.12f
    private const val POLY_EPS = 0.05f
    private const val OPEN_EPS = 0.015f
    private const val MIN_CORNER_TURN = 0.6f
    private const val SHARP_SPAN = 2
    private const val ARC_RMS = 0.04f
    private const val ARC_MIN_SWEEP = 0.45f
    private const val ARC_MAX_SWEEP = 5.8f
    private const val SMOOTH_PASSES = 3

    fun guess(points: List<Pt>): Guess? {
        val pts = dedupe(points)
        if (pts.size < MIN_POINTS) return null
        val length = pathLength(pts)
        val diag = diagonal(pts)
        if (length < 24f || diag < 12f) return null
        val first = pts.first()
        val last = pts.last()
        val chord = dist(first, last)

        lineOf(pts, chord)?.let { return it }
        val closed = chord <= max(CLOSED_GAP * length, 0f) && chord <= 0.35f * diag
        val even = resample(pts, RESAMPLE)
        if (closed) closedShape(even, diag)?.let { return it }
        else openShape(pts, even, length)?.let { return it }
        return smooth(pts, closed)
    }

    // ── line ────────────────────────────────────────────────────────────────

    private fun lineOf(pts: List<Pt>, chord: Float): Guess? {
        if (chord < 24f) return null
        val a = pts.first()
        val b = pts.last()
        val tol = max(LINE_MIN_TOLERANCE, chord * LINE_TOLERANCE)
        for (p in pts) if (distToLine(p, a, b) > tol) return null
        return Guess(Kind.LINE, densify(listOf(a, b), false))
    }

    // ── closed: circle, ellipse, polygon ────────────────────────────────────

    private fun closedShape(even: List<Pt>, diag: Float): Guess? {
        val fit = fitEllipse(even)
        if (fit != null && fit.rms <= ELLIPSE_RMS) return ellipseGuess(fit, even.first())
        val corners = corners(even + even.first(), closed = true, eps = POLY_EPS * diag)
        if (corners.size in 3..8 && sharp(even, corners) && hugs(even, corners, true, 1.5f * POLY_EPS * diag)) return Guess(Kind.POLYGON, densify(corners + corners.first(), false), corners)
        if (fit != null && fit.rms <= ELLIPSE_LOOSE_RMS) return ellipseGuess(fit, even.first())
        return null
    }

    private class Ellipse(val c: Pt, val rx: Float, val ry: Float, val angle: Float, val rms: Float)

    /** Moment fit: the covariance of evenly spaced boundary points gives the axes (variance = r^2 / 2). */
    private fun fitEllipse(even: List<Pt>): Ellipse? {
        val n = even.size
        val cx = even.sumOf { it.x.toDouble() }.toFloat() / n
        val cy = even.sumOf { it.y.toDouble() }.toFloat() / n
        var sxx = 0f; var syy = 0f; var sxy = 0f
        for (p in even) {
            val dx = p.x - cx; val dy = p.y - cy
            sxx += dx * dx; syy += dy * dy; sxy += dx * dy
        }
        sxx /= n; syy /= n; sxy /= n
        val tr = sxx + syy
        val det = sxx * syy - sxy * sxy
        val disc = sqrt(max(0f, tr * tr / 4f - det))
        val l1 = tr / 2f + disc
        val l2 = tr / 2f - disc
        if (!(l2 > 1e-3f)) return null
        val rx = sqrt(2f * l1)
        val ry = sqrt(2f * l2)
        val angle = 0.5f * atan2(2f * sxy, sxx - syy)
        val ca = cos(angle); val sa = sin(angle)
        var sum = 0f
        for (p in even) {
            val dx = p.x - cx; val dy = p.y - cy
            val u = (dx * ca + dy * sa) / rx
            val v = (-dx * sa + dy * ca) / ry
            val e = hypot(u, v) - 1f
            sum += e * e
        }
        if (rx < 8f || ry < 8f) return null
        return Ellipse(Pt(cx, cy), rx, ry, angle, sqrt(sum / n))
    }

    private fun ellipseGuess(e: Ellipse, start: Pt): Guess {
        val circle = abs(e.rx - e.ry) / max(e.rx, e.ry) <= CIRCLE_RATIO
        val rx = if (circle) (e.rx + e.ry) / 2f else e.rx
        val ry = if (circle) rx else e.ry
        val ca = cos(e.angle); val sa = sin(e.angle)
        // Start where the stroke started, so the shape closes on the same point.
        val dx = start.x - e.c.x; val dy = start.y - e.c.y
        val t0 = atan2((-dx * sa + dy * ca) / ry, (dx * ca + dy * sa) / rx)
        val steps = max(48, ((2f * PI.toFloat() * max(rx, ry)) / SPACING).toInt())
        val out = (0..steps).map {
            val t = t0 + 2f * PI.toFloat() * it / steps
            val u = rx * cos(t); val v = ry * sin(t)
            Pt(e.c.x + u * ca - v * sa, e.c.y + u * sa + v * ca)
        }
        return Guess(if (circle) Kind.CIRCLE else Kind.ELLIPSE, out)
    }

    // ── open: arc, polyline ─────────────────────────────────────────────────

    private fun openShape(pts: List<Pt>, even: List<Pt>, length: Float): Guess? {
        arcOf(even, length)?.let { return it }
        val corners = corners(even, closed = false, eps = OPEN_EPS * length)
        if (corners.size in 3..7 && sharp(even, corners) && hugs(even, corners, false, OPEN_EPS * length)) return Guess(Kind.POLYLINE, densify(corners, false), corners)
        return null
    }

    /** Kasa circle fit: least squares on x^2 + y^2 + Dx + Ey + F = 0, then the radial error and the sweep. */
    private fun arcOf(even: List<Pt>, length: Float): Guess? {
        val n = even.size
        var sx = 0.0; var sy = 0.0; var sxx = 0.0; var syy = 0.0; var sxy = 0.0
        var sz = 0.0; var sxz = 0.0; var syz = 0.0
        for (p in even) {
            val x = p.x.toDouble(); val y = p.y.toDouble(); val z = x * x + y * y
            sx += x; sy += y; sxx += x * x; syy += y * y; sxy += x * y; sz += z; sxz += x * z; syz += y * z
        }
        // Normal equations for [D E F]; solved by Cramer's rule.
        val a = doubleArrayOf(sxx, sxy, sx, sxy, syy, sy, sx, sy, n.toDouble())
        val b = doubleArrayOf(-sxz, -syz, -sz)
        val d = det3(a)
        if (abs(d) < 1e-9) return null
        val dd = det3(replaceCol(a, b, 0)) / d
        val ee = det3(replaceCol(a, b, 1)) / d
        val ff = det3(replaceCol(a, b, 2)) / d
        val cx = (-dd / 2).toFloat(); val cy = (-ee / 2).toFloat()
        val r2 = cx * cx + cy * cy - ff
        if (r2 <= 0) return null
        val r = sqrt(r2).toFloat()
        if (r < 12f || r > 6f * length) return null
        var sum = 0f
        for (p in even) { val e = hypot(p.x - cx, p.y - cy) / r - 1f; sum += e * e }
        if (sqrt(sum / n) > ARC_RMS) return null
        // The sweep, unwrapped along the stroke, and its direction.
        var sweep = 0f
        var prev = atan2(even[0].y - cy, even[0].x - cx)
        for (i in 1 until n) {
            val ang = atan2(even[i].y - cy, even[i].x - cx)
            var da = ang - prev
            while (da > PI) da -= 2f * PI.toFloat()
            while (da < -PI) da += 2f * PI.toFloat()
            sweep += da
            prev = ang
        }
        if (abs(sweep) < ARC_MIN_SWEEP || abs(sweep) > ARC_MAX_SWEEP) return null
        val start = atan2(even[0].y - cy, even[0].x - cx)
        val steps = max(12, (abs(sweep) * r / SPACING).toInt())
        val out = (0..steps).map {
            val t = start + sweep * it / steps
            Pt(cx + r * cos(t), cy + r * sin(t))
        }
        return Guess(Kind.ARC, out)
    }

    private fun det3(m: DoubleArray): Double =
        m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6])

    private fun replaceCol(m: DoubleArray, col: DoubleArray, c: Int): DoubleArray {
        val o = m.copyOf()
        for (r in 0..2) o[r * 3 + c] = col[r]
        return o
    }

    // ── corners (Douglas-Peucker) ───────────────────────────────────────────

    /**
     * The corners of [pts] within [eps] of the path, with turns too gentle to be a corner dropped. For a closed
     * path [pts] ends on its first point, and the result excludes the repeat.
     */
    private fun corners(pts: List<Pt>, closed: Boolean, eps: Float): List<Pt> {
        val keep = BooleanArray(pts.size)
        keep[0] = true; keep[pts.lastIndex] = true
        if (closed) {
            // Split a loop at the point farthest from the start so each half is an open run.
            var far = 0; var best = -1f
            for (i in pts.indices) { val d = dist(pts[0], pts[i]); if (d > best) { best = d; far = i } }
            keep[far] = true
            rdp(pts, 0, far, eps, keep)
            rdp(pts, far, pts.lastIndex, eps, keep)
        } else {
            rdp(pts, 0, pts.lastIndex, eps, keep)
        }
        var out = pts.filterIndexed { i, _ -> keep[i] }
        if (closed) out = out.dropLast(1)
        // Drop vertices that barely turn: the path runs straight through them.
        var changed = true
        while (changed && out.size > 2) {
            changed = false
            val count = out.size
            for (i in out.indices) {
                val prev = out.getOrNull(i - 1) ?: if (closed) out[count - 1] else continue
                val next = out.getOrNull(i + 1) ?: if (closed) out[0] else continue
                if (turn(prev, out[i], next) < MIN_CORNER_TURN) {
                    out = out.filterIndexed { j, _ -> j != i }
                    changed = true
                    break
                }
            }
        }
        return out
    }

    /**
     * True when every interior corner turns within a couple of samples, as a pen's corner does. A smooth curve
     * turns the same total angle but spreads it out, so it fails this and is smoothed rather than made angular.
     */
    private fun sharp(even: List<Pt>, corners: List<Pt>): Boolean {
        for (c in corners) {
            val i = even.indexOf(c)
            if (i < SHARP_SPAN || i > even.lastIndex - SHARP_SPAN) continue
            if (turn(even[i - SHARP_SPAN], c, even[i + SHARP_SPAN]) < MIN_CORNER_TURN) return false
        }
        return true
    }

    /** True when every point of [even] lies within [tol] of the polyline through [corners]. */
    private fun hugs(even: List<Pt>, corners: List<Pt>, closed: Boolean, tol: Float): Boolean {
        val line = if (closed) corners + corners.first() else corners
        return even.all { p -> (1 until line.size).minOf { distToSegment(p, line[it - 1], line[it]) } <= tol }
    }

    private fun rdp(p: List<Pt>, lo: Int, hi: Int, eps: Float, keep: BooleanArray) {
        if (hi <= lo + 1) return
        var idx = -1; var best = eps
        for (i in lo + 1 until hi) {
            val d = distToSegment(p[i], p[lo], p[hi])
            if (d > best) { best = d; idx = i }
        }
        if (idx < 0) return
        keep[idx] = true
        rdp(p, lo, idx, eps, keep)
        rdp(p, idx, hi, eps, keep)
    }

    /** The direction change at [b], in radians (0 = straight on, pi = back the way it came). */
    private fun turn(a: Pt, b: Pt, c: Pt): Float {
        val u = atan2(b.y - a.y, b.x - a.x)
        val v = atan2(c.y - b.y, c.x - b.x)
        var d = abs(v - u)
        if (d > PI) d = 2f * PI.toFloat() - d
        return d
    }

    // ── smart smoothing ─────────────────────────────────────────────────────

    /** The freehand curve with its wobble taken out: resampled evenly, then relaxed, ends pinned (closed: wrapped). */
    private fun smooth(pts: List<Pt>, closed: Boolean): Guess {
        val count = max(MIN_POINTS * 2, (pathLength(pts) / SPACING).toInt())
        var cur = resample(pts, count)
        repeat(SMOOTH_PASSES * 4) {
            val next = cur.toMutableList()
            for (i in cur.indices) {
                val first = i == 0
                val last = i == cur.lastIndex
                if (!closed && (first || last)) continue
                val a = cur[if (first) cur.lastIndex else i - 1]
                val b = cur[if (last) 0 else i + 1]
                next[i] = Pt((a.x + 2f * cur[i].x + b.x) / 4f, (a.y + 2f * cur[i].y + b.y) / 4f)
            }
            cur = next
        }
        if (closed) cur = cur + cur.first()
        return Guess(Kind.SMOOTH, cur)
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private fun dist(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)

    private fun dedupe(p: List<Pt>): List<Pt> {
        val out = ArrayList<Pt>(p.size)
        for (q in p) if (out.isEmpty() || dist(out.last(), q) > 0.5f) out.add(q)
        return out
    }

    private fun pathLength(p: List<Pt>): Float {
        var s = 0f
        for (i in 1 until p.size) s += dist(p[i - 1], p[i])
        return s
    }

    private fun diagonal(p: List<Pt>): Float {
        val w = p.maxOf { it.x } - p.minOf { it.x }
        val h = p.maxOf { it.y } - p.minOf { it.y }
        return hypot(w, h)
    }

    private fun distToLine(p: Pt, a: Pt, b: Pt): Float {
        val len = dist(a, b)
        return if (len < 1e-3f) dist(p, a) else abs((b.y - a.y) * (p.x - a.x) - (b.x - a.x) * (p.y - a.y)) / len
    }

    private fun distToSegment(p: Pt, a: Pt, b: Pt): Float {
        val dx = b.x - a.x; val dy = b.y - a.y
        val l2 = dx * dx + dy * dy
        if (l2 < 1e-6f) return dist(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    /** [n] points evenly spaced along the path, the first and last kept. */
    private fun resample(p: List<Pt>, n: Int): List<Pt> {
        val total = pathLength(p)
        if (total <= 0f || n < 2) return p
        val step = total / (n - 1)
        val out = ArrayList<Pt>(n)
        out.add(p.first())
        var acc = 0f
        var next = step
        for (i in 1 until p.size) {
            val seg = dist(p[i - 1], p[i])
            while (seg > 0f && acc + seg >= next && out.size < n - 1) {
                val t = (next - acc) / seg
                out.add(Pt(p[i - 1].x + t * (p[i].x - p[i - 1].x), p[i - 1].y + t * (p[i].y - p[i - 1].y)))
                next += step
            }
            acc += seg
        }
        out.add(p.last())
        return out
    }

    /** Points every [SPACING] px along the polyline through [corners]. */
    private fun densify(corners: List<Pt>, @Suppress("UNUSED_PARAMETER") closed: Boolean): List<Pt> {
        val out = ArrayList<Pt>()
        out.add(corners.first())
        for (i in 1 until corners.size) {
            val a = corners[i - 1]; val b = corners[i]
            val n = max(1, kotlin.math.ceil(dist(a, b) / SPACING).toInt())
            for (k in 1..n) out.add(Pt(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n))
        }
        return out
    }
}

@file:Suppress("ReturnCount")

package com.hereliesaz.graffitixr.common.guides

/**
 * Pulls one stroke onto the drawing guides (spec/drawing-guides.md). One instance per stroke; the stroke's raw
 * points go through [start] then [move], and the point each returns is where the stroke is drawn. All in the guides'
 * own space; the caller converts its radii to that space (a pixel radius divided by the zoom).
 *
 * Two behaviours, never mixed in one stroke:
 *
 * - **Curve capture** (axis line, ellipse, ruler). If the stroke *starts* within [captureRadius] of one of these, it
 *   is captured by the nearest and rides it: every point is the nearest point on that guide. If the raw point strays
 *   more than [releaseRadius] from the guide, the stroke is released and is free for the rest of the stroke (it does
 *   not snap back), so you can always draw away from a guide.
 * - **Direction lock** (perspective, isometric). With no curve captured and a directions guide present (the first
 *   one, in list order), the stroke holds at its start until the pen has moved [decideDistance], then locks to
 *   whichever of the guide's directions is closest in angle to where the pen went, and runs along that line from the
 *   start point. A lock is never revised.
 *
 * With no guides, or nothing close and no directions guide, every point is returned as it came. Pure and
 * JVM-tested.
 */
class GuideSnapper(
    guides: List<DrawingGuide>,
    private val captureRadius: Float,
    private val releaseRadius: Float = captureRadius * RELEASE_FACTOR,
    private val decideDistance: Float = captureRadius,
) {
    private val curves: List<DrawingGuide> =
        guides.filter { it.visible && it.type?.constrains == GuideKind.Constraint.CURVE }
    private val ambient: DrawingGuide? =
        guides.firstOrNull { it.visible && it.type?.constrains == GuideKind.Constraint.DIRECTIONS }

    private enum class Mode { FREE, CURVE, UNDECIDED, LOCKED }

    private var mode = Mode.FREE
    private var captured: DrawingGuide? = null
    private var origin = GuidePoint(0f, 0f)
    private var lockedDirection = GuidePoint(1f, 0f)

    /** Begins the stroke at [p]; returns where its first point is drawn. */
    fun start(p: GuidePoint): GuidePoint {
        origin = p
        captured = null
        var best = captureRadius
        for (g in curves) {
            val d = p.distanceTo(nearestOn(g, p))
            if (d <= best) { best = d; captured = g }
        }
        val hit = captured
        if (hit != null) {
            mode = Mode.CURVE
            return nearestOn(hit, p)
        }
        mode = if (ambient != null) Mode.UNDECIDED else Mode.FREE
        return p
    }

    /** The next raw point [p] of the stroke; returns where it is drawn. */
    fun move(p: GuidePoint): GuidePoint = when (mode) {
        Mode.FREE -> p
        Mode.CURVE -> {
            val g = captured
            val on = if (g != null) nearestOn(g, p) else p
            if (g == null || p.distanceTo(on) > releaseRadius) {
                mode = Mode.FREE
                p
            } else {
                on
            }
        }
        Mode.UNDECIDED -> {
            if (p.distanceTo(origin) < decideDistance) {
                origin
            } else {
                decide(p)
            }
        }
        Mode.LOCKED -> GuideGeometry.nearestOnLine(origin, lockedDirection, p)
    }

    /** True while the stroke is being pulled by a guide (captured, holding for a direction, or locked). */
    val engaged: Boolean get() = mode != Mode.FREE

    private fun decide(p: GuidePoint): GuidePoint {
        val g = ambient ?: return p.also { mode = Mode.FREE }
        val dirs = GuideGeometry.directionsAt(g, origin)
        if (dirs.isEmpty()) {
            mode = Mode.FREE
            return p
        }
        val vx = p.x - origin.x
        val vy = p.y - origin.y
        val len = kotlin.math.hypot(vx, vy)
        if (len < MIN_TRAVEL) return origin
        val travel = GuidePoint(vx / len, vy / len)
        lockedDirection = dirs.minBy { GuideGeometry.lineAngleBetween(it, travel) }
        mode = Mode.LOCKED
        return GuideGeometry.nearestOnLine(origin, lockedDirection, p)
    }

    private fun nearestOn(g: DrawingGuide, q: GuidePoint): GuidePoint = when (g.type) {
        GuideKind.AXIS_LINE -> GuideGeometry.nearestOnLine(GuidePoint(g.x, g.y), GuideGeometry.unit(g.angle), q)
        GuideKind.ELLIPSE -> GuideGeometry.nearestOnEllipse(GuidePoint(g.x, g.y), g.a, g.b, g.angle, q)
        GuideKind.RULER -> GuideGeometry.nearestOnSegment(GuidePoint(g.x, g.y), GuidePoint(g.x2, g.y2), q)
        else -> q
    }

    private companion object {
        /** A stroke may stray this many capture radii from the guide before it is released. */
        const val RELEASE_FACTOR = 3f

        /** A pen that has not left its start by this much has no direction yet. */
        const val MIN_TRAVEL = 1e-6f
    }
}

package com.hereliesaz.graffitixr.common.scene

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Revolve guide: a profile curve turned about a vertical axis gives a lathe solid, delivered as a
 * [SurfacePayload] so it inserts through the same path as any pack surface ([SurfacePayload.toProfile]).
 *
 * The profile is `(x, y)` points in the unit box (y down) and [axisX] the axis's x. The solid's radius at a
 * point is its distance from the axis. The front and side outlines are the profile mirrored about the axis;
 * the top outline is the circle of the widest radius, or an annulus (a keyhole outline) when the profile never
 * reaches the axis, so a [torus] has its hole. The solid is the hull of those three outlines, a close fit and
 * not an exact surface of revolution (spec/revolve-guide.md).
 */
object SurfaceRevolve {
    /** Points on the top circle. */
    const val RING_POINTS = 32

    private const val HALF = 0.5f
    private const val TORUS_STEPS = 24
    private const val LEVELS = 48
    private const val EPS = 1e-4f
    private const val HOLE_MIN = 0.05f
    private const val SLIT = 0.03
    private const val MARGIN = 0.98f
    private const val MAX_SIDE = SurfacePayload.MAX_POINTS / 2

    /**
     * The lathe of [profile] about the vertical line x = [axisX], named [name]. Rejected when the profile is
     * flat (no height) or lies on the axis (no radius). Profiles longer than the point limit are thinned.
     */
    fun lathe(name: String, profile: List<Pair<Float, Float>>, axisX: Float): SurfaceParse {
        val json = if (profile.size < 2) null else latheJson(name, thin(profile), axisX)
        return if (json == null) SurfaceParse.Rejected("profile has no area to revolve") else SurfacePayload.parse(json)
    }

    /** The payload JSON for an already thinned [profile], or null when it has no height or no radius. */
    private fun latheJson(name: String, profile: List<Pair<Float, Float>>, axisX: Float): String? {
        val radii = profile.map { abs(it.first - axisX) }
        val widest = radii.max()
        val top = profile.minOf { it.second }
        val bottom = profile.maxOf { it.second }
        val height = bottom - top
        if (!(widest > 0f) || !(height > 0f)) return null
        // Uniform scale so the solid fits the unit box, aspect kept.
        val k = MARGIN * min(1f / (2f * widest), 1f / height)
        val cy = (top + bottom) / 2f
        val envelope = silhouette(profile, axisX, top, bottom)
        if (envelope.size < 2) return null
        val right = envelope.map { (HALF + k * it.second) to (HALF + k * (it.first - cy)) }
        val left = envelope.reversed().map { (HALF - k * it.second) to (HALF + k * (it.first - cy)) }
        val outline = right + left + right.first()
        // A profile that never reaches the axis leaves a hole through the solid: the top outline is an annulus.
        val inner = radii.min()
        val hollow = inner > HOLE_MIN * widest
        val ring = if (hollow) keyhole(k * widest, k * inner) else circle(k * widest)
        return json(name, outline, outline, ring)
    }

    /**
     * The solid's outline seen from the side: for each of [LEVELS] heights between [top] and [bottom], the
     * widest radius the revolved profile reaches there, as `(y, radius)`. Heights the profile does not cross are
     * left out.
     */
    private fun silhouette(
        profile: List<Pair<Float, Float>>,
        axisX: Float,
        top: Float,
        bottom: Float,
    ): List<Pair<Float, Float>> {
        val step = (bottom - top) / (LEVELS - 1)
        return (0 until LEVELS).mapNotNull { i ->
            val y = top + step * i
            var widest = -1f
            for (j in 0 until profile.size - 1) {
                val a = profile[j]
                val b = profile[j + 1]
                val lo = min(a.second, b.second)
                val hi = max(a.second, b.second)
                if (y < lo - EPS || y > hi + EPS) continue
                val r = if (hi - lo < EPS) {
                    max(abs(a.first - axisX), abs(b.first - axisX))
                } else {
                    val t = ((y - a.second) / (b.second - a.second)).coerceIn(0f, 1f)
                    abs(a.first + t * (b.first - a.first) - axisX)
                }
                widest = max(widest, r)
            }
            if (widest < 0f) null else y to widest
        }
    }

    private fun circle(radius: Float): List<Pair<Float, Float>> {
        val ring = (0 until RING_POINTS).map {
            val a = 2.0 * PI * it / RING_POINTS
            (HALF + radius * cos(a).toFloat()) to (HALF + radius * sin(a).toFloat())
        }
        return ring + ring.first()
    }

    /**
     * An annulus as one closed outline: out along the outer circle, a hairline slit in, back along the inner circle,
     * so the hull sees a polygon with a hole through it.
     */
    private fun keyhole(outer: Float, inner: Float): List<Pair<Float, Float>> {
        fun at(r: Float, a: Double) = (HALF + r * cos(a).toFloat()) to (HALF + r * sin(a).toFloat())
        val span = 2.0 * PI - 2.0 * SLIT
        val out = (0..RING_POINTS).map { at(outer, SLIT + span * it / RING_POINTS) }
        val back = (0..RING_POINTS).map { at(inner, SLIT + span * (RING_POINTS - it) / RING_POINTS) }
        return out + back + out.first()
    }

    /**
     * A torus: a circle of radius [minor] whose centre is [major] from the axis, revolved, with its hole.
     * Rejected unless both are positive and [major] exceeds [minor] (a ring, not a spindle).
     */
    fun torus(name: String, major: Float, minor: Float): SurfaceParse {
        if (!(minor > 0f) || major <= minor) return SurfaceParse.Rejected("torus needs 0 < minor < major")
        val circle = (0..TORUS_STEPS).map {
            val a = 2.0 * PI * it / TORUS_STEPS
            (major + minor * cos(a).toFloat()) to (HALF + minor * sin(a).toFloat())
        }
        return lathe(name, circle, 0f)
    }

    private fun thin(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        if (p.size <= MAX_SIDE) return p
        val step = (p.size + MAX_SIDE - 1) / MAX_SIDE
        val out = p.filterIndexed { i, _ -> i % step == 0 }.toMutableList()
        if (out.last() != p.last()) out.add(p.last())
        return out.take(MAX_SIDE)
    }

    internal fun json(
        name: String,
        front: List<Pair<Float, Float>>,
        side: List<Pair<Float, Float>>,
        top: List<Pair<Float, Float>>,
    ): String {
        fun arr(p: List<Pair<Float, Float>>) =
            p.joinToString(",", "[", "]") { "[${clamp(it.first)},${clamp(it.second)}]" }
        val safe = name.filter { it != '"' && it != '\\' }
        return "{\"format\":\"${SurfacePayload.FORMAT}\",\"version\":${SurfacePayload.VERSION}," +
            "\"name\":\"$safe\",\"front\":${arr(front)},\"side\":${arr(side)}," +
            "\"top\":${arr(top)}}"
    }

    private fun clamp(v: Float): Float = max(0f, min(1f, v))
}

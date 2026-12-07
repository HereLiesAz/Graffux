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
 * the top outline is the circle of the widest radius. A silhouette hull cannot carve a hole, so a torus
 * ([torus]) comes out as its outer disc: the hole is not represented. Documented in spec/revolve-guide.md.
 */
object SurfaceRevolve {
    /** Points on the top circle. */
    const val RING_POINTS = 32

    private const val HALF = 0.5f
    private const val TORUS_STEPS = 24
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
        val right = profile.indices.map { (HALF + k * radii[it]) to (HALF + k * (profile[it].second - cy)) }
        val left = profile.indices.reversed().map { (HALF - k * radii[it]) to (HALF + k * (profile[it].second - cy)) }
        val outline = right + left + right.first()
        val ring = (0 until RING_POINTS).map {
            val a = 2.0 * PI * it / RING_POINTS
            (HALF + k * widest * cos(a).toFloat()) to (HALF + k * widest * sin(a).toFloat())
        }
        return json(name, outline, outline, ring + ring.first())
    }

    /**
     * A torus: a circle of radius [minor] whose centre is [major] from the axis, revolved. Outer disc only
     * (see the class note). Rejected unless both are positive.
     */
    fun torus(name: String, major: Float, minor: Float): SurfaceParse {
        if (!(major > 0f) || !(minor > 0f)) return SurfaceParse.Rejected("torus radii must be positive")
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

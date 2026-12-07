package com.hereliesaz.graffitixr.common.scene

import kotlin.math.hypot
import kotlin.math.min

/**
 * The revolve guide's sketch (spec/revolve-guide.md): a profile drawn on screen, then the axis traced, turned into the
 * lathe of [SurfaceRevolve]. Screen points are mapped to the unit box through the square of side `min(width, height)`
 * centred in the drawing area, so the sketch keeps its proportions.
 */
object RevolveSketch {
    /** The least distance between kept profile points, in unit-box units; a closer point is dropped. */
    const val MIN_STEP = 0.01f

    private const val HALF = 0.5f

    /** [points] (screen pixels) in the unit box of a [width] x [height] drawing area, clamped to it. */
    fun toUnitBox(points: List<Pair<Float, Float>>, width: Float, height: Float): List<Pair<Float, Float>> {
        val side = min(width, height)
        if (!(side > 0f)) return emptyList()
        val ox = (width - side) / 2f
        val oy = (height - side) / 2f
        return points.map { ((it.first - ox) / side).coerceIn(0f, 1f) to ((it.second - oy) / side).coerceIn(0f, 1f) }
    }

    /** The axis at screen [x], as an x in the unit box. */
    fun axisToUnit(x: Float, width: Float, height: Float): Float {
        val side = min(width, height)
        return if (side > 0f) ((x - (width - side) / 2f) / side).coerceIn(0f, 1f) else HALF
    }

    /** [points] without any closer than [minStep] to the one kept before it; the last point is always kept. */
    fun thin(points: List<Pair<Float, Float>>, minStep: Float = MIN_STEP): List<Pair<Float, Float>> {
        if (points.size < 2) return points
        val kept = ArrayList<Pair<Float, Float>>()
        kept.add(points.first())
        for (p in points.drop(1).dropLast(1)) {
            val q = kept.last()
            if (hypot(p.first - q.first, p.second - q.second) >= minStep) kept.add(p)
        }
        kept.add(points.last())
        return kept
    }

    /**
     * The lathe of the profile [screenPoints] about the vertical axis at screen x [axisX], in a [width] x [height]
     * area. Rejected (with the reason) when the sketch has no height or never leaves the axis.
     */
    fun build(
        name: String,
        screenPoints: List<Pair<Float, Float>>,
        axisX: Float,
        width: Float,
        height: Float,
    ): SurfaceParse = SurfaceRevolve.lathe(
        name,
        thin(toUnitBox(screenPoints, width, height)),
        axisToUnit(axisX, width, height),
    )
}

@file:Suppress("ReturnCount")

package com.hereliesaz.graffitixr.common.guides

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Editing a guide by hand: the handles the overlay draws on it, and what dragging each does. Pure, so the
 * gestures are tested without a screen. Handle 0 is always the guide's anchor (dragging it moves the whole guide);
 * the others reshape it.
 */
object GuideEdit {
    /** How far from the anchor an axis line's rotation handle sits, in world units. */
    const val AXIS_HANDLE_REACH = 120f

    private const val MIN_RADIUS = 4f
    private const val FULL_TURN = 360f
    private const val HALF_TURN = 180f

    /** The draggable points of [g], handle 0 first. A guide of a kind this build does not know has none. */
    fun handles(g: DrawingGuide): List<GuidePoint> = when (g.type) {
        GuideKind.AXIS_LINE -> {
            val d = GuideGeometry.unit(g.angle)
            listOf(GuidePoint(g.x, g.y), GuidePoint(g.x + d.x * AXIS_HANDLE_REACH, g.y + d.y * AXIS_HANDLE_REACH))
        }
        GuideKind.ELLIPSE -> {
            val u = GuideGeometry.unit(g.angle)
            listOf(
                GuidePoint(g.x, g.y),
                GuidePoint(g.x + u.x * g.a, g.y + u.y * g.a),
                GuidePoint(g.x - u.y * g.b, g.y + u.x * g.b),
            )
        }
        GuideKind.RULER, GuideKind.PERSPECTIVE_2 -> listOf(GuidePoint(g.x, g.y), GuidePoint(g.x2, g.y2))
        GuideKind.PERSPECTIVE_1, GuideKind.ISOMETRIC -> listOf(GuidePoint(g.x, g.y))
        null -> emptyList()
    }

    /** [g] moved by ([dx], [dy]), every point of it. */
    fun translate(g: DrawingGuide, dx: Float, dy: Float): DrawingGuide = when (g.type) {
        null -> g
        else -> g.copy(x = g.x + dx, y = g.y + dy, x2 = g.x2 + dx, y2 = g.y2 + dy)
    }

    /**
     * [g] turned by [deg] degrees (positive is clockwise on screen, y grows down). An axis line and an ellipse turn
     * about their anchor; a ruler or a two-point guide turns about the midpoint of its ends, so it stays where it is.
     * A guide with no orientation (one-point perspective, isometric, an unknown kind) is returned as it was.
     */
    fun rotate(g: DrawingGuide, deg: Float): DrawingGuide = when (g.type) {
        GuideKind.AXIS_LINE, GuideKind.ELLIPSE -> g.copy(angle = (g.angle + deg).mod(FULL_TURN))
        GuideKind.RULER, GuideKind.PERSPECTIVE_2 -> {
            val mx = (g.x + g.x2) / 2f
            val my = (g.y + g.y2) / 2f
            val r = deg * (PI.toFloat() / HALF_TURN)
            val c = cos(r)
            val s = sin(r)
            fun turnX(x: Float, y: Float) = mx + (x - mx) * c - (y - my) * s
            fun turnY(x: Float, y: Float) = my + (x - mx) * s + (y - my) * c
            g.copy(x = turnX(g.x, g.y), y = turnY(g.x, g.y), x2 = turnX(g.x2, g.y2), y2 = turnY(g.x2, g.y2))
        }
        else -> g
    }

    /**
     * [g] with handle [index] dragged to [to]. Handle 0 moves the whole guide so its anchor lands on [to]; an axis
     * line's second handle sets its angle; an ellipse's second and third set its x radius and rotation, and its y
     * radius; a ruler's or a two-point guide's second handle is the other end. An index the guide has no handle for
     * changes nothing.
     */
    @Suppress("CyclomaticComplexMethod")
    fun drag(g: DrawingGuide, index: Int, to: GuidePoint): DrawingGuide {
        if (index !in handles(g).indices) return g
        if (index == 0) return translate(g, to.x - g.x, to.y - g.y)
        return when (g.type) {
            GuideKind.AXIS_LINE -> g.copy(angle = GuideGeometry.angleOf(to.x - g.x, to.y - g.y))
            GuideKind.ELLIPSE ->
                if (index == 1) {
                    g.copy(
                        a = hypot(to.x - g.x, to.y - g.y).coerceAtLeast(MIN_RADIUS),
                        angle = GuideGeometry.angleOf(to.x - g.x, to.y - g.y),
                    )
                } else {
                    g.copy(b = hypot(to.x - g.x, to.y - g.y).coerceAtLeast(MIN_RADIUS))
                }
            GuideKind.RULER, GuideKind.PERSPECTIVE_2 -> g.copy(x2 = to.x, y2 = to.y)
            else -> g
        }
    }

    /** The index of the handle of [g] nearest [at] and within [radius], or null. */
    fun hitHandle(g: DrawingGuide, at: GuidePoint, radius: Float): Int? =
        handles(g).withIndex()
            .filter { it.value.distanceTo(at) <= radius }
            .minByOrNull { it.value.distanceTo(at) }?.index
}

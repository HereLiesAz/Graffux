@file:Suppress("ReturnCount")

package com.hereliesaz.graffitixr.common.guides

import kotlin.math.hypot

/**
 * The guide joystick: a pad the user holds off-centre to creep the selected guide, finer than a handle drag can be.
 * The further the thumb is from the centre the faster the guide moves; a small dead zone keeps a resting thumb from
 * drifting it. Pure maths on pad-relative offsets, so the feel is tested without a screen.
 */
object GuideJoystick {
    /** Fraction of the pad radius inside which nothing moves. */
    const val DEAD_ZONE = 0.12f

    /** Top speed, in screen pixels per second, with the thumb at the rim. */
    const val MAX_SPEED = 240f

    /** Degrees per second the rotate buttons turn a guide while held. */
    const val ROTATE_SPEED = 45f

    /**
     * The velocity, in screen pixels per second, for a thumb ([dx], [dy]) from the pad centre on a pad of [radius]
     * pixels. Zero inside the dead zone; beyond it the speed eases in (squared) so small deflections are fine
     * adjustments, and it is capped at [MAX_SPEED] past the rim.
     */
    fun velocity(dx: Float, dy: Float, radius: Float): GuidePoint {
        if (radius <= 0f) return GuidePoint(0f, 0f)
        val d = hypot(dx, dy)
        val t = d / radius
        if (t <= DEAD_ZONE) return GuidePoint(0f, 0f)
        val eased = ((t.coerceAtMost(1f) - DEAD_ZONE) / (1f - DEAD_ZONE)).let { it * it }
        val k = MAX_SPEED * eased / d
        return GuidePoint(dx * k, dy * k)
    }
}

@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.common.guides

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How a stroke is repeated about the symmetry centre (spec/drawing-guides.md, "Symmetry"). */
enum class SymmetryMode(val key: String) {
    OFF("off"),

    /** Mirrored across the vertical axis through the centre. */
    MIRROR_VERTICAL("vertical"),

    /** Mirrored across the horizontal axis through the centre. */
    MIRROR_HORIZONTAL("horizontal"),

    /** Both mirrors and their product: four copies in all. */
    QUADRANT("quadrant"),

    /** Rotated about the centre into [SymmetrySettings.radialCount] equal copies. */
    RADIAL("radial"),
    ;

    /** The next mode when the rail control is tapped; wraps to [OFF]. */
    fun next(): SymmetryMode = entries[(ordinal + 1) % entries.size]
}

/**
 * The symmetry in force: [mode], the [radialCount] of a radial one and the centre ([cx], [cy]) in world space. Session
 * state, not saved with a project.
 */
@Serializable
data class SymmetrySettings(
    val mode: SymmetryMode = SymmetryMode.OFF,
    val radialCount: Int = DEFAULT_RADIAL,
    val cx: Float = 0f,
    val cy: Float = 0f,
) {
    val on: Boolean get() = mode != SymmetryMode.OFF

    companion object {
        const val DEFAULT_RADIAL = 6
        const val MIN_RADIAL = 2
        const val MAX_RADIAL = 12
    }
}

/** Pure symmetry geometry. All points are in one space (the screen's); the axes follow the view's rotation. */
object SymmetryMath {
    /**
     * Where [p] is repeated to under [s], not counting [p] itself, with the centre at ([centerX], [centerY]) in
     * [p]'s space. The world's vertical axis lies at `90 + viewRotationDeg` on the screen, its horizontal at
     * `viewRotationDeg`. Empty when symmetry is off.
     */
    fun copies(
        s: SymmetrySettings,
        p: GuidePoint,
        centerX: Float,
        centerY: Float,
        viewRotationDeg: Float,
    ): List<GuidePoint> {
        val c = GuidePoint(centerX, centerY)
        val vertical = 90f + viewRotationDeg
        val horizontal = viewRotationDeg
        return when (s.mode) {
            SymmetryMode.OFF -> emptyList()
            SymmetryMode.MIRROR_VERTICAL -> listOf(reflect(p, c, vertical))
            SymmetryMode.MIRROR_HORIZONTAL -> listOf(reflect(p, c, horizontal))
            SymmetryMode.QUADRANT ->
                listOf(reflect(p, c, vertical), reflect(p, c, horizontal), rotate(p, c, HALF_TURN))
            SymmetryMode.RADIAL -> {
                val n = s.radialCount.coerceIn(SymmetrySettings.MIN_RADIAL, SymmetrySettings.MAX_RADIAL)
                (1 until n).map { rotate(p, c, FULL_TURN * it / n) }
            }
        }
    }

    /** [p] reflected across the line through [c] at [angleDeg]. */
    fun reflect(p: GuidePoint, c: GuidePoint, angleDeg: Float): GuidePoint {
        val t = 2.0 * angleDeg * PI / 180.0
        val vx = p.x - c.x
        val vy = p.y - c.y
        val cs = cos(t).toFloat()
        val sn = sin(t).toFloat()
        return GuidePoint(c.x + cs * vx + sn * vy, c.y + sn * vx - cs * vy)
    }

    /** [p] turned about [c] by [angleDeg]. */
    fun rotate(p: GuidePoint, c: GuidePoint, angleDeg: Float): GuidePoint {
        val t = angleDeg * PI / 180.0
        val vx = p.x - c.x
        val vy = p.y - c.y
        val cs = cos(t).toFloat()
        val sn = sin(t).toFloat()
        return GuidePoint(c.x + cs * vx - sn * vy, c.y + sn * vx + cs * vy)
    }

    private const val HALF_TURN = 180f
    private const val FULL_TURN = 360f
}

@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.common.scene

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The 3D view's render pass (spec/3d-render-pass.md): scene lighting, a ground shadow and toon
 * banding, applied by the GPU depth pass. A view setting, not part of the project: it is never
 * saved and never changes a layer. Off (the default), the depth pass draws exactly as before.
 *
 * Scene axes are the camera maths': x right, y DOWN, z away. "Up" is therefore -y and the ground is
 * the plane `y = groundY`.
 *
 * @property lightAzimuthDeg turns the light about the vertical axis: 0 = from the viewer's side
 *   (toward -z), positive swings it toward +x (right).
 * @property lightElevationDeg height of the light above the horizon, 0..90.
 * @property ambient the share of a surface's colour that no light removes, 0..1.
 * @property toon quantise the light into [toonBands] flat steps.
 * @property groundShadow cast every plane and model onto the ground, in the shape of its own paint.
 * @property shadowOpacity darkness of that shadow, 0..1.
 * @property groundY the ground's height in scene pixels; null = the lowest point of the scene.
 */
data class RenderSettings(
    val enabled: Boolean = false,
    val lightAzimuthDeg: Float = -35f,
    val lightElevationDeg: Float = 50f,
    val ambient: Float = 0.4f,
    val toon: Boolean = true,
    val toonBands: Int = 3,
    val groundShadow: Boolean = true,
    val shadowOpacity: Float = 0.45f,
    val groundY: Float? = null,
) {
    /** The same settings with every field forced into its range. */
    fun sanitized(): RenderSettings = copy(
        lightAzimuthDeg = lightAzimuthDeg.coerceIn(-180f, 180f),
        lightElevationDeg = lightElevationDeg.coerceIn(0f, 90f),
        ambient = ambient.coerceIn(0f, 1f),
        toonBands = toonBands.coerceIn(2, 8),
        shadowOpacity = shadowOpacity.coerceIn(0f, 1f),
    )

    /** Whether the depth pass should do any lighting work at all. */
    val active: Boolean get() = enabled
}

/** The render pass's maths. Pure Kotlin; the GLSL in `DepthCompositor` mirrors [shade] line for line. */
object SceneLighting {
    /** Below this light elevation a shadow runs off to infinity, so none is cast. */
    const val MIN_SHADOW_ELEVATION_DEG = 2f

    /** Unit vector from a surface toward the light, in scene axes. */
    fun toLight(s: RenderSettings): FloatArray {
        val az = s.lightAzimuthDeg.coerceIn(-180f, 180f) * PI.toFloat() / 180f
        val el = s.lightElevationDeg.coerceIn(0f, 90f) * PI.toFloat() / 180f
        return floatArrayOf(cos(el) * sin(az), -sin(el), -cos(el) * cos(az))
    }

    /** [l] (0..1) snapped to [bands] flat steps, the lowest 0 and the highest 1; [l] itself when [bands] < 2. */
    fun band(l: Float, bands: Int): Float {
        if (bands < 2) return l
        val step = min(floor(l.coerceIn(0f, 1f) * bands), (bands - 1).toFloat())
        return step / (bands - 1)
    }

    /**
     * How much of a surface's colour survives the light: [ambient] plus the rest scaled by the
     * (two-sided) Lambert term [nDotL], banded when [toon]. 1 = fully lit.
     */
    fun shade(nDotL: Float, s: RenderSettings): Float {
        val lambert = kotlin.math.abs(nDotL).coerceIn(0f, 1f)
        val lit = if (s.toon) band(lambert, s.toonBands) else lambert
        return s.ambient + (1f - s.ambient) * lit
    }

    /**
     * The map that drops any scene point along the light onto the ground plane `y = [groundY]`
     * (parallel light, so it is affine). Null when the light is too low to cast ([MIN_SHADOW_ELEVATION_DEG]).
     * Apply it after a member's own placement: `shadow * model`.
     */
    fun shadowMap(s: RenderSettings, groundY: Float): Affine3? {
        if (s.lightElevationDeg < MIN_SHADOW_ELEVATION_DEG) return null
        val l = toLight(s)
        // The light travels along d = -l; d.y > 0 (downward) for a light above the horizon.
        val dx = -l[0]
        val dy = -l[1]
        val dz = -l[2]
        val kx = dx / dy
        val kz = dz / dy
        return Affine3(
            floatArrayOf(
                1f, -kx, 0f, kx * groundY,
                0f, 0f, 0f, groundY,
                0f, -kz, 1f, kz * groundY,
            ),
        )
    }

    /** The ground height for [s]: its own [RenderSettings.groundY], else the lowest (largest y) of [ys]. */
    fun groundY(s: RenderSettings, ys: Sequence<Float>): Float? =
        s.groundY ?: ys.fold(null as Float?) { acc, y -> if (acc == null) y else max(acc, y) }

    /** [m] as the column-major 4x4 GL takes (`uModel`). */
    fun glMatrix(m: Affine3): FloatArray {
        val a = m.m
        return floatArrayOf(
            a[0], a[4], a[8], 0f,
            a[1], a[5], a[9], 0f,
            a[2], a[6], a[10], 0f,
            a[3], a[7], a[11], 1f,
        )
    }

    /**
     * The unit normal of a flat layer (its box's z = 0 plane) placed by [m]: the cross of its two
     * in-plane axes, so a non-uniform stretch of the plane does not skew it. Sign is arbitrary
     * (lighting is two-sided).
     */
    fun planeNormal(m: Affine3): FloatArray = SceneMath.normalize(SceneMath.cross(m.column(0), m.column(1)))

    /** The eight corners of a box `(minX, minY, minZ, maxX, maxY, maxZ)` put through [m]. */
    fun boxCorners(b: FloatArray, m: Affine3): List<FloatArray> = buildList {
        for (xi in 0..1) for (yi in 0..1) for (zi in 0..1) {
            add(m.apply(b[xi * 3], b[1 + yi * 3], b[2 + zi * 3]))
        }
    }
}

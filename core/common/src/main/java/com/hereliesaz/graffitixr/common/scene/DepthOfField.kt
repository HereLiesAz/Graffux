@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.common.scene

import kotlin.math.abs

/**
 * The 3D view's depth of field (spec/3d-depth-of-field.md): what is nearer or farther than the focus
 * plane blurs, as Feather 3D's blurred forest backdrop does. A view setting like the camera: never
 * saved, not undoable. Off (the default), the depth pass draws straight to the screen as before.
 *
 * @property focusDepth distance from the eye to the sharp plane, in scene pixels; null = the camera's
 *   target (what the orbit turns about).
 * @property aperture how fast blur grows away from the focus, 0..1. 0 blurs nothing.
 * @property maxBlurPx the largest blur radius, in pixels of the depth pass.
 */
data class DofSettings(
    val enabled: Boolean = false,
    val focusDepth: Float? = null,
    val aperture: Float = 0.5f,
    val maxBlurPx: Float = 12f,
) {
    fun sanitized(): DofSettings = copy(
        focusDepth = focusDepth?.takeIf { it > 0f && it.isFinite() },
        aperture = aperture.coerceIn(0f, 1f),
        maxBlurPx = maxBlurPx.coerceIn(0f, 32f),
    )

    /** Whether the depth pass should do any blur work at all. */
    val active: Boolean get() = enabled && aperture > 0f && maxBlurPx > 0f
}

/** The depth-of-field maths. The GLSL in `DepthCompositor` mirrors it line for line. */
object DepthOfField {
    /**
     * Camera-space depth (scene pixels along the view axis) of a depth-buffer value [d] in 0..1, for a
     * projection with [near] and [far] planes (`SceneMath.clipMatrix`). 0 maps to [near], 1 to [far].
     */
    fun linearDepth(d: Float, near: Float, far: Float): Float {
        val ndc = 2f * d - 1f
        val za = (far + near) / (far - near)
        val zb = -2f * far * near / (far - near)
        return zb / (ndc - za)
    }

    /** The depth to hold sharp: [DofSettings.focusDepth], else the distance from the eye to the orbit target. */
    fun focus(s: DofSettings, cam: CameraFrame): Float =
        s.focusDepth ?: SceneMath.dot(cam.forward, floatArrayOf(cam.target[0] - cam.eye[0], cam.target[1] - cam.eye[1], cam.target[2] - cam.eye[2]))

    /**
     * Blur radius in pixels for a point at camera depth [z] with [focus] sharp: the relative distance
     * from the focus plane, `|z - focus| / z`, scaled by the aperture and clamped to [DofSettings.maxBlurPx].
     * Far points approach 1 and near points can exceed it, so the foreground blurs at least as hard.
     */
    fun blurRadius(z: Float, focus: Float, s: DofSettings): Float {
        if (z <= 0f) return 0f
        val rel = abs(z - focus) / z
        return (s.aperture * rel).coerceIn(0f, 1f) * s.maxBlurPx
    }
}

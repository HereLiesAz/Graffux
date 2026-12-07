@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.common.scene

import com.hereliesaz.graffitixr.common.mesh.SpatialGuide
import com.hereliesaz.graffitixr.common.mesh.SpatialStroke
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * The camera of the canvas's one 3D space (spec/3d-space.md). Scene coordinates are the canvas
 * box's pixels: x right, y down, z away from the viewer. The default value looks straight down +z
 * at the canvas centre from exactly the distance that projects depth 0 pixel for pixel, so a
 * document seen through it is the 2D canvas, unchanged.
 *
 * [yaw] and [pitch] are radians; [distanceScale] multiplies the default eye distance; [panX],
 * [panY], [panZ] move the target off the canvas centre, in scene pixels. [fovY] is the vertical field of view in
 * degrees (a longer lens is a smaller angle: see [focalMm]); the eye distance scales with it, so the canvas plane still
 * projects pixel for pixel at the default view whatever the lens, and only the depth perspective changes.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class SceneCamera(
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val distanceScale: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val panZ: Float = 0f,
    /** Format 20: never written while it is the default 45 degrees, so older files and builds read it as before. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val fovY: Float = FOV_Y_DEGREES,
) {
    /** The identity view: the scene projects onto the canvas exactly as the 2D canvas draws. */
    val isDefault: Boolean
        get() = yaw == 0f && pitch == 0f && distanceScale == 1f && panX == 0f && panY == 0f && panZ == 0f &&
            fovY == FOV_Y_DEGREES

    /** Turns the camera about its target; pitch stops short of the poles. */
    fun orbit(deltaYaw: Float, deltaPitch: Float): SceneCamera =
        copy(yaw = yaw + deltaYaw, pitch = (pitch + deltaPitch).coerceIn(-MAX_PITCH, MAX_PITCH))

    /** The lens as a 35 mm full-frame focal length in millimetres (24 mm sensor height): 45 degrees is about 29 mm. */
    val focalMm: Float get() = fovToMm(fovY)

    /** This camera with the lens [mm] (clamped to [MIN_MM], [MAX_MM]); a non-finite value changes nothing. */
    fun withFocalMm(mm: Float): SceneCamera = if (mm.isFinite()) copy(fovY = mmToFov(mm)) else this

    /** Pinch: a factor above 1 moves the eye closer. */
    fun dolly(factor: Float): SceneCamera =
        copy(distanceScale = (distanceScale / factor.coerceAtLeast(1e-3f)).coerceIn(MIN_DISTANCE, MAX_DISTANCE))

    companion object {
        const val MAX_PITCH = 1.5533f
        const val MIN_DISTANCE = 0.05f
        const val MAX_DISTANCE = 40f
        /** Vertical field of view of the scene camera, degrees. */
        const val FOV_Y_DEGREES = 45f

        /** The shortest and longest lens the control offers, in millimetres (35 mm full frame). */
        const val MIN_MM = 14f
        const val MAX_MM = 200f

        /** The sensor height the millimetre readout assumes (35 mm full frame), in millimetres. */
        const val SENSOR_HEIGHT_MM = 24f

        /** The field of view, degrees, of a lens of [mm] (clamped to the range offered). */
        fun mmToFov(mm: Float): Float {
            val m = mm.coerceIn(MIN_MM, MAX_MM)
            return (2.0 * kotlin.math.atan(SENSOR_HEIGHT_MM / 2.0 / m) * 180.0 / kotlin.math.PI).toFloat()
        }

        /** The lens, millimetres, of a field of view of [fovDeg] degrees. */
        fun fovToMm(fovDeg: Float): Float =
            (SENSOR_HEIGHT_MM / 2.0 / kotlin.math.tan(fovDeg * kotlin.math.PI / 360.0)).toFloat()
    }
}

/**
 * A 3D strokes layer's content: the editable spatial ink and its drawing guide, formerly the
 * project-level Spatial Sketch. Coordinates are the original spatial units (y up, z toward the
 * viewer); see [SceneMath.strokeToLocal] for how they sit in the layer.
 */
@Serializable
data class SpatialLayerContent(
    val strokes: List<SpatialStroke> = emptyList(),
    val guide: SpatialGuide = SpatialGuide(),
)

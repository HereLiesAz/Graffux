@file:Suppress("ReturnCount")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.azphalt.BrushSample
import com.hereliesaz.graffitixr.common.guides.GuidePoint
import com.hereliesaz.graffitixr.common.guides.SymmetryMath
import com.hereliesaz.graffitixr.common.guides.SymmetrySettings
import com.hereliesaz.graffitixr.common.model.EditorUiState

/**
 * Records one stroke's screen samples (after the guides pulled them) so the symmetry can repeat it
 * (spec/drawing-guides.md, "Symmetry"). One per canvas. The original stroke is painted live as it is drawn; when it
 * ends, [copies] gives every mirrored or rotated stroke, to be fed through the same stroke feed one after another, each
 * its own undo step. Nothing is recorded (and [copies] is empty) when symmetry is off or the 3D camera is orbited
 * (the centre and axes are flat, in the view as it is when not orbited).
 *
 * Only the position is carried; pressure, speed and the rest of the telemetry are the pen's, unchanged. The pen's tilt
 * angle is not mirrored.
 */
internal class SymmetryReplay {
    private val samples = ArrayList<BrushSample>()
    private var settings: SymmetrySettings? = null
    private var centre = GuidePoint(0f, 0f)
    private var rotation = 0f

    /** Begins recording under the camera and symmetry of [state], with the first sample [first]. */
    fun start(state: EditorUiState, first: BrushSample) {
        samples.clear()
        settings = null
        if (!state.symmetry.on || !state.sceneCamera.isDefault) return
        settings = state.symmetry
        rotation = state.viewportRotation
        // The centre is kept in world space; its screen position follows the camera map
        // (screen = offset + zoom * R * world).
        val screen = CanvasHitTest.worldToScreen(
            Offset(state.symmetry.cx, state.symmetry.cy),
            state.viewportOffset, state.viewportZoom, state.viewportRotation,
        )
        centre = GuidePoint(screen.x, screen.y)
        samples.add(first)
    }

    /** A later sample of the same stroke. */
    fun add(sample: BrushSample) {
        if (settings != null) samples.add(sample)
    }

    /** The repeated strokes, each a full list of samples; empty when nothing was recorded. */
    fun copies(): List<List<BrushSample>> {
        val s = settings ?: return emptyList()
        if (samples.isEmpty()) return emptyList()
        val perSample = samples.map { SymmetryMath.copies(s, GuidePoint(it.x, it.y), centre.x, centre.y, rotation) }
        val n = perSample.first().size
        return (0 until n).map { k ->
            samples.indices.map { i -> samples[i].copy(x = perSample[i][k].x, y = perSample[i][k].y) }
        }
    }

    /** Forgets the stroke. */
    fun clear() {
        samples.clear()
        settings = null
    }
}

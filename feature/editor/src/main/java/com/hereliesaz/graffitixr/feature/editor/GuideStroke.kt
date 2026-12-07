package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.azphalt.BrushSample
import com.hereliesaz.graffitixr.common.guides.GuideOps
import com.hereliesaz.graffitixr.common.guides.GuidePoint
import com.hereliesaz.graffitixr.common.guides.GuideSnapper
import com.hereliesaz.graffitixr.common.model.EditorUiState

/**
 * Carries one stroke's raw screen samples through the drawing guides (spec/drawing-guides.md). One per canvas; a
 * stroke is [start], any number of [move]s, then [end] or [cancel]. The guides are carried through the camera first
 * ([GuideOps.toScreen]) so the snapper works in the pixels the finger works in, with radii that do not change with
 * zoom.
 *
 * Does nothing (returns the sample as it came) when snapping is off, there is no visible guide, or the 3D camera is
 * orbited (the guides are flat, in the view as it is when not orbited). Only the position is replaced; the derived
 * speed and distance of the sample stay those of the raw pen, which is what the dynamics should answer to.
 */
internal class GuideStroke {
    private var snapper: GuideSnapper? = null

    /**
     * The first sample of a stroke, under the camera and guides of [state], with a capture radius of [captureRadiusPx].
     */
    fun start(state: EditorUiState, sample: BrushSample, captureRadiusPx: Float): BrushSample {
        snapper = null
        if (!state.guideSnap || !state.sceneCamera.isDefault || state.drawingGuides.none { it.visible }) return sample
        val guides = state.drawingGuides.map {
            GuideOps.toScreen(
                it, state.viewportOffset.x, state.viewportOffset.y, state.viewportZoom, state.viewportRotation,
            )
        }
        val s = GuideSnapper(guides, captureRadiusPx)
        snapper = s
        return moved(sample, s.start(GuidePoint(sample.x, sample.y)))
    }

    /** A later sample of the same stroke. */
    fun move(sample: BrushSample): BrushSample {
        val s = snapper ?: return sample
        return moved(sample, s.move(GuidePoint(sample.x, sample.y)))
    }

    fun end() { snapper = null }

    private fun moved(sample: BrushSample, to: GuidePoint): BrushSample =
        if (to.x == sample.x && to.y == sample.y) sample else sample.copy(x = to.x, y = to.y)
}

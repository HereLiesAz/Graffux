@file:Suppress("MatchingDeclarationName")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.scene.SurfaceGuideState
import com.hereliesaz.graffitixr.common.scene.SurfaceView

/** Test tags of the guided surface bar. */
internal object SurfaceGuideTags {
    const val BAR = "surfaceGuide.bar"
    const val DRAW = "surfaceGuide.draw"
    const val RING = "surfaceGuide.ring"
    const val BACK = "surfaceGuide.back"
    const val NEXT = "surfaceGuide.next"
    const val CANCEL = "surfaceGuide.cancel"
    const val DONE = "surfaceGuide.done"
    fun removeRing(index: Int) = "surfaceGuide.ring.remove.$index"
}

/**
 * The guided surface's Cancel / Done bar (spec/guided-surface.md, "Rings"): which step and view it is, Draw, Ring (when
 * the front is a closed outline), the rings drawn so far, Back, Next, Cancel and Done. Shown only while a guide is
 * open.
 * Every button is a text button at the Material minimum touch size; the whole bar is one polite live region, so a step
 * change is announced once. The drawing itself is a drag on the canvas; everything here is a tap.
 */
@Suppress("FunctionNaming", "LongMethod")
@Composable
internal fun SurfaceGuideBar(state: EditorUiState, vm: EditorViewModel, modifier: Modifier = Modifier) {
    val guide = state.surfaceGuide ?: return
    // The box takes no touch (no pointer input): only the bar's own buttons do, so drawing is never blocked.
    Box(modifier) {
        Surface(
            color = Color.Black,
            contentColor = Color.White,
            border = BorderStroke(1.dp, Color(BAR_BORDER)),
            modifier = Modifier.align(Alignment.TopCenter)
                .padding(horizontal = BAR_SIDE_DP.dp, vertical = BAR_TOP_DP.dp)
                .fillMaxWidth().testTag(SurfaceGuideTags.BAR).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.surface_guide_step, guide.step, stringResource(viewName(guide))))
                Text(stringResource(prompt(guide)))
                if (guide.rings.isNotEmpty()) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        guide.rings.forEachIndexed { i, _ ->
                            TextButton(
                                onClick = { vm.onSurfaceGuideRemoveRing(i) },
                                modifier = Modifier.testTag(SurfaceGuideTags.removeRing(i)),
                            ) { Text(stringResource(R.string.surface_guide_ring_remove, i + 1)) }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = vm::onSurfaceGuideDraw, modifier = Modifier.testTag(SurfaceGuideTags.DRAW)) {
                        val label = if (guide.capturing) R.string.surface_guide_drawing else R.string.surface_guide_draw
                        Text(stringResource(label))
                    }
                    if (guide.canLoft) {
                        TextButton(
                            onClick = vm::onSurfaceGuideRing,
                            modifier = Modifier.testTag(SurfaceGuideTags.RING),
                        ) {
                            val label = if (guide.capturingRing) {
                                R.string.surface_guide_ringing
                            } else {
                                R.string.surface_guide_ring
                            }
                            Text(stringResource(label))
                        }
                    }
                    TextButton(
                        onClick = vm::onSurfaceGuideBack, enabled = guide.canBack,
                        modifier = Modifier.testTag(SurfaceGuideTags.BACK),
                    ) { Text(stringResource(R.string.surface_guide_back)) }
                    TextButton(
                        onClick = vm::onSurfaceGuideNext, enabled = guide.canNext,
                        modifier = Modifier.testTag(SurfaceGuideTags.NEXT),
                    ) { Text(stringResource(R.string.surface_guide_next)) }
                    TextButton(
                        onClick = vm::onSurfaceGuideCancel,
                        modifier = Modifier.testTag(SurfaceGuideTags.CANCEL),
                    ) {
                        Text(stringResource(R.string.surface_guide_cancel))
                    }
                    TextButton(
                        onClick = vm::onSurfaceGuideDone, enabled = guide.hasAnySurface,
                        modifier = Modifier.testTag(SurfaceGuideTags.DONE),
                    ) { Text(stringResource(R.string.surface_guide_done)) }
                }
            }
        }
    }
}

private fun viewName(guide: SurfaceGuideState): Int = when (guide.currentView) {
    SurfaceView.FRONT -> R.string.surface_guide_view_front
    SurfaceView.SIDE -> R.string.surface_guide_view_side
    SurfaceView.TOP -> R.string.surface_guide_view_top
}

private fun prompt(guide: SurfaceGuideState): Int = when {
    guide.capturingRing -> R.string.surface_guide_prompt_ring
    guide.capturing -> R.string.surface_guide_prompt_drawing
    guide.canLoft && guide.rings.isEmpty() -> R.string.surface_guide_prompt_loft
    else -> R.string.surface_guide_prompt_idle
}

private const val BAR_TOP_DP = 8

/** Clear of the rails on both sides, as the guides panel is. */
private const val BAR_SIDE_DP = 80
private const val BAR_BORDER = 0xFF3A3A3A

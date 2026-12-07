@file:Suppress("MatchingDeclarationName")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.scene.SceneCamera
import kotlin.math.roundToInt

/** Test tags of the focal-length panel. */
internal object FocalTags {
    const val PANEL = "focal.panel"
    const val SLIDER = "focal.slider"
    const val READOUT = "focal.readout"
    const val RESET = "focal.reset"
    const val CLOSE = "focal.close"
}

/**
 * The focal-length panel (the 3D rail's Focal length control): a slider over the lens range with the lens in
 * millimetres beside it, a reset to the default lens and Close. The box takes no touch of its own, so drawing is never
 * blocked while the panel is open. Letting go of the slider saves the camera ([EditorViewModel.onSceneCameraSettled]).
 */
@Suppress("FunctionNaming")
@Composable
internal fun FocalLengthPanel(state: EditorUiState, vm: EditorViewModel, modifier: Modifier = Modifier) {
    if (!state.focalPanelOpen) return
    val mm = state.sceneCamera.focalMm
    val readout = stringResource(R.string.focal_readout, mm.roundToInt())
    Box(modifier.fillMaxSize()) {
        Surface(
            color = Color.Black,
            contentColor = Color.White,
            border = BorderStroke(1.dp, Color(PANEL_BORDER)),
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(start = PANEL_SIDE_DP.dp, end = PANEL_SIDE_DP.dp, bottom = PANEL_BOTTOM_DP.dp)
                .fillMaxWidth().testTag(FocalTags.PANEL).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.focal_title), Modifier.weight(1f))
                    Text(readout, Modifier.testTag(FocalTags.READOUT))
                }
                val sliderLabel = stringResource(R.string.focal_slider)
                Slider(
                    value = mm.coerceIn(SceneCamera.MIN_MM, SceneCamera.MAX_MM),
                    onValueChange = vm::onSetFocalMm,
                    onValueChangeFinished = vm::onSceneCameraSettled,
                    valueRange = SceneCamera.MIN_MM..SceneCamera.MAX_MM,
                    modifier = Modifier.testTag(FocalTags.SLIDER)
                        .semantics { contentDescription = "$sliderLabel $readout" },
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            vm.onSetFocalMm(SceneCamera().focalMm)
                            vm.onSceneCameraSettled()
                        },
                        modifier = Modifier.testTag(FocalTags.RESET),
                    ) { Text(stringResource(R.string.focal_reset)) }
                    Box(Modifier.weight(1f))
                    TextButton(
                        onClick = { vm.onSetFocalPanelOpen(false) },
                        modifier = Modifier.testTag(FocalTags.CLOSE),
                    ) { Text(stringResource(R.string.guides_close)) }
                }
            }
        }
    }
}

private const val PANEL_BORDER = 0xFF3A3A3A
private const val PANEL_SIDE_DP = 80
private const val PANEL_BOTTOM_DP = 24

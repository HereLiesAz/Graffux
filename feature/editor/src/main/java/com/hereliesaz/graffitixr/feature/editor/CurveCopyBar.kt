@file:Suppress("MatchingDeclarationName")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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

/** Test tags of the curve-copy bar. */
internal object CurveCopyTags {
    const val BAR = "curvecopy.bar"
    const val COPY = "curvecopy.copy"
    const val PASTE = "curvecopy.paste"
    const val DONE = "curvecopy.done"
}

/**
 * The curve-copy bar (spec/curve-copy.md): Copy takes the curves drawn on the session's layer since it opened (and
 * the notice says how many), Paste here replays them onto whichever other layer is active, Done closes. Shown only
 * while a session is open. The box takes no touch of its own, so drawing is never blocked.
 */
@Suppress("FunctionNaming")
@Composable
internal fun CurveCopyBar(state: EditorUiState, vm: EditorViewModel, modifier: Modifier = Modifier) {
    val session = state.curveCopy ?: return
    val canPaste = session.copied > 0 && state.activeLayerId != session.sourceLayerId
    Box(modifier) {
        Surface(
            color = Color.Black,
            contentColor = Color.White,
            border = BorderStroke(1.dp, Color(BAR_BORDER)),
            modifier = Modifier.align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 72.dp)
                .fillMaxWidth().testTag(CurveCopyTags.BAR).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.curve_copy_title))
                Text(stringResource(R.string.curve_copy_prompt))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = vm::onCopyCurves, modifier = Modifier.testTag(CurveCopyTags.COPY)) {
                        Text(stringResource(R.string.curve_copy_copy))
                    }
                    TextButton(
                        onClick = vm::onPasteCurves,
                        enabled = canPaste,
                        modifier = Modifier.testTag(CurveCopyTags.PASTE),
                    ) { Text(stringResource(R.string.curve_copy_paste)) }
                    TextButton(onClick = vm::onEndCurveCopy, modifier = Modifier.testTag(CurveCopyTags.DONE)) {
                        Text(stringResource(R.string.curve_copy_done))
                    }
                }
            }
        }
    }
}

private const val BAR_BORDER = 0xFF444444

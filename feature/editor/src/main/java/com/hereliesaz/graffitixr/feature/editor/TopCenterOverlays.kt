@file:Suppress("FunctionNaming")

package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.design.components.BelowTopChromeGap
import com.hereliesaz.graffitixr.design.components.belowTopChrome

/*
 * The editor's full-bleed content that hangs at the top centre, below the app's top bar: the 3D strokes toolbar, the
 * HUD pill and the nib dial. Each is its own function so a test composes the real thing under a provided
 * `LocalTopChromeBottom` and checks where it landed; none carries a top offset of its own.
 */

/** The HUD pill hangs a little lower than the other top-centre content, so it never meets the 3D toolbar. */
private val HudExtraGap = 8.dp

/** A 3D strokes layer's guide toolbar, below the top bar. */
@Composable
internal fun BoxScope.Scene3DToolbarBelowChrome(uiState: EditorUiState, actions: Scene3DActions) {
    Scene3DToolbar(uiState, actions, Modifier.align(Alignment.TopCenter).belowTopChrome())
}

/** The HUD pill, Procreate's transient confirmation ("Undo", "Redo"), below the top bar. */
@Composable
internal fun BoxScope.EditorHud(message: String) {
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .belowTopChrome(BelowTopChromeGap + HudExtraGap)
            .background(Color.Black.copy(alpha = 0.65f), Gx.Corner.Panel)
            .padding(horizontal = 18.dp, vertical = 6.dp)
            // Announced by TalkBack: "Cleared layer - Undo on the rail" must not be silent.
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("editor.hud"),
    ) {
        Text(message, color = Color.White)
    }
}

/** The nib-angle dial, below the top bar. */
@Composable
internal fun BoxScope.NibAngleDialBelowChrome(state: NibAngleState) {
    NibAngleDial(state, Modifier.align(Alignment.TopCenter).belowTopChrome())
}

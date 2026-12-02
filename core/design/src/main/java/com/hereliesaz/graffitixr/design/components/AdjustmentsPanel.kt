package com.hereliesaz.graffitixr.design.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.hereliesaz.graffitixr.design.GraffuxIcons
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.OverlayLayer
import com.hereliesaz.graffitixr.design.theme.HotPink
import com.hereliesaz.graffitixr.design.theme.AppStrings

data class AdjustmentsState(
    val hideUiForCapture: Boolean = false,
    val isTouchLocked: Boolean = false,
    val hasImage: Boolean = false,
    val isArMode: Boolean = false,
    val isRightHanded: Boolean = true,
    val isCapturingTarget: Boolean = false,
    val activeLayer: OverlayLayer? = null,
)

/**
 * The docked Colour Balance panel (the layer menu's Balance row). The opacity / brightness / contrast /
 * saturation knobs it once held are gone: the layer menu's Adjust row opens the Adjust drop-down instead
 * (spec/photo-adjustments.md).
 *
 * Undo/redo used to live here too (as [UndoRedoRow]), duplicating the AzNavRail onscreen
 * composable's buttons (MainActivity.GraffuxApp) — removed in favor of that single copy.
 */
@Composable
fun AdjustmentsPanel(
    state: AdjustmentsState,
    showColorBalance: Boolean,
    isLandscape: Boolean,
    screenHeight: Dp,
    onColorBalanceRChange: (Float) -> Unit,
    onColorBalanceGChange: (Float) -> Unit,
    onColorBalanceBChange: (Float) -> Unit,
    onAdjustmentStart: () -> Unit,
    onAdjustmentEnd: () -> Unit,
    onDismiss: () -> Unit,
    strings: AppStrings,
    modifier: Modifier = Modifier
) {
    // Hide entirely during capture or if touch is locked
    if (state.hideUiForCapture || state.isTouchLocked) return

    val hasImage = state.hasImage

    // Only while the Colour Balance knobs are actually open. It used to stay up whenever any layer existed
    // (hasImage) or in AR mode, for a persistent action row (undo/redo, Magic Wand) that has since
    // been removed — which left this panel's close button alone in the bottom-right corner of every
    // editor screen, closing nothing.
    if (!showColorBalance) return

    val bottomPadding = if (isLandscape) 16.dp else (screenHeight * 0.0f)

    // Resolve active layer properties
    val activeLayer = state.activeLayer
    val colorBalanceR = activeLayer?.colorBalanceR ?: 1f
    val colorBalanceG = activeLayer?.colorBalanceG ?: 1f
    val colorBalanceB = activeLayer?.colorBalanceB ?: 1f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = bottomPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // The one way to leave this panel that doesn't depend on tapping the canvas — which, for
        // the (very common) case of a blank or full-screen active layer, hits the layer instead
        // of missing it, so DismissPanel's tap-outside path never fires and the panel was
        // otherwise stuck open until a rail tool selection happened to close it as a side effect.
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = onDismiss) {
                Icon(painterResource(GraffuxIcons.Close), contentDescription = strings.common.close)
            }
        }

        // Image-specific adjustment knobs
        // These are only shown if an image is actually present to adjust.
        if (hasImage) {
            AnimatedVisibility(
                visible = showColorBalance,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                ColorBalanceKnobsRow(
                    colorBalanceR = colorBalanceR,
                    colorBalanceG = colorBalanceG,
                    colorBalanceB = colorBalanceB,
                    onColorBalanceRChange = onColorBalanceRChange,
                    onColorBalanceGChange = onColorBalanceGChange,
                    onColorBalanceBChange = onColorBalanceBChange,
                    onAdjustmentStart = onAdjustmentStart,
                    onAdjustmentEnd = onAdjustmentEnd,
                    strings = strings,
                    modifier = Modifier.fillMaxWidth()
                )
            }

        }
    }
}


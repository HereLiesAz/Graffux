package com.hereliesaz.graffux

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.AnchoredDropDown
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.DropSide

/** A [MenuPanel] opened as a drop-down from [anchor]; see [AnchoredDropDown]. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun AnchoredMenuPanel(
    anchor: DropRect?,
    rows: List<MenuRow>,
    onDismiss: () -> Unit,
    title: String? = null,
    preferredSide: DropSide? = null,
    maxHeight: Dp = 520.dp,
) {
    AnchoredDropDown(anchor, preferredSide = preferredSide, fillWidth = MenuPanelMaxWidth, gap = RailEdgeGap) {
        MenuPanel(rows = rows, onDismiss = onDismiss, title = title, maxHeight = maxHeight)
    }
}

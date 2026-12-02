package com.hereliesaz.graffux

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.AnchoredDropDown
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.DropSide
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind
import com.hereliesaz.graffitixr.design.components.openSurface
import com.hereliesaz.graffitixr.design.components.rememberPressedTrigger

/**
 * A [MenuPanel] opened as a drop-down from [anchor]; see [AnchoredDropDown].
 *
 * It is an open surface ([openSurface], light-dismiss): the first press anywhere outside the panel and outside the
 * control that opened it closes it through [onDismiss], and still reaches what it landed on. That control is the
 * [anchor] (its real bounds), or, with [openedByPress], the control the opening press landed on (a layer's tile, when
 * the panel hangs from the whole layers rail). Back is the host's own layer for each menu, so the registration leaves
 * it alone.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun AnchoredMenuPanel(
    anchor: DropRect?,
    rows: List<MenuRow>,
    onDismiss: () -> Unit,
    title: String? = null,
    preferredSide: DropSide? = null,
    maxHeight: Dp = 520.dp,
    openedByPress: Boolean = false,
) {
    val latestAnchor = rememberUpdatedState(anchor)
    val pressed = rememberPressedTrigger()
    val trigger: () -> DropRect? = if (openedByPress) pressed else ({ latestAnchor.value })
    AnchoredDropDown(anchor, preferredSide = preferredSide, fillWidth = MenuPanelMaxWidth, gap = RailEdgeGap) {
        MenuPanel(
            rows = rows,
            onDismiss = onDismiss,
            title = title,
            maxHeight = maxHeight,
            modifier = Modifier.openSurface(
                OpenSurfaceKind.LightDismiss, onDismiss, trigger = trigger, backCloses = false,
            ),
        )
    }
}

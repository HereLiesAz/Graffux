package com.hereliesaz.graffux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * What the top bar sits below: the status bar while it shows, the display cutout always, so with the
 * bar hidden the bar takes its place at the top but never goes under a camera notch.
 */
internal val TopBarInsets: WindowInsets
    @Composable get() = WindowInsets.statusBars.union(WindowInsets.displayCutout)

/**
 * The editor's top bar: Colour and Adjustments at the start, 3D/Grid, Eraser and Brush at the end, in
 * one pill drawn like the rails' ([railPillSurface]). It sits [TopBarGap] below [insets]' top, so it
 * is tucked under the status bar while that shows and moves up into its place when it is hidden.
 * The logo menu draws over the last [RailTouchSize] of the bar, which is left empty for it; a docked
 * properties panel of [panelWidth] on the [panelOnEnd] side takes that end of the bar instead (the
 * logo is over the panel's header), so the bar stops short of it.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun EditorTopBar(
    vm: ToolRailActions,
    uiState: com.hereliesaz.graffitixr.common.model.EditorUiState,
    lit: Set<String>,
    secondary: Set<String>,
    callbacks: ToolRailCallbacks,
    modifier: Modifier = Modifier,
    insets: WindowInsets = TopBarInsets,
    panelWidth: Dp = 0.dp,
    panelOnEnd: Boolean = true,
) {
    val logoOverBar = panelWidth == 0.dp || !panelOnEnd
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(insets.only(WindowInsetsSides.Top))
            .padding(
                start = RailSideInset + if (panelOnEnd) 0.dp else panelWidth,
                end = RailSideInset + if (panelOnEnd) panelWidth else 0.dp,
                top = TopBarGap,
            )
            .height(TopBarHeight)
            .testTag("rail.topbar"),
    ) {
        Box(Modifier.fillMaxSize().railPillSurface().testTag("rail.topbar.pill"))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxSize().padding(horizontal = RailPillPadding),
        ) {
            ToolRail(vm, uiState, lit, secondary, callbacks, section = ToolRailSection.PRIMARY_START)
            Spacer(Modifier.weight(1f))
            ToolRail(vm, uiState, lit, secondary, callbacks, section = ToolRailSection.PRIMARY)
            if (logoOverBar) Spacer(Modifier.width(RailTouchSize))
        }
    }
}

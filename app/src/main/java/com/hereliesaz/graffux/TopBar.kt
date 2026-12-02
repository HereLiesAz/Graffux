package com.hereliesaz.graffux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.chromeObstacle
import com.hereliesaz.graffitixr.design.components.screenBounds

/**
 * What the editor's chrome stays inside: the safe drawing area. Its top edge is the larger of the status
 * bar (while it shows) and the display cutout, so with the status bar hidden the top bar takes its place
 * but never goes under a camera notch. This is the one place that inset is applied; [EditorTopBar] and
 * the rails below it are positioned relative to it and add no inset of their own.
 */
internal val ChromeInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing

/**
 * The frame the editor's chrome is drawn in: the whole window, inset by [ChromeInsets] (live). It records its own
 * bounds as the registry's safe area. The registry is the one the root provided, so surfaces composed outside this
 * frame see the same chrome; with none provided (a standalone screen or test) it creates its own.
 */
@Suppress("FunctionNaming")
@Composable
internal fun ChromeSafeArea(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val obstacles = LocalChromeObstacles.current ?: remember { ChromeObstacles() }
    Box(
        modifier.fillMaxSize().windowInsetsPadding(ChromeInsets)
            .onGloballyPositioned { obstacles.safeArea = it.screenBounds() },
    ) {
        CompositionLocalProvider(LocalChromeObstacles provides obstacles) { content() }
    }
}

/**
 * The editor's top bar: Colour and Adjustments at the start, 3D/Grid, Eraser and Brush at the end, in
 * one pill drawn like the rails' ([railPillSurface]). It sits [TopBarGap] below the top of its parent
 * ([ChromeSafeArea], which owns the status-bar and cutout inset), so it
 * is tucked under the status bar while that shows and moves up into its place when it is hidden.
 * The logo menu draws over the last [RailTouchSize] of the bar, which is left empty for it; a docked
 * properties panel of [panelWidth] on the [panelOnEnd] side takes that end of the bar instead (the
 * logo is over the panel's header), so the bar stops short of it. With [sheetButtonSlot] the first
 * [RailTouchSize] of the bar is left empty for the sheet button ([SheetMenuButton]), drawn over it.
 *
 * Every target keeps its 48dp. What gives at a narrow width is [topBarLayout]: the pill's end padding shrinks, and
 * below the width where the grid / axis slot fits it leaves the bar for the Adjust drop-down (which then draws both).
 * The layout it settled on is reported to [onLayout] so the sheet button and the logo, drawn over the bar's ends by
 * the host, follow the padding ([TopBarLayout.pillPadding]) and the rails and the drop-down follow the slot
 * ([LocalTopBarToggleInMenu]).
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
    panelWidth: Dp = 0.dp,
    panelOnEnd: Boolean = true,
    sheetButtonSlot: Boolean = false,
    onLayout: (TopBarLayout) -> Unit = {},
) {
    val logoOverBar = panelWidth == 0.dp || !panelOnEnd
    Box(
        modifier
            .fillMaxWidth()
            .padding(
                start = RailSideInset + if (panelOnEnd) 0.dp else panelWidth,
                end = RailSideInset + if (panelOnEnd) panelWidth else 0.dp,
                top = TopBarGap,
            )
            .height(TopBarHeight)
            .testTag("rail.topbar"),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val layout = topBarLayout(maxWidth, sheetButtonSlot, logoOverBar)
            SideEffect { onLayout(layout) }
            Box(Modifier.fillMaxSize().chromeObstacle().railPillSurface().testTag("rail.topbar.pill"))
            CompositionLocalProvider(LocalTopBarToggleInMenu provides layout.toggleInMenu) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize().padding(horizontal = layout.pillPadding),
                ) {
                    if (sheetButtonSlot) Spacer(Modifier.width(RailTouchSize))
                    ToolRail(vm, uiState, lit, secondary, callbacks, section = ToolRailSection.PRIMARY_START)
                    Spacer(Modifier.weight(1f))
                    ToolRail(vm, uiState, lit, secondary, callbacks, section = ToolRailSection.PRIMARY)
                    if (logoOverBar) Spacer(Modifier.width(RailTouchSize))
                }
            }
        }
    }
}

/**
 * How the top bar lays out at the width it has. [pillPadding] is the pill's padding at each end (the sheet button and
 * the logo sit over it, so the host places them by it); [toggleInMenu] is true when the grid / axis slot has left the
 * bar for the Adjust drop-down.
 */
internal data class TopBarLayout(val pillPadding: Dp = RailPillPadding, val toggleInMenu: Boolean = false)

/** The targets the bar always holds besides the sheet button and the logo: Colour, Adjust, Eraser and Brush. */
private const val FIXED_BAR_TARGETS = 4

/** The least end padding the bar keeps while the grid / axis slot is still in it. */
internal val MinTopBarPillPadding = 4.dp

/**
 * The top bar's layout in [barWidth] (the bar's own width, the pill's outside): every target keeps its
 * [RailTouchSize] and the width is made by giving up, in order, the end padding (down to [MinTopBarPillPadding]),
 * the grid / axis slot (to the Adjust drop-down), and the rest of the end padding (to nothing). It fits from
 * 288dp of bar with the sheet button and the logo, a 312dp window.
 */
internal fun topBarLayout(barWidth: Dp, sheetSlot: Boolean, logoSlot: Boolean): TopBarLayout {
    val ends = (if (sheetSlot) 1 else 0) + (if (logoSlot) 1 else 0)
    val withToggle = RailTouchSize * (FIXED_BAR_TARGETS + 1 + ends) + MinTopBarPillPadding * 2
    val toggleInBar = barWidth >= withToggle
    val targets = FIXED_BAR_TARGETS + ends + if (toggleInBar) 1 else 0
    val padding = ((barWidth - RailTouchSize * targets) / 2).coerceIn(0.dp, RailPillPadding)
    return TopBarLayout(pillPadding = padding, toggleInMenu = !toggleInBar)
}

/**
 * Where the top bar ends, from the top of the screen: the safe-area inset (the same [ChromeInsets] the bar sits under)
 * plus the bar's gap and height. Provided as `LocalTopChromeBottom` so full-bleed content elsewhere clears the bar.
 */
@Composable
internal fun rememberTopChromeBottom(): Dp {
    val density = LocalDensity.current
    val top = with(density) { ChromeInsets.getTop(density).toDp() }
    return top + TopBarGap + TopBarHeight
}

package com.hereliesaz.graffux

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind

/**
 * The sheet open on the Brushes page with its carousel up. A brush tab already chosen is kept;
 * anything else (a tool group) gives way to brushes.
 */
internal fun CarouselUi.openOnBrushes(): CarouselUi = copy(
    category = CarouselCategory.BRUSHES,
    sheetOpen = true,
    tab = tab.takeIf { category == CarouselCategory.BRUSHES },
    showingCarousel = true,
)

/**
 * Whenever the brush becomes the tool in hand — the rail, a keyboard shortcut, undo restoring it,
 * another tool handing back to it, or the app starting with it — [onOpen] puts up the brush sheet.
 * The last tool seen survives rotation, so turning the device does not reopen a sheet the user shut.
 */
@Composable
internal fun brushOpensSheet(activeTool: Tool, onOpen: () -> Unit) {
    var lastTool by rememberSaveable { mutableStateOf<Tool?>(null) }
    LaunchedEffect(activeTool) {
        if (activeTool == Tool.BRUSH && lastTool != Tool.BRUSH) onOpen()
        lastTool = activeTool
    }
}

/**
 * How the open menu answers a press outside it: it closes ([OpenSurfaceKind.LightDismiss]), except the brush's own
 * sheet, which stays through a press on the canvas ([OpenSurfaceKind.StaysOverCanvas]) so the brush in hand keeps its
 * sheet: it only hides while a finger draws (`hiddenForDrawing`) and comes back after the stroke. Closing it on a
 * canvas press left the brush in hand with no sheet until it was re-picked. A press on a rail, the top bar, the layers
 * rail or another menu's button still closes it.
 */
internal fun CarouselUi.menuSurfaceKind(activeTool: Tool): OpenSurfaceKind =
    if (activeTool == Tool.BRUSH && category == CarouselCategory.BRUSHES) {
        OpenSurfaceKind.StaysOverCanvas
    } else {
        OpenSurfaceKind.LightDismiss
    }

/**
 * Whether the brush sheet is up: shown, open, on a brush-context page (Favorites, Brushes, Ink),
 * with the brush or eraser in hand.
 * The pack wheel stays open exactly while this holds.
 */
internal fun CarouselUi.brushSheetUp(showCarousel: Boolean, activeTool: Tool): Boolean =
    showCarousel && sheetOpen && carouselContextOf(category) == CarouselContext.BRUSHES &&
        activeTool in PACK_WHEEL_TOOLS

/**
 * Whether the carousel sheet is actually on screen: wanted, not hidden for a capture or docked
 * into a side panel, and not displaced by an open editor panel (a tool group or the design tabs
 * show over one).
 */
@Suppress("LongParameterList")
internal fun carouselVisible(
    showCarousel: Boolean,
    hideUiForCapture: Boolean,
    panelDocked: Boolean,
    panelOpen: Boolean,
    toolGroup: Boolean,
    designMode: Boolean,
): Boolean = showCarousel && !hideUiForCapture && !panelDocked && (!panelOpen || toolGroup || designMode)

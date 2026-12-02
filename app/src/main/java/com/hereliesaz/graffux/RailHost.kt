@file:Suppress("TooManyFunctions")

package com.hereliesaz.graffux

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Rail
import com.hereliesaz.graffitixr.common.model.RailAlign
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailEdge
import com.hereliesaz.graffitixr.common.model.RailLayout

/**
 * Where a designer rail stands once its edge is resolved against the hand and the layout direction (the same four
 * places whatever the user called them): the layout's start edge, its end edge, the top or the bottom.
 */
internal enum class RailSlot { START, END, TOP, BOTTOM }

/** The slot [edge] is in. [rightHanded] resolves [RailEdge.HAND]; [ltr] resolves left and right. */
internal fun RailEdge.slot(rightHanded: Boolean, ltr: Boolean): RailSlot = when (this) {
    RailEdge.TOP -> RailSlot.TOP
    RailEdge.BOTTOM -> RailSlot.BOTTOM
    else -> if (onStartSide(rightHanded, ltr) == true) RailSlot.START else RailSlot.END
}

/** The rails of [layout] by slot and then by place along it, each group in layout order. */
internal fun railsBySlot(
    layout: RailLayout,
    rightHanded: Boolean,
    ltr: Boolean,
): Map<RailSlot, Map<RailAlign, List<Rail>>> =
    layout.rails.groupBy { it.edge.slot(rightHanded, ltr) }.mapValues { (_, rails) -> rails.groupBy { it.align } }

/**
 * What else the chrome holds near the edges, so a designer rail is placed beside it instead of on it. Everything
 * here is a screen-side fact the host already knows (it places those surfaces); the rail host never measures them.
 */
internal data class RailSurroundings(
    /** The side the layers rail stands on, null while it is hidden or moved beside the tool rail by a docked panel. */
    val layersSlot: RailSlot? = null,
    /** The side the layers rail stands on beside the tool rail while a panel is docked, null when it does not. */
    val layersBesideSlot: RailSlot? = null,
    /** The side a docked side panel takes, null when there is none. */
    val panelSlot: RailSlot? = null,
    /** The side the rotation triangle sits on (the brush hand's). */
    val gizmoSlot: RailSlot = RailSlot.END,
    /** The height the rotation triangle takes from the bottom, 0 when there is none. */
    val gizmoClearance: Dp = 0.dp,
)

/**
 * The chrome around the edges for a given hand: the layers rail, a docked panel and the rotation triangle all take
 * the brush hand's side (the end edge when right-handed). The layers rail steps aside to stand beside the tool rail
 * while a panel is docked, and is not there at all while hidden ([layersRailShown]).
 */
internal fun railSurroundings(
    rightHanded: Boolean,
    layersRailShown: Boolean,
    panelDocked: Boolean,
    gizmoClearance: Dp,
): RailSurroundings {
    val handSide = if (rightHanded) RailSlot.END else RailSlot.START
    return RailSurroundings(
        layersSlot = handSide.takeIf { layersRailShown && !panelDocked },
        layersBesideSlot = (if (rightHanded) RailSlot.START else RailSlot.END)
            .takeIf { layersRailShown && panelDocked },
        panelSlot = handSide.takeIf { panelDocked },
        gizmoSlot = handSide,
        gizmoClearance = gizmoClearance,
    )
}

/**
 * The Adjust drop-down's tools: every control no rail in [layout] holds ([RailLayout.unassigned]), as the
 * [ToolRailSection.MENU_TOOLS] grid. By default every tool but the brush size; with no rail, the brush size too.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun AdjustRailTools(
    layout: RailLayout,
    vm: ToolRailActions,
    uiState: EditorUiState,
    lit: Set<String>,
    secondary: Set<String>,
    callbacks: ToolRailCallbacks,
) {
    ToolRail(
        vm = vm,
        uiState = uiState,
        lit = lit,
        secondary = secondary,
        callbacks = callbacks,
        section = ToolRailSection.MENU_TOOLS,
        controls = layout.unassigned,
    )
}

/**
 * How far in from the screen's edge a rail on [slot] starts, beyond the usual inset: past a docked panel or the
 * layers rail standing on the same edge. Top and bottom rails keep clear of both sides instead ([railRowClearance]).
 */
internal fun railInnerInset(slot: RailSlot, around: RailSurroundings): Dp = when {
    slot == RailSlot.TOP || slot == RailSlot.BOTTOM -> 0.dp
    slot == around.panelSlot -> PropertiesPanelWidth + RailSideInset
    slot == around.layersSlot -> RailWidth + RailSideInset
    else -> 0.dp
}

/** How far a top or bottom rail's row stays from [side]: past the vertical rails there (and a docked panel). */
internal fun railRowClearance(side: RailSlot, around: RailSurroundings): Dp =
    RailSideInset * 2 + RailWidth +
        (if (side == around.panelSlot) PropertiesPanelWidth else 0.dp) +
        // The layers rail stands one rail further in beside the tool rail while a panel is docked.
        (if (side == around.layersBesideSlot) RailWidth + RailSideInset else 0.dp)

/** The least width a top or bottom row needs to be usable: two controls' worth. */
internal val RailRowMinRoom = RailWidth * 2

/** The width a top or bottom row has between the side rails, a docked panel and the layers rail. */
internal fun railRowRoom(screenWidth: Dp, around: RailSurroundings): Dp =
    screenWidth - railRowClearance(RailSlot.START, around) - railRowClearance(RailSlot.END, around)

/**
 * The layout as it can be drawn on a screen [screenWidth] wide: when the chrome beside a row (side rails, a docked
 * panel, the layers rail) leaves it less than [RailRowMinRoom], top and bottom rails are left out, so their controls
 * are in the Adjust drop-down ([RailLayout.unassigned]) instead of squeezed to nothing. The stored layout is untouched.
 */
internal fun RailLayout.fittingRows(screenWidth: Dp, around: RailSurroundings): RailLayout =
    if (railRowRoom(screenWidth, around) >= RailRowMinRoom) this else RailLayout(rails.filter { it.edge.vertical })

/** [fittingRows] for the current screen. Both the rails and the Adjust drop-down must be given this one result. */
@Composable
internal fun visibleRailLayout(layout: RailLayout, around: RailSurroundings): RailLayout {
    val width = LocalConfiguration.current.screenWidthDp.dp
    return remember(layout, width, around) { layout.fittingRows(width, around) }
}

/** How far up from the bottom edge a bottom rail sits: clear of the rotation triangle while there is one. */
internal fun railBottomLift(around: RailSurroundings): Dp = maxOf(RailEdgeGap, around.gizmoClearance)

/**
 * Draws the user's rails ([layout]) over the editor: each rail on its edge, at its place along it, holding its
 * controls in order, built from the same [ToolRail] section the default rail is. Every rail is a [RailPill] or
 * [RailPillRow], so it reports itself to the chrome registry
 * ([com.hereliesaz.graffitixr.design.components.chromeObstacle])
 * and the menus, sheet, cards and panels are placed clear of it without knowing it exists. The rail holding the
 * brush size is reported as the tool rail ([toolRailAnchor]); every control on a rail reports its own bounds
 * ([railControlAnchor]) for the menus that open from it. A rail with nothing to show right now draws nothing.
 *
 * Vertical rails begin below the top bar and stop above the bottom rails' row, as the tool rail always has; rails
 * sharing a place along one edge stack in layout order.
 */
@Suppress("FunctionNaming", "LongParameterList", "LongMethod", "CyclomaticComplexMethod")
@Composable
internal fun ConfiguredRails(
    layout: RailLayout,
    rightHanded: Boolean,
    vm: ToolRailActions,
    uiState: EditorUiState,
    lit: Set<String>,
    secondary: Set<String>,
    callbacks: ToolRailCallbacks,
    anchors: SideRailAnchors,
    around: RailSurroundings,
    modifier: Modifier = Modifier,
) {
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val bySlot = remember(layout, rightHanded, ltr) { railsBySlot(layout, rightHanded, ltr) }
    val withAnchors = ToolRailCallbacks(
        onToolOptions = callbacks.onToolOptions,
        onToolGroup = callbacks.onToolGroup,
        onBrushMenu = callbacks.onBrushMenu,
        onAdjust = callbacks.onAdjust,
        adjustAnchor = callbacks.adjustAnchor,
        onBrush = callbacks.onBrush,
        onPackWheelToggle = callbacks.onPackWheelToggle,
        onPackWheelOpen = callbacks.onPackWheelOpen,
        onPackAnchor = callbacks.onPackAnchor,
        onMeshMenu = callbacks.onMeshMenu,
        controlAnchor = { id -> Modifier.railControlAnchor(anchors, id) },
        )

    @Composable
    fun rail(rail: Rail, horizontal: Boolean) {
        ToolRail(
            vm = vm,
            uiState = uiState,
            lit = lit,
            secondary = secondary,
            callbacks = withAnchors,
            modifier = if (RailControls.BRUSH_SIZE in rail.controls) Modifier.toolRailAnchor(anchors) else Modifier,
            section = ToolRailSection.SIDE,
            controls = rail.controls,
            horizontal = horizontal,
            railId = rail.id,
        )
    }

    Box(modifier.fillMaxSize()) {
        for ((slot, byAlign) in bySlot) {
            when (slot) {
                RailSlot.START, RailSlot.END -> {
                    val atStart = slot == RailSlot.START
                    val inner = railInnerInset(slot, around)
                    val bottom = maxOf(
                        RailWidth + RailEdgeGap * 2,
                        if (slot == around.gizmoSlot) around.gizmoClearance else 0.dp,
                    )
                    Box(
                        Modifier.fillMaxSize()
                            .padding(
                                start = RailSideInset + if (atStart) inner else 0.dp,
                                end = RailSideInset + if (atStart) 0.dp else inner,
                                top = LayersRailTopInset,
                                bottom = bottom,
                            ),
                    ) {
                        // Each place along the edge gets its own share of the height, so groups never overlap and
                        // none is squeezed to nothing; a rail taller than its share scrolls inside it (RailPill).
                        Column(Modifier.fillMaxSize()) {
                            for (align in RailAlign.entries) {
                                val rails = byAlign[align] ?: continue
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(RailEdgeGap),
                                        horizontalAlignment = if (atStart) Alignment.Start else Alignment.End,
                                        modifier = Modifier.align(verticalAlignment(align, atStart)),
                                    ) {
                                        for (r in rails) {
                                            Box(Modifier.weight(1f, fill = false)) { rail(r, horizontal = false) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                RailSlot.TOP, RailSlot.BOTTOM -> {
                    val top = slot == RailSlot.TOP
                    Box(
                        Modifier.fillMaxSize()
                            .padding(
                                start = railRowClearance(RailSlot.START, around),
                                end = railRowClearance(RailSlot.END, around),
                                top = if (top) LayersRailTopInset else 0.dp,
                                bottom = if (top) 0.dp else railBottomLift(around),
                            ),
                    ) {
                        // As above, along the width: a share per place, scrolling inside it.
                        Row(Modifier.fillMaxSize()) {
                            for (align in RailAlign.entries) {
                                val rails = byAlign[align] ?: continue
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(RailEdgeGap),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.align(horizontalAlignment(align, top)),
                                    ) {
                                        for (r in rails) {
                                            Box(Modifier.weight(1f, fill = false)) { rail(r, horizontal = true) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun verticalAlignment(align: RailAlign, atStart: Boolean): Alignment = when (align) {
    RailAlign.START -> if (atStart) Alignment.TopStart else Alignment.TopEnd
    RailAlign.CENTER -> if (atStart) Alignment.CenterStart else Alignment.CenterEnd
    RailAlign.END -> if (atStart) Alignment.BottomStart else Alignment.BottomEnd
}

internal fun horizontalAlignment(align: RailAlign, top: Boolean): Alignment = when (align) {
    RailAlign.START -> if (top) Alignment.TopStart else Alignment.BottomStart
    RailAlign.CENTER -> if (top) Alignment.TopCenter else Alignment.BottomCenter
    RailAlign.END -> if (top) Alignment.TopEnd else Alignment.BottomEnd
}

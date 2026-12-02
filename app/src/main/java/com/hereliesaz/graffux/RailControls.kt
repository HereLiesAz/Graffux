@file:Suppress("MatchingDeclarationName")

package com.hereliesaz.graffux

import androidx.compose.runtime.compositionLocalOf
import com.hereliesaz.graffitixr.common.model.CanvasViewport
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.is3DIn
import com.hereliesaz.graffitixr.common.scene.hasThreeDGroup

/**
 * What decides whether a rail control applies right now: the facts of the editor it reads, taken once per
 * composition. [ToolRail] draws, and the rail host and the designer's preview count, by the same [shows] rule.
 */
internal data class RailControlContext(
    /** The active layer is 3D: the top bar shows the grid, so the axis slot is the rail's. */
    val active3D: Boolean,
    /** The project has a 3D group: Fit becomes the View pad, always there. */
    val hasThreeDGroup: Boolean,
    /** The 2D view was zoomed, panned, rotated or its 3D camera orbited: there is something for Fit to put back. */
    val viewMoved: Boolean,
    /** The top bar is too narrow for its grid / axis slot ([topBarLayout]): the menu holds both. */
    val topBarToggleInMenu: Boolean = false,
)

/**
 * True while the top bar has given its grid / axis slot up ([TopBarLayout.toggleInMenu]). [EditorTopBar] provides it
 * to itself; the host provides what the bar reported to the Adjust drop-down and the rails.
 */
internal val LocalTopBarToggleInMenu = compositionLocalOf { false }

internal fun railControlContext(
    uiState: EditorUiState,
    topBarToggleInMenu: Boolean = false,
): RailControlContext = RailControlContext(
    active3D = uiState.layers.firstOrNull { it.id == uiState.activeLayerId }?.is3DIn(uiState.layers) == true,
    hasThreeDGroup = hasThreeDGroup(uiState.layers),
    viewMoved = uiState.viewportZoom != 1f ||
        uiState.viewportOffset != CanvasViewport.DEFAULT_OFFSET ||
        uiState.viewportRotation != 0f ||
        // A twist on X or Y orbits the 3D camera (spec/3d-space.md); Fit puts it back too.
        !uiState.sceneCamera.isDefault,
    topBarToggleInMenu = topBarToggleInMenu,
)

/**
 * Whether control [id] is drawn now. The axis slot and the grid toggle swap places with the top bar's (it shows
 * the axis on a 2D layer and the grid on a 3D one), so each is drawn only while the bar is not showing it, wherever
 * it was placed; Fit / View is there in a 3D-group project, else only while the view has moved. [combined] is the
 * standalone preview, which shows both, as does the menu once the bar has no such slot ([topBarToggleInMenu]).
 * Every other control always applies.
 */
internal fun RailControlContext.shows(id: String, combined: Boolean = false): Boolean = when (id) {
    RailControls.AXIS -> combined || topBarToggleInMenu || active3D
    RailControls.GRID -> combined || topBarToggleInMenu || !active3D
    RailControls.VIEW -> hasThreeDGroup || viewMoved
    else -> true
}

/** The ids of [ids] that apply now, in order. */
internal fun visibleRailControls(
    ids: List<String>,
    uiState: EditorUiState,
    combined: Boolean = false,
    topBarToggleInMenu: Boolean = false,
): List<String> {
    val context = railControlContext(uiState, topBarToggleInMenu)
    return ids.filter { context.shows(it, combined) }
}

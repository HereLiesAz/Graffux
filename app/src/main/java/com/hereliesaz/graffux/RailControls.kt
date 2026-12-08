@file:Suppress("MatchingDeclarationName")

package com.hereliesaz.graffux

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
    /** The active layer is 3D: the axis slot steps the rotation axis instead of making the layer 3D. */
    val active3D: Boolean,
    /** The project has a 3D group: Fit becomes the View pad, always there. */
    val hasThreeDGroup: Boolean,
    /** The 2D view was zoomed, panned, rotated or its 3D camera orbited: there is something for Fit to put back. */
    val viewMoved: Boolean,
)

internal fun railControlContext(uiState: EditorUiState): RailControlContext = RailControlContext(
    active3D = uiState.layers.firstOrNull { it.id == uiState.activeLayerId }?.is3DIn(uiState.layers) == true,
    hasThreeDGroup = hasThreeDGroup(uiState.layers),
    viewMoved = uiState.viewportZoom != 1f ||
        uiState.viewportOffset != CanvasViewport.DEFAULT_OFFSET ||
        uiState.viewportRotation != 0f ||
        // A twist on X or Y orbits the 3D camera (spec/3d-space.md); Fit puts it back too.
        !uiState.sceneCamera.isDefault,
)

/**
 * Whether control [id] is drawn now. The axis slot and the grid toggle always are: the top bar no longer holds
 * either (it holds Copy), so they live wherever the layout put them. Fit / View is there in a 3D-group project, else
 * only while the view has moved. [combined] is the standalone preview. The render, depth-of-field and focal-length
 * controls need a 3D group. Every other control always applies.
 */
internal fun RailControlContext.shows(id: String, combined: Boolean = false): Boolean = when (id) {
    RailControls.VIEW -> hasThreeDGroup || viewMoved
    // The render pass and depth of field act on the 3D scene: drawn once the project has a 3D group.
    RailControls.RENDER, RailControls.DOF, RailControls.FOCAL, RailControls.CURVE_COPY -> combined || hasThreeDGroup
    else -> true
}

/** The ids of [ids] that apply now, in order. */
internal fun visibleRailControls(ids: List<String>, uiState: EditorUiState, combined: Boolean = false): List<String> {
    val context = railControlContext(uiState)
    return ids.filter { context.shows(it, combined) }
}

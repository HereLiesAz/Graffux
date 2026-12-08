package com.hereliesaz.graffux

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.model.surfaceDrawArmed
import com.hereliesaz.graffitixr.common.scene.hasThreeDGroup
import com.hereliesaz.graffitixr.design.GraffuxIcons
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.screenBounds

/** The text the control rows read, from string resources (the entries are plain data and hold no context). */
@Suppress("LongParameterList")
internal class MenuControlLabels(
    val brushSize: String,
    val gradient: String,
    val curveCopy: String,
    val axisMake3d: String,
    val axis: (String) -> String,
    val axisSurface: String,
    val axisArmed: String,
    val canvasGrid: String,
    val surfaceMesh: String,
    val fit: String,
    val viewPad: String,
    val shown: String,
    val hidden: String,
    val guides: String = "",
    val symmetry: String = "",
    val loft: String = "",
    val render: String = "",
    val dof: String = "",
    val focal: String = "",
)

@Composable
internal fun rememberMenuControlLabels(brushSize: Int, hardnessPercent: Int): MenuControlLabels {
    val axisFormat = stringResource(R.string.menu_row_axis, "%s")
    return MenuControlLabels(
        brushSize = stringResource(R.string.menu_row_brush_size, brushSize, hardnessPercent),
        axisMake3d = stringResource(R.string.menu_row_axis_make_3d),
        axis = { axisFormat.replace("%s", it) },
        axisSurface = stringResource(R.string.menu_surface_drawings),
        axisArmed = stringResource(R.string.menu_row_axis_armed),
        canvasGrid = stringResource(R.string.rail_canvas_grid),
        surfaceMesh = stringResource(R.string.rail_surface_mesh),
        fit = stringResource(R.string.menu_row_fit),
        viewPad = stringResource(R.string.menu_row_view_pad),
        shown = stringResource(R.string.menu_row_state_on),
        hidden = stringResource(R.string.menu_row_state_off),
        guides = stringResource(R.string.rail_guides),
        symmetry = stringResource(R.string.rail_symmetry),
        loft = stringResource(R.string.rail_loft),
        render = stringResource(R.string.rail_render),
        dof = stringResource(R.string.rail_dof),
        focal = stringResource(R.string.rail_focal),
        gradient = stringResource(R.string.rail_gradient),
        curveCopy = stringResource(R.string.rail_curve_copy),
    )
}

/** The entry key of rail control [id]'s row: the tools keep their tool id, the rest are `ctl.<id>`. */
internal fun menuControlKey(id: String): String = when (id) {
    RailControls.FILL -> TOOL_IDS.getValue(Tool.FILL)
    RailControls.TEXT -> TOOL_IDS.getValue(Tool.TEXT)
    else -> "ctl.$id"
}

/**
 * The rows for the rail controls that live in the menu: [ids] are the ones no designer rail holds that apply now
 * ([visibleRailControls] over [com.hereliesaz.graffitixr.common.model.RailLayout.unassigned]), so a control on a rail
 * is not also a row and a control that does not apply (the axis off a 3D layer, Fit with nothing to fit) is not
 * offered. Brush size, Fill and Text are the Tools page's rows; the axis, grid and Fit / View are the View page's.
 * Vector, Selection, Transform and Retouch are pages of the menu themselves and have no row.
 */
@Suppress("CyclomaticComplexMethod")
internal fun menuControlEntries(
    ids: List<String>,
    uiState: EditorUiState,
    labels: MenuControlLabels,
): Map<CarouselCategory, List<CarouselEntry>> {
    val context = railControlContext(uiState)
    val onSurfaceGroup = com.hereliesaz.graffitixr.common.scene.SurfaceMath.ownerOf(
        uiState.layers, uiState.activeLayerId,
    ) != null
    fun row(id: String, label: String, icon: Int, selected: Boolean = false, action: CarouselAction? = null) =
        CarouselEntry(menuControlKey(id), label, action ?: CarouselAction.RailControl(id), selected, icon)
    val tools = ids.mapNotNull { id ->
        when (id) {
            RailControls.BRUSH_SIZE -> row(id, labels.brushSize, GraffuxIcons.BrushSize)
            RailControls.FILL -> row(
                id, TOOL_CATALOG.getValue(Tool.FILL).label, GraffuxIcons.Fill,
                uiState.activeTool == Tool.FILL, CarouselAction.PickTool(Tool.FILL),
            )
            RailControls.TEXT -> row(
                id, TOOL_CATALOG.getValue(Tool.TEXT).label, GraffuxIcons.Type,
                uiState.activeTool == Tool.TEXT, CarouselAction.PickTool(Tool.TEXT),
            )
            RailControls.GUIDES -> row(id, labels.guides, GraffuxIcons.GridOverlay, uiState.guidePanelOpen)
            RailControls.SYMMETRY -> row(id, labels.symmetry, GraffuxIcons.SymmetryMirror, uiState.symmetry.on)
            RailControls.RENDER -> row(id, labels.render, GraffuxIcons.FilterShadowDrop, uiState.sceneRender.enabled)
            RailControls.FOCAL -> row(id, labels.focal, GraffuxIcons.FocalLens, uiState.focalPanelOpen)
            RailControls.GRADIENT -> row(id, labels.gradient, GraffuxIcons.Gradient, uiState.fillGradientAngle != null)
            RailControls.CURVE_COPY -> row(id, labels.curveCopy, GraffuxIcons.Layers, uiState.curveCopy != null)
            RailControls.DOF -> row(id, labels.dof, GraffuxIcons.FilterBlurLens, uiState.sceneDof.enabled)
            RailControls.LOFT -> row(id, labels.loft, GraffuxIcons.LoftVase, uiState.surfaceGuide != null)
            else -> null
        }
    }
    val view = ids.mapNotNull { id ->
        when (id) {
            RailControls.AXIS -> {
                val axis = uiState.activeRotationAxis.takeIf { context.active3D && !onSurfaceGroup }
                row(
                    id,
                    when {
                        uiState.surfaceDrawArmed -> labels.axisArmed
                        onSurfaceGroup -> labels.axisSurface
                        axis != null -> labels.axis(axis.name)
                        else -> labels.axisMake3d
                    },
                    GraffuxIcons.Rotate, selected = uiState.surfaceDrawArmed,
                )
            }
            RailControls.GRID ->
                if (context.hasThreeDGroup) {
                    row(id, labels.surfaceMesh, GraffuxIcons.GridOverlay, uiState.surfaceGridVisible)
                } else {
                    row(id, labels.canvasGrid, GraffuxIcons.GridOverlay, uiState.canvasGridVisible)
                }
            RailControls.VIEW ->
                if (context.hasThreeDGroup) {
                    row(id, labels.viewPad, GraffuxIcons.RotateView)
                } else {
                    row(id, labels.fit, GraffuxIcons.ZoomFit)
                }
            else -> null
        }
    }
    return mapOf(CarouselCategory.TOOLS to tools, CarouselCategory.VIEW to view)
}

/**
 * What the menu's control rows do: a tap, a long-press and the drags the rail buttons had (the brush size's, the
 * wire mesh's draw-distance drag), and the View pad's popup beside the View row. [vm] is the rail's actions and
 * [callbacks] the same ones the rails use, so a control does the same thing from a row as from a rail.
 */
@Stable
internal class MenuControls(
    private val vm: ToolRailActions,
    callbacks: ToolRailCallbacks,
) {
    /** The host's latest callbacks (they close over state that changes), set after every composition. */
    var callbacks by mutableStateOf(callbacks)

    private var viewPadOpen by mutableStateOf(false)
    private var viewRow by mutableStateOf(DropRect(0f, 0f, 0f, 0f))

    private fun controlOf(entry: CarouselEntry): String? = (entry.action as? CarouselAction.RailControl)?.id

    /** The render, depth-of-field, focal, gradient and curve-copy rows: each a plain toggle on the view-model. */
    private fun runSceneControl(id: String?) {
        when (id) {
            RailControls.RENDER -> vm.toggleSceneRender()
            RailControls.DOF -> vm.toggleSceneDof()
            RailControls.FOCAL -> vm.onToggleFocalPanel()
            RailControls.GRADIENT -> vm.onToggleFillGradient()
            RailControls.CURVE_COPY -> vm.onToggleCurveCopy()
        }
    }

    /** A tap on a control row ([CarouselAction.RailControl]); the tools' rows run as any tool entry does. */
    fun run(entry: CarouselEntry, uiState: EditorUiState) {
        when (controlOf(entry)) {
            RailControls.BRUSH_SIZE -> callbacks.onToolOptions()
            RailControls.AXIS -> vm.onAxisSlotTapped()
            RailControls.GUIDES -> vm.onToggleGuidePanel()
            RailControls.SYMMETRY -> vm.onCycleSymmetry()
            RailControls.LOFT -> vm.onToggleSurfaceGuide()
            RailControls.RENDER, RailControls.DOF, RailControls.FOCAL, RailControls.GRADIENT,
                RailControls.CURVE_COPY -> runSceneControl(controlOf(entry))
            RailControls.GRID ->
                if (hasThreeDGroup(uiState.layers)) vm.onToggleSurfaceGrid() else vm.onToggleCanvasGrid()
            RailControls.VIEW -> if (hasThreeDGroup(uiState.layers)) viewPadOpen = true else vm.resetViewport()
        }
    }

    /** The long-press the rail button had: the brush menu, the wire mesh's menu (a 3D-group project only). */
    fun onLongClick(entry: CarouselEntry, uiState: EditorUiState): Boolean = when (controlOf(entry)) {
        RailControls.BRUSH_SIZE -> { callbacks.onBrushMenu(); true }
        RailControls.GRID -> hasThreeDGroup(uiState.layers).also { if (it) callbacks.onMeshMenu() }
        else -> false
    }

    /** The row's gestures and semantics beyond its tap (see [CarouselContent.rowModifier]). */
    @Composable
    fun rowModifier(entry: CarouselEntry, uiState: EditorUiState): Modifier = when (controlOf(entry)) {
        RailControls.BRUSH_SIZE -> Modifier.brushSizeGestures(uiState, vm, entry.label, onAxis = {})
        RailControls.GRID -> {
            val on = entry.selected
            val state = stringResource(if (on) R.string.menu_row_state_on else R.string.menu_row_state_off)
            Modifier.drawDepthDrag(vm).semantics {
                selected = on
                stateDescription = state
            }
        }
        RailControls.VIEW -> Modifier.onGloballyPositioned { viewRow = it.screenBounds() }
        else -> Modifier
    }

    /** The View pad's popup while it is open; composed once, wherever the host likes. */
    @Suppress("FunctionNaming")
    @Composable
    fun Popup() {
        if (viewPadOpen) ViewPadPopup(vm, viewRow, onDismiss = { viewPadOpen = false })
    }
}

@Composable
internal fun rememberMenuControls(vm: ToolRailActions, callbacks: ToolRailCallbacks): MenuControls =
    remember(vm) { MenuControls(vm, callbacks) }.also { controls ->
        androidx.compose.runtime.SideEffect { controls.callbacks = callbacks }
    }

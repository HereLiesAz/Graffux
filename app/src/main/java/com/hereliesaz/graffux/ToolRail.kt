@file:Suppress("MagicNumber", "MaxLineLength", "LongParameterList", "CyclomaticComplexMethod", "MatchingDeclarationName", "FunctionNaming", "LongMethod", "TooManyFunctions", "ReturnCount")

package com.hereliesaz.graffux

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.surfaceDrawArmed
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.model.ShapeToolMode
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.model.is3DIn
import com.hereliesaz.graffitixr.design.GraffuxIcons
import com.hereliesaz.graffitixr.design.R as DesignR
import com.hereliesaz.graffitixr.design.RailIcons
import com.hereliesaz.graffitixr.design.theme.Ash
import com.hereliesaz.graffitixr.design.theme.AshLight
import com.hereliesaz.graffitixr.design.theme.Gx
import com.hereliesaz.graffitixr.design.theme.Ink
import com.hereliesaz.graffitixr.design.theme.RobotoCondensedFamily
import com.hereliesaz.graffitixr.feature.editor.EditorViewModel
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.PathEffect
import com.hereliesaz.graffitixr.design.theme.AxisStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/** The editor calls the tool rail makes. EditorViewModel's own methods, as an interface tests can fake. */
internal interface ToolRailActions {
    fun setActiveTool(tool: Tool)
    fun onColorClicked()
    fun resetViewport()
    fun onUndoClicked()
    fun onRedoClicked()
    fun setBrushSize(size: Float)
    fun setBrushFeathering(feathering: Float)
    /**
     * The axis slot (spec/3d-space.md): on a surface group's layer it opens the chooser of the surface's
     * drawings; on another 3D layer it steps X -> Y -> Z, the axis a two-finger twist turns about; on a 2D
     * layer, where it reads "3D", it makes the layer 3D.
     */
    fun onAxisSlotTapped() = Unit
    /** The wire-mesh toggle: shows or hides the active group's surface mesh (view state). */
    fun onToggleSurfaceGrid() = Unit
    /** The "#" in a project with no 3D group: shows or hides the canvas's reference grid (view state). */
    fun onToggleCanvasGrid() = Unit
    /** The wire-mesh button's draw-distance drag (spec/3d-space.md, "Draw plane depth"): start, move (down = farther), end. */
    fun onDrawDepthDragStart() = Unit
    fun onDrawDepthDrag(dragDownDp: Float) = Unit
    fun onDrawDepthDragEnd() = Unit
    /** The draw distance as 0..1 of its log range (the TalkBack slider), and its setter. */
    fun drawDepthFraction(): Float = 0f
    fun onSetDrawDepthFraction(fraction: Float) = Unit
    /** One fixed orbit step of the view, the non-gesture stand-in for the two-finger drag (3D-group projects). */
    fun onOrbitStep(step: com.hereliesaz.graffitixr.common.scene.OrbitStep) = Unit
    /** The Guides control: opens or shuts the drawing guides panel (spec/drawing-guides.md). */
    fun onToggleGuidePanel() = Unit
    /** The Symmetry control: steps the symmetry mode. */
    fun onCycleSymmetry() = Unit
    /** The Loft control: opens or cancels the guided surface (outline and rings). */
    fun onToggleSurfaceGuide() = Unit
    /** The Render control: turns the scene render pass on or off (a no-op on a flat document). */
    fun toggleSceneRender() = Unit
    /** The Depth of field control: turns the scene depth of field on or off (a no-op on a flat document). */
    fun toggleSceneDof() = Unit
    /** The Focal length control: opens or shuts the lens panel. */
    fun onToggleFocalPanel() = Unit
    /** The Gradient control: turns the gradient fill on (to the default angle) or off. */
    fun onToggleFillGradient() = Unit
    /** The Curve copy control: opens a copy session on the active layer, or ends the open one. */
    fun onToggleCurveCopy() = Unit
    /** The top bar's Copy: duplicates the selected layers, or the active one. */
    fun onDuplicateSelected() = Unit
}

/** [ToolRailActions] on the real view-model. */
internal fun EditorViewModel.toolRailActions(): ToolRailActions = object : ToolRailActions {
    override fun setActiveTool(tool: Tool) = this@toolRailActions.setActiveTool(tool)
    override fun onColorClicked() = this@toolRailActions.onColorClicked()
    override fun resetViewport() = this@toolRailActions.resetViewport()
    override fun onUndoClicked() = this@toolRailActions.onUndoClicked()
    override fun onRedoClicked() = this@toolRailActions.onRedoClicked()
    override fun setBrushSize(size: Float) = this@toolRailActions.setBrushSize(size)
    override fun setBrushFeathering(feathering: Float) = this@toolRailActions.setBrushFeathering(feathering)
    override fun onAxisSlotTapped() = this@toolRailActions.onAxisSlotTapped()
    override fun onToggleSurfaceGrid() = this@toolRailActions.onToggleSurfaceGrid()
    override fun onToggleCanvasGrid() = this@toolRailActions.onToggleCanvasGrid()
    override fun onDrawDepthDragStart() = this@toolRailActions.onDrawDepthDragStart()
    override fun onDrawDepthDrag(dragDownDp: Float) = this@toolRailActions.onDrawDepthDrag(dragDownDp)
    override fun onDrawDepthDragEnd() = this@toolRailActions.onDrawDepthDragEnd()
    override fun drawDepthFraction() = this@toolRailActions.drawDepthFraction()
    override fun onSetDrawDepthFraction(fraction: Float) = this@toolRailActions.onSetDrawDepthFraction(fraction)
    override fun onOrbitStep(step: com.hereliesaz.graffitixr.common.scene.OrbitStep) =
        this@toolRailActions.onOrbitStep(step)
    override fun onToggleGuidePanel() = this@toolRailActions.onToggleGuidePanel()
    override fun onCycleSymmetry() = this@toolRailActions.onCycleSymmetry()
    override fun onToggleSurfaceGuide() = this@toolRailActions.onToggleSurfaceGuide()
    override fun toggleSceneRender() = this@toolRailActions.toggleSceneRender()
    override fun toggleSceneDof() = this@toolRailActions.toggleSceneDof()
    override fun onToggleFocalPanel() = this@toolRailActions.onToggleFocalPanel()
    override fun onToggleFillGradient() = this@toolRailActions.onToggleFillGradient()
    override fun onToggleCurveCopy() = this@toolRailActions.onToggleCurveCopy()
    override fun onDuplicateSelected() = this@toolRailActions.onDuplicateSelected()
}

/** What the tool rail asks of the screen around it. */
internal class ToolRailCallbacks(
    /** Tool Options: grow the in-hand item's card (the size pad's tap). */
    val onToolOptions: () -> Unit,
    /** A tool group's rail item: put the sheet on that group. */
    val onToolGroup: (CarouselCategory) -> Unit,
    /** The brush's long-press: Brush Studio, My Brushes, Brush Tips. */
    val onBrushMenu: () -> Unit,
    /**
     * The menu's button ([SheetMenuButton]), drawn in the top bar's second slot, right after Colour. The host
     * supplies it because the menu it opens ([SheetDropDown]) lives in the host.
     */
    val menuButton: @Composable () -> Unit = {},
    /** The Brush item picked up from another tool: bring up the brush sheet. */
    val onBrush: () -> Unit = {},
    /** The Brush or Eraser item tapped while it is already in hand: open or shut the pack wheel. */
    val onPackWheelToggle: () -> Unit = {},
    /** A long-press on the Brush or Eraser item: open the pack wheel ([RailPackWheel]). */
    val onPackWheelOpen: () -> Unit = {},
    /** Where the Brush or Eraser item sits, in root coordinates: the pack wheel's anchor. */
    val onPackAnchor: (Tool, Rect) -> Unit = { _, _ -> },
    /** A long-press on the wire-mesh button ("#"): its menu (mesh on/off). */
    val onMeshMenu: () -> Unit = {},
    /**
     * Reports a control's screen bounds ([railControlAnchor]), for a control on a designer rail: where the menu that
     * opens from it hangs from ([SideRailAnchors.anchorOf]). Not applied to the controls in the menu.
     */
    val controlAnchor: (String) -> Modifier = { Modifier },
)

/** Which part of the chrome is being rendered. Combined is retained for standalone rail previews. */
internal enum class ToolRailSection {
    PRIMARY_START, PRIMARY,

    /** The handed vertical rail: the brush-size chip only. Every other control is a row of the menu ([MenuControls]). */
    SIDE,
    COMBINED,
}

/**
 * The editor's tool controls: PRIMARY_START is Colour and the menu button at the top-left; PRIMARY
 * is Copy, Eraser and Brush beside the top-right logo. SIDE is the handed vertical rail: the
 * brush-size chip alone. Every other control the rail used to hold is a row of the menu ([MenuControls]) unless a
 * designer rail holds it.
 * COMBINED retains the original standalone preview layout and its pack-wheel callbacks.
 *
 * The size chip retains the size/hardness drag and brush menu. The primary Brush/Eraser callbacks
 * open or toggle the brush sheet. [lit] and [secondary] are the host classifiers, so active
 * tool highlighting is not recomputed by the layout.
 */
@Suppress("FunctionNaming", "LongMethod")
@Composable
internal fun ToolRail(
    vm: ToolRailActions,
    uiState: EditorUiState,
    lit: Set<String>,
    secondary: Set<String>,
    callbacks: ToolRailCallbacks,
    modifier: Modifier = Modifier,
    section: ToolRailSection = ToolRailSection.COMBINED,
    /**
     * The controls this section draws, in order ([RailControls]): a designer rail's own for [ToolRailSection.SIDE]
     * (default: the brush size alone, the rail as it shipped). Ones that do not apply right now (the
     * axis slot off a 3D layer, Fit with nothing to fit) are skipped; a section left with none draws nothing.
     */
    controls: List<String>? = null,
    /** A [ToolRailSection.SIDE] rail laid along the top or bottom edge: a row, not a column. */
    horizontal: Boolean = false,
    /** A [ToolRailSection.SIDE] rail's id: its test tags are `rail.<id>` and `rail.<id>.pill`. */
    railId: String = DEFAULT_RAIL_ID,
) {
    fun light(id: String) = RailLight(active = id in lit, secondary = id in secondary)

    @Composable
    fun tool(tool: Tool, label: String, glyph: @Composable (Boolean) -> Unit) {
        val entry = TOOL_CATALOG.getValue(tool)
        RailButton(
            label = label,
            light = light(entry.id),
            testTag = "rail.${entry.id}",
            modifier = if (tool in PACK_WHEEL_TOOLS) {
                Modifier.onGloballyPositioned { callbacks.onPackAnchor(tool, it.boundsInRoot()) }
            } else {
                Modifier
            },
            // Tapping the tool already in hand puts it down (Procreate's rule, and the sheet's),
            // except the Brush and the Eraser, whose second tap opens or shuts the pack wheel.
            onClick = {
                when {
                    tool in PACK_WHEEL_TOOLS && uiState.activeTool == tool -> callbacks.onPackWheelToggle()
                    tool == Tool.BRUSH -> {
                        vm.setActiveTool(Tool.BRUSH)
                        callbacks.onBrush()
                    }
                    else -> vm.setActiveTool(if (uiState.activeTool == tool) Tool.NONE else tool)
                }
            },
            onLongClick = if (tool in PACK_WHEEL_TOOLS) {
                {
                    if (uiState.activeTool != tool) vm.setActiveTool(tool)
                    callbacks.onPackWheelOpen()
                }
            } else {
                null
            },
        ) { glyph(entry.id in lit) }
    }

    @Composable
    fun group(id: String, label: String, icon: ImageVector, category: CarouselCategory, badge: String? = null) {
        RailButton(
            label = label,
            light = light(id),
            badge = badge,
            testTag = "rail.$id",
            onClick = { callbacks.onToolGroup(category) },
        ) { RailGlyph(icon, active = id in lit) }
    }

    val active3D = uiState.layers.firstOrNull { it.id == uiState.activeLayerId }?.is3DIn(uiState.layers) == true
    val onSurfaceGroup = com.hereliesaz.graffitixr.common.scene.SurfaceMath.ownerOf(uiState.layers, uiState.activeLayerId) != null
    val has3DGroup = com.hereliesaz.graffitixr.common.scene.hasThreeDGroup(uiState.layers)

    @Composable
    fun colour(grow: Boolean) {
        // Only the standalone vertical preview grows the swatch. animateDpAsState follows the system animator scale
        // (off: it lands on the final size at once), and the effects spec does not overshoot, so the
        // swatch never swells past the pill. The pill scrolls, so it is also brought into view.
        val colourFace by animateDpAsState(
            colourItemFace(grow && uiState.showColorPicker),
            MotionScheme.expressive().fastEffectsSpec(),
        )
        val colourInView = remember { BringIntoViewRequester() }
        LaunchedEffect(uiState.showColorPicker) {
            if (grow && uiState.showColorPicker) colourInView.bringIntoView()
        }
        RailButton(
            label = stringResource(DesignR.string.rail_colour),
            light = light("tool.color"),
            testTag = "rail.tool.color",
            onClick = { vm.onColorClicked() },
            faceSize = colourFace,
            modifier = Modifier.bringIntoViewRequester(colourInView),
        ) {
            Box(
                Modifier
                    .then(if (grow) Modifier.fillMaxSize() else Modifier.size(RailGlyphSize))
                    .background(uiState.activeColor, CircleShape)
                    .border(if (grow) Gx.Space.s2 else Gx.Strokes.hair, RailInk, CircleShape)
                    .testTag("rail.tool.color.swatch"),
            )
        }
    }

    @Composable
    fun axis() {
        AxisButton(
            uiState.activeRotationAxis.takeIf { active3D && !onSurfaceGroup },
            armed = uiState.surfaceDrawArmed,
            surfaceViews = onSurfaceGroup,
        ) { vm.onAxisSlotTapped() }
    }

    @Composable
    fun grid() {
        if (has3DGroup) {
            SurfaceMeshButton(vm, on = uiState.surfaceGridVisible, onLongClick = callbacks.onMeshMenu) { vm.onToggleSurfaceGrid() }
        } else {
            SurfaceMeshButton(vm, on = uiState.canvasGridVisible, canvas = true, onLongClick = {}) { vm.onToggleCanvasGrid() }
        }
    }

    val controlContext = railControlContext(uiState)

    /** One control, by its [RailControls] id. Whether it applies right now is [visibleRailControls]'s call. */
    @Composable
    fun control(id: String) {
        when (id) {
            RailControls.BRUSH_SIZE -> BrushSizeChip(uiState, vm, callbacks.onToolOptions, callbacks.onBrushMenu)
            RailControls.FILL -> tool(Tool.FILL, "Fill") { RailGlyph(RailIcons.Fill, active = it) }
            RailControls.TEXT -> tool(Tool.TEXT, "Text") { active ->
                Text(
                    "T",
                    color = if (active) MaterialTheme.colorScheme.primary else RailInk,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = RobotoCondensedFamily,
                )
            }
            RailControls.VECTOR ->
                group("grp.vector", stringResource(DesignR.string.rail_vector), RailIcons.ShapesAndVector, CarouselCategory.VECTOR)
            RailControls.SELECTION -> group(
                "grp.select", "Selection", RailIcons.Select, CarouselCategory.SELECTION,
                badge = railBadgeLabel(uiState.savedSelections.size),
            )
            RailControls.TRANSFORM ->
                group("grp.transform", stringResource(DesignR.string.rail_crop_transform), RailIcons.Transform, CarouselCategory.TRANSFORM)
            // Retouch: Heal, Clone, Blur, Sharpen, Smudge, Liquify, Dodge, Burn and Colorize, as one
            // group that puts the sheet on the Effects page (lit while one of them is in hand).
            RailControls.RETOUCH -> RailButton(
                label = stringResource(R.string.rail_retouch),
                light = light(RETOUCH_RAIL_ID),
                testTag = "rail.$RETOUCH_RAIL_ID",
                onClick = { callbacks.onToolGroup(CarouselCategory.EFFECTS) },
            ) { RailGlyph(TOOL_CATALOG.getValue(Tool.HEAL).icon, active = RETOUCH_RAIL_ID in lit) }
            // When the primary slot is Grid, the original axis/surface-view action stays here.
            // While the primary slot is 3D, the existing project/canvas grid remains accessible here.
            RailControls.AXIS -> axis()
            RailControls.GRID -> grid()
            RailControls.GUIDES -> RailButton(
                label = stringResource(R.string.rail_guides),
                light = RailLight(active = uiState.guidePanelOpen),
                testTag = "rail.$GUIDES_RAIL_ID",
                onClick = { vm.onToggleGuidePanel() },
            ) { RailGlyph(GraffuxIcons.GridOverlay, active = uiState.guidePanelOpen) }
            RailControls.RENDER -> RailButton(
                label = stringResource(R.string.rail_render),
                light = RailLight(active = uiState.sceneRender.enabled),
                testTag = "rail.$RENDER_RAIL_ID",
                onClick = { vm.toggleSceneRender() },
            ) { RailGlyph(GraffuxIcons.FilterShadowDrop, active = uiState.sceneRender.enabled) }
            RailControls.DOF -> RailButton(
                label = stringResource(R.string.rail_dof),
                light = RailLight(active = uiState.sceneDof.enabled),
                testTag = "rail.$DOF_RAIL_ID",
                onClick = { vm.toggleSceneDof() },
            ) { RailGlyph(GraffuxIcons.FilterBlurLens, active = uiState.sceneDof.enabled) }
            RailControls.FOCAL -> RailButton(
                label = stringResource(R.string.rail_focal_label, uiState.sceneCamera.focalMm.roundToInt()),
                light = RailLight(active = uiState.focalPanelOpen),
                testTag = "rail.$FOCAL_RAIL_ID",
                onClick = { vm.onToggleFocalPanel() },
            ) { RailGlyph(GraffuxIcons.FocalLens, active = uiState.focalPanelOpen) }
            RailControls.GRADIENT -> RailButton(
                label = stringResource(R.string.rail_gradient),
                light = RailLight(active = uiState.fillGradientAngle != null),
                testTag = "rail.$GRADIENT_RAIL_ID",
                onClick = { vm.onToggleFillGradient() },
            ) { RailGlyph(GraffuxIcons.Gradient, active = uiState.fillGradientAngle != null) }
            RailControls.CURVE_COPY -> RailButton(
                label = stringResource(R.string.rail_curve_copy),
                light = RailLight(active = uiState.curveCopy != null),
                testTag = "rail.$CURVE_COPY_RAIL_ID",
                onClick = { vm.onToggleCurveCopy() },
            ) { RailGlyph(GraffuxIcons.Layers, active = uiState.curveCopy != null) }
            RailControls.LOFT -> RailButton(
                label = stringResource(R.string.rail_loft),
                light = RailLight(active = uiState.surfaceGuide != null),
                testTag = "rail.$LOFT_RAIL_ID",
                onClick = { vm.onToggleSurfaceGuide() },
            ) { RailGlyph(GraffuxIcons.LoftVase, active = uiState.surfaceGuide != null) }
            RailControls.SYMMETRY -> {
                val on = uiState.symmetry.on
                val mode = stringResource(symmetryModeName(uiState.symmetry.mode))
                RailButton(
                    label = stringResource(R.string.rail_symmetry_label, mode),
                    light = RailLight(active = on),
                    testTag = "rail.$SYMMETRY_RAIL_ID",
                    onClick = { vm.onCycleSymmetry() },
                ) { RailGlyph(GraffuxIcons.SymmetryMirror, active = on) }
            }
            RailControls.VIEW -> if (controlContext.hasThreeDGroup) {
                // A 3D-group project: the double-tap reset and the two-finger orbit have button twins, always
                // there (spec/3d-space.md, "Non-gesture alternatives"), so neither needs a gesture.
                // They are the rarest items on the rail, so they come last (most-used-first order).
                ViewControlButtons(vm, uiState.projectId)
            } else {
                // Only there while there is something to reset ([visibleRailControls]).
                RailButton(label = "Fit the canvas to the screen", testTag = "rail.view.fit", onClick = { vm.resetViewport() }) {
                    RailGlyph(GraffuxIcons.ZoomFit)
                }
            }
        }
    }

    /** [ids] that apply now, in order. [combined] is the standalone preview, which shows both the axis and the grid. */
    @Composable
    fun controlList(ids: List<String>, combined: Boolean = false, anchored: Boolean = false) {
        for (id in visibleRailControls(ids, uiState, combined)) {
            if (anchored) Box(callbacks.controlAnchor(id)) { control(id) } else control(id)
        }
    }

    if (section == ToolRailSection.PRIMARY_START) {
        Row(
            modifier = modifier.testTag("rail.primary.start"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            colour(grow = false)
            callbacks.menuButton()
        }
        return
    }

    if (section == ToolRailSection.PRIMARY) {
        Row(
            modifier = modifier.testTag("rail.primary"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RailButton(
                label = stringResource(R.string.rail_copy),
                testTag = "rail.$COPY_RAIL_ID",
                onClick = { vm.onDuplicateSelected() },
            ) { RailGlyph(GraffuxIcons.Copy) }
            tool(Tool.ERASER, "Eraser") { RailGlyph(TOOL_CATALOG.getValue(Tool.ERASER).icon, active = it) }
            tool(Tool.BRUSH, "Brush") { RailGlyph(TOOL_CATALOG.getValue(Tool.BRUSH).icon, active = it) }
        }
        return
    }

    if (section == ToolRailSection.SIDE) {
        // A designer rail: its controls in order, in a pill along its edge. The default rail is the brush size alone.
        val ids = controls ?: listOf(RailControls.BRUSH_SIZE)
        if (visibleRailControls(ids, uiState).isEmpty()) return
        if (horizontal) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(RailEdgeGap),
                verticalAlignment = Alignment.CenterVertically,
                modifier = modifier.testTag("rail.$railId"),
            ) {
                RailPillRow(Modifier.weight(1f, fill = false).testTag("rail.$railId.pill")) {
                    controlList(ids, anchored = true)
                }
            }
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(RailEdgeGap),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = modifier.testTag("rail.$railId"),
            ) {
                RailPill(Modifier.weight(1f, fill = false).testTag("rail.$railId.pill")) {
                    controlList(ids, anchored = true)
                }
            }
        }
        return
    }

    // The standalone combined preview: one tools pill (Undo and Redo belong below the layers rail, LayersRail.kt).
    Column(
        verticalArrangement = Arrangement.spacedBy(RailEdgeGap),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.testTag("rail.tools"),
    ) {
    RailPill(Modifier.weight(1f, fill = false).testTag("rail.tools.pill")) {
        // Tap for the item's card, drag up/down for size and across for hardness, long-press for
        // the brush menu.
        BrushSizeChip(uiState, vm, callbacks.onToolOptions, callbacks.onBrushMenu)
        colour(grow = true)
        RailDivider()
        // The brush, back on the rail: the sheet is shut while drawing, and picking the brush up
        // again must not need it. Its long-press menu stays on the size chip above.
        tool(Tool.BRUSH, "Brush") { RailGlyph(TOOL_CATALOG.getValue(Tool.BRUSH).icon, active = it) }
        // Directly below the Brush: the pair the pack wheel opens from, centred between them.
        tool(Tool.ERASER, "Eraser") { RailGlyph(TOOL_CATALOG.getValue(Tool.ERASER).icon, active = it) }
        controlList(RailControls.ALL.filter { it != RailControls.BRUSH_SIZE }, combined = true)
    }
    }
}

/** The rail items the pack wheel ([RailPackWheel]) opens from: they share the brush packs. */
internal val PACK_WHEEL_TOOLS: Set<Tool> = setOf(Tool.BRUSH, Tool.ERASER)

/** The axis a brush-chip drag is locked to. */
internal enum class DragAxis { VERTICAL, HORIZONTAL }

/** The axis a drag that has moved [total] so far is locked to: whichever it moved further along. */
internal fun dominantAxis(total: Offset): DragAxis =
    if (abs(total.x) > abs(total.y)) DragAxis.HORIZONTAL else DragAxis.VERTICAL

/** The rail every install starts with (and the only one until the user designs more): `rail.tools`. */
internal const val DEFAULT_RAIL_ID = "tools"

/** The Retouch group's rail id: lit while an [EFFECT_TOOLS] tool is in hand or its page is open. */
internal const val RETOUCH_RAIL_ID = "grp.effects"


/** The string resource naming [mode], for the rail circle's description, the menu rows and the option chips. */
@androidx.annotation.StringRes
internal fun shapeModeName(mode: ShapeToolMode): Int = when (mode) {
    ShapeToolMode.FRAME -> DesignR.string.shape_mode_frame
    ShapeToolMode.RECTANGLE -> DesignR.string.shape_mode_rectangle
    ShapeToolMode.ROUNDED_RECTANGLE -> DesignR.string.shape_mode_rounded_rectangle
    ShapeToolMode.ELLIPSE -> DesignR.string.shape_mode_ellipse
    ShapeToolMode.LINE -> DesignR.string.shape_mode_line
    ShapeToolMode.POLYGON -> DesignR.string.shape_mode_polygon
    ShapeToolMode.STAR -> DesignR.string.shape_mode_star
}

private val AdjustOnInk = com.hereliesaz.graffitixr.design.theme.Ground

/** The 3D slot while "Draw surface" is armed: bright white fill, near-black label. */
internal val AXIS_ARMED_FILL = androidx.compose.ui.graphics.Color.White
internal val AXIS_ARMED_INK = com.hereliesaz.graffitixr.design.theme.Ground

/** The axis cycler's rail id. */
internal const val AXIS_RAIL_ID = "view.axis"

/** The Guides button's rail id: `rail.tool.guides`. */
internal const val GUIDES_RAIL_ID = "tool.guides"

/** The Symmetry button's rail id: `rail.tool.symmetry`. */
internal const val SYMMETRY_RAIL_ID = "tool.symmetry"

/** The Loft button's rail id: `rail.tool.loft`. */
internal const val LOFT_RAIL_ID = "tool.loft"

/** The Render button's rail id: `rail.tool.render`. */
internal const val RENDER_RAIL_ID = "tool.render"

/** The Depth of field button's rail id: `rail.tool.dof`. */
internal const val DOF_RAIL_ID = "tool.dof"

/** The Focal length button's rail id: `rail.tool.focal`. */
internal const val FOCAL_RAIL_ID = "tool.focal"

/** The Gradient button's rail id: `rail.tool.gradient`. */
internal const val GRADIENT_RAIL_ID = "tool.gradient"

/** The Curve copy button's rail id: `rail.tool.curvecopy`. */
internal const val CURVE_COPY_RAIL_ID = "tool.curvecopy"

/** The top bar Copy button's rail id: `rail.tool.copy`. */
internal const val COPY_RAIL_ID = "tool.copy"

/** The string naming a symmetry mode, for the button's description and the menu row. */
@androidx.annotation.StringRes
internal fun symmetryModeName(mode: com.hereliesaz.graffitixr.common.guides.SymmetryMode): Int = when (mode) {
    com.hereliesaz.graffitixr.common.guides.SymmetryMode.OFF -> R.string.symmetry_off
    com.hereliesaz.graffitixr.common.guides.SymmetryMode.MIRROR_VERTICAL -> R.string.symmetry_vertical
    com.hereliesaz.graffitixr.common.guides.SymmetryMode.MIRROR_HORIZONTAL -> R.string.symmetry_horizontal
    com.hereliesaz.graffitixr.common.guides.SymmetryMode.QUADRANT -> R.string.symmetry_quadrant
    com.hereliesaz.graffitixr.common.guides.SymmetryMode.RADIAL -> R.string.symmetry_radial
}

/** Each rotation axis's colour, as the "Axis:" chip names them: X ink, Y light grey, Z grey (the axis gizmo also letters them). */
internal fun RotationAxis.railColor() = when (this) {
    RotationAxis.X -> Ink
    RotationAxis.Y -> AshLight
    RotationAxis.Z -> Ash
}

/** The stroke pattern that tells each axis apart without colour: X solid, Y dashed, Z dotted (`Gx.Axis`). */
internal fun RotationAxis.axisStroke(): AxisStroke = when (this) {
    RotationAxis.X -> Gx.Axis.X
    RotationAxis.Y -> Gx.Axis.Y
    RotationAxis.Z -> Gx.Axis.Z
}

/** A horizontal line of [stroke]'s pattern, [color], as wide as the glyph it sits under. */
@Composable
private fun AxisStrokeLine(stroke: AxisStroke, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    androidx.compose.foundation.Canvas(modifier.height(stroke.width).testTag("rail.axis.stroke")) {
        val y = size.height / 2f
        drawLine(
            color, Offset(0f, y), Offset(size.width, y), strokeWidth = size.height,
            pathEffect = stroke.intervals(density)?.let { PathEffect.dashPathEffect(it) },
        )
    }
}

/**
 * The axis slot: [axis] on a 3D layer, or null on a 2D one, which reads "3D". While "Draw surface"
 * is [armed] it reads "Draw" on a filled accent circle (the way the lit mode buttons are drawn) and
 * a tap cancels.
 */
@Composable
private fun AxisButton(axis: RotationAxis?, armed: Boolean = false, surfaceViews: Boolean = false, onClick: () -> Unit) {
    val surfaceStrings = com.hereliesaz.graffitixr.design.theme.rememberAppStrings().surface
    RailButton(
        label = when {
            armed -> surfaceStrings.slotArmedDescription
            surfaceViews -> "3D surface drawings. Tap to edit the front, side and top views"
            axis != null -> "Rotation axis ${axis.name}. Tap to change"
            else -> "Make this layer 3D"
        },
        testTag = "rail.$AXIS_RAIL_ID",
        onClick = onClick,
    ) {
        if (armed) {
            // Setup is under way: the slot is bright white, filled, so the change is plain at a glance.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(AXIS_ARMED_FILL, CircleShape)
                    .semantics { stateDescription = surfaceStrings.slotArmedState },
            )
            Text(surfaceStrings.slotArmed, color = AXIS_ARMED_INK, fontSize = Gx.Type.Body,
                fontWeight = FontWeight.ExtraBold, fontFamily = RobotoCondensedFamily)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(axis?.name ?: "3D", color = axis?.railColor() ?: RailInk, fontSize = if (axis != null) 18.sp else 16.sp,
                    fontWeight = FontWeight.ExtraBold, fontFamily = RobotoCondensedFamily)
                if (axis != null) {
                    AxisStrokeLine(axis.axisStroke(), axis.railColor(), Modifier.width(Gx.Space.s16))
                }
            }
        }
    }
}

/**
 * The wire-mesh toggle: a filled disc and a selected state while the active group's surface mesh
 * shows, so it reads on and off at a glance and to TalkBack.
 */
@Composable
private fun SurfaceMeshButton(
    vm: ToolRailActions,
    on: Boolean,
    onLongClick: () -> Unit,
    canvas: Boolean = false,
    onClick: () -> Unit,
) {
    val drag = Modifier.drawDepthDrag(vm)
    RailButton(
        label = stringResource(if (canvas) R.string.rail_canvas_grid else R.string.rail_surface_mesh),
        onLongClick = if (canvas) null else onLongClick,
        testTag = "rail.${if (canvas) CANVAS_GRID_RAIL_ID else SURFACE_MESH_RAIL_ID}",
        onClick = onClick,
        extra = if (canvas) Modifier else drag,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .semantics {
                    selected = on
                    stateDescription = if (on) "Shown" else "Hidden"
                },
        ) {
            if (on) Box(Modifier.fillMaxSize().background(RailInk, CircleShape))
        }
        Text("#", color = if (on) AdjustOnInk else RailInk, fontSize = Gx.Type.Title,
            fontWeight = FontWeight.ExtraBold, fontFamily = RobotoCondensedFamily)
    }
}

/**
 * The wire-mesh button's draw-distance drag and its slider semantics (TalkBack): a vertical drag sets the draw plane's
 * depth (up = nearer). Like the brush chip it owns the gesture only once the touch slop is passed, so a tap and a
 * long-press still work and what it sits in still scrolls from anywhere else; the drag cancels the tap. Shared by the
 * rail button and the menu's Grid row.
 */
@Composable
internal fun Modifier.drawDepthDrag(vm: ToolRailActions): Modifier {
    val density = LocalDensity.current.density
    val fraction = vm.drawDepthFraction()
    // The drag reads the latest actions, and is not restarted when they change mid-gesture.
    val latest by rememberUpdatedState(vm)
    return this
        .pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragStart = { latest.onDrawDepthDragStart() },
                onDragEnd = { latest.onDrawDepthDragEnd() },
                onDragCancel = { latest.onDrawDepthDragEnd() },
            ) { change, dragY ->
                change.consume()
                if (dragY != 0f) latest.onDrawDepthDrag(dragY / density)
            }
        }
        .semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            setProgress { target -> vm.onSetDrawDepthFraction(target.coerceIn(0f, 1f)); true }
        }
}

/** The canvas-grid toggle's rail id (the "#" in a project with no 3D group). */
internal const val CANVAS_GRID_RAIL_ID = "view.canvasGrid"

/** The wire-mesh toggle's rail id. */
internal const val SURFACE_MESH_RAIL_ID = "view.surfaceMesh"

/**
 * The wire-mesh button's long-press menu: the mesh on or off (the same flag the short press flips).
 */
internal fun MenuBuilder.meshMenu(
    vm: EditorViewModel,
    uiState: EditorUiState,
    draw: com.hereliesaz.graffitixr.design.theme.DrawDepthStrings,
    onDone: () -> Unit,
) {
    check("Wire mesh", uiState.surfaceGridVisible) { vm.onToggleSurfaceGrid(); onDone() }
    // The drag's twins: the draw plane nearer or farther, and back to automatic (spec/3d-space.md, "Draw plane depth").
    listItem(draw.nearer) { vm.onDrawDepthStep(nearer = true); onDone() }
    listItem(draw.farther) { vm.onDrawDepthStep(nearer = false); onDone() }
    if (uiState.drawPlane != null) listItem(draw.reset) { vm.onResetDrawDepth(); onDone() }
    // Magnetic snapping of the depth drag and the two-finger orbit to planes that carry brush strokes (on by default).
    check(draw.snap, uiState.snapToPlanes) { vm.onSetSnapToPlanes(!uiState.snapToPlanes); onDone() }
}

/**
 * The 3D button's chooser on a surface group (the button no longer picks a rotation axis): the surface's
 * views, each entering that view's drawing through the same flows as the layer menu's "Draw surface" and
 * "Draw / Redraw side / top view". The views already drawn read "Redraw".
 */
internal fun MenuBuilder.surfaceViewsMenu(
    vm: EditorViewModel,
    uiState: EditorUiState,
    m: com.hereliesaz.graffitixr.design.theme.LayerMenuStrings,
) {
    for (choice in vm.surfaceViewChoices(uiState)) {
        val label = when (choice.view) {
            com.hereliesaz.graffitixr.common.scene.SurfaceView.FRONT -> m.drawSurface
            com.hereliesaz.graffitixr.common.scene.SurfaceView.SIDE -> if (choice.drawn) m.redrawSideView else m.drawSideView
            com.hereliesaz.graffitixr.common.scene.SurfaceView.TOP -> if (choice.drawn) m.redrawTopView else m.drawTopView
        }
        listItem(label) { vm.onPickSurfaceView(choice.view) }
    }
}

/** The brush's long-press menu. */
internal fun MenuBuilder.brushMenu(
    vm: EditorViewModel,
    uiState: EditorUiState,
    customBrushes: List<com.hereliesaz.graffitixr.data.brush.CustomBrush>,
    onOpenBrushGallery: () -> Unit,
    onOpenBrushTipsManager: () -> Unit,
) {
    listItem("Brush Studio") {
        // Edit the brush in hand when it is a custom one; otherwise start a new one.
        vm.onOpenBrushStudio(customBrushes.firstOrNull { it.brush.name == uiState.activeBrushName }?.id)
    }
    listItem("My Brushes", onOpenBrushGallery)
    listItem("Brush Tips", onOpenBrushTipsManager)
}

/**
 * The brush size's drag (up/down the size, across the hardness, one axis per gesture) and its TalkBack slider of the
 * size, with the hardness read out alongside. [onAxis] is told the axis a gesture locked to, and null when it ends.
 * Shared by the rail's chip and the menu's Brush size row.
 */
@Composable
internal fun Modifier.brushSizeGestures(
    state: EditorUiState,
    vm: ToolRailActions,
    description: String,
    onAxis: (DragAxis?) -> Unit,
): Modifier {
    // The drag reads the latest values, not the ones it started with.
    val latest by rememberUpdatedState(state)
    return this
        .semantics {
            contentDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo(state.brushSize, MIN_BRUSH_SIZE..MAX_BRUSH_SIZE)
            setProgress { target ->
                vm.setBrushSize(target.coerceIn(MIN_BRUSH_SIZE, MAX_BRUSH_SIZE))
                true
            }
        }
        .pointerInput(Unit) {
            var total = Offset.Zero
            var axis: DragAxis? = null
            detectDragGestures(
                onDragStart = { total = Offset.Zero; axis = null; onAxis(null) },
                onDragEnd = { axis = null; onAxis(null) },
                onDragCancel = { axis = null; onAxis(null) },
            ) { change, drag ->
                change.consume()
                total += drag
                val locked = axis ?: dominantAxis(total).also { axis = it; onAxis(it) }
                when (locked) {
                    // Clamped to the brush's real range, never to this chip's size.
                    DragAxis.VERTICAL -> if (drag.y != 0f) {
                        vm.setBrushSize((latest.brushSize - drag.y * 0.5f).coerceIn(MIN_BRUSH_SIZE, MAX_BRUSH_SIZE))
                    }
                    // Hardness, always — never flow (a stamp brush's flow lives in Tool Options).
                    DragAxis.HORIZONTAL -> if (drag.x != 0f) {
                        vm.setBrushFeathering(featheringAfterHardnessDrag(latest.brushFeathering, drag.x))
                    }
                }
            }
        }
}

/**
 * The brush-size chip: the size in hand, on a filled circle. Tap grows the item's carousel card
 * (Tool Options, whose Size slider is the accessible path to the same value); drag up/down sets the
 * size and across sets the hardness; long-press opens the brush menu.
 */
/**
 * The brush feathering after a horizontal drag of [dx] px on the brush chip. The chip shows
 * HARDNESS (1 - feathering), and like every slider in the app it goes up to the right, so a drag
 * right lowers the feathering.
 */
internal fun featheringAfterHardnessDrag(feathering: Float, dx: Float): Float =
    (feathering - dx * HARDNESS_PER_PX).coerceIn(0f, 1f)

private const val HARDNESS_PER_PX = 0.005f

@OptIn(ExperimentalFoundationApi::class)
@Suppress("FunctionNaming")
@Composable
private fun BrushSizeChip(state: EditorUiState, vm: ToolRailActions, onOpenOptions: () -> Unit, onBrushMenu: () -> Unit) {
    val size = state.brushSize.roundToInt()
    val hardnessPercent = ((1f - state.brushFeathering.coerceIn(0f, 1f)) * 100f).roundToInt()
    // Which value this drag moves, decided once per gesture, so a drag up for size no longer drifts
    // the hardness with finger jitter (and vice versa).
    var axis by remember { mutableStateOf<DragAxis?>(null) }
    val sizeDescription = stringResource(DesignR.string.rail_brush_chip, size, hardnessPercent)
    val setSizeLabel = stringResource(DesignR.string.rail_set_brush_size)
    val brushMenuLabel = stringResource(DesignR.string.rail_brush_menu)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(rememberRailTouch())
            .combinedClickable(
                onClickLabel = setSizeLabel,
                onLongClickLabel = brushMenuLabel,
                onLongClick = onBrushMenu,
                onClick = onOpenOptions,
            )
            .brushSizeGestures(state, vm, sizeDescription, onAxis = { axis = it })
            .testTag("rail.adj.brush"),
    ) {
        Box(Modifier.size(RailButtonSize).clip(CircleShape).background(RailChip))
        CappedFontScale {
            Text(
                // The chip shows whichever value the drag is moving.
                if (axis == DragAxis.HORIZONTAL) "$hardnessPercent%" else "$size",
                color = RailInk,
                fontSize = Gx.Type.Body,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = RobotoCondensedFamily,
                maxLines = 1,
            )
        }
    }
}

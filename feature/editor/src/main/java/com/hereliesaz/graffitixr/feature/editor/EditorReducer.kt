@file:Suppress("CyclomaticComplexMethod", "MagicNumber", "MaxLineLength")

package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.model.effectiveSelectedLayerIds
import com.hereliesaz.graffitixr.common.model.legacyHeight
import com.hereliesaz.graffitixr.common.model.legacyWidth
import com.hereliesaz.graffitixr.common.model.isContainer
import com.hereliesaz.graffitixr.common.model.isSurfaceViewImage
import com.hereliesaz.graffitixr.common.model.withLayerProps
import com.hereliesaz.graffitixr.common.azphalt.SubstratePreset
import com.hereliesaz.graffitixr.common.guides.GuideOps
import com.hereliesaz.graffitixr.common.model.ColorStyle
import com.hereliesaz.graffitixr.common.model.ComponentOps
import com.hereliesaz.graffitixr.common.model.EditorPanel
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.LayerType
import com.hereliesaz.graffitixr.common.model.LayoutDirection
import com.hereliesaz.graffitixr.common.model.LayoutOps
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.model.StyleOps
import com.hereliesaz.graffitixr.common.model.TextStyle
import com.hereliesaz.graffitixr.common.model.Tool

/**
 * The pure state-transition function for the editor — the heart of its MVI design. Given the
 * current [EditorUiState] and an [EditorIntent], it returns the next state with no dependency on
 * Android, Compose, OpenCV, IO, or coroutines, which makes every transition unit-testable without
 * a single mock.
 *
 * Side effects that an intent also triggers (undo-history snapshot, persistence, co-op op
 * emission, OpenCV rasterization) live in EditorViewModel around the dispatch — keeping them out
 * of here is precisely what lets this be pure.
 */
internal object EditorReducer {

    /**
     * The id to fall back to when the active layer is gone and something has to be picked from
     * what's left — prefers a paintable layer over a [LayerType.GROUP] container. A group has no
     * bitmap of its own, so landing on one silently breaks the brush (strokes go nowhere, with no
     * highlighted row anywhere to explain why) until the user happens to tap something else.
     */
    private fun List<Layer>.firstDrawableId(): String? =
        (firstOrNull { !it.isContainer && !it.isSurfaceViewImage } ?: firstOrNull { !it.isSurfaceViewImage })?.id

    /**
     * [layers] without [id] and without the per-view paint images that belong to it (project format
     * 11): a view image has no life of its own, so it goes with the paint layer it is the image of.
     */
    private fun List<Layer>.withoutLayerAndViewImages(id: String): List<Layer> =
        filterNot { it.id == id || it.surfaceViewOf == id }

    fun reduce(state: EditorUiState, intent: EditorIntent): EditorUiState {
        val next = reduceOnly(state, intent)
        return if (followsComponents(intent)) withInstancesFollowing(state, next) else next
    }

    /**
     * Whether [intent] is an edit whose changes to a main component should reach its instances.
     * [EditorIntent.SetLayers] replaces the whole stack with one that is already complete — an
     * undo/redo snapshot, a project load, a deletion — in which every instance already holds the
     * value it should. Treating that replace as a fresh edit of each main would overwrite an
     * instance's recorded override wherever it happens to equal the main's outgoing value.
     */
    fun followsComponents(intent: EditorIntent): Boolean = intent !is EditorIntent.SetLayers

    /**
     * Every edit to a main component reaches its instances in the same transition, whichever
     * intent (or, through the view model's state writes, whichever non-reducer path) made it.
     * See [ComponentOps.propagate] for the override rule.
     */
    fun withInstancesFollowing(before: EditorUiState, after: EditorUiState): EditorUiState {
        if (before.layers === after.layers) return after
        val layers = ComponentOps.propagate(before.layers, after.layers)
        return if (layers === after.layers) after else after.copy(layers = layers)
    }

    /** [reduce] without carrying main edits to instances; the view model applies that itself. */
    fun reduceOnly(state: EditorUiState, intent: EditorIntent): EditorUiState =
        withSelectionKept(reduceStages(state, intent))

    /**
     * Keeps [EditorUiState.selectedLayerIds] honest after any transition: ids of deleted layers drop out, and when the
     * active layer is no longer a member (a new layer, an undo, a deletion changed it) the selection collapses to it.
     */
    private fun withSelectionKept(state: EditorUiState): EditorUiState {
        if (state.selectedLayerIds.isEmpty()) return state
        val live = state.selectedLayerIds.filterTo(LinkedHashSet()) { id -> state.layers.any { it.id == id } }
        val active = state.activeLayerId
        val kept = if (active == null || active in live) live else setOf(active)
        return if (kept == state.selectedLayerIds) state else state.copy(selectedLayerIds = kept)
    }

    private fun toggleLayerSelect(state: EditorUiState, id: String): EditorUiState {
        val current = LinkedHashSet<String>(state.effectiveSelectedLayerIds)
        return when {
            state.layers.none { it.id == id } -> state
            current.add(id) -> state.copy(selectedLayerIds = current, activeLayerId = id)
            else -> {
                current.remove(id)
                // The last member left stays selected: a selection is never emptied by a toggle.
                val active = if (state.activeLayerId == id) current.lastOrNull() ?: id else state.activeLayerId
                state.copy(selectedLayerIds = current.ifEmpty { setOf(id) }, activeLayerId = active)
            }
        }
    }

    /**
     * Layer ids in layers-rail order (ARCHITECTURE invariant 6): depth-first, top-first, each group
     * immediately followed by its subtree. Mirrors `layerRailRows` (app), which feature/editor can't
     * see; the flat list diverges from it once a layer has been reparented.
     */
    private fun railOrder(layers: List<Layer>): List<String> {
        val ids = ArrayList<String>(layers.size)
        val seen = HashSet<String>()
        fun walk(parentId: String?) {
            layers.filter { it.parentId == parentId && !it.isSurfaceViewImage }.asReversed().forEach {
                if (!seen.add(it.id)) return@forEach
                ids += it.id
                if (it.isContainer) walk(it.id)
            }
        }
        walk(null)
        return ids
    }

    private fun selectLayerRange(state: EditorUiState, fromId: String, toId: String): EditorUiState {
        val rows = railOrder(state.layers)
        val from = rows.indexOf(fromId)
        val to = rows.indexOf(toId)
        if (from < 0 || to < 0) return state
        // The anchor is selected first and stays first: it is the "first selected" layer whose axes a mixed
        // selection inherits (spec/3d-plane-layers.md, section 4); the rest follow in stack order.
        val range = LinkedHashSet<String>().apply {
            add(fromId)
            rows.subList(minOf(from, to), maxOf(from, to) + 1).asReversed().forEach { add(it) }
        }
        return state.copy(selectedLayerIds = range, activeLayerId = toId)
    }

    private fun reduceStages(state: EditorUiState, intent: EditorIntent): EditorUiState {
        return reduceLayerProperties(state, intent)
            ?: reduceLayerTransforms(state, intent)
            ?: reduceLayerSelection(state, intent)
            ?: reduceLayerList(state, intent)
            ?: reducePhotoLayers(state, intent)
            ?: reduceEditorSettings(state, intent)
            ?: reduceBrushSettings(state, intent)
            ?: reduceComponents(state, intent)
            ?: reduceLayoutAndStyles(state, intent)
            ?: reduceFrameGeometry(state, intent)
            ?: reduceSelection(state, intent)
            ?: state
    }

    private fun reduceLayerProperties(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        is EditorIntent.SetOpacity -> state.mapActive { it.copy(opacity = intent.value) }
        is EditorIntent.SetBrightness -> state.mapActive { it.copy(brightness = intent.value) }
        is EditorIntent.SetContrast -> state.mapActive { it.copy(contrast = intent.value) }
        is EditorIntent.SetSaturation -> state.mapActive { it.copy(saturation = intent.value) }
        is EditorIntent.SetColorBalanceR -> state.mapActive { it.copy(colorBalanceR = intent.value) }
        is EditorIntent.SetColorBalanceG -> state.mapActive { it.copy(colorBalanceG = intent.value) }
        is EditorIntent.SetColorBalanceB -> state.mapActive { it.copy(colorBalanceB = intent.value) }
        EditorIntent.ToggleInvert -> state.mapActive { it.copy(isInverted = !it.isInverted) }
        EditorIntent.ToggleImageLock -> state.mapActive { it.copy(isImageLocked = !it.isImageLocked) }
        is EditorIntent.ToggleAlphaLock ->
            state.copy(layers = LayerListOps.mapLayer(state.layers, intent.id) { it.copy(alphaLock = !it.alphaLock) })
        is EditorIntent.SetBlendMode -> state.mapActive { it.copy(blendMode = intent.mode.toComposeBlendMode()) }
        is EditorIntent.SetLayerProps -> state.copy(
            layers = LayerListOps.mapLayer(state.layers, intent.id) { it.withLayerProps(intent.props) },
        )
        is EditorIntent.PasteLayerModifications -> state.copy(layers = LayerListOps.mapLayer(state.layers, intent.id) {
            it.copy(
                opacity = intent.source.opacity,
                brightness = intent.source.brightness,
                contrast = intent.source.contrast,
                saturation = intent.source.saturation,
                colorBalanceR = intent.source.colorBalanceR,
                colorBalanceG = intent.source.colorBalanceG,
                colorBalanceB = intent.source.colorBalanceB,
                blendMode = intent.source.blendMode,
                warpMesh = intent.source.warpMesh,
            )
        })
        else -> null
    }

    private fun reduceLayerTransforms(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        is EditorIntent.SetScale -> state.mapActive { it.copy(scale = intent.value.takeIf { v -> v.isFinite() } ?: it.scale) }
        is EditorIntent.AddOffset -> state.mapActive { it.copy(offset = if (intent.delta.x.isFinite() && intent.delta.y.isFinite()) it.offset + intent.delta else it.offset) }
        is EditorIntent.SetRotationX -> state.mapActive { it.copy(rotationX = intent.value.takeIf { v -> v.isFinite() } ?: it.rotationX) }.copy(activeRotationAxis = RotationAxis.X)
        is EditorIntent.SetRotationY -> state.mapActive { it.copy(rotationY = intent.value.takeIf { v -> v.isFinite() } ?: it.rotationY) }.copy(activeRotationAxis = RotationAxis.Y)
        is EditorIntent.SetRotationZ -> state.mapActive { it.copy(rotationZ = intent.value.takeIf { v -> v.isFinite() } ?: it.rotationZ) }.copy(activeRotationAxis = RotationAxis.Z)
        is EditorIntent.SetLayerTransform -> state.mapActive {
            it.copy(
                scale = intent.scale.takeIf { v -> v.isFinite() } ?: it.scale,
                offset = if (intent.offset.x.isFinite() && intent.offset.y.isFinite()) intent.offset else it.offset,
                rotationX = intent.rx.takeIf { v -> v.isFinite() } ?: it.rotationX,
                rotationY = intent.ry.takeIf { v -> v.isFinite() } ?: it.rotationY,
                rotationZ = intent.rz.takeIf { v -> v.isFinite() } ?: it.rotationZ,
            )
        }
        EditorIntent.CycleRotationAxis -> {
            val next = when (state.activeRotationAxis) {
                RotationAxis.X -> RotationAxis.Y
                RotationAxis.Y -> RotationAxis.Z
                RotationAxis.Z -> RotationAxis.X
            }
            state.copy(activeRotationAxis = next, showRotationAxisFeedback = true)
        }
        is EditorIntent.SetLayerTransformById ->
            state.copy(layers = LayerListOps.mapLayer(state.layers, intent.id) { withTransform(it, intent) })
        else -> null
    }

    /** [layer] with a peer's whole plane placement; a null depth or stretch leaves that part as it is. */
    private fun withTransform(layer: Layer, intent: EditorIntent.SetLayerTransformById): Layer = layer.copy(
        scale = intent.scale, offset = intent.offset, rotationX = intent.rx, rotationY = intent.ry,
        rotationZ = intent.rz, positionZ = intent.positionZ ?: layer.positionZ,
        scaleX = intent.scaleX ?: layer.scaleX, scaleY = intent.scaleY ?: layer.scaleY,
    )

    private fun reduceLayerSelection(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        is EditorIntent.ToggleLayerSelect -> toggleLayerSelect(state, intent.id)
        is EditorIntent.SelectLayerRange -> selectLayerRange(state, intent.fromId, intent.toId)
        is EditorIntent.SetLayerSelection -> if (state.layers.none { it.id == intent.activeId }) state else state.copy(
            selectedLayerIds = (intent.ids.filter { id -> state.layers.any { it.id == id } } + intent.activeId).toSet(),
            activeLayerId = intent.activeId,
        )
        EditorIntent.ClearLayerSelection -> state.copy(selectedLayerIds = setOfNotNull(state.activeLayerId))
        is EditorIntent.SetMoveFrameWorld -> state.copy(moveFrameWorld = intent.world)
        is EditorIntent.SetScaleEachInPlace -> state.copy(scaleEachInPlace = intent.eachInPlace)
        is EditorIntent.SetPoseHud -> state.copy(poseHud = intent.hud)
        else -> null
    }

    private fun reduceLayerList(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        is EditorIntent.ReorderLayers -> state.copy(layers = LayerListOps.reorderSubset(state.layers, intent.order))
        is EditorIntent.RenameLayer -> state.copy(layers = LayerListOps.rename(state.layers, intent.id, intent.name))
        is EditorIntent.ToggleVisibility -> state.copy(layers = LayerListOps.toggleVisibility(state.layers, intent.id))
        // Deliberately leaves activeTool alone — same reasoning as SetActiveFrameIndex below:
        // switching which layer you're pointed at while a tool is in hand must not put the tool
        // down. It used to reset to NONE, so tapping another layer's thumbnail while painting
        // silently dropped the brush; the next stroke then landed as a single-finger drag on the
        // new active layer (Tool.NONE's transform gesture) instead of a paint stroke, with no
        // feedback that the tool had changed underneath the user.
        is EditorIntent.ActivateLayer -> state.copy(activeLayerId = intent.id, selectedLayerIds = setOf(intent.id))
        is EditorIntent.AddLayer -> state.copy(
            layers = state.layers + intent.layer,
            activeLayerId = intent.layer.id,
            // A blank paint layer added while a brush or eraser is in hand keeps it (like
            // ActivateLayer): resetting to NONE left the rail showing the brush while the next
            // touch was a canvas pan, so the first stroke on a new layer did nothing.
            activeTool = intent.activeToolOverride
                ?: state.activeTool.takeIf { intent.layer.isSketch && (it == Tool.BRUSH || it == Tool.ERASER) }
                ?: Tool.NONE,
            activePanel = if (intent.resetActivePanel) EditorPanel.NONE else state.activePanel,
        )
        is EditorIntent.RemoveLayer -> {
            val ungrouped = LayerListOps.ungroup(state.layers, intent.id)
            val remaining = ungrouped.withoutLayerAndViewImages(intent.id)
            state.copy(
                layers = remaining,
                activeLayerId = if (state.activeLayerId == intent.id) remaining.firstDrawableId() else state.activeLayerId,
                activeTool = Tool.NONE,
            )
        }
        is EditorIntent.ReplaceLayers -> state.copy(layers = intent.layers, activeLayerId = intent.activeId, activeTool = Tool.NONE)
        is EditorIntent.SetDesignLayers -> state.copy(layers = intent.layers, activeLayerId = intent.activeId)
        is EditorIntent.SetLayerParent -> state.copy(
            layers = LayerListOps.mapLayer(state.layers, intent.layerId) { it.copy(parentId = intent.parentId) },
        )
        is EditorIntent.GroupLayers -> state.copy(
            layers = LayerListOps.group(state.layers, intent.aId, intent.bId, intent.newGroupId, intent.groupName),
        )
        is EditorIntent.UngroupLayer -> state.copy(layers = LayerListOps.ungroup(state.layers, intent.groupId))
        is EditorIntent.ToggleClipToLayerBelow -> state.copy(
            layers = LayerListOps.mapLayer(state.layers, intent.id) { it.copy(clipToLayerBelow = !it.clipToLayerBelow) },
        )
        is EditorIntent.TogglePinnedAcrossFrames -> state.copy(
            layers = LayerListOps.mapLayer(state.layers, intent.id) { it.copy(isPinnedAcrossFrames = !it.isPinnedAcrossFrames) },
        )
        is EditorIntent.AppendLayer -> state.copy(layers = state.layers + intent.layer)
        is EditorIntent.RemoveLayerById -> {
            val ungrouped = LayerListOps.ungroup(state.layers, intent.id)
            val remaining = ungrouped.withoutLayerAndViewImages(intent.id)
            state.copy(
                layers = remaining,
                activeLayerId = if (state.activeLayerId == intent.id) remaining.firstDrawableId() else state.activeLayerId,
            )
        }
        is EditorIntent.SetLayers -> state.copy(
            layers = intent.layers,
            // Reconcile activeLayerId against the new list: undo/redo can swap in a layer set
            // that no longer contains the previously-active id (e.g. undoing an AddLayer, or
            // redoing a RemoveLayer), which otherwise leaves activeLayerId dangling — the
            // Transform panel, selection outline, and every adjustment control key off
            // `layers.find { it.id == activeLayerId }` and silently no-op once that lookup
            // misses. Mirrors RemoveLayer's fallback above.
            activeLayerId = if (intent.layers.any { it.id == state.activeLayerId }) {
                state.activeLayerId
            } else {
                intent.layers.firstDrawableId()
            },
        )
        else -> null
    }

    private fun reduceEditorSettings(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        is EditorIntent.SetActiveTool -> state.copy(activeTool = intent.tool, activePanel = EditorPanel.NONE)
        EditorIntent.ToggleAdjustPanel ->
            state.copy(activePanel = if (state.activePanel == EditorPanel.ADJUST) EditorPanel.NONE else EditorPanel.ADJUST)
        EditorIntent.ToggleTransformPanel ->
            state.copy(activePanel = if (state.activePanel == EditorPanel.TRANSFORM) EditorPanel.NONE else EditorPanel.TRANSFORM)
        EditorIntent.DismissPanel -> state.copy(activePanel = EditorPanel.NONE)
        is EditorIntent.SetGestureInProgress -> state.copy(gestureInProgress = intent.inProgress)
        is EditorIntent.SetLoading -> {
            val jobs = if (intent.loading) state.loadingJobs + 1 else (state.loadingJobs - 1).coerceAtLeast(0)
            state.copy(
                isLoading = jobs > 0,
                loadingJobs = jobs,
                loadingLabel = when {
                    jobs == 0 -> null
                    intent.loading -> intent.label ?: state.loadingLabel
                    else -> state.loadingLabel
                },
                loadingCancellable = when {
                    jobs == 0 -> false
                    intent.loading -> intent.cancellable
                    else -> state.loadingCancellable
                },
            )
        }
        is EditorIntent.SetBackgroundBitmap -> state.copy(backgroundBitmap = intent.bitmap)
        is EditorIntent.SetCanvasBackground -> state.copy(canvasBackground = intent.color)
        // Normalised through the catalog so an unknown id can never reach a stroke as anything but Smooth.
        is EditorIntent.SetCanvasSubstrate -> state.copy(
            canvasSubstrateId = SubstratePreset.fromId(intent.substrateId).id,
        )
        is EditorIntent.SetExportRegion -> state.copy(exportRegion = intent.region)
        // Drawing guides (spec/drawing-guides.md). The list rules are GuideOps's, tested in core/common.
        is EditorIntent.SetDrawingGuides -> state.copy(
            drawingGuides = GuideOps.sanitized(intent.guides),
            selectedGuideId = null,
        )
        is EditorIntent.AddDrawingGuide -> {
            val next = GuideOps.add(state.drawingGuides, intent.guide)
            // Selects only a guide that was really added: a repeated id or the cap leaves the selection alone.
            val added = next.size > state.drawingGuides.size
            state.copy(
                drawingGuides = next,
                selectedGuideId = if (added) intent.guide.id else state.selectedGuideId,
            )
        }
        is EditorIntent.UpdateDrawingGuide ->
            state.copy(drawingGuides = GuideOps.update(state.drawingGuides, intent.guide))
        is EditorIntent.RemoveDrawingGuide -> state.copy(
            drawingGuides = GuideOps.remove(state.drawingGuides, intent.id),
            selectedGuideId = state.selectedGuideId.takeUnless { it == intent.id },
        )
        is EditorIntent.ToggleDrawingGuideVisible ->
            state.copy(drawingGuides = GuideOps.toggleVisible(state.drawingGuides, intent.id))
        is EditorIntent.SetGuideSnap -> state.copy(guideSnap = intent.on)
        is EditorIntent.SetCurveCopy -> state.copy(curveCopy = intent.state)
        is EditorIntent.SetRevolveOpen -> state.copy(revolveOpen = intent.open)
        is EditorIntent.SetFillGradient -> state.copy(
            fillGradientAngle = intent.angleDeg?.takeIf { it.isFinite() }?.mod(360f),
        )
        is EditorIntent.SetSymmetry -> state.copy(
            symmetry = intent.symmetry.copy(
                radialCount = intent.symmetry.radialCount.coerceIn(
                    com.hereliesaz.graffitixr.common.guides.SymmetrySettings.MIN_RADIAL,
                    com.hereliesaz.graffitixr.common.guides.SymmetrySettings.MAX_RADIAL,
                ),
                cx = intent.symmetry.cx.takeIf { it.isFinite() } ?: 0f,
                cy = intent.symmetry.cy.takeIf { it.isFinite() } ?: 0f,
            ),
        )
        is EditorIntent.SetFocalPanelOpen -> state.copy(focalPanelOpen = intent.open)
        is EditorIntent.SetFocalMm -> state.copy(sceneCamera = state.sceneCamera.withFocalMm(intent.mm))
        is EditorIntent.SetGuidePanelOpen -> state.copy(
            guidePanelOpen = intent.open,
            selectedGuideId = if (intent.open) state.selectedGuideId else null,
        )
        is EditorIntent.SelectDrawingGuide -> state.copy(
            selectedGuideId = intent.id?.takeIf { id -> state.drawingGuides.any { it.id == id } },
        )
        is EditorIntent.SetViewport -> state.copy(
            viewportOffset = if (intent.offset.x.isFinite() && intent.offset.y.isFinite()) intent.offset else state.viewportOffset,
            viewportZoom = intent.zoom.coerceInFinite(0.1f, 10f, state.viewportZoom),
            viewportRotation = intent.rotation.takeIf { it.isFinite() } ?: state.viewportRotation,
        )
        is EditorIntent.SetSnapGuides -> state.copy(snapGuidesX = intent.x, snapGuidesY = intent.y)
        is EditorIntent.SetHandedness -> state.copy(isRightHanded = intent.value)
        is EditorIntent.SetShapeToolMode -> state.copy(shapeToolMode = intent.mode)
        is EditorIntent.SetImperialUnits -> state.copy(isImperialUnits = intent.value)
        is EditorIntent.SetBrushSizeFixedOnScreen -> state.copy(brushSizeFixedOnScreen = intent.value)
        is EditorIntent.SetSurfaceOutlineAssist -> state.copy(surfaceOutlineAssist = intent.value)
        is EditorIntent.SetGestureMapping -> state.copy(gestureMapping = intent.mapping)
        EditorIntent.FeedbackShown -> state.copy(showRotationAxisFeedback = false)
        EditorIntent.ToggleColorPanel ->
            state.copy(activePanel = if (state.activePanel == EditorPanel.COLOR) EditorPanel.NONE else EditorPanel.COLOR)
        EditorIntent.ToggleExtensionsPanel ->
            state.copy(activePanel = if (state.activePanel == EditorPanel.EXTENSIONS) EditorPanel.NONE else EditorPanel.EXTENSIONS)
        EditorIntent.BeginGesture -> state.copy(gestureInProgress = true, activePanel = EditorPanel.NONE)
        is EditorIntent.SetQuickMenu -> state.copy(quickMenuAt = intent.at)
        is EditorIntent.SetHasClipboard -> state.copy(hasClipboard = intent.has)
        is EditorIntent.LoadedProject -> state.copy(
            projectId = intent.projectId,
            // Restore the style registry alongside the artwork, then re-resolve: the saved layers
            // carry only style ids, so without this a reopened document would keep the values it
            // last resolved to but silently stop tracking the tokens.
            colorStyles = intent.colorStyles,
            textStyles = intent.textStyles,
            layers = StyleOps.resolve(intent.layers, intent.colorStyles, intent.textStyles),
            activeTool = Tool.NONE,
            // Activate a layer on load, for the same reason SetLayers does above. LoadedProject used
            // to leave activeLayerId null and rely on the SetLayers that follows it — but the view
            // model only dispatches that when some layer still needs its bitmap read off disk. A
            // project made of vector layers (pen paths, shapes) has no bitmap and no uri, so nothing
            // reconciled the id and reopening such a project left every layer-scoped control inert:
            // no selection outline, no Transform, no Adjust, and the Edit rail item hidden outright.
            activeLayerId = if (intent.layers.any { it.id == state.activeLayerId }) {
                state.activeLayerId
            } else {
                intent.layers.firstDrawableId()
            },
        )
        // Empties layers the same way every other branch above reconciles activeLayerId against a
        // changed layer list — except here the list is always empty, so there's nothing to look up
        // and the id must simply go. Every other id/selection that only makes sense against the
        // layer set being cleared goes with it, or the next project opened inherits the previous
        // one's dangling marquee, path-edit target, or warp handles. The same goes for the other
        // per-project leftovers: the style registry, the clone source (a canvas coordinate of the old
        // document), animation mode/frame, and the undo/redo counters (their stacks
        // are cleared by the caller alongside this intent).
        EditorIntent.ClearProject -> state.copy(
            projectId = null,
            layers = emptyList(),
            backgroundBitmap = null,
            activeTool = Tool.NONE,
            // The session (tool, size, view) belongs to the closed project: the next one starts from the defaults.
            brushSize = com.hereliesaz.graffitixr.common.model.ProjectSession.DEFAULT.brushSize,
            viewportZoom = 1f,
            viewportOffset = com.hereliesaz.graffitixr.common.model.CanvasViewport.DEFAULT_OFFSET,
            viewportRotation = 0f,
            activeLayerId = null,
            selection = null,
            pathEditLayerId = null,
            selectedNodeIndex = null,
            warpHandles = emptyList(),
            savedSelections = emptyList(),
            colorStyles = emptyList(),
            textStyles = emptyList(),
            cloneSource = null,
            cloneSourceView = null,
            isAnimationMode = false,
            activeFrameIndex = 0,
            undoCount = 0,
            redoCount = 0,
            // The page colour is the closed project's own pick (or the Settings default it followed): the view
            // model re-applies the Settings default on top, this is the floor if it has none.
            canvasBackground = com.hereliesaz.graffitixr.common.model.DEFAULT_CANVAS_BACKGROUND,
        )
        else -> null
    }

    private fun reduceBrushSettings(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        is EditorIntent.RestoreSession -> state.copy(
            activeTool = intent.tool,
            brushSize = intent.brushSize.coerceInFinite(1f, 200f, state.brushSize),
            viewportZoom = intent.zoom.coerceInFinite(0.1f, 10f, state.viewportZoom),
            viewportOffset = if (intent.offset.x.isFinite() && intent.offset.y.isFinite()) intent.offset else state.viewportOffset,
            viewportRotation = intent.rotation,
        )
        is EditorIntent.SetBrushSize -> state.copy(brushSize = intent.value.coerceInFinite(1f, 200f, state.brushSize))
        is EditorIntent.SetBrushFeathering -> state.copy(brushFeathering = intent.value.coerceInFinite(0f, 1f, state.brushFeathering))
        is EditorIntent.SetBrushOpacity -> state.copy(brushOpacity = intent.value.coerceInFinite(0f, 1f, state.brushOpacity))
        is EditorIntent.SetBrushFlow -> state.copy(brushFlow = intent.value.coerceInFinite(0f, 1f, state.brushFlow))
        is EditorIntent.SetStabilizerLevel -> state.copy(stabilizerLevel = intent.level.coerceIn(0, 100))
        is EditorIntent.SetStabilizerAlgorithm -> state.copy(stabilizerAlgorithm = intent.algorithm)
        // 240 Hz is above any panel's report rate, so it doubles as "unthrottled" without a
        // special case; 0 means the same thing explicitly.
        is EditorIntent.SetInputSampleRateHz -> state.copy(inputSampleRateHz = intent.hz.coerceIn(0, 240))
        // Floored at a quarter: below that the artwork is visibly soft, and the memory saved is
        // already 94% of what any scale can save.
        is EditorIntent.SetCanvasRenderScale -> state.copy(canvasRenderScale = intent.scale.coerceInFinite(0.25f, 1f, state.canvasRenderScale))
        EditorIntent.ToggleWrapAroundMode -> state.copy(wrapAroundMode = !state.wrapAroundMode)
        EditorIntent.ToggleTimeLapseRecording -> state.copy(isTimeLapseRecording = !state.isTimeLapseRecording)
        EditorIntent.ToggleAnimationMode -> state.copy(
            isAnimationMode = !state.isAnimationMode,
            activeFrameIndex = if (!state.isAnimationMode) {
                AnimationFrames.frameIndexForLayer(state.layers, state.activeLayerId)
            } else {
                state.activeFrameIndex
            },
        )
        is EditorIntent.SetAnimationPlaying -> state.copy(isAnimationPlaying = intent.playing)
        is EditorIntent.SetActiveFrameIndex -> {
            val index = intent.index.coerceAtLeast(0)
            // Unlike ActivateLayer this deliberately leaves activeTool alone: stepping frames with a
            // brush in hand must not put the brush down.
            val activeId = if (intent.followActiveLayer) {
                AnimationFrames.drawableLayerForFrame(state.layers, index) ?: state.activeLayerId
            } else {
                state.activeLayerId
            }
            state.copy(activeFrameIndex = index, activeLayerId = activeId)
        }
        EditorIntent.ToggleOnionSkin -> state.copy(onionSkinEnabled = !state.onionSkinEnabled)
        is EditorIntent.SetOnionSkinPastCount -> state.copy(onionSkinPastCount = intent.count.coerceIn(0, 5))
        is EditorIntent.SetOnionSkinFutureCount -> state.copy(onionSkinFutureCount = intent.count.coerceIn(0, 5))
        is EditorIntent.SetAnimationFrameDurationMs -> state.copy(animationFrameDurationMs = intent.ms.coerceIn(20, 2000))
        is EditorIntent.SetAnimationLoopMode -> state.copy(animationLoopMode = intent.mode)
        // end < start collapses to a single-frame range rather than being rejected — e.g. dragging
        // both handles to the same frame is a legitimate "just this frame" range, not an error.
        is EditorIntent.SetAnimationRange -> state.copy(
            animationRangeStart = intent.start.coerceAtLeast(0),
            animationRangeEnd = intent.end,
        )
        is EditorIntent.SetFrameHoldCount -> state.copy(
            layers = LayerListOps.mapLayer(state.layers, intent.frameId) {
                it.copy(frameHoldCount = intent.count.coerceIn(1, 60))
            },
        )
        is EditorIntent.SetBrushStudioDraft -> state.copy(
            brushStudioDraft = intent.draft?.sanitized(),
            brushStudioEditingId = intent.editingId,
        )
        is EditorIntent.SetStoreBrowseQuery -> state.copy(storeBrowseQuery = intent.query)
        is EditorIntent.SetStoreBrowseResults -> state.copy(storeBrowseResults = intent.results)
        is EditorIntent.SetStoreBrowseLoading -> state.copy(storeBrowseLoading = intent.loading)
        is EditorIntent.SetStoreBrowseError -> state.copy(storeBrowseError = intent.message)
        is EditorIntent.SetStoreUpdatesAvailable -> state.copy(storeUpdatesAvailable = intent.updates)
        is EditorIntent.SetStoreInstalling -> state.copy(
            storeInstallingIds = if (intent.installing) {
                state.storeInstallingIds + intent.id
            } else {
                state.storeInstallingIds - intent.id
            },
        )
        is EditorIntent.SetActiveBrush -> state.copy(activeBrushName = intent.name)
        EditorIntent.ShowColorPicker -> state.copy(showColorPicker = true)
        EditorIntent.DismissColorPicker -> state.copy(showColorPicker = false)
        is EditorIntent.SetActiveColor -> state.copy(activeColor = intent.color)
        is EditorIntent.SetSecondaryColor -> state.copy(secondaryColor = intent.color)
        EditorIntent.SwapBrushColors -> state.copy(
            activeColor = state.secondaryColor,
            secondaryColor = state.activeColor,
        )
        else -> null
    }

    private fun reduceComponents(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        is EditorIntent.MakeComponent ->
            state.copy(layers = ComponentOps.makeComponent(state.layers, intent.layerId, intent.componentId))
        is EditorIntent.PlaceInstance -> state.copy(
            layers = state.layers + intent.instance,
            activeLayerId = intent.instance.id,
        )
        is EditorIntent.DetachInstance ->
            state.copy(layers = ComponentOps.detachInstance(state.layers, intent.instanceId))
        is EditorIntent.ReleaseComponent ->
            state.copy(layers = ComponentOps.releaseComponent(state.layers, intent.componentId))
        EditorIntent.SyncComponents -> state.copy(layers = ComponentOps.syncInstances(state.layers))
        else -> null
    }

    private fun reduceLayoutAndStyles(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        // Layout. Setting either one immediately re-lays the frame out, so the canvas shows the
        // result of the change rather than waiting for the next resize to apply it.
        is EditorIntent.SetLayerConstraints -> state.copy(
            layers = LayerListOps.mapLayer(state.layers, intent.layerId) { it.copy(constraints = intent.constraints) },
        )
        is EditorIntent.SetAutoLayout -> state
            .copy(layers = LayerListOps.mapLayer(state.layers, intent.frameId) { it.copy(autoLayout = intent.layout) })
            .relaidOut(intent.frameId)
        is EditorIntent.RelayoutFrame -> state.relaidOut(intent.frameId)

        // Shared styles. Every branch re-resolves, so a token edit reaches the artwork in the same
        // transition — the artwork stores ids, and resolve() writes the current values into the
        // concrete colour/typography fields the renderers already read.
        is EditorIntent.AddColorStyle -> state.restyled(colorStyles = state.colorStyles + intent.style)
        is EditorIntent.UpdateColorStyle -> state.restyled(
            colorStyles = state.colorStyles.map { if (it.id == intent.style.id) intent.style else it },
        )
        is EditorIntent.DeleteColorStyle -> {
            val (layers, styles) = StyleOps.deleteColorStyle(state.layers, state.colorStyles, intent.styleId)
            state.copy(layers = layers, colorStyles = styles).restyled()
        }
        is EditorIntent.AddTextStyle -> state.restyled(textStyles = state.textStyles + intent.style)
        is EditorIntent.UpdateTextStyle -> state.restyled(
            textStyles = state.textStyles.map { if (it.id == intent.style.id) intent.style else it },
        )
        is EditorIntent.DeleteTextStyle -> {
            val (layers, styles) = StyleOps.deleteTextStyle(state.layers, state.textStyles, intent.styleId)
            state.copy(layers = layers, textStyles = styles).restyled()
        }
        is EditorIntent.SetShapeFillStyle ->
            state.copy(layers = StyleOps.setShapeFillStyle(state.layers, intent.layerId, intent.styleId)).restyled()
        is EditorIntent.SetShapeStrokeStyle ->
            state.copy(layers = StyleOps.setShapeStrokeStyle(state.layers, intent.layerId, intent.styleId)).restyled()
        is EditorIntent.SetLayerTextStyle ->
            state.copy(layers = StyleOps.setTextStyle(state.layers, intent.layerId, intent.styleId)).restyled()

        is EditorIntent.SetPathEditLayer -> state.copy(
            pathEditLayerId = intent.layerId,
            // A node index belongs to the path it indexes; carrying it across would point at a
            // node in a different shape, or none at all.
            selectedNodeIndex = null,
        )
        is EditorIntent.SelectPathNode -> state.copy(selectedNodeIndex = intent.index)
        is EditorIntent.SetPathShape -> state.copy(
            // Instances of an edited main follow through [withInstancesFollowing].
            layers = state.layers.map { layer ->
                if (layer.id == intent.layerId) {
                    val current = layer.shapes
                    val updated = if (current.any { it.kind == intent.shape.kind }) {
                        current.map { if (it.kind == intent.shape.kind) intent.shape else it }
                    } else {
                        current + intent.shape
                    }
                    layer.copy(shapes = updated)
                } else layer
            },
        )
        is EditorIntent.SetLayerShapes -> state.copy(layers = LayerListOps.mapLayer(state.layers, intent.layerId) { it.copy(shapes = intent.shapes) })
        is EditorIntent.RenderTextLayer -> state.copy(layers = LayerListOps.mapLayer(state.layers, intent.layerId) {
            val f = intent.frame
            if (f == null) it.copy(bitmap = intent.bitmap, textParams = intent.params)
            else it.copy(
                bitmap = intent.bitmap, textParams = intent.params,
                frameWidth = f.width, frameHeight = f.height, originX = f.originX, originY = f.originY,
            )
        })
        else -> null
    }

    private fun reduceFrameGeometry(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        is EditorIntent.ResizeFrame -> state.resizedFrame(intent.frameId, intent.width, intent.height)
        is EditorIntent.SetLayerGeometry -> state.copy(
            layers = LayerListOps.mapLayer(state.layers, intent.layerId) {
                it.copy(shapes = intent.shapes, layoutWidth = intent.layoutWidth, layoutHeight = intent.layoutHeight)
            },
        )
        else -> null
    }

    private fun reduceSelection(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        // A polygon too small to enclose anything is a deselect, not a selection that silently
        // clips every subsequent stroke to nothing.
        is EditorIntent.SetSelection -> state.copy(
            selection = intent.selection?.takeIf { it.isUsable || it.surface?.isUsable == true }
        )
        EditorIntent.InvertSelection -> state.copy(
            selection = state.selection?.let { it.copy(inverted = !it.inverted) }
        )
        // Deliberately does not clear the current selection: switching modes says what the *next*
        // drag means, and dropping the region under the user's hands would make the mode picker
        // destructive for anyone who tapped it to check which mode they were in.
        is EditorIntent.SetSelectionShape -> state.copy(selectionShape = intent.shape)
        is EditorIntent.SetSelectionOp -> state.copy(selectionOp = intent.op)
        is EditorIntent.SetMagicWandTolerance -> state.copy(magicWandTolerance = intent.tolerance.coerceIn(0, 255))
        is EditorIntent.SetCloneSource ->
            state.copy(cloneSource = intent.at, cloneSourceView = intent.view.takeIf { intent.at != null })
        is EditorIntent.SetCanvasSize -> state.copy(canvasSize = intent.size)
        // Changing mode drops the handles: they are a grid of a particular size laid over a
        // particular layer, so carrying a distort's four corners into warp's sixteen would be
        // meaningless. The pixels already baked are kept — only the live grid resets.
        is EditorIntent.SetTransformMode -> state.copy(transformMode = intent.mode, warpHandles = emptyList())
        is EditorIntent.SetWarpHandles -> state.copy(warpHandles = intent.handles)
        is EditorIntent.SetSavedSelections -> state.copy(savedSelections = intent.selections)
        // Feather lives on the selection itself, not beside it: it is part of what the region means,
        // so it travels with a moved selection and is recorded into the strokes it clips.
        is EditorIntent.SetSelectionFeather -> state.copy(
            selection = state.selection?.copy(featherPx = intent.featherPx.coerceAtLeast(0f))
        )
        else -> null
    }

    /**
     * Re-runs [frameId]'s auto-layout. The frame's rect is its declared layout size, centred — the
     * document is the frame of last resort, so a frame with no declared size falls back to the
     * document bounds rather than laying out into a zero-sized box.
     */
    private fun EditorUiState.relaidOut(frameId: String): EditorUiState {
        val frame = layers.firstOrNull { it.id == frameId } ?: return this
        val w = if (frame.layoutWidth > 0f) frame.layoutWidth else exportRegion.legacyWidth.toFloat()
        val h = if (frame.layoutHeight > 0f) frame.layoutHeight else exportRegion.legacyHeight.toFloat()
        // The children's own space: the frame's container transform already applies its offset.
        return copy(layers = LayoutOps.applyAutoLayout(layers, frameId, LayoutOps.localFrameRect(w, h)))
    }

    /**
     * Resizes [frameId]'s box to [width] x [height] and brings its children along.
     *
     * Precedence: a frame with auto-layout is re-laid out ([relaidOut]) and its children's
     * constraints are ignored — auto-layout owns placement outright, as in Figma. Otherwise every
     * direct child is run through its constraints by [LayoutOps.applyResize], in the frame's local
     * (centred) space, and nested frames that change size pass it on. A frame with no declared size
     * yet is taken to have been document-sized, the same fallback [relaidOut] uses.
     */
    private fun EditorUiState.resizedFrame(frameId: String, width: Float, height: Float): EditorUiState {
        val frame = layers.firstOrNull { it.id == frameId }
        if (frame == null || width <= 0f || height <= 0f) return this
        val oldW = if (frame.layoutWidth > 0f) frame.layoutWidth else exportRegion.legacyWidth.toFloat()
        val oldH = if (frame.layoutHeight > 0f) frame.layoutHeight else exportRegion.legacyHeight.toFloat()
        val sized = copy(
            layers = LayerListOps.mapLayer(layers, frameId) { it.copy(layoutWidth = width, layoutHeight = height) },
        )
        return if (frame.autoLayout.direction != LayoutDirection.NONE) {
            sized.relaidOut(frameId)
        } else {
            sized.copy(
                layers = LayoutOps.applyResize(
                    sized.layers,
                    frameId,
                    LayoutOps.localFrameRect(oldW, oldH),
                    LayoutOps.localFrameRect(width, height),
                ),
            )
        }
    }

    /**
     * Applies the style registry to the artwork. Called by every style branch so a token edit lands
     * on the layers in the same transition that changed the token — the artwork stores only ids, and
     * this is what turns them back into the concrete values every renderer reads.
     */
    private fun EditorUiState.restyled(
        colorStyles: List<ColorStyle> = this.colorStyles,
        textStyles: List<TextStyle> = this.textStyles,
    ): EditorUiState = copy(
        colorStyles = colorStyles,
        textStyles = textStyles,
        layers = StyleOps.resolve(layers, colorStyles, textStyles),
    )

    private fun EditorUiState.mapActive(transform: (Layer) -> Layer): EditorUiState {
        val id = activeLayerId ?: return this
        return copy(layers = LayerListOps.mapLayer(layers, id, transform))
    }

    /** Photo adjustment layers: their creation, settings, renders and hold-to-compare. */
    private fun reducePhotoLayers(state: EditorUiState, intent: EditorIntent): EditorUiState? = when (intent) {
        is EditorIntent.InsertLayerAbove -> state.copy(
            layers = LayerListOps.insertAbove(state.layers, intent.layer, intent.aboveId),
            activeLayerId = intent.layer.id,
            activeTool = Tool.NONE,
        )
        is EditorIntent.SetLayerAdjustment -> state.copy(
            layers = state.layers.map {
                if (it.id == intent.id && it.adjustment != null) it.copy(adjustment = intent.adjustment) else it
            },
        )
        is EditorIntent.SetAdjustmentRender -> state.copy(
            layers = state.layers.map {
                if (it.id == intent.id && it.adjustment != null) it.copy(bitmap = intent.bitmap) else it
            },
        )
        is EditorIntent.SetPhotoCompare -> state.copy(photoCompare = intent.comparing)
        is EditorIntent.SetDocumentCrop -> state.copy(documentCrop = intent.crop)
        is EditorIntent.SetCropEditing -> state.copy(cropEditing = intent.editing)
        is EditorIntent.SetExportPreview -> state.copy(exportPreview = intent.showing)
        else -> null
    }
}

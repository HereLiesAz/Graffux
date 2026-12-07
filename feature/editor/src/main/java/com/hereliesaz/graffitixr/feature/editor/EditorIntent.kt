package com.hereliesaz.graffitixr.feature.editor

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import com.hereliesaz.graffitixr.common.model.AnimationLoopMode
import com.hereliesaz.graffitixr.common.model.GestureAction
import com.hereliesaz.graffitixr.common.model.GestureSlot
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.LayerProps
import com.hereliesaz.graffitixr.common.model.PoseHud
import com.hereliesaz.graffitixr.common.model.TextLayerParams
import com.hereliesaz.graffitixr.common.model.Tool

/**
 * State-changing user intents for the editor — the "Intent" of MVI. Each is handled by the pure
 * [EditorReducer] to produce the next [com.hereliesaz.graffitixr.common.model.EditorUiState].
 *
 * These cover the state-only transitions. Side effects an intent may also require (history
 * snapshot, persistence, co-op op emission, OpenCV rasterization) are orchestrated by
 * EditorViewModel around the dispatch — they are intentionally not part of the intent or reducer.
 */
internal sealed interface EditorIntent {
    // ── Active-layer visual properties ────────────────────────────────────────
    data class SetOpacity(val value: Float) : EditorIntent
    data class SetBrightness(val value: Float) : EditorIntent
    data class SetContrast(val value: Float) : EditorIntent
    data class SetSaturation(val value: Float) : EditorIntent
    data class SetColorBalanceR(val value: Float) : EditorIntent
    data class SetColorBalanceG(val value: Float) : EditorIntent
    data class SetColorBalanceB(val value: Float) : EditorIntent
    data class SetScale(val value: Float) : EditorIntent
    /** Pan is incremental: [delta] is ADDED to the active layer's current offset. */
    data class AddOffset(val delta: Offset) : EditorIntent
    data class SetRotationX(val value: Float) : EditorIntent
    data class SetRotationY(val value: Float) : EditorIntent
    data class SetRotationZ(val value: Float) : EditorIntent
    data class SetLayerTransform(val scale: Float, val offset: Offset, val rx: Float, val ry: Float, val rz: Float) : EditorIntent
    data object ToggleInvert : EditorIntent
    data object ToggleImageLock : EditorIntent
    /** Toggles Procreate-style Alpha Lock on layer [id] (paint only lands on existing alpha). */
    data class ToggleAlphaLock(val id: String) : EditorIntent
    data object CycleRotationAxis : EditorIntent
    /** Toggles layer [id]'s 3D-specific controls (X/Y rotation, double-tap axis cycling). */

    // ── Layer list ────────────────────────────────────────────────────────────
    data class ReorderLayers(val order: List<String>) : EditorIntent
    data class RenameLayer(val id: String, val name: String) : EditorIntent
    data class ToggleVisibility(val id: String) : EditorIntent
    data class ActivateLayer(val id: String) : EditorIntent

    /** Adds [id] to the layer selection, or takes it out if it is in; the layer touched last becomes active. */
    data class ToggleLayerSelect(val id: String) : EditorIntent

    /** Selects every layer from [fromId] to [toId] in stack order, inclusive; [toId] becomes active. */
    data class SelectLayerRange(val fromId: String, val toId: String) : EditorIntent

    /** Replaces the layer selection with [ids] (those in the stack) and makes [activeId] active; it joins the set. */
    data class SetLayerSelection(val ids: Set<String>, val activeId: String) : EditorIntent

    /** The Move and Transform frame chip: world axes ([world]) or the selection's own plane's. */
    data class SetMoveFrameWorld(val world: Boolean) : EditorIntent

    /** Transform's multi-layer scale chip: each layer about its own centre, or about the shared pivot. */
    data class SetScaleEachInPlace(val eachInPlace: Boolean) : EditorIntent

    /** The live Move or Transform drag readout; null clears it. */
    data class SetPoseHud(val hud: PoseHud?) : EditorIntent

    /** Back to single selection: only the active layer. */
    data object ClearLayerSelection : EditorIntent

    /** Appends [layer], makes it active, and clears the tool. [resetActivePanel] mirrors the
     *  two call patterns: adds dismiss the panel, duplicate leaves it as-is. [activeToolOverride]
     *  keeps that tool active instead of clearing it — used when the layer exists only because a
     *  tool needed a canvas to paint on (see EditorViewModel.setActiveTool), so picking a brush on
     *  an empty project activates it immediately instead of snapping back to none. */
    data class AddLayer(val layer: Layer, val resetActivePanel: Boolean = true, val activeToolOverride: Tool? = null) : EditorIntent
    /** Removes [id]; if it was active, activates the first remaining layer. Clears the tool. */
    data class RemoveLayer(val id: String) : EditorIntent

    // ── Photo adjustment layers ──
    /** Adds [layer] directly above [aboveId] (in that layer's parent), active; at the top when null. */
    data class InsertLayerAbove(val layer: Layer, val aboveId: String?) : EditorIntent
    /** Replaces layer [id]'s adjustment settings (a slider, a reset, a curve). */
    data class SetLayerAdjustment(
        val id: String,
        val adjustment: com.hereliesaz.graffitixr.common.photo.PhotoAdjustment,
    ) : EditorIntent
    /** A fresh render of adjustment layer [id] (the layers below it, adjusted). */
    data class SetAdjustmentRender(val id: String, val bitmap: Bitmap) : EditorIntent
    /** The document's crop and geometry (the Crop tab). */
    data class SetDocumentCrop(val crop: com.hereliesaz.graffitixr.common.photo.DocumentCrop) : EditorIntent
    /** The Crop tab opened or closed: the canvas shows the whole photo under the crop frame while open. */
    data class SetCropEditing(val editing: Boolean) : EditorIntent
    /** The export-frame preview opened or closed (a 3D project's export, before it runs). */
    data class SetExportPreview(val showing: Boolean) : EditorIntent
    /** Hold-to-compare: hide every adjustment layer while true. */
    data class SetPhotoCompare(val comparing: Boolean) : EditorIntent
    /** Replaces the whole layer set (e.g. flatten) with [layers], activating [activeId]. */
    data class ReplaceLayers(val layers: List<Layer>, val activeId: String?) : EditorIntent
    /**
     * A design edit (frames, the properties panel) that rewrote [layers]: unlike [ReplaceLayers] it
     * keeps the tool in hand, so the Frame tool stays armed across edits.
     */
    data class SetDesignLayers(val layers: List<Layer>, val activeId: String?) : EditorIntent
    /** A peer moved [layerId] under [parentId] (null: the top level). */
    data class SetLayerParent(val layerId: String, val parentId: String?) : EditorIntent

    // ── Tool / panel / gesture ────────────────────────────────────────────────
    data class SetActiveTool(val tool: Tool) : EditorIntent
    data object ToggleAdjustPanel : EditorIntent
    data object ToggleTransformPanel : EditorIntent
    data object DismissPanel : EditorIntent
    data class SetGestureInProgress(val inProgress: Boolean) : EditorIntent

    // ── Effect-result / transient flags (dispatched by the VM around async work) ───
    /**
     * One long operation starting ([loading] true, with what it is doing and whether it can be
     * cancelled) or ending. Counted, so the first of two overlapping jobs to finish no longer
     * takes the spinner down while the other still runs.
     */
    data class SetLoading(
        val loading: Boolean,
        val label: String? = null,
        val cancellable: Boolean = false,
    ) : EditorIntent
    data class SetBackgroundBitmap(val bitmap: Bitmap?) : EditorIntent

    // ── Settings / tool / brush / color ───────────────────────────────────────
    data class SetCanvasBackground(val color: Color) : EditorIntent
    /** Sets the export region, the only bounded size in a project (spec/infinite-workspace.md). */
    data class SetExportRegion(val region: com.hereliesaz.graffitixr.common.model.ExportRegion) : EditorIntent
    /** Replaces the drawing guides (a project opened); read through `GuideOps.sanitized`. */
    data class SetDrawingGuides(val guides: List<com.hereliesaz.graffitixr.common.guides.DrawingGuide>) : EditorIntent
    /** Adds a drawing guide (ignored at the cap or for a repeated id) and selects it. */
    data class AddDrawingGuide(val guide: com.hereliesaz.graffitixr.common.guides.DrawingGuide) : EditorIntent
    /** Replaces the drawing guide with the same id (a handle drag, a move). */
    data class UpdateDrawingGuide(val guide: com.hereliesaz.graffitixr.common.guides.DrawingGuide) : EditorIntent
    data class RemoveDrawingGuide(val id: String) : EditorIntent
    data class ToggleDrawingGuideVisible(val id: String) : EditorIntent
    /** Opens (a state) or closes (null) the curve-copy session. */
    data class SetCurveCopy(val state: com.hereliesaz.graffitixr.common.model.CurveCopyState?) : EditorIntent
    /** Opens or closes the revolve sketch. */
    data class SetRevolveOpen(val open: Boolean) : EditorIntent
    /** Sets the paint bucket's gradient angle in degrees, or null for a flat fill. */
    data class SetFillGradient(val angleDeg: Float?) : EditorIntent

    /** Sets the symmetry (mode, radial count, centre in world space). */
    data class SetSymmetry(val symmetry: com.hereliesaz.graffitixr.common.guides.SymmetrySettings) : EditorIntent
    /** Strokes are pulled onto the guides, or not. */
    data class SetGuideSnap(val on: Boolean) : EditorIntent
    /** Opens or shuts the Guides panel; shutting it also deselects the guide. */
    data class SetGuidePanelOpen(val open: Boolean) : EditorIntent

    /** The focal-length panel opens or shuts. */
    data class SetFocalPanelOpen(val open: Boolean) : EditorIntent

    /** The scene camera's lens, in millimetres (clamped to the range offered). */
    data class SetFocalMm(val mm: Float) : EditorIntent
    data class SelectDrawingGuide(val id: String?) : EditorIntent
    /** The project's canvas surface, by [com.hereliesaz.graffitixr.common.azphalt.SubstratePreset.id]. */
    data class SetCanvasSubstrate(val substrateId: String) : EditorIntent
    /** Sets the infinite-canvas camera (pan offset + zoom). */
    data class SetViewport(val offset: Offset, val zoom: Float, val rotation: Float = 0f) : EditorIntent
    /** Sets the active snap guide lines (world-space) shown while dragging; empty clears them. */
    data class SetSnapGuides(val x: List<Float>, val y: List<Float>) : EditorIntent
    /** Mirrors the persisted Settings "Right-handed" toggle into live UiState — see EditorViewModel's
     *  init collector. */
    data class SetHandedness(val value: Boolean) : EditorIntent
    /** Sets what the Shape tool draws (mirrors the persisted `shape_tool_mode` preference). */
    data class SetShapeToolMode(val mode: com.hereliesaz.graffitixr.common.model.ShapeToolMode) : EditorIntent
    /** Mirrors the persisted Settings "Imperial units" toggle into live UiState. */
    data class SetImperialUnits(val value: Boolean) : EditorIntent
    /** Mirrors the persisted Settings "Brush size locked to screen" toggle into live UiState. */
    data class SetBrushSizeFixedOnScreen(val value: Boolean) : EditorIntent
    /** Mirrors the persisted Settings "Clean up surface outlines" toggle into live UiState. */
    data class SetSurfaceOutlineAssist(val value: Boolean) : EditorIntent
    /** Mirrors the persisted per-gesture action mapping into live UiState. */
    data class SetGestureMapping(val mapping: Map<GestureSlot, GestureAction>) : EditorIntent
    data object FeedbackShown : EditorIntent
    data class SetBrushSize(val value: Float) : EditorIntent
    /** Puts a project's stored session back: tool, brush size and canvas view (stage 3 of the chrome restructure). */
    data class RestoreSession(
        val tool: com.hereliesaz.graffitixr.common.model.Tool,
        val brushSize: Float,
        val zoom: Float,
        val offset: Offset,
        val rotation: Float,
    ) : EditorIntent
    data class SetBrushFeathering(val value: Float) : EditorIntent
    data class SetBrushOpacity(val value: Float) : EditorIntent
    data class SetBrushFlow(val value: Float) : EditorIntent
    data class SetStabilizerLevel(val level: Int) : EditorIntent
    data class SetStabilizerAlgorithm(val algorithm: com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm) : EditorIntent
    /** Ceiling on rendered touch samples per second while drawing; 0 is unthrottled. */
    data class SetInputSampleRateHz(val hz: Int) : EditorIntent
    /** Fraction of screen resolution new layers allocate at. */
    data class SetCanvasRenderScale(val scale: Float) : EditorIntent
    data object ToggleWrapAroundMode : EditorIntent
    /** Flips time-lapse recording on/off; the actual GIF encoder lives in EditorViewModel. */
    data object ToggleTimeLapseRecording : EditorIntent
    /** Enters/exits Animation Assist — see AnimationFrames for how frames map onto layers. */
    data object ToggleAnimationMode : EditorIntent
    data class SetAnimationPlaying(val playing: Boolean) : EditorIntent
    /**
     * Moves the animation frame cursor. [followActiveLayer] also points the active layer at that
     * frame so the next stroke lands on the frame being looked at — playback passes false, since
     * retargeting the active layer dozens of times a second would clobber the user's selection.
     */
    data class SetActiveFrameIndex(val index: Int, val followActiveLayer: Boolean = false) : EditorIntent
    data object ToggleOnionSkin : EditorIntent
    data class SetOnionSkinPastCount(val count: Int) : EditorIntent
    data class SetOnionSkinFutureCount(val count: Int) : EditorIntent
    data class SetAnimationFrameDurationMs(val ms: Int) : EditorIntent
    data class SetAnimationLoopMode(val mode: AnimationLoopMode) : EditorIntent
    /** Krita's playback range: Play and export cycle [start, end] rather than every frame. */
    data class SetAnimationRange(val start: Int, val end: Int) : EditorIntent
    /** Krita's hold frame: how many ticks the frame rooted at [frameId] stays before advancing. */
    data class SetFrameHoldCount(val frameId: String, val count: Int) : EditorIntent
    /**
     * Opens Brush Studio on [draft] (null closes it). [editingId] is the saved-brush id being
     * edited, or null for a brand-new brush.
     */
    data class SetBrushStudioDraft(
        val draft: com.hereliesaz.graffitixr.common.azphalt.AzphaltBrush?,
        val editingId: String? = null,
    ) : EditorIntent

    // ── In-app azphalt store browse (spec/repository-api.md) ─────────────────────────────────
    data class SetStoreBrowseQuery(val query: String) : EditorIntent
    data class SetStoreBrowseResults(
        val results: List<com.hereliesaz.graffitixr.common.azphalt.PackageSummary>,
    ) : EditorIntent
    data class SetStoreBrowseLoading(val loading: Boolean) : EditorIntent
    data class SetStoreBrowseError(val message: String?) : EditorIntent
    data class SetStoreUpdatesAvailable(val updates: Map<String, String>) : EditorIntent
    data class SetStoreInstalling(val id: String, val installing: Boolean) : EditorIntent
    /** Promotes a layer to a main component (Figma's "create component"). */
    data class MakeComponent(val layerId: String, val componentId: String) : EditorIntent
    /** Adds a new instance layer of a component to the top of the stack. */
    data class PlaceInstance(val instance: Layer) : EditorIntent
    /** Breaks an instance's link to its main, keeping the content it currently shows. */
    data class DetachInstance(val instanceId: String) : EditorIntent
    /** Removes a component definition, detaching its instances so none are left dangling. */
    data class ReleaseComponent(val componentId: String) : EditorIntent
    /**
     * Re-propagates every main component's content onto its instances. Fired after edits that could
     * have touched a main — running it unconditionally is cheaper and safer than trying to work out
     * which edits qualify, and it's idempotent.
     */
    data object SyncComponents : EditorIntent
    // ── Layout (constraints + auto-layout) ───────────────────────────────────────────────────
    data class SetLayerConstraints(
        val layerId: String,
        val constraints: com.hereliesaz.graffitixr.common.model.Constraints,
    ) : EditorIntent
    data class SetAutoLayout(
        val frameId: String,
        val layout: com.hereliesaz.graffitixr.common.model.AutoLayout,
    ) : EditorIntent
    /** Re-runs a frame's auto-layout over its children. */
    data class RelayoutFrame(val frameId: String) : EditorIntent
    /**
     * The one way a frame's box changes size: sets its layout size to [width] x [height] and, in the
     * same transition, moves/resizes every child — auto-layout if the frame has one, otherwise each
     * child's constraints (see LayoutOps.applyResize). One transition, so one undo step.
     */
    data class ResizeFrame(val frameId: String, val width: Float, val height: Float) : EditorIntent
    /** A peer's layer geometry (shape sizes and layout size) — the co-op counterpart of ResizeFrame. */
    data class SetLayerGeometry(
        val layerId: String,
        val shapes: List<com.hereliesaz.graffitixr.common.model.VectorShape>,
        val layoutWidth: Float,
        val layoutHeight: Float,
    ) : EditorIntent

    // ── Shared styles ────────────────────────────────────────────────────────────────────────
    data class AddColorStyle(val style: com.hereliesaz.graffitixr.common.model.ColorStyle) : EditorIntent
    data class UpdateColorStyle(val style: com.hereliesaz.graffitixr.common.model.ColorStyle) : EditorIntent
    data class DeleteColorStyle(val styleId: String) : EditorIntent
    data class AddTextStyle(val style: com.hereliesaz.graffitixr.common.model.TextStyle) : EditorIntent
    data class UpdateTextStyle(val style: com.hereliesaz.graffitixr.common.model.TextStyle) : EditorIntent
    data class DeleteTextStyle(val styleId: String) : EditorIntent
    /** Links (or with null, unlinks) a layer's shape fill / stroke / text to a token. */
    data class SetShapeFillStyle(val layerId: String, val styleId: String?) : EditorIntent
    data class SetShapeStrokeStyle(val layerId: String, val styleId: String?) : EditorIntent
    data class SetLayerTextStyle(val layerId: String, val styleId: String?) : EditorIntent

    /** Enters node-edit mode on a PATH layer, or leaves it with null. */
    data class SetPathEditLayer(val layerId: String?) : EditorIntent
    data class SelectPathNode(val index: Int?) : EditorIntent
    /** Replaces the edited layer's single path shape — the result of any node operation. */
    data class SetPathShape(val layerId: String, val shape: com.hereliesaz.graffitixr.common.model.VectorShape) : EditorIntent
    /** Opens the radial QuickMenu at a screen point, or closes it with null. */
    data class SetQuickMenu(val at: Offset?) : EditorIntent
    /** Replaces the selection, or clears it with null (deselect). */
    data class SetSelection(val selection: com.hereliesaz.graffitixr.common.model.Selection?) : EditorIntent
    /** Picks how the next selection drag is read: freehand, rectangle or ellipse. */
    data class SetSelectionShape(val shape: com.hereliesaz.graffitixr.common.model.SelectionShape) : EditorIntent
    /** Picks what the next selection drag does to the current selection: replace, add or remove. */
    data class SetSelectionOp(val op: com.hereliesaz.graffitixr.common.model.SelectionOp) : EditorIntent
    /** Per-channel colour distance the Automatic selection treats as the same colour, 0..255. */
    data class SetMagicWandTolerance(val tolerance: Int) : EditorIntent
    /** Softens the current selection's edge by a radius in screen px; 0 is a hard edge. */
    data class SetSelectionFeather(val featherPx: Float) : EditorIntent
    /** Aims the Clone tool at a screen point, or unaims it with null. */
    data class SetCloneSource(
        val at: Offset?,
        val view: com.hereliesaz.graffitixr.common.scene.SurfaceView? = null,
    ) : EditorIntent
    /** The editor canvas's measured size. */
    data class SetCanvasSize(val size: IntSize) : EditorIntent
    /** Picks the Transform panel's mode: freeform, distort or warp. */
    data class SetTransformMode(
        val mode: com.hereliesaz.graffitixr.common.model.TransformMode,
    ) : EditorIntent
    /** Replaces the live warp handle grid (screen space). */
    data class SetWarpHandles(val handles: List<Offset>) : EditorIntent
    /** Records whether the selection clipboard holds anything. */
    data class SetHasClipboard(val has: Boolean) : EditorIntent
    /** Replaces the list of saved (named) selections. */
    data class SetSavedSelections(
        val selections: List<com.hereliesaz.graffitixr.common.model.SavedSelection>,
    ) : EditorIntent
    /** Flips the active selection inside-out; a no-op when nothing is selected. */
    data object InvertSelection : EditorIntent
    /** Selects an azphalt stamp brush by name, or clears back to the built-in round brush (null). */
    data class SetActiveBrush(val name: String?) : EditorIntent
    data object ShowColorPicker : EditorIntent
    data object DismissColorPicker : EditorIntent
    /** Sets the active foreground brush color. */
    data class SetActiveColor(val color: Color) : EditorIntent
    /** Sets the background/secondary brush color used by gradient Source/Mix brushes. */
    data class SetSecondaryColor(val color: Color) : EditorIntent
    data object SwapBrushColors : EditorIntent
    /** Sets the active layer's compositing / blend mode (from the blend-mode picker). */
    data class SetBlendMode(val mode: com.hereliesaz.graffitixr.common.model.BlendMode) : EditorIntent
    /** Replaces the vector shapes on [layerId] (recolour, resize, edit). */
    data class SetLayerShapes(val layerId: String, val shapes: List<com.hereliesaz.graffitixr.common.model.VectorShape>) : EditorIntent
    /** Applies a freshly-rasterized text bitmap and its params to [layerId]. */
    data class RenderTextLayer(
        val layerId: String,
        val bitmap: Bitmap,
        val params: TextLayerParams,
        /** Where the tight bitmap sits in the layer's frame (TextMetrics.frameFor); null keeps the layer's frame. */
        val frame: com.hereliesaz.graffitixr.common.model.LayerFrame? = null,
    ) : EditorIntent

    // ── Spectator / remote-op application (by id; no active-layer side effects) ────
    data class AppendLayer(val layer: Layer) : EditorIntent
    data class RemoveLayerById(val id: String) : EditorIntent
    data class SetLayerTransformById(
        val id: String,
        val scale: Float,
        val offset: Offset,
        val rx: Float,
        val ry: Float,
        val rz: Float,
        /** The plane's depth; null leaves it as it is. */
        val positionZ: Float? = null,
        /** The plane's per-axis scale; null leaves it as it is. */
        val scaleX: Float? = null,
        val scaleY: Float? = null,
    ) : EditorIntent
    data class SetLayerProps(val id: String, val props: LayerProps) : EditorIntent

    /** Groups [aId] and [bId] under a new group layer — see LayerListOps.group. */
    data class GroupLayers(val aId: String, val bId: String, val newGroupId: String, val groupName: String) : EditorIntent
    /** Dissolves group [groupId], reparenting its children up one level — see LayerListOps.ungroup. */
    data class UngroupLayer(val groupId: String) : EditorIntent
    /** Flips a layer's "clip to layer below" flag (Procreate's Clipping Mask). */
    data class ToggleClipToLayerBelow(val id: String) : EditorIntent
    /** Flips a top-level layer's [Layer.isPinnedAcrossFrames] — see that field's doc comment. */
    data class TogglePinnedAcrossFrames(val id: String) : EditorIntent

    // ── Panels / gestures / layer set / project lifecycle ─────────────────────
    data object ToggleColorPanel : EditorIntent
    /** Opens/closes the installed-extensions panel (run a code extension's filter/tool). */
    data object ToggleExtensionsPanel : EditorIntent
    /** A transform gesture begins: flags it and dismisses any open panel. */
    data object BeginGesture : EditorIntent
    /** Replaces just the layer list, leaving active id / tool untouched (undo restore, reload). */
    data class SetLayers(val layers: List<Layer>) : EditorIntent
    /** Copies a source layer's aesthetic modifications (incl. warp mesh) onto [id]. */
    data class PasteLayerModifications(val id: String, val source: Layer) : EditorIntent
    data class LoadedProject(
        val projectId: String,
        val layers: List<Layer>,
        val colorStyles: List<com.hereliesaz.graffitixr.common.model.ColorStyle> = emptyList(),
        val textStyles: List<com.hereliesaz.graffitixr.common.model.TextStyle> = emptyList(),
    ) : EditorIntent
    data object ClearProject : EditorIntent
}

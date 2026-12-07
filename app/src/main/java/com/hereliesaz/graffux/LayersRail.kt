@file:Suppress("MagicNumber", "MaxLineLength", "LongParameterList", "CyclomaticComplexMethod", "MatchingDeclarationName", "FunctionNaming", "LongMethod", "TooManyFunctions")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.ui.res.stringResource
import com.hereliesaz.graffitixr.common.model.isContainer
import com.hereliesaz.graffitixr.common.model.isFrame
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.hereliesaz.graffitixr.design.components.surfaceTrigger
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.isActive
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.is3DIn
import com.hereliesaz.graffitixr.design.GraffuxIcons
import com.hereliesaz.graffitixr.design.RailIcons
import com.hereliesaz.graffitixr.design.theme.Ash
import com.hereliesaz.graffitixr.design.theme.Ink
import com.hereliesaz.graffitixr.design.theme.White
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.Dp
import kotlin.math.abs

/** What the layers rail asks of the screen around it. */
internal class LayersRailCallbacks(
    val onActivate: (String) -> Unit,
    /** A layer's menu: long-press, or a second tap on the active layer. */
    val onOpenMenu: (String) -> Unit,
    /** A group row or the rail's own header expanding or collapsing, by rail id. */
    val onExpand: (String, Boolean) -> Unit,
    /**
     * A drag-reorder: the dragged item's siblings in their new order, top-first and
     * [layerRailId]-prefixed, with the parent they share (null at the top level) — exactly what
     * `EditorViewModel.onLayerRailRelocated` takes.
     */
    val onRelocate: (List<String>, String?) -> Unit,
    val onAdd: () -> Unit,
    /** A layer dragged onto the trash at the bottom of the rail: delete it (undoable). */
    val onDelete: (String) -> Unit = {},
    /** Selecting: a tapped layer joins the selection, or leaves it (`ToggleLayerSelect`). */
    val onToggleSelect: (String) -> Unit = {},
    /** Selecting with the range switch on: every layer from the first selected to this one (`SelectLayerRange`). */
    val onSelectRange: (String, String) -> Unit = { _, _ -> },
    /** Leaving select mode: back to the active layer alone (`ClearLayerSelection`). */
    val onClearSelection: () -> Unit = {},
    /** Duplicate the selected layers: one copy, or a group of copies below the bottom-most source. */
    val onDuplicateSelected: () -> Unit = {},
)

/** Whether a drag released at [finger] (window px) lands on the trash at [trash] (window px). */
internal fun droppedOnTrash(finger: Offset, trash: Rect?): Boolean =
    trash != null && !trash.isEmpty && trash.inflate(TRASH_SLOP_PX).contains(finger)

/**
 * The trash at the bottom of the layers rail that a dragged layer is dropped on; lit while the
 * finger is over it. Reports where it sits (window px) so the drop is hit-tested in the same space
 * as the finger.
 */
@Suppress("FunctionNaming")
@Composable
private fun LayerTrash(hot: Boolean, onPlaced: (Rect) -> Unit) {
    val trashDescription = stringResource(R.string.layers_trash_description)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(rememberRailTouch())
            .onGloballyPositioned { onPlaced(it.boundsInWindow()) }
            .padding(TrashInset)
            .clip(CircleShape)
            .background(if (hot) RailInk else TrashFill)
            .border(Gx.Strokes.hair, if (hot) RailInk else RailBorder, CircleShape)
            .semantics { contentDescription = trashDescription }
            .testTag("rail.layer.trash"),
    ) {
        Icon(
            painterResource(GraffuxIcons.LayerDelete),
            contentDescription = null,
            tint = if (hot) TrashFill else RailInk,
            modifier = Modifier.size(Gx.Icon.Medium),
        )
    }
}

/**
 * Whether the group with rail id [railId] is open: expanded unless the user collapsed it. Nothing
 * recorded means open, so a new group and a group in a project that never toggled it show their
 * layers; only an explicit `false` (a collapse the user made) stays closed.
 */
internal fun groupExpanded(expansion: Map<String, Boolean>, railId: String): Boolean = expansion[railId] != false

/**
 * The rows the layers rail shows: [layerRailRows]'s depth-first, top-first order, with every row
 * under a collapsed group left out (groups are open by default, see [groupExpanded]).
 */
internal fun visibleLayerRows(layers: List<Layer>, expansion: Map<String, Boolean>): List<LayerRailRow> {
    val byId = layers.associateBy { it.id }
    fun shown(layer: Layer): Boolean {
        var parent = layer.parentId?.let(byId::get)
        val seen = HashSet<String>()
        while (parent != null && seen.add(parent.id)) {
            if (!groupExpanded(expansion, layerRailId(parent.id))) return false
            parent = parent.parentId?.let(byId::get)
        }
        return true
    }
    return layerRailRows(layers).filter { shown(it.layer) }
}

/** What a finished layer-tile drag does. */
internal enum class RailDragOutcome { NOTHING, DELETE, RELOCATE, MENU }

/**
 * What a layer-tile drag does when it ends. A drag the system cancelled ([completed] false: an interrupting
 * gesture, a lost pointer) does nothing: it must not delete over the trash or reorder where it happened to stop.
 */
internal fun railDragOutcome(completed: Boolean, trashed: Boolean, moved: Boolean): RailDragOutcome = when {
    !completed -> RailDragOutcome.NOTHING
    trashed -> RailDragOutcome.DELETE
    moved -> RailDragOutcome.RELOCATE
    else -> RailDragOutcome.MENU
}

/**
 * A tile's centre in root px from its unclipped [top] and [height]. `boundsInRoot()` clips to the scroll viewport,
 * so a row scrolled out of sight reported a centre of 0 and a drop mis-ordered against it.
 */
internal fun railCenterY(top: Float, height: Int): Float = top + height / 2f

/**
 * Where [movedId] lands among its siblings when dropped with its centre at [dropCenterY]: the
 * siblings' new order, top-first. [centers] holds each sibling's on-screen centre; a sibling with
 * no recorded centre keeps its place relative to the others.
 */
internal fun droppedSiblingOrder(
    siblingsTopFirst: List<String>,
    movedId: String,
    dropCenterY: Float,
    centers: Map<String, Float>,
): List<String> {
    val others = siblingsTopFirst.filter { it != movedId }
    val index = others.count { (centers[it] ?: Float.NEGATIVE_INFINITY) < dropCenterY }
    return others.toMutableList().apply { add(index, movedId) }
}

/**
 * [siblingsTopFirst] with [movedId] moved one place up ([delta] -1, towards the top of the stack)
 * or down (+1); unchanged at either end. The menu's and TalkBack's Move up / Move down.
 */
internal fun steppedSiblingOrder(siblingsTopFirst: List<String>, movedId: String, delta: Int): List<String> {
    val from = siblingsTopFirst.indexOf(movedId)
    val to = from + delta
    if (from < 0 || to !in siblingsTopFirst.indices) return siblingsTopFirst
    return siblingsTopFirst.toMutableList().apply { add(to, removeAt(from)) }
}

/**
 * How far to scroll the rail this frame while a layer is dragged with the finger at [fingerY]
 * (window px) over a rail spanning [top]..[bottom]: negative near the top edge, positive near the
 * bottom, zero elsewhere, faster the closer to the edge. [edge] is the hot band's height.
 */
internal fun railAutoscrollStep(fingerY: Float, top: Float, bottom: Float, edge: Float, maxStep: Float): Float = when {
    bottom <= top || edge <= 0f -> 0f
    fingerY < top + edge -> -maxStep * ((top + edge - fingerY) / edge).coerceIn(0f, 1f)
    fingerY > bottom - edge -> maxStep * ((fingerY - (bottom - edge)) / edge).coerceIn(0f, 1f)
    else -> 0f
}

/**
 * A layer tile's outline (spec/3d-space.md, "2D and 3D layers"): the active 2D layer wears the
 * rail's selected-tool [accent], the active 3D layer the X-axis cyan, any other 3D layer white, and
 * any other 2D layer none. A secondary (linked or multi-selected) tile takes the selection ring width in ink (`Gx.Mark.Selection`). Null: no outline.
 */
internal fun layerOutline(is3D: Boolean, light: RailLight, accent: Color): Pair<Dp, Color>? = when {
    light.active -> Gx.Space.s2 to (if (is3D) Ink else accent)
    light.secondary -> Gx.Mark.Selection.width to Ink
    is3D -> Gx.Strokes.hair to White
    else -> null
}

/** The TalkBack label of a layer's thumbnail: its name, then every state the thumbnail draws. */
internal fun layerThumbLabel(layer: Layer, masked: Boolean, expanded: Boolean, is3D: Boolean = false): String =
    layer.name + (if (layer.adjustment != null) " adjustment layer" else "") +
        (if (is3D) ", 3D" else "") +
        (if (masked) ", masked" else "") +
        (if (layer.alphaLock) ", alpha locked" else "") +
        (if (layer.isVisible) "" else ", hidden") + (if (layer.isContainer && expanded) ", open" else "")

/** Places the dragged layer's ghost at a window position, above every clip. */
private data class GhostPosition(val x: Int, val y: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(x, y)
}

/**
 * The right layers rail (left, for the left-handed), as the mockup draws it: + new layer, then the
 * layers top-first — each its own thumbnail, the active one ringed, a hidden one dimmed and badged,
 * a locked one badged. Tap selects; a second tap or a long-press opens the layer's menu (Delete is
 * there); long-press and drag reorders a layer among its siblings (a group carries its children),
 * and dropping it on the trash at the bottom of the rail deletes it (undoable).
 * The whole rail is hidden from View… → Layers panel.
 */
@Suppress("FunctionNaming", "LongMethod")
@Composable
internal fun LayersRail(
    layers: List<Layer>,
    activeLayerId: String?,
    secondary: Set<String>,
    expansion: Map<String, Boolean>,
    callbacks: LayersRailCallbacks,
    modifier: Modifier = Modifier,
    /** The layers selected together, first selected first (`effectiveSelectedLayerIds`). */
    selectedIds: Set<String> = emptySet(),
    /** Masked adjustment layers' mask thumbnails (ALPHA_8), for their badge. */
    maskThumbs: Map<String, android.graphics.Bitmap> = emptyMap(),
    /** Separate history pill below the scrollable layers pill, with the same undo/redo actions. */
    historyActions: ToolRailActions? = null,
    undoCount: Int = 0,
    redoCount: Int = 0,
) {
    val railStrings = com.hereliesaz.graffitixr.design.theme.rememberRailStrings()
    val centers = remember { HashMap<String, Float>() }
    // Built once per layer list: is3DIn would otherwise index the document again for every tile.
    val layersById = remember(layers) { layers.associateBy { it.id } }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragDy by remember { mutableFloatStateOf(0f) }
    var dragDx by remember { mutableFloatStateOf(0f) }
    var overTrash by remember { mutableStateOf(false) }
    // Select mode: a tap toggles a layer (or, with the range switch on, selects a run) instead of opening a menu.
    var selecting by remember { mutableStateOf(false) }
    var rangeArmed by remember { mutableStateOf(false) }
    val latestSelected by rememberUpdatedState(selectedIds)
    val lit = railSelectedClassifiers(secondary, selectedIds, selecting)
    val trashRect = remember { arrayOfNulls<Rect>(1) }
    val windowOrigins = remember { HashMap<String, Offset>() }
    val scroll = rememberScrollState()
    var railTop by remember { mutableFloatStateOf(0f) }
    var railBottom by remember { mutableFloatStateOf(0f) }
    var fingerY by remember { mutableFloatStateOf(Float.NaN) }
    val density = LocalDensity.current
    // Autoscroll while a layer is carried to the rail's top or bottom edge, so a reorder can reach
    // rows scrolled out of view. Row centres are re-recorded after each scroll (onGloballyPositioned),
    // so the drop still lands where the finger is.
    LaunchedEffect(dragging) {
        if (dragging == null) return@LaunchedEffect
        val edge = with(density) { AutoscrollEdge.toPx() }
        val maxStep = with(density) { AutoscrollMaxStep.toPx() }
        fun step() = if (fingerY.isNaN()) 0f else railAutoscrollStep(fingerY, railTop, railBottom, edge, maxStep)
        // Idle unless the finger is in an edge band; then scroll a step a frame until it leaves,
        // or the rail can scroll no further.
        snapshotFlow { step() != 0f }.collectLatest { inEdge ->
            while (inEdge && isActive) {
                val s = step()
                if (s == 0f || scroll.scrollBy(s) == 0f) break
                withFrameNanos { }
            }
        }
    }
    if (dragging != null) {
        // The carried layer, drawn above the rail's clip so it stays under the finger all the way
        // to the trash at the rail's foot (the copy in the rail stays behind, dimmed, as the placeholder).
        val carried = layers.firstOrNull { layerRailId(it.id) == dragging }
        val origin = windowOrigins[dragging] ?: Offset.Zero
        if (carried != null) {
            Popup(
                popupPositionProvider = GhostPosition((origin.x + dragDx).toInt(), (origin.y + dragDy).toInt()),
                properties = PopupProperties(focusable = false, clippingEnabled = false),
            ) {
                // Decorative: the real row (dimmed in the rail) keeps the semantics.
                Box(Modifier.alpha(GHOST_ALPHA).clearAndSetSemantics { }) {
                    LayerThumb(
                        layer = carried,
                        light = RailLight(active = carried.id == activeLayerId),
                        nested = false,
                        expanded = false,
                        is3D = carried.is3DIn(layersById),
                    )
                }
            }
        }
    }
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RailEdgeGap),
    ) {
    RailPill(
        Modifier.weight(1f, fill = false)
            .testTag("rail.layers")
            .onGloballyPositioned {
                val b = it.boundsInWindow()
                railTop = b.top
                railBottom = b.bottom
            },
        scrollState = scroll,
    ) {
        RailButton(label = "Add Layer", testTag = "rail.layer.add", onClick = callbacks.onAdd) {
            RailGlyph(RailIcons.Plus)
        }
        val selectLabel = if (selecting) {
            stringResource(R.string.layers_selected_count, selectedIds.size)
        } else {
            stringResource(R.string.layers_select)
        }
        RailButton(
            label = selectLabel,
            light = RailLight(active = selecting),
            badge = if (selecting && selectedIds.size > 1) selectedIds.size.toString() else null,
            testTag = "rail.layer.select",
            onClick = {
                if (selecting) callbacks.onClearSelection()
                selecting = !selecting
                rangeArmed = false
            },
        ) { RailGlyph(GraffuxIcons.SelectAll, active = selecting) }
        if (selecting) {
            RailButton(
                label = stringResource(R.string.layers_select_range),
                light = RailLight(active = rangeArmed),
                testTag = "rail.layer.selectRange",
                onClick = { rangeArmed = !rangeArmed },
            ) { RailGlyph(GraffuxIcons.SelectRect, active = rangeArmed) }
            RailButton(
                label = stringResource(R.string.layers_duplicate_selected),
                enabled = selectedIds.isNotEmpty(),
                testTag = "rail.layer.duplicateSelected",
                onClick = callbacks.onDuplicateSelected,
            ) { RailGlyph(GraffuxIcons.LayerDuplicate) }
        }
        RailDivider()
        visibleLayerRows(layers, expansion).forEach { row -> key(row.layer.id) {
            val layer = row.layer
            val id = layerRailId(layer.id)
            val isGroup = row.isGroup
            val expanded = groupExpanded(expansion, id)
            val siblings = layerSiblingsTopFirst(layers, layer)
            val latestSiblings by rememberUpdatedState(siblings)
            // The gesture's coroutine outlives recompositions: the parent it reorders within is read through
            // this too, so a reparent (GroupLayers, a co-op move) mid-session is not acted on with the old one.
            val latestParentId by rememberUpdatedState(layer.parentId)
            val tap: () -> Unit = {
                when {
                    selecting -> when (val pick = railSelectTap(layer.id, latestSelected.firstOrNull(), rangeArmed)) {
                        is RailSelectTap.Range -> {
                            callbacks.onSelectRange(pick.fromId, pick.toId)
                            rangeArmed = false
                        }
                        is RailSelectTap.Toggle -> callbacks.onToggleSelect(pick.id)
                    }
                    isGroup -> {
                        callbacks.onActivate(layer.id)
                        callbacks.onExpand(id, !expanded)
                    }
                    layer.id == activeLayerId -> callbacks.onOpenMenu(layer.id)
                    else -> callbacks.onActivate(layer.id)
                }
            }
            val latestTap by rememberUpdatedState(tap)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(rememberRailTouch())
                    // The layer's menu opens from this tile: a press on it is a press on that menu's trigger.
                    .surfaceTrigger()
                    .alpha(if (dragging == id) PLACEHOLDER_ALPHA else 1f)
                    // Before graphicsLayer, so the gesture reads untranslated coordinates.
                    .pointerInput(id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val press = awaitLongPressOrCancellation(down.id)
                            if (press == null) {
                                val up = currentEvent.changes.firstOrNull { it.id == down.id }
                                val still = up != null && (up.position - down.position).getDistance() < viewConfiguration.touchSlop
                                if (up != null && up.changedToUp() && still) {
                                    up.consume()
                                    latestTap()
                                }
                                return@awaitEachGesture
                            }
                            press.consume()
                            dragging = id
                            dragDy = 0f
                            dragDx = 0f
                            overTrash = false
                            val start = centers[id] ?: 0f
                            val downInWindow = (windowOrigins[id] ?: Offset.Zero) + press.position
                            fingerY = downInWindow.y
                            val completed = drag(press.id) { change ->
                                val delta = change.positionChange()
                                dragDy += delta.y
                                dragDx += delta.x
                                fingerY = downInWindow.y + dragDy
                                overTrash = droppedOnTrash(downInWindow + Offset(dragDx, dragDy), trashRect[0])
                                change.consume()
                            }
                            val moved = abs(dragDy) > viewConfiguration.touchSlop || abs(dragDx) > viewConfiguration.touchSlop
                            val trashed = droppedOnTrash(downInWindow + Offset(dragDx, dragDy), trashRect[0])
                            val drop = start + dragDy
                            dragging = null
                            dragDy = 0f
                            dragDx = 0f
                            fingerY = Float.NaN
                            overTrash = false
                            when (railDragOutcome(completed, trashed, moved)) {
                                RailDragOutcome.NOTHING -> Unit
                                RailDragOutcome.DELETE -> callbacks.onDelete(layer.id)
                                RailDragOutcome.RELOCATE -> {
                                    val order = droppedSiblingOrder(latestSiblings, id, drop, centers)
                                    if (order != latestSiblings) callbacks.onRelocate(order, latestParentId)
                                }
                                RailDragOutcome.MENU -> callbacks.onOpenMenu(layer.id)
                            }
                        }
                    }
                    .onGloballyPositioned {
                        if (dragging != id) {
                            centers[id] = railCenterY(it.positionInRoot().y, it.size.height)
                            windowOrigins[id] = it.boundsInWindow().topLeft
                        }
                    }
                    .semantics {
                        onClick(label = layer.name) { tap(); true }
                        customActions = listOf(
                            CustomAccessibilityAction("Layer menu") { callbacks.onOpenMenu(layer.id); true },
                            CustomAccessibilityAction("Move up") {
                                val order = steppedSiblingOrder(latestSiblings, id, -1)
                                if (order != latestSiblings) callbacks.onRelocate(order, latestParentId)
                                true
                            },
                            CustomAccessibilityAction("Move down") {
                                val order = steppedSiblingOrder(latestSiblings, id, 1)
                                if (order != latestSiblings) callbacks.onRelocate(order, latestParentId)
                                true
                            },
                            CustomAccessibilityAction("Delete layer") { callbacks.onDelete(layer.id); true },
                        )
                    },
            ) {
                LayerThumb(
                    maskThumb = maskThumbs[layer.id]?.takeIf { layer.adjustment?.mask?.enabled == true },
                    layer = layer,
                    light = RailLight(active = layer.id == activeLayerId, secondary = id in lit),
                    nested = layer.parentId != null,
                    expanded = expanded,
                    is3D = layer.is3DIn(layersById),
                )
            }
        } }
        // The trash, always at the foot of the rail: drag a layer onto it to delete it.
        RailDivider()
        LayerTrash(hot = overTrash) { trashRect[0] = it }
    }
    // History remains visible even if the layer list has to scroll on a short screen.
    historyActions?.let { actions ->
        RailPill(Modifier.testTag("rail.history")) {
            RailButton(
                label = railStrings.undo, enabled = undoCount > 0, testTag = "rail.history.undo",
                onClick = actions::onUndoClicked,
            ) { RailGlyph(RailIcons.Undo) }
            RailButton(
                label = railStrings.redo, enabled = redoCount > 0, testTag = "rail.history.redo",
                onClick = actions::onRedoClicked,
            ) { RailGlyph(RailIcons.Redo) }
        }
    }
    }
}

/**
 * One layer's button, a 34dp rounded square outlined by [layerOutline]
 * (2D or 3D, active or not), the layer's content inset 3dp inside it, dimmed with an eye-off
 * badge at the corner while hidden.
 */
@Suppress("FunctionNaming")
@Composable
private fun LayerThumb(
    layer: Layer,
    light: RailLight,
    nested: Boolean,
    expanded: Boolean,
    maskThumb: android.graphics.Bitmap? = null,
    /** On a group surface (or the profiled group itself), a 3D strokes or a model layer. */
    is3D: Boolean = false,
) {
    val isGroup = layer.isContainer
    val label = layerThumbLabel(layer, masked = maskThumb != null, expanded = expanded, is3D = is3D)
    Box(contentAlignment = Alignment.CenterStart) {
        Box(
            modifier = Modifier
                .size(RailButtonSize)
                .then(
                    layerOutline(is3D, light, MaterialTheme.colorScheme.primary)
                        ?.let { (width, color) -> Modifier.border(width, color, ThumbShape) } ?: Modifier,
                )
                // The row around this handles the touch: tap, long-press and drag are one gesture.
                .semantics {
                    contentDescription = label
                    selected = light.active
                }
                .testTag("rail.${layerRailId(layer.id)}"),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
                    .clip(ThumbInnerShape)
                    .background(ThumbEmpty)
                    .alpha(if (layer.isVisible) 1f else HIDDEN_ALPHA),
            ) {
                val bitmap = layer.bitmap
                val adjustment = layer.adjustment
                when {
                    // A frame shows the mockup's # glyph; a plain group its stack glyph.
                    layer.isFrame -> RailGlyph(RailIcons.Frame)
                    isGroup -> RailGlyph(GraffuxIcons.LayerGroup)
                    // An adjustment layer shows its tool's glyph, not its render (the mockup).
                    adjustment != null -> Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize().background(AdjustmentTileFill),
                    ) {
                        Icon(
                            photoToolGlyph(adjustment.tool),
                            contentDescription = null,
                            tint = RailInk,
                            modifier = Modifier.size(Gx.Icon.Medium),
                        )
                    }
                    bitmap != null -> Image(
                        painter = BitmapPainter(bitmap.asImageBitmap()),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            if (layer.alphaLock) {
                Icon(
                    painterResource(GraffuxIcons.AlphaLock),
                    contentDescription = null,
                    tint = EyeOffInk,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .size(14.dp)
                        .background(EyeOffFill, CircleShape)
                        .padding(Gx.Space.s2)
                        .testTag("rail.lock.${layer.id}"),
                )
            }
            if (maskThumb != null) {
                // The mask badge: a real thumbnail of the mask, white on black, at the bottom-left.
                Image(
                    painter = BitmapPainter(maskThumb.asImageBitmap()),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(RailInk),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = (-3).dp, y = 3.dp)
                        .size(Gx.Space.s16)
                        .clip(Gx.Corner.Control)
                        .background(Color.Black)
                        .border(Gx.Strokes.hair, MaskBadgeBorder, Gx.Corner.Control)
                        .testTag("rail.mask.${layer.id}"),
                )
            }
            if (!layer.isVisible) {
                Icon(
                    RailIcons.EyeOff,
                    contentDescription = null,
                    tint = EyeOffInk,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 3.dp, y = 3.dp)
                        .size(14.dp)
                        .background(EyeOffFill, CircleShape),
                )
            }
        }
        if (nested) {
            // A child of a group: a short bar at the inner edge says it sits inside one.
            Box(Modifier.width(Gx.Space.s2).height(20.dp).background(Ash.copy(alpha = 0.6f)))
        }
    }
}

/** An adjustment layer's glyph on its tile (RailIcons; the mockup draws Light, Color, Curves, Heal). */
internal fun photoToolGlyph(tool: com.hereliesaz.graffitixr.common.photo.PhotoTool): androidx.compose.ui.graphics.vector.ImageVector =
    when (tool) {
        com.hereliesaz.graffitixr.common.photo.PhotoTool.LIGHT -> RailIcons.Adjust
        com.hereliesaz.graffitixr.common.photo.PhotoTool.COLOR,
        com.hereliesaz.graffitixr.common.photo.PhotoTool.HSL -> RailIcons.ColorHalf
        com.hereliesaz.graffitixr.common.photo.PhotoTool.CURVES -> RailIcons.Curve
        com.hereliesaz.graffitixr.common.photo.PhotoTool.DETAIL -> RailIcons.Detail
        com.hereliesaz.graffitixr.common.photo.PhotoTool.EFFECTS -> RailIcons.Effects
        com.hereliesaz.graffitixr.common.photo.PhotoTool.HEAL -> RailIcons.Heal
        com.hereliesaz.graffitixr.common.photo.PhotoTool.RED_EYE -> RailIcons.Eye
    }

/** Behind an adjustment layer's glyph. */
private val AdjustmentTileFill = com.hereliesaz.graffitixr.design.theme.Graphite800

private val ThumbShape = Gx.Corner.Panel
private val ThumbInnerShape = Gx.Corner.Control

/** Behind a thumbnail with nothing drawn yet. */
private val ThumbEmpty = com.hereliesaz.graffitixr.design.theme.Graphite900
private val MaskBadgeBorder = com.hereliesaz.graffitixr.design.theme.Ash
private val EyeOffInk = com.hereliesaz.graffitixr.design.theme.AshLight
private val EyeOffFill = com.hereliesaz.graffitixr.design.theme.Graphite900

private const val HIDDEN_ALPHA = 0.3f
private const val GHOST_ALPHA = 0.9f
private const val PLACEHOLDER_ALPHA = 0.35f
private val AutoscrollEdge = 40.dp
private val AutoscrollMaxStep = Gx.Space.s12

private val TrashInset = Gx.Space.s4
private val TrashFill = com.hereliesaz.graffitixr.design.theme.Graphite900
private const val TRASH_SLOP_PX = 24f

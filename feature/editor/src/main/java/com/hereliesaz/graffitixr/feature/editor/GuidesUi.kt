@file:Suppress("MagicNumber", "MatchingDeclarationName", "TooManyFunctions")

package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.guides.SymmetryMode
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.guides.DrawingGuide
import com.hereliesaz.graffitixr.common.guides.GuideEdit
import com.hereliesaz.graffitixr.common.guides.GuideGeometry
import com.hereliesaz.graffitixr.common.guides.GuideJoystick
import com.hereliesaz.graffitixr.common.guides.GuideKind
import com.hereliesaz.graffitixr.common.guides.GuideOps
import com.hereliesaz.graffitixr.common.guides.GuidePoint
import com.hereliesaz.graffitixr.common.model.EditorUiState
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Test tags of the guides layer. */
internal object GuideTags {
    const val PANEL = "guides.panel"
    const val SNAP = "guides.snap"
    const val CLOSE = "guides.close"
    const val SAVE_SET = "guides.library.save"
    fun reuseSet(id: String) = "guides.library.add.$id"
    fun deleteSet(id: String) = "guides.library.delete.$id"
    fun add(kind: GuideKind) = "guides.add.${kind.key}"
    fun row(id: String) = "guides.row.$id"
    fun delete(id: String) = "guides.delete.$id"
    fun visible(id: String) = "guides.visible.$id"
    fun handle(index: Int) = "guides.handle.$index"
    const val JOYSTICK = "guides.joystick"
    const val ROTATE_LEFT = "guides.rotate.left"
    const val ROTATE_RIGHT = "guides.rotate.right"
}

/**
 * The drawing guides over the canvas (spec/drawing-guides.md): every visible guide drawn in screen space, the
 * selected one's handles draggable while the panel is open, and the panel itself. The drawing never takes a touch
 * (a [Canvas] has no pointer input); only a handle's 48dp box and the panel do, so drawing is never blocked.
 * Not shown while the 3D camera is orbited: the guides are flat, in the view as it is when not orbited.
 */
@Suppress("FunctionNaming", "LongMethod")
@Composable
internal fun GuidesLayer(state: EditorUiState, vm: EditorViewModel, modifier: Modifier = Modifier) {
    if (!state.sceneCamera.isDefault) return
    val screenGuides = state.drawingGuides.map {
        GuideOps.toScreen(
            it, state.viewportOffset.x, state.viewportOffset.y, state.viewportZoom, state.viewportRotation,
        )
    }
    Box(modifier) {
        Canvas(Modifier.fillMaxSize().testTag("guides.canvas")) {
            for (g in screenGuides) if (g.visible) drawGuide(g, selected = g.id == state.selectedGuideId)
            drawSymmetry(state)
        }
        if (state.guidePanelOpen) {
            val selected = screenGuides.firstOrNull { it.id == state.selectedGuideId }
            if (selected != null) GuideHandles(state, selected, vm)
            GuidesPanel(state, vm, Modifier.align(Alignment.BottomCenter))
        }
    }
}

private const val INK_ALPHA = 0.55f
private const val RAY_STEP_DEG = 15f
private const val ISO_SPACING_DP = 64f

@Suppress("CyclomaticComplexMethod", "LongMethod")
private fun DrawScope.drawGuide(g: DrawingGuide, selected: Boolean) {
    val ink = Color.White.copy(alpha = if (selected) 1f else INK_ALPHA)
    val hair = 1.5.dp.toPx()
    val reach = hypot(size.width, size.height) * 2f
    fun line(from: Offset, dirDeg: Float, both: Boolean = true) {
        val d = GuideGeometry.unit(dirDeg)
        val a = if (both) Offset(from.x - d.x * reach, from.y - d.y * reach) else from
        drawLine(ink, a, Offset(from.x + d.x * reach, from.y + d.y * reach), strokeWidth = hair)
    }
    fun rays(vp: Offset) {
        var a = 0f
        while (a < 360f) { line(vp, a, both = false); a += RAY_STEP_DEG }
        drawCircle(ink, 4.dp.toPx(), vp)
    }
    when (g.type) {
        GuideKind.AXIS_LINE -> line(Offset(g.x, g.y), g.angle)
        GuideKind.ELLIPSE -> rotate(g.angle, pivot = Offset(g.x, g.y)) {
            drawOval(ink, Offset(g.x - g.a, g.y - g.b), Size(g.a * 2f, g.b * 2f), style = Stroke(hair))
        }
        GuideKind.RULER -> {
            val from = Offset(g.x, g.y)
            val to = Offset(g.x2, g.y2)
            drawLine(ink.copy(alpha = ink.alpha * 0.4f), from, to, strokeWidth = 10.dp.toPx())
            drawLine(ink, Offset(g.x, g.y), Offset(g.x2, g.y2), strokeWidth = hair)
        }
        GuideKind.PERSPECTIVE_1 -> rays(Offset(g.x, g.y))
        GuideKind.PERSPECTIVE_2 -> { rays(Offset(g.x, g.y)); rays(Offset(g.x2, g.y2)) }
        GuideKind.ISOMETRIC -> {
            val spacing = ISO_SPACING_DP.dp.toPx()
            val lines = (reach / spacing).toInt().coerceAtMost(MAX_ISO_LINES)
            for (dir in listOf(GuideGeometry.VERTICAL, GuideGeometry.ISO_RIGHT, GuideGeometry.ISO_LEFT)) {
                val d = GuideGeometry.unit(dir)
                for (k in -lines..lines) {
                    // Parallels, spaced along the normal; the family through the origin is the brightest.
                    val o = Offset(g.x - d.y * spacing * k, g.y + d.x * spacing * k)
                    val a = Offset(o.x - d.x * reach, o.y - d.y * reach)
                    val tone = ink.copy(alpha = if (k == 0) ink.alpha else ink.alpha * 0.25f)
                    drawLine(tone, a, Offset(o.x + d.x * reach, o.y + d.y * reach), strokeWidth = hair)
                }
            }
        }
        null -> Unit
    }
}

private const val MAX_ISO_LINES = 40

/** The saved sets (spec/drawing-guides.md, "Library"): save the project's guides, add a set back, delete one. */
@Suppress("FunctionNaming")
@Composable
private fun GuideLibrarySection(canSave: Boolean, vm: EditorViewModel) {
    val library by vm.guideLibrary.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.guides_library_title), Modifier.weight(1f))
        TextButton(
            onClick = vm::onSaveGuideSet, enabled = canSave,
            modifier = Modifier.testTag(GuideTags.SAVE_SET),
        ) { Text(stringResource(R.string.guides_save_set)) }
    }
    if (library.sets.isEmpty()) {
        Text(stringResource(R.string.guides_library_empty))
    } else {
        Column(Modifier.heightIn(max = LIST_MAX_DP.dp).verticalScroll(rememberScrollState())) {
            for (set in library.sets) {
                val addSetLabel = stringResource(R.string.guides_set_add_named, set.name)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(set.name, Modifier.weight(1f))
                    TextButton(
                        onClick = { vm.onReuseGuideSet(set.id) },
                        modifier = Modifier.testTag(GuideTags.reuseSet(set.id))
                            .semantics { contentDescription = addSetLabel },
                    ) { Text(stringResource(R.string.guides_set_add)) }
                    TextButton(
                        onClick = { vm.onDeleteGuideSet(set.id) },
                        modifier = Modifier.testTag(GuideTags.deleteSet(set.id)),
                    ) { Text(stringResource(R.string.guides_delete)) }
                }
            }
        }
    }
}

/**
 * The symmetry's axes (spec/drawing-guides.md, "Symmetry"): dashed, through the centre, following the view's rotation.
 */
private fun DrawScope.drawSymmetry(state: EditorUiState) {
    val s = state.symmetry
    if (!s.on) return
    val c = CanvasHitTest.worldToScreen(
        Offset(s.cx, s.cy), state.viewportOffset, state.viewportZoom, state.viewportRotation,
    )
    val ink = Color.White.copy(alpha = INK_ALPHA)
    val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
    val reach = hypot(size.width, size.height) * 2f
    fun axis(deg: Float, both: Boolean = true) {
        val d = GuideGeometry.unit(deg)
        val a = if (both) Offset(c.x - d.x * reach, c.y - d.y * reach) else c
        drawLine(ink, a, Offset(c.x + d.x * reach, c.y + d.y * reach), strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
    }
    val rot = state.viewportRotation
    when (s.mode) {
        SymmetryMode.MIRROR_VERTICAL -> axis(90f + rot)
        SymmetryMode.MIRROR_HORIZONTAL -> axis(rot)
        SymmetryMode.QUADRANT -> { axis(90f + rot); axis(rot) }
        SymmetryMode.RADIAL -> for (k in 0 until s.radialCount) axis(rot + 360f * k / s.radialCount, both = false)
        SymmetryMode.OFF -> Unit
    }
    drawCircle(ink, 4.dp.toPx(), c)
}

/** The draggable handles of [selected] (a screen-space guide). Each is a 48dp box that alone takes touches. */
@Suppress("FunctionNaming")
@Composable
private fun GuideHandles(state: EditorUiState, selected: DrawingGuide, vm: EditorViewModel) {
    val density = LocalDensity.current
    val latestState = rememberUpdatedState(state)
    val latestSelected = rememberUpdatedState(selected)
    val handles = GuideEdit.handles(selected)
    val half = with(density) { HANDLE_DP.dp.toPx() / 2f }
    handles.forEachIndexed { index, h ->
        val label = stringResource(com.hereliesaz.graffitixr.feature.editor.R.string.guides_handle, index + 1)
        Box(
            Modifier
                .offset { IntOffset((h.x - half).roundToInt(), (h.y - half).roundToInt()) }
                .size(HANDLE_DP.dp)
                .testTag(GuideTags.handle(index))
                .semantics { contentDescription = label }
                .pointerInput(selected.id, index) {
                    var at = Offset.Zero
                    detectDragGestures(
                        onDragStart = {
                            val p = GuideEdit.handles(latestSelected.value).getOrNull(index)
                            at = if (p != null) Offset(p.x, p.y) else Offset.Zero
                        },
                        onDragEnd = { vm.onDrawingGuideEditEnd() },
                        onDragCancel = { vm.onDrawingGuideEditEnd() },
                    ) { change, amount ->
                        change.consume()
                        at += amount
                        val st = latestState.value
                        val world = CanvasHitTest.screenToWorld(
                            at, st.viewportOffset, st.viewportZoom, st.viewportRotation,
                        )
                        st.drawingGuides.firstOrNull { it.id == latestSelected.value.id }?.let { g ->
                            vm.onUpdateDrawingGuide(GuideEdit.drag(g, index, GuidePoint(world.x, world.y)))
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(16.dp).background(Color.White, CircleShape))
        }
    }
}

private const val HANDLE_DP = 48

@Suppress("FunctionNaming", "LongMethod")
@Composable
private fun GuidesPanel(state: EditorUiState, vm: EditorViewModel, modifier: Modifier) {
    Surface(
        color = Color.Black,
        contentColor = Color.White,
        border = BorderStroke(1.dp, Color(GRAPHITE)),
        modifier = modifier.padding(start = SIDE_CLEAR_DP.dp, end = SIDE_CLEAR_DP.dp, bottom = BOTTOM_CLEAR_DP.dp)
            .fillMaxWidth().testTag(GuideTags.PANEL),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.guides_title), Modifier.weight(1f))
                TextButton(onClick = { vm.onSetGuidePanelOpen(false) }, modifier = Modifier.testTag(GuideTags.CLOSE)) {
                    Text(stringResource(R.string.guides_close))
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (kind in GuideKind.entries) {
                    TextButton(
                        onClick = { vm.onAddDrawingGuide(kind) },
                        modifier = Modifier.testTag(GuideTags.add(kind)),
                    ) {
                        Text(stringResource(addLabel(kind)))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.guides_snap), Modifier.weight(1f))
                Switch(
                    checked = state.guideSnap, onCheckedChange = vm::onSetGuideSnap,
                    modifier = Modifier.testTag(GuideTags.SNAP),
                )
            }
            state.drawingGuides.firstOrNull { it.id == state.selectedGuideId }?.let { GuideJoystickRow(state, it, vm) }
            if (state.drawingGuides.isEmpty()) {
                Text(stringResource(R.string.guides_empty))
            } else {
                Column(Modifier.heightIn(max = LIST_MAX_DP.dp).verticalScroll(rememberScrollState())) {
                    val counts = HashMap<String, Int>()
                    for (g in state.drawingGuides) {
                        val n = (counts[g.kind] ?: 0) + 1
                        counts[g.kind] = n
                        GuideRow(g, n, g.id == state.selectedGuideId, vm)
                    }
                }
            }
            GuideLibrarySection(state.drawingGuides.isNotEmpty(), vm)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun GuideRow(g: DrawingGuide, number: Int, selected: Boolean, vm: EditorViewModel) {
    Row(
        Modifier.fillMaxWidth().testTag(GuideTags.row(g.id)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = { vm.onSelectDrawingGuide(if (selected) null else g.id) },
            modifier = Modifier.weight(1f),
        ) {
            Text(
                stringResource(nameRes(g.type), number),
                color = if (selected) Color.White else Color.White.copy(alpha = INK_ALPHA),
            )
        }
        TextButton(
            onClick = { vm.onToggleDrawingGuideVisible(g.id) },
            modifier = Modifier.testTag(GuideTags.visible(g.id)),
        ) {
            Text(stringResource(if (g.visible) R.string.guides_hide else R.string.guides_show))
        }
        TextButton(onClick = { vm.onRemoveDrawingGuide(g.id) }, modifier = Modifier.testTag(GuideTags.delete(g.id))) {
            Text(stringResource(R.string.guides_delete))
        }
    }
}

private const val GRAPHITE = 0xFF3A3A3A
private const val SIDE_CLEAR_DP = 80
private const val BOTTOM_CLEAR_DP = 24
private const val LIST_MAX_DP = 180

@androidx.annotation.StringRes
internal fun addLabel(kind: GuideKind): Int = when (kind) {
    GuideKind.AXIS_LINE -> R.string.guides_add_axis
    GuideKind.ELLIPSE -> R.string.guides_add_ellipse
    GuideKind.RULER -> R.string.guides_add_ruler
    GuideKind.PERSPECTIVE_1 -> R.string.guides_add_persp1
    GuideKind.PERSPECTIVE_2 -> R.string.guides_add_persp2
    GuideKind.ISOMETRIC -> R.string.guides_add_iso
}

@androidx.annotation.StringRes
internal fun nameRes(kind: GuideKind?): Int = when (kind) {
    GuideKind.AXIS_LINE -> R.string.guides_name_axis
    GuideKind.ELLIPSE -> R.string.guides_name_ellipse
    GuideKind.RULER -> R.string.guides_name_ruler
    GuideKind.PERSPECTIVE_1 -> R.string.guides_name_persp1
    GuideKind.PERSPECTIVE_2 -> R.string.guides_name_persp2
    GuideKind.ISOMETRIC -> R.string.guides_name_iso
    null -> R.string.guides_name_unknown
}

/**
 * The joystick row for the selected guide: a pad that creeps the guide while the thumb is off-centre (faster the
 * further out, see [GuideJoystick]) and two buttons that turn it while held. Moves go through the same
 * [EditorViewModel.onUpdateDrawingGuide] a handle drag uses and save once, when the thumb lifts.
 */
@Suppress("FunctionNaming")
@Composable
private fun GuideJoystickRow(state: EditorUiState, selected: DrawingGuide, vm: EditorViewModel) {
    val latestState = rememberUpdatedState(state)
    val latestId = rememberUpdatedState(selected.id)
    var thumb by remember { mutableStateOf(Offset.Zero) }
    val radiusPx = with(LocalDensity.current) { (PAD_DP / 2).dp.toPx() }
    val padLabel = stringResource(R.string.guides_joystick)

    fun edit(change: (DrawingGuide) -> DrawingGuide) {
        latestState.value.drawingGuides.firstOrNull { it.id == latestId.value }
            ?.let { vm.onUpdateDrawingGuide(change(it)) }
    }

    LaunchedEffect(thumb != Offset.Zero) {
        if (thumb == Offset.Zero) return@LaunchedEffect
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 0f else (now - last) / NANOS_PER_SECOND
            last = now
            val v = GuideJoystick.velocity(thumb.x, thumb.y, radiusPx)
            if (dt > 0f && (v.x != 0f || v.y != 0f)) {
                val st = latestState.value
                val o = st.viewportOffset
                val from = CanvasHitTest.screenToWorld(o, o, st.viewportZoom, st.viewportRotation)
                val to = CanvasHitTest.screenToWorld(
                    o + Offset(v.x * dt, v.y * dt), o, st.viewportZoom, st.viewportRotation,
                )
                edit { GuideEdit.translate(it, to.x - from.x, to.y - from.y) }
            }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .size(PAD_DP.dp)
                .border(1.dp, Color(GRAPHITE), CircleShape)
                .testTag(GuideTags.JOYSTICK)
                .semantics { contentDescription = padLabel }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { thumb = Offset.Zero; vm.onDrawingGuideEditEnd() },
                        onDragCancel = { thumb = Offset.Zero; vm.onDrawingGuideEditEnd() },
                    ) { change, amount ->
                        change.consume()
                        val next = thumb + amount
                        val d = hypot(next.x, next.y)
                        thumb = if (d > radiusPx) next * (radiusPx / d) else next
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .offset { IntOffset(thumb.x.roundToInt(), thumb.y.roundToInt()) }
                    .size(THUMB_DP.dp)
                    .background(Color.White, CircleShape),
            )
        }
        if (GuideEdit.rotate(selected, 1f) != selected) {
            RotateButton(R.string.guides_rotate_left, GuideTags.ROTATE_LEFT, -GuideJoystick.ROTATE_SPEED, ::edit, vm)
            RotateButton(R.string.guides_rotate_right, GuideTags.ROTATE_RIGHT, GuideJoystick.ROTATE_SPEED, ::edit, vm)
        }
    }
}

/** A button that turns the selected guide at [degPerSecond] for as long as it is held. */
@Suppress("FunctionNaming")
@Composable
private fun RotateButton(
    label: Int,
    tag: String,
    degPerSecond: Float,
    edit: ((DrawingGuide) -> DrawingGuide) -> Unit,
    vm: EditorViewModel,
) {
    val source = remember { MutableInteractionSource() }
    val held by source.collectIsPressedAsState()
    val latestEdit = rememberUpdatedState(edit)
    LaunchedEffect(held) {
        if (!held) return@LaunchedEffect
        var last = 0L
        try {
            while (true) {
                val now = withFrameNanos { it }
                val dt = if (last == 0L) 0f else (now - last) / NANOS_PER_SECOND
                last = now
                if (dt > 0f) latestEdit.value { GuideEdit.rotate(it, degPerSecond * dt) }
            }
        } finally {
            vm.onDrawingGuideEditEnd()
        }
    }
    TextButton(
        onClick = {},
        interactionSource = source,
        modifier = Modifier.testTag(tag),
    ) { Text(stringResource(label)) }
}

private const val PAD_DP = 96
private const val THUMB_DP = 28
private const val NANOS_PER_SECOND = 1_000_000_000f

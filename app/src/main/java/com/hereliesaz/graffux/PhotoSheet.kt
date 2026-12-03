@file:Suppress("MagicNumber", "MaxLineLength", "LongParameterList", "FunctionNaming", "LongMethod", "TooManyFunctions", "MatchingDeclarationName", "CyclomaticComplexMethod", "LoopWithTooManyJumpStatements")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.graffitixr.common.photo.PhotoAdjustment
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.photo.PhotoSliders
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import com.hereliesaz.graffitixr.design.RailIcons
import com.hereliesaz.graffitixr.design.theme.RobotoCondensedFamily
import com.hereliesaz.graffitixr.design.theme.RobotoMonoFamily
import com.hereliesaz.graffitixr.feature.editor.EditorViewModel
import kotlin.math.abs

/*
 * The photo tools (the approved mockup's "Photo tools — adjustment layers" boards). They are the photo page of the
 * one menu (the sheet, [SheetDropDown]): each tab is a set in its left column and the open tab's controls
 * ([PhotoPanel]) fill the right. Each tab that adjusts the photo edits its own adjustment layer
 * (EditorViewModel.onPhotoGestureStart).
 */

/** The photo page's tabs, in the mockup's order, with the type heading each sits under. */
internal enum class PhotoTab(val label: String, val section: String, val tool: PhotoTool?) {
    LIGHT("Light", "LIGHT & COLOUR", PhotoTool.LIGHT),
    COLOR("Colour", "LIGHT & COLOUR", PhotoTool.COLOR),
    HSL("HSL", "LIGHT & COLOUR", PhotoTool.HSL),
    CURVES("Curves", "LIGHT & COLOUR", PhotoTool.CURVES),
    DETAIL("Detail", "DETAIL", PhotoTool.DETAIL),
    EFFECTS("Effects", "DETAIL", PhotoTool.EFFECTS),
    CROP("Crop", "GEOMETRY", null),
    HEAL("Heal", "RETOUCH", PhotoTool.HEAL),
    RED_EYE("Red-eye", "RETOUCH", PhotoTool.RED_EYE),
    LOCAL("Local", "RETOUCH", null),

    /** The active layer's own opacity, brightness, contrast and saturation ([LayerKnobsBody]). */
    LAYER("Layer", "LAYER", null),
    ;

    val key: String get() = "photo.${name.lowercase()}"

    companion object {
        fun ofKey(key: String?): PhotoTab? = entries.firstOrNull { it.key == key }

        /** The tab that edits [tool]'s layers (an adjustment tile tapped in the layers rail). */
        fun of(tool: PhotoTool): PhotoTab = entries.first { it.tool == tool }
    }
}

/** The tabs this build offers; the rest of the mockup's land with their tools. */
internal val PHOTO_TABS: List<PhotoTab> = listOf(
    PhotoTab.LIGHT, PhotoTab.COLOR, PhotoTab.HSL, PhotoTab.CURVES, PhotoTab.DETAIL, PhotoTab.EFFECTS, PhotoTab.CROP,
    PhotoTab.HEAL, PhotoTab.RED_EYE, PhotoTab.LOCAL, PhotoTab.LAYER,
)

/**
 * The photo page's sets for the menu ([carouselMenuSections]), drawn as the brush packs are. The groups carry no
 * rows; the photo panel stands in for them.
 */
internal fun photoTabSections(tabs: List<PhotoTab> = PHOTO_TABS): List<CarouselTabSection> =
    tabs.groupBy { it.section }.map { (section, inSection) ->
        CarouselTabSection(
            section,
            inSection.map { CarouselTabGroup(it.key, it.label, CarouselCategory.PHOTO, emptyList()) },
        )
    }

/** The editor calls the photo page makes, as an interface tests can fake. */
internal interface PhotoActions {
    /** A gesture on [tool]'s controls begins (one undo step; makes the layer if needed). */
    fun gestureStart(tool: PhotoTool)
    fun slider(tool: PhotoTool, slider: PhotoSlider, value: Float)
    fun gestureEnd()
    fun resetSlider(tool: PhotoTool, slider: PhotoSlider)
    fun reset(tool: PhotoTool)
    fun compare(comparing: Boolean)

    /** Any other change to [tool]'s layer inside a gesture (a curve point, a levels handle). */
    fun update(tool: PhotoTool, change: (PhotoAdjustment) -> PhotoAdjustment) = Unit

    /** HSL's eyedropper: armed, the next touch on the photo picks a range and drags it. */
    fun eyedropper(armed: Boolean) = Unit
}

internal fun EditorViewModel.photoActions(): PhotoActions = object : PhotoActions {
    override fun gestureStart(tool: PhotoTool) {
        onPhotoGestureStart(tool)
    }
    override fun slider(tool: PhotoTool, slider: PhotoSlider, value: Float) = onPhotoSlider(tool, slider, value)
    override fun gestureEnd() = onPhotoGestureEnd()
    override fun resetSlider(tool: PhotoTool, slider: PhotoSlider) = onPhotoSliderReset(tool, slider)
    override fun reset(tool: PhotoTool) = onPhotoReset(tool)
    override fun compare(comparing: Boolean) = setPhotoCompare(comparing)
    override fun update(tool: PhotoTool, change: (PhotoAdjustment) -> PhotoAdjustment) =
        updatePhotoAdjustment(tool, change)
    override fun eyedropper(armed: Boolean) = if (armed) armPhotoEyedropper() else disarmPhotoEyedropper()
}

/**
 * The photo page's own choices that are not settings of a layer: which HSL range and curve
 * channel are shown, whether HSL's eyedropper is armed, and the luma histogram drawn behind the
 * curve. Host-owned, so they survive switching tabs.
 */
internal class PhotoSheetState {
    var hslRange by mutableStateOf(com.hereliesaz.graffitixr.common.photo.HueRange.RED)
    var curveChannel by mutableStateOf(com.hereliesaz.graffitixr.common.photo.CurveChannel.RGB)
    var eyedropperArmed by mutableStateOf(false)
    var histogram by mutableStateOf<FloatArray?>(null)

    companion object {
        /**
         * Keeps the picked HSL range and curve channel across a rotation. The histogram is
         * recomputed by the host and an armed eyedropper is a one-shot, so neither is kept.
         */
        val Saver: androidx.compose.runtime.saveable.Saver<PhotoSheetState, Any> =
            androidx.compose.runtime.saveable.listSaver(
                save = { listOf(it.hslRange.name, it.curveChannel.name) },
                restore = { v ->
                    PhotoSheetState().apply {
                        com.hereliesaz.graffitixr.common.photo.HueRange.entries
                            .firstOrNull { it.name == v[0] }?.let { hslRange = it }
                        com.hereliesaz.graffitixr.common.photo.CurveChannel.entries
                            .firstOrNull { it.name == v[1] }?.let { curveChannel = it }
                    }
                },
            )
    }
}

/**
 * Which slider row a finger is dragging, shared with the host: while one is, every piece of chrome
 * hides (the rails, the logo and the rest of the menu) except that row, which stays
 * exactly where it was with its live value. Lift the finger and it all returns.
 */
internal class PhotoDrag {
    var sliderId by mutableStateOf<String?>(null)
    val active: Boolean get() = sliderId != null
}

/**
 * HSL's eyedropper on the photo, over the canvas while it is armed: touch a colour to pick its
 * range, then drag up or down to raise or lower that range's saturation, without looking at the
 * drop-down. One gesture is one undo step.
 */
@Composable
internal fun HslEyedropperOverlay(
    state: PhotoSheetState,
    actions: PhotoActions,
    hueAt: (androidx.compose.ui.geometry.Offset) -> com.hereliesaz.graffitixr.common.photo.HueRange?,
    saturationOf: (com.hereliesaz.graffitixr.common.photo.HueRange) -> Float,
    modifier: Modifier = Modifier,
) {
    val latestHue by rememberUpdatedState(hueAt)
    val latestSat by rememberUpdatedState(saturationOf)
    Box(
        modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val range = latestHue(down.position) ?: state.hslRange
                    state.hslRange = range
                    val slider = PhotoSliders.hsl(range, 1)
                    val start = latestSat(range)
                    actions.gestureStart(PhotoTool.HSL)
                    var dy = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        dy += change.positionChangeIgnoreConsumed().y
                        // Up raises: a full sweep of 100 per 200dp.
                        actions.slider(PhotoTool.HSL, slider, slider.snap(start - dy / (2f * density)))
                    }
                    actions.gestureEnd()
                }
            }
            .testTag("photo.eyedropper.overlay"),
    )
}

/** The photo tools' colours and sizes, from the mockup. */
internal object PhotoSheetStyle {
    val Ink = com.hereliesaz.graffitixr.design.theme.Ink
    val Muted = com.hereliesaz.graffitixr.design.theme.AshLight
    val Track = com.hereliesaz.graffitixr.design.theme.Graphite600
    val HeaderHeight = Gx.Hit.Min

    /** A slider row narrower than this stacks its track under its label and value. */
    val StackedRow = 200.dp

    /** A header narrower than this puts its buttons on a line under its title. */
    val StackedHeader = 280.dp
    val HeaderStart = Gx.Space.s16
    val BodyHeight = 240.dp

    /** Curves is taller: on the menu's narrow pane its chips wrap and Levels stacks, and the graph keeps its room. */
    val CurvesBodyHeight = 408.dp
    val RowHeight = Gx.Hit.Min

    /** A slider row narrower than this (the photo pane on a small screen) gives its label less of the width. */
    val NarrowRow = 280.dp

    /** Below the header and above the tab list: 96 − 92 and 344 − 336. */
    val HeaderGap = Gx.Space.s4
    val TabsGap = Gx.Space.s8
    val BodyFade = 28.dp

    /** The tablet and desktop keep the slider column at phone width, centred. */
    val ColumnMaxWidth = 390.dp
}

/**
 * The photo tab's controls under the tab list: the header (tab name, hold-to-compare, Reset)
 * and the tab's body (slider rows for Light and Color). [adjustment] is the layer the tab edits
 * now, null before the first slider move makes one.
 */
@Composable
internal fun PhotoPanel(
    tab: PhotoTab,
    adjustment: PhotoAdjustment?,
    actions: PhotoActions,
    drag: PhotoDrag,
    modifier: Modifier = Modifier,
    state: PhotoSheetState = remember { PhotoSheetState() },
    crop: CropContext? = null,
    retouch: RetouchContext? = null,
    knobs: LayerKnobsContext? = null,
) {
    val chromeAlpha = if (drag.active) 0f else 1f
    Column(modifier.widthIn(max = PhotoSheetStyle.ColumnMaxWidth).fillMaxWidth().testTag("photo.panel.${tab.key}")) {
        PhotoHeader(
            title = when {
                tab == PhotoTab.HSL -> "HSL \u00b7 ${state.hslRange.label}"
                tab == PhotoTab.CROP && crop != null -> cropTitle(crop.crop)
                tab == PhotoTab.LOCAL -> localTitle(retouch?.maskTarget)
                else -> tab.label
            },
            tool = tab.tool,
            actions = actions,
            modifier = Modifier.alpha(chromeAlpha),
            eyedropper = if (tab == PhotoTab.HSL) state else null,
            onReset = when {
                tab == PhotoTab.CROP && crop != null -> {
                    { crop.actions.apply { com.hereliesaz.graffitixr.common.photo.DocumentCrop() } }
                }
                tab == PhotoTab.LOCAL && retouch != null -> retouch.actions::maskReset
                tab == PhotoTab.LAYER && knobs != null -> knobs.actions::resetAll
                else -> null
            },
            overlay = if (tab == PhotoTab.LOCAL) retouch else null,
        )
        Spacer(Modifier.height(PhotoSheetStyle.HeaderGap))
        Box(Modifier.fillMaxWidth().height(if (tab == PhotoTab.CURVES) PhotoSheetStyle.CurvesBodyHeight else PhotoSheetStyle.BodyHeight)) {
            val tool = tab.tool
            when (tab) {
                PhotoTab.HSL -> HslBody(adjustment, actions, drag, state)
                PhotoTab.CURVES -> CurvesBody(adjustment, actions, drag, state)
                PhotoTab.CROP -> if (crop != null) CropBody(crop.crop, crop.boundsW, crop.boundsH, crop.actions, drag)
                PhotoTab.HEAL -> if (retouch != null) HealBody(retouch, drag)
                PhotoTab.RED_EYE -> if (retouch != null) RedEyeBody(retouch, drag)
                PhotoTab.LOCAL -> if (retouch != null) LocalBody(retouch, drag)
                PhotoTab.LAYER -> if (knobs != null) LayerKnobsBody(knobs, drag)
                else -> if (tool != null) PhotoSliderList(tool, PhotoSliders.of(tool), adjustment, actions, drag)
            }
        }
        Spacer(Modifier.height(PhotoSheetStyle.TabsGap))
    }
}

@Composable
internal fun PhotoHeader(
    title: String,
    tool: PhotoTool?,
    actions: PhotoActions,
    modifier: Modifier = Modifier,
    eyedropper: PhotoSheetState? = null,
    onReset: (() -> Unit)? = null,
    overlay: RetouchContext? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // On the menu's narrow photo pane (the card between two rails) the title would be left a few letters: the
        // buttons drop to a line of their own and the title keeps the full width.
        if (maxWidth < PhotoSheetStyle.StackedHeader) {
            Column(Modifier.fillMaxWidth().padding(start = Gx.Space.s8, end = Gx.Space.s8)) {
                PhotoHeaderTitle(title, Modifier.fillMaxWidth().padding(top = Gx.Space.s8))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth().height(PhotoSheetStyle.HeaderHeight),
                ) { PhotoHeaderActions(tool, actions, eyedropper, onReset, overlay) }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PhotoSheetStyle.HeaderHeight)
                    .padding(start = PhotoSheetStyle.HeaderStart, end = Gx.Space.s12),
            ) {
                PhotoHeaderTitle(title, Modifier.weight(1f))
                Spacer(Modifier.width(Gx.Space.s4))
                PhotoHeaderActions(tool, actions, eyedropper, onReset, overlay)
            }
        }
    }
}

@Composable
private fun PhotoHeaderTitle(title: String, modifier: Modifier) {
    Text(
        title,
        color = PhotoSheetStyle.Ink,
        fontSize = 15.sp,
        fontWeight = FontWeight.ExtraBold,
        fontFamily = RobotoCondensedFamily,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = modifier.testTag("photo.title"),
    )
}

/** The header's buttons: the mask overlay toggle, the eyedropper, Compare and Reset. */
@Composable
private fun PhotoHeaderActions(
    tool: PhotoTool?,
    actions: PhotoActions,
    eyedropper: PhotoSheetState?,
    onReset: (() -> Unit)?,
    overlay: RetouchContext?,
) {
    val resetLabel = stringResource(R.string.photo_reset)
    val reset: () -> Unit = onReset ?: { tool?.let(actions::reset) }
    if (overlay != null) OverlayToggle(overlay)
    if (eyedropper != null) {
        EyedropperButton(eyedropper, actions)
        Spacer(Modifier.width(Gx.Space.s4))
    }
    CompareButton(actions)
    Spacer(Modifier.width(Gx.Space.s4))
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = Gx.Hit.Min)
            .clip(Gx.Corner.Panel)
            .semantics {
                role = Role.Button
                onClick(label = resetLabel) { reset(); true }
            }
            .pointerInput(tool, onReset) {
                awaitEachGesture {
                    awaitFirstDown()
                    val up = waitForUpOrCancel()
                    if (up != null) reset()
                }
            }
            .padding(horizontal = 10.dp)
            .testTag("photo.reset"),
    ) {
        Text(resetLabel, color = PhotoSheetStyle.Muted, fontSize = Gx.Type.Body, fontWeight = FontWeight.SemiBold, fontFamily = RobotoCondensedFamily, maxLines = 1, softWrap = false)
    }
}

/** HSL's eyedropper: armed (ink), the next touch on the photo picks a range and drags it. */
@Composable
private fun EyedropperButton(state: PhotoSheetState, actions: PhotoActions) {
    val on = state.eyedropperArmed
    val pickLabel = stringResource(R.string.photo_eyedropper)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(Gx.Hit.Min)
            .clip(CircleShape)
            .background(if (on) PhotoSheetStyle.Ink else Color.Transparent)
            .clickable(onClickLabel = pickLabel) {
                state.eyedropperArmed = !on
                actions.eyedropper(!on)
            }
            .testTag("photo.eyedropper"),
    ) {
        Icon(
            RailIcons.Eyedropper,
            contentDescription = pickLabel,
            tint = if (on) com.hereliesaz.graffitixr.design.theme.Ground else PhotoSheetStyle.Muted,
            modifier = Modifier.size(Gx.Icon.Medium),
        )
    }
}

/** Hold to see the photo without its adjustment layers; let go to see them again. */
@Composable
private fun CompareButton(actions: PhotoActions) {
    val compareDescription = stringResource(R.string.photo_compare)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(Gx.Hit.Min)
            .clip(CircleShape)
            .semantics { contentDescription = compareDescription }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    actions.compare(true)
                    try {
                        waitForUpOrCancel()
                    } finally {
                        actions.compare(false)
                    }
                }
            }
            .testTag("photo.compare"),
    ) {
        Icon(RailIcons.Compare, contentDescription = null, tint = PhotoSheetStyle.Muted, modifier = Modifier.size(Gx.Icon.Medium))
    }
}

/**
 * The slider rows, scrolling, the last 28dp fading out (the mockup's mask). While one row is being
 * dragged the others vanish and that row draws as a pill.
 */
@Composable
internal fun PhotoSliderList(
    tool: PhotoTool,
    sliders: List<PhotoSlider>,
    adjustment: PhotoAdjustment?,
    actions: PhotoActions,
    drag: PhotoDrag,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
) {
    val scroll = rememberScrollState()
    // The scroll clips to its bounds, and the dragged row's pill reaches 6 past its row: the list
    // is laid out PillOverhang taller than its slot on each side and padded back by as much.
    Column(
        modifier
            .fillMaxWidth()
            .requiredHeight(PhotoSheetStyle.BodyHeight + PillOverhang * 2)
            .fadeBottom(if (drag.active) 0.dp else PhotoSheetStyle.BodyFade, PillOverhang)
            .verticalScroll(scroll, enabled = !drag.active)
            .padding(vertical = PillOverhang),
    ) {
        header()
        sliders.forEach { slider ->
            val value = adjustment?.value(slider) ?: slider.default
            PhotoSliderRow(
                slider = slider,
                value = value,
                dragging = drag.sliderId == slider.id,
                hidden = drag.active && drag.sliderId != slider.id,
                onStart = {
                    drag.sliderId = slider.id
                    actions.gestureStart(tool)
                },
                onChange = { actions.slider(tool, slider, it) },
                onEnd = {
                    drag.sliderId = null
                    actions.gestureEnd()
                },
                onReset = { actions.resetSlider(tool, slider) },
            )
        }
    }
}

/**
 * The arrow keys on a focused slider row: Left/Right nudge it by a hundredth of its range, ten
 * times that with Shift, each press one undo step (as a drag is).
 */
internal fun nudge(
    e: KeyEvent,
    slider: com.hereliesaz.graffitixr.common.photo.PhotoSlider,
    value: Float,
    start: () -> Unit,
    change: (Float) -> Unit,
    end: () -> Unit,
): Boolean {
    val dir = when (e.key) {
        Key.DirectionLeft -> -1f
        Key.DirectionRight -> 1f
        else -> 0f
    }
    if (e.type != KeyEventType.KeyDown || dir == 0f) return false
    val step = (slider.max - slider.min) / NUDGE_STEPS * (if (e.isShiftPressed) NUDGE_SHIFT else 1f)
    start()
    change(slider.snap((value + dir * step).coerceIn(slider.min, slider.max)))
    end()
    return true
}

/**
 * The editor's photo keys, from a hardware keyboard: "A" opens the menu on the photo page (or leaves it, as
 * the menu button does), and "\\" held shows the original while photo mode is on.
 */
internal fun photoShortcut(e: KeyEvent, photoOpen: Boolean, openAdjust: () -> Unit, compare: (Boolean) -> Unit): Boolean {
    if (e.isCtrlPressed || e.isAltPressed || e.isMetaPressed) return false
    return when {
        e.key == Key.A && e.type == KeyEventType.KeyDown -> {
            openAdjust()
            true
        }
        e.key == Key.Backslash && photoOpen -> {
            compare(e.type == KeyEventType.KeyDown)
            true
        }
        else -> false
    }
}

private const val NUDGE_STEPS = 100f
private const val NUDGE_SHIFT = 10f

/** Fades the last [fade] of the content to transparent (CSS's mask-image on the mockup's list). */
private fun Modifier.fadeBottom(fade: androidx.compose.ui.unit.Dp, inset: androidx.compose.ui.unit.Dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val f = fade.toPx()
            val end = size.height - inset.toPx()
            if (f > 0f) {
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black,
                        ((end - f) / size.height).coerceIn(0f, 1f) to Color.Black,
                        (end / size.height).coerceIn(0f, 1f) to Color.Transparent,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

/**
 * One slider row: label, track and value, 44dp tall. Drag the row's track (anywhere along it) to
 * move the value with the finger; double-tap it to put the slider back to its default. TalkBack
 * reads it as a slider and can set it. While [dragging], the row draws as the mockup's pill (12 in
 * from each side, 56 tall, centred where the row is), its value in full ink.
 */
@Composable
internal fun PhotoSliderRow(
    slider: PhotoSlider,
    value: Float,
    dragging: Boolean,
    hidden: Boolean,
    onStart: () -> Unit,
    onChange: (Float) -> Unit,
    onEnd: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestValue by rememberUpdatedState(value)
    val latestChange by rememberUpdatedState(onChange)
    val latestStart by rememberUpdatedState(onStart)
    val latestEnd by rememberUpdatedState(onEnd)
    val latestReset by rememberUpdatedState(onReset)
    var trackWidth by remember { mutableFloatStateOf(1f) }
    var lastTapAt by remember { mutableStateOf(0L) }
    val focus = remember { FocusRequester() }
    // The menu's photo pane is a share of the card, so on a narrow screen the label gives up width to the track.
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            // heightIn, not height: at a large font scale the label grows instead of clipping.
            .heightIn(min = PhotoSheetStyle.RowHeight)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { e -> nudge(e, slider, latestValue, latestStart, latestChange, latestEnd) }
            .alpha(if (hidden) 0f else 1f)
            // A row hidden behind another slider's drag is out of the TalkBack order too.
            .then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier)
            .testTag("photo.slider.${slider.id}"),
    ) {
        val narrow = maxWidth < PhotoSheetStyle.NarrowRow
        if (dragging) {
            // The pill: 12 in from each side, 56 tall around the 44 row.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = Gx.Space.s12)
                    .fillMaxWidth()
                    .requiredHeight(56.dp)
                    .clip(Gx.Corner.Panel)
                    .background(RailFill)
                    .border(Gx.Strokes.hair, RailBorder, Gx.Corner.Panel),
            )
        }
        // A pane too narrow for label, track and value in a line (the menu's card between two rails) stacks them: the
        // label and the value share the first line, the track takes the one under it, at the pane's full width.
        // The rails hide while a slider is dragged and the card widens; a row that reflowed for it would move under the
        // finger, so the layout it had when the drag began holds until the drag ends.
        val stackedNow = maxWidth < PhotoSheetStyle.StackedRow
        val settled = remember { mutableStateOf(stackedNow) }
        val stacked = if (dragging) settled.value else stackedNow
        SideEffect { if (!dragging) settled.value = stackedNow }
        val track: @Composable (Modifier) -> Unit = { base ->
            BoxWithConstraints(
                contentAlignment = Alignment.CenterStart,
                modifier = base
                    .height(PhotoSheetStyle.RowHeight)
                    .semantics {
                        contentDescription = "${slider.label} ${slider.display(value)}"
                        // The double-tap reset, without the double tap.
                        customActions = listOf(CustomAccessibilityAction("Reset ${slider.label}") { latestReset(); true })
                        progressBarRangeInfo = ProgressBarRangeInfo(value, slider.min..slider.max)
                        setProgress { target ->
                            latestStart()
                            latestChange(slider.snap(target))
                            latestEnd()
                            true
                        }
                    }
                    .pointerInput(slider.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            // The touched row is the focused one: the arrow keys nudge it.
                            runCatching { focus.requestFocus() }
                            val startValue = latestValue
                            var dx = 0f
                            var dragging0 = false
                            var pointer = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointer } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                dx += change.positionChange().x
                                if (!dragging0 && abs(dx) > viewConfiguration.touchSlop) {
                                    dragging0 = true
                                    latestStart()
                                }
                                if (dragging0) {
                                    change.consume()
                                    val f = slider.fraction(startValue) + dx / trackWidth
                                    latestChange(slider.valueAt(f))
                                }
                                pointer = change.id
                            }
                            if (dragging0) {
                                latestEnd()
                            } else {
                                // The event clock, which is monotonic (the wall clock is not).
                                val now = down.uptimeMillis
                                if (now - lastTapAt < DOUBLE_TAP_MS) {
                                    lastTapAt = 0L
                                    latestReset()
                                } else {
                                    lastTapAt = now
                                }
                            }
                        }
                    },
            ) {
                trackWidth = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val thumb = 20.dp
                Box(Modifier.fillMaxWidth().height(Gx.Space.s2).clip(Gx.Corner.Control).background(PhotoSheetStyle.Track))
                Box(
                    Modifier
                        .offset(x = (maxWidth - thumb) * slider.fraction(value))
                        .size(thumb)
                        .background(PhotoSheetStyle.Ink, CircleShape),
                )
            }
        }
        val sidePad = if (stacked) Gx.Space.s8 else if (dragging) 32.dp else 20.dp
        if (stacked) {
            Column(
                Modifier.fillMaxWidth().padding(start = sidePad, end = if (dragging) Gx.Space.s12 else Gx.Space.s8),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = Gx.Space.s24)) {
                    val labelModifier = Modifier.weight(1f)
                    val valueModifier = Modifier
            Text(
                slider.label,
                color = PhotoSheetStyle.Ink,
                fontSize = Gx.Type.Body,
                fontWeight = FontWeight.SemiBold,
                fontFamily = RobotoCondensedFamily,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = labelModifier,
            )
                    Spacer(Modifier.width(Gx.Space.s8))
            Text(
                slider.display(value),
                color = if (dragging) PhotoSheetStyle.Ink else PhotoSheetStyle.Muted,
                fontSize = if (dragging) Gx.Type.Body else Gx.Type.Label,
                fontFamily = RobotoMonoFamily,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = valueModifier.testTag("photo.value.${slider.id}"),
            )
                }
                track(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PhotoSheetStyle.RowHeight)
                    .padding(start = if (dragging) 32.dp else 20.dp, end = if (dragging) 28.dp else 20.dp),
            ) {
                val labelModifier = Modifier.width(if (dragging) 92.dp else if (narrow) 84.dp else 112.dp)
                val valueModifier = Modifier.width(if (dragging) 56.dp else 52.dp)
            Text(
                slider.label,
                color = PhotoSheetStyle.Ink,
                fontSize = Gx.Type.Body,
                fontWeight = FontWeight.SemiBold,
                fontFamily = RobotoCondensedFamily,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = labelModifier,
            )
                Spacer(Modifier.width(10.dp))
                track(Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
            Text(
                slider.display(value),
                color = if (dragging) PhotoSheetStyle.Ink else PhotoSheetStyle.Muted,
                fontSize = if (dragging) Gx.Type.Body else Gx.Type.Label,
                fontFamily = RobotoMonoFamily,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = valueModifier.testTag("photo.value.${slider.id}"),
            )
            }
        }
    }
}

private const val DOUBLE_TAP_MS = 300L

/** How far the dragged row's pill reaches past its 44dp row, above and below: (56 - 44) / 2. */
private val PillOverhang = 6.dp

/** Waits for the pointer to lift; null when the gesture was cancelled. */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.waitForUpOrCancel():
    androidx.compose.ui.input.pointer.PointerInputChange? {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.all { !it.pressed }) return event.changes.firstOrNull()
        if (event.changes.any { it.isConsumed && it.pressed && it.positionChangeIgnoreConsumed() != androidx.compose.ui.geometry.Offset.Zero }) {
            return null
        }
    }
}

@file:Suppress("TooManyFunctions", "FunctionNaming")

package com.hereliesaz.graffitixr.design.components

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.GraffuxIcons
import com.hereliesaz.graffitixr.design.R

/*
 * The containers tool options open in on Android, in place of desktop-style floating windows.
 * A phone (compact width, under 600dp) and a tablet (medium or expanded width) each get the
 * container that fits the kind of tool; the content composable inside is the same either way.
 *
 *  - AnchoredValuePopover: a small card by the control that opened it (single values; tablet pickers)
 *  - AppBottomSheet:       a sheet from the bottom edge (phone pickers and quick forms)
 *  - CenteredSheet:        a centred modal card (tablet quick forms)
 *  - FullScreenPage:       the whole screen, with a back button (phone editors; all browsers)
 *  - DockedPanel:          a panel docked to one edge, the canvas still live beside it (tablet editors)
 *
 * None of them are separate windows (no Popup, no Dialog, no ModalBottomSheet): they lay out in the
 * host's own overlay, so system Back reaches the host's single BackHandler, which closes the most
 * recently opened one through [OpenSurfaceHost]. None of them read drawing state either, so the
 * stroke path pays nothing for them.
 */

/** Width below which the screen is a phone (Material's compact window width class). */
const val COMPACT_WIDTH_DP = 600

/** True on a phone-width window (compact width class); false on a tablet (medium/expanded). */
@Composable
fun isCompactWidth(): Boolean = LocalConfiguration.current.screenWidthDp < COMPACT_WIDTH_DP

/** What a tool surface holds, which decides its container on each form factor. */
enum class SurfaceKind {
    /** One value (a slider or a number): an anchored popover on both. */
    VALUE,

    /** A list to pick from: a bottom sheet on a phone, an anchored popover on a tablet. */
    PICKER,

    /** A short form: a bottom sheet with large targets on a phone, a centred sheet on a tablet. */
    FORM,

    /** A large editor: a full-screen page on a phone, a panel docked beside the canvas on a tablet. */
    EDITOR,

    /** A timeline: a full-screen page on a phone, docked along the bottom on a tablet. */
    TIMELINE,

    /** Something to browse: a full-screen page on both. */
    BROWSER,
}

/** The concrete container a [SurfaceKind] resolves to. */
enum class SurfaceContainer { POPOVER, BOTTOM_SHEET, CENTERED_SHEET, FULL_SCREEN, DOCKED_SIDE, DOCKED_BOTTOM }

/** The container for [kind] on a phone ([compact]) or a tablet. Pure, so it is tested directly. */
fun containerFor(kind: SurfaceKind, compact: Boolean): SurfaceContainer = when (kind) {
    SurfaceKind.VALUE -> SurfaceContainer.POPOVER
    SurfaceKind.PICKER -> if (compact) SurfaceContainer.BOTTOM_SHEET else SurfaceContainer.POPOVER
    SurfaceKind.FORM -> if (compact) SurfaceContainer.BOTTOM_SHEET else SurfaceContainer.CENTERED_SHEET
    SurfaceKind.EDITOR -> if (compact) SurfaceContainer.FULL_SCREEN else SurfaceContainer.DOCKED_SIDE
    SurfaceKind.TIMELINE -> if (compact) SurfaceContainer.FULL_SCREEN else SurfaceContainer.DOCKED_BOTTOM
    SurfaceKind.BROWSER -> SurfaceContainer.FULL_SCREEN
}

/**
 * Opens [content] in the container [kind] calls for on this screen width. Every container keeps clear of the
 * chrome registered in [LocalChromeObstacles] (rails, the top bar, a docked panel, a floating toolbox) wherever
 * it is and however many there are: a popover is placed beside the control that opened it ([placeDropDown]), a
 * sheet, card or docked panel takes the widest stretch the chrome leaves free ([ChromeRunLayer]); a full-screen
 * page is the whole screen by definition. [onDismiss] runs on the close button, a press outside it (light-dismiss
 * surfaces) and system Back alike. A picker may supply [fixedFooter] for tabs that must remain visible while its
 * body scrolls. A dialog that applies on close still applies however it closes.
 */
@Suppress("LongParameterList")
@Composable
fun ToolSurface(
    kind: SurfaceKind,
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    fixedFooter: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    when (containerFor(kind, isCompactWidth())) {
        SurfaceContainer.POPOVER -> AnchoredValuePopover(
            title, onDismiss, modifier, wide = kind == SurfaceKind.PICKER,
            fixedFooter = fixedFooter, content = content,
        )
        SurfaceContainer.BOTTOM_SHEET -> AppBottomSheet(
            title, onDismiss, modifier, largeTargets = kind == SurfaceKind.FORM,
            fixedFooter = fixedFooter, content = content,
        )
        SurfaceContainer.CENTERED_SHEET -> CenteredSheet(title, onDismiss, modifier, content)
        SurfaceContainer.FULL_SCREEN -> FullScreenPage(title, onDismiss, modifier, content)
        SurfaceContainer.DOCKED_SIDE -> DockedPanel(title, onDismiss, modifier, DockEdge.SIDE, content)
        SurfaceContainer.DOCKED_BOTTOM -> DockedPanel(title, onDismiss, modifier, DockEdge.BOTTOM, content)
    }
}

// ---- Back ---------------------------------------------------------------------------------------

/*
 * The open tool surfaces register in [OpenSurfaceHost] (OpenSurfaceHost.kt), which Back closes the top of and
 * which closes every light-dismiss surface a press lands outside of. [SurfaceBackStack] and
 * [LocalSurfaceBackStack] are its old names.
 */

/**
 * The trigger of a surface opening now: the control the press that opened it landed on, with its live bounds
 * ([surfaceTrigger], [rememberPressedTrigger]). An opener that does not report itself falls back to the press, padded
 * to a touch target, so tapping it again does not close and re-open the surface.
 */
@Composable
private fun rememberTriggerBounds(): () -> DropRect? = rememberPressedTrigger(TriggerHalfSize)

private val TriggerHalfSize = Gx.Space.s24

// ---- Anchor -------------------------------------------------------------------------------------

/**
 * Where the last press landed, in screen pixels: the control that opens a popover was just tapped,
 * so this is where that control is. Plain fields, not Compose state, so recording a press never
 * recomposes anything; a popover reads it once, when it opens.
 */
class SurfaceAnchor {
    var lastPress: Offset? = null
        internal set(value) {
            field = value
            // Every write is a press: stamped here so no caller (or test) can set a position without its time.
            lastPressAtMs = android.os.SystemClock.uptimeMillis()
        }
    internal var lastPressAtMs: Long = Long.MIN_VALUE
        private set

    /** [lastPress] while it is recent ([pressIsFresh]); null for a surface opened without a press. */
    fun freshPress(): Offset? =
        lastPress?.takeIf { pressIsFresh(lastPressAtMs, android.os.SystemClock.uptimeMillis()) }

    internal var origin: Offset = Offset.Zero
}

val LocalSurfaceAnchor = staticCompositionLocalOf { SurfaceAnchor() }

/**
 * Records every press anywhere under this node into [anchor], without consuming it (it watches the
 * Initial pass and only reads the event type), so the canvas and every control below see the same
 * touches as before.
 */
fun Modifier.trackSurfaceAnchor(anchor: SurfaceAnchor, restoreFocus: FocusRequester? = null): Modifier = composed {
    // The host's own [OpenSurfaceHost], read where this is applied (inside its provider): the same root node
    // also runs the outside-press observer, so a host that tracks the anchor gets "click away closes" with it.
    // [restoreFocus] is where focus goes when a press outside a text field takes it away (the keyboard rule).
    Modifier.openSurfaceObserver(LocalOpenSurfaceHost.current, restoreFocus).trackAnchorOnly(anchor)
}

private fun Modifier.trackAnchorOnly(anchor: SurfaceAnchor): Modifier = this
    .onGloballyPositioned { anchor.origin = it.positionOnScreen() }
    .pointerInput(anchor) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press) {
                    event.changes.firstOrNull()?.let { anchor.lastPress = anchor.origin + it.position }
                }
            }
        }
    }

// ---- Containers ---------------------------------------------------------------------------------

private val ScrimColor = Color.Black.copy(alpha = 0.32f)
private val HeaderHeight = Gx.Hit.Min
private val CloseTargetSize = Gx.Hit.Min
private val PopoverMinWidth = 240.dp

/** How far inside the safe area a popover stays on every side. */
private val PopoverEdgeMargin = Gx.Space.s16
private val PopoverWidth = 320.dp
private val WidePopoverWidth = 360.dp
private val SheetShape = Gx.Corner.Panel

/**
 * A full-size layer that only darkens the canvas: it handles no touch, so a press outside the surface goes on to
 * whatever is under it, and the surface closes through [OpenSurfaceHost]'s outside-press rule. It is composed first,
 * which would make a screen reader reach it before the surface's own title, so it is read last
 * ([SCRIM_TRAVERSAL_INDEX]); the surface has its own close button.
 */
@Composable
private fun Scrim() {
    Box(
        Modifier
            .fillMaxSize()
            .background(ScrimColor)
            .semantics { traversalIndex = SCRIM_TRAVERSAL_INDEX }
            .testTag("surface.scrim"),
    )
}

/** Read after the surface's own content, which has the default index of 0. */
internal const val SCRIM_TRAVERSAL_INDEX = 1f

/**
 * Marks a surface's own container as a pane named [title], read as one unit and before the scrim
 * behind it: a screen reader announces the surface as it opens and traverses its header, then its
 * content, in order.
 */
internal fun Modifier.surfacePane(title: String): Modifier =
    semantics { paneTitle = title; isTraversalGroup = true; traversalIndex = 0f }

/** Title and close button, shared by every container. */
@Composable
private fun SurfaceHeader(title: String, onDismiss: () -> Unit, back: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val closeDescription = stringResource(R.string.surface_close_named, title)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(HeaderHeight),
    ) {
        val close = @Composable {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(CloseTargetSize)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .semantics { contentDescription = closeDescription }
                    .testTag(if (back) "surface.back" else "surface.close"),
            ) {
                Icon(
                    painterResource(if (back) GraffuxIcons.Back else GraffuxIcons.Close),
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(Gx.Icon.Medium),
                )
            }
        }
        if (back) close()
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
                .padding(start = if (back) Gx.Space.s4 else Gx.Space.s16)
                .semantics { heading() },
        )
        if (!back) close()
    }
}

/** The scrolling body every container gives its content (the content never nests a lazy list). */
@Composable
private fun SurfaceBody(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(start = Gx.Space.s16, end = Gx.Space.s16, bottom = Gx.Space.s16),
        content = content,
    )
}

/** Swallows taps on a surface's own pixels so they never reach the canvas underneath. */
private fun Modifier.blockTouchThrough(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/**
 * A small card next to the control that opened it ([LocalSurfaceAnchor]): below that point when there is room,
 * else above or beside it, always clear of every registered chrome obstacle (rails, the top bar, a docked
 * panel, a floating toolbox) and inside the safe area ([AnchoredDropDown], [placeDropDown]). A card that had to
 * shrink scrolls inside the room it was given. With no press to anchor to it sits in the lower middle, where a
 * thumb reaches it. A tap outside closes it. [wide] gives a list picker more width than a single slider.
 */
@Suppress("LongParameterList")
@Composable
fun AnchoredValuePopover(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    fixedFooter: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val triggerBounds = rememberTriggerBounds()
    val anchorHolder = LocalSurfaceAnchor.current
    // Read once: the popover stays where it opened while the user works in it.
    val anchor = remember { anchorHolder.freshPress()?.let(::pressAnchor) }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true }.testTag("surface.popover.host")) {
        Scrim()
        AnchoredDropDown(
            anchor = anchor,
            preferredSide = if (anchor == null) DropSide.ABOVE else DropSide.BELOW,
            fallbackAnchor = { container -> pressAnchor(Offset(container.centerX, container.bottom)) },
            fillWidth = if (wide) WidePopoverWidth else PopoverWidth,
            minWidth = PopoverMinWidth,
            edgeInset = PopoverEdgeMargin,
        ) {
            Column(
                modifier = modifier
                    .widthIn(min = PopoverMinWidth, max = if (wide) WidePopoverWidth else PopoverWidth)
                    .background(colors.surface, Gx.Corner.Panel)
                    .border(Gx.Strokes.hair, colors.outlineVariant, Gx.Corner.Panel)
                    .openSurface(OpenSurfaceKind.LightDismiss, onDismiss, trigger = triggerBounds)
                    .blockTouchThrough()
                    .surfacePane(title)
                    .testTag("surface.popover"),
            ) {
                SurfaceHeader(title, onDismiss)
                if (fixedFooter == null) SurfaceBody(content = content) else {
                    SurfaceBody(modifier = Modifier.weight(1f, fill = false), content = content)
                    fixedFooter()
                }
            }
        }
    }
}

/**
 * A sheet up from the bottom edge, at most 85% of the screen tall, over a scrim that closes it. It spans the widest
 * stretch the registered chrome leaves free at its height ([ChromeRunLayer]), so it sits between the rails, wherever
 * they are, and never under the top bar. [largeTargets] raises the minimum touch target to 56dp for forms filled in
 * with a thumb.
 */
@Suppress("LongParameterList")
@Composable
fun AppBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    largeTargets: Boolean = false,
    fixedFooter: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val triggerBounds = rememberTriggerBounds()
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier.fillMaxSize().semantics { isTraversalGroup = true },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Scrim()
        ChromeRunLayer(vertical = RunVertical.BOTTOM, dock = RunDock.FILL) {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.85f)
                    .background(colors.surface, SheetShape)
                    .openSurface(OpenSurfaceKind.LightDismiss, onDismiss, trigger = triggerBounds)
                    .blockTouchThrough()
                    .navigationBarsPadding()
                    .imePadding()
                    .surfacePane(title)
                    .testTag("surface.sheet"),
            ) {
                // Grab pill, as on the carousel sheet.
                Box(Modifier.fillMaxWidth().padding(top = Gx.Space.s8), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(width = 32.dp, height = Gx.Space.s4)
                            .background(colors.outlineVariant, Gx.Corner.Control),
                    )
                }
                SurfaceHeader(title, onDismiss)
                val bodyModifier = if (fixedFooter == null) Modifier else Modifier.weight(1f, fill = false)
                if (largeTargets) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 56.dp) {
                        SurfaceBody(modifier = bodyModifier, content = content)
                    }
                } else {
                    SurfaceBody(modifier = bodyModifier, content = content)
                }
                fixedFooter?.invoke(this)
            }
        }
    }
}

/**
 * A centred modal card for a short form on a tablet, over a scrim that closes it. It is centred in the stretch the
 * registered chrome leaves free at its height ([ChromeRunLayer]), so it never sits under a rail.
 */
@Composable
fun CenteredSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val triggerBounds = rememberTriggerBounds()
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier.fillMaxSize().imePadding().semantics { isTraversalGroup = true },
        contentAlignment = Alignment.Center,
    ) {
        Scrim()
        ChromeRunLayer(vertical = RunVertical.CENTER, dock = RunDock.CENTER, maxWidth = CenteredSheetMaxWidth) {
            Column(
                modifier = modifier
                    .widthIn(min = 360.dp, max = CenteredSheetMaxWidth)
                    .heightIn(max = maxHeight * 0.85f)
                    .background(colors.surface, Gx.Corner.Panel)
                    .openSurface(OpenSurfaceKind.LightDismiss, onDismiss, trigger = triggerBounds)
                    .blockTouchThrough()
                    .surfacePane(title)
                    .testTag("surface.centered"),
            ) {
                SurfaceHeader(title, onDismiss)
                SurfaceBody(content = content)
            }
        }
    }
}

private val CenteredSheetMaxWidth = 560.dp

/** The whole screen, opaque, with a back button in the header. */
@Composable
fun FullScreenPage(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .openSurface(OpenSurfaceKind.Persistent, onDismiss)
            .blockTouchThrough()
            .safeDrawingPadding()
            .surfacePane(title)
            .testTag("surface.page"),
    ) {
        SurfaceHeader(title, onDismiss, back = true)
        SurfaceBody(Modifier.fillMaxWidth(), content = content)
    }
}

/** Which edge a [DockedPanel] sits on. */
enum class DockEdge {
    /** Down one side, at whichever end of the free width is nearer a screen edge. */
    SIDE,

    /** Along the bottom, across the width the chrome leaves free. */
    BOTTOM,
}

private val DockedSideWidth = 380.dp

/**
 * A panel docked to one edge with no scrim: the canvas beside it stays live and keeps taking strokes,
 * so an editor's changes preview on the artwork as they are made. It takes the widest stretch the registered
 * chrome leaves free ([ChromeRunLayer]): a side panel starts below the top bar and sits beside the rails, a bottom
 * panel runs between them.
 */
@Composable
fun DockedPanel(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    edge: DockEdge = DockEdge.SIDE,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val panel = when (edge) {
            DockEdge.SIDE -> Modifier.fillMaxWidth().fillMaxHeight()
            DockEdge.BOTTOM -> Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.4f)
        }
        ChromeRunLayer(
            vertical = if (edge == DockEdge.SIDE) RunVertical.FULL else RunVertical.BOTTOM,
            dock = if (edge == DockEdge.SIDE) RunDock.NEAR_EDGE else RunDock.FILL,
            maxWidth = if (edge == DockEdge.SIDE) DockedSideWidth else Dp.Unspecified,
        ) {
            Column(
                modifier = panel
                    .then(modifier)
                    .background(colors.surface)
                    .border(Gx.Strokes.hair, colors.outlineVariant)
                    .openSurface(OpenSurfaceKind.Persistent, onDismiss)
                    .blockTouchThrough()
                    .surfacePane(title)
                    .testTag("surface.docked"),
                verticalArrangement = Arrangement.Top,
            ) {
                SurfaceHeader(title, onDismiss)
                SurfaceBody(content = content)
            }
        }
    }
}

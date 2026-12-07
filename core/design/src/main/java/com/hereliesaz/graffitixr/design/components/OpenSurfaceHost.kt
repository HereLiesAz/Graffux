@file:Suppress("FunctionNaming")

package com.hereliesaz.graffitixr.design.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * One registry of everything that is open over the editor, and the one rule that closes it:
 * "no matter what, if I click away from something that is open, it should be closed immediately."
 * Contract: spec/chrome-layout.md, "Open surfaces".
 */

/** How an open surface answers a press outside it. */
enum class OpenSurfaceKind {
    /** Blocks the app behind it: an outside press neither closes it nor reaches anything it covers. */
    Modal,

    /** Closes the moment a press lands outside it (and outside its trigger). */
    LightDismiss,

    /** Stays open whatever is pressed (a docked panel, a full-screen page). */
    Persistent,

    /**
     * Closes on a press outside it like [LightDismiss], except a press on the canvas (not on a rail, the top bar, a
     * docked panel or any control): the brush's own sheet while the brush is in hand, which only hides while drawing.
     */
    StaysOverCanvas,
}

/**
 * One open surface. [bounds] answers live, in screen pixels, every rectangle that counts as "inside" (the surface
 * itself, and the control that opened it, so pressing the trigger does not close and re-open it). [dismiss] is the
 * surface's close button's own lambda, so closing it any way applies whatever closing applies.
 */
@Suppress("LongParameterList") // A registry record: each field is one fact the host reads on a press.
class OpenSurface(
    val id: Any,
    val kind: OpenSurfaceKind,
    val bounds: () -> List<DropRect>,
    val dismiss: () -> Unit,
    /** False for a surface whose own window or handler already answers Back: [OpenSurfaceHost.closeTop] skips it. */
    val backCloses: Boolean = true,
    /** The surface this one opened from, when the registration knows it; else it is inferred from [trigger]. */
    val parent: Any? = null,
    /** The surface's own rectangle alone (no trigger), for inferring which surface a [trigger] lies in. */
    val own: () -> DropRect? = { null },
    /** The control that opened the surface, alone (also part of [bounds]). */
    val trigger: () -> DropRect? = { null },
)

/**
 * The pure facts [surfacesToClose] decides from. [parent] is the surface this one opened from: a press inside a
 * child is a press inside its parent, so it does not close it. With no [parent], one is inferred when the [trigger]
 * (the control that opened this surface) lies in the [own] rectangle of a surface registered before it.
 */
data class SurfaceFacts(
    val id: Any,
    val kind: OpenSurfaceKind,
    val bounds: List<DropRect>,
    val parent: Any? = null,
    val own: DropRect? = null,
    val trigger: DropRect? = null,
)

/** True when [point] lies in [r] (left/top inclusive, right/bottom exclusive, as [DropRect] is). */
fun DropRect.containsPoint(point: Offset): Boolean =
    point.x >= left && point.x < right && point.y >= top && point.y < bottom

/**
 * The parent of each surface that has one, by id: the explicit [SurfaceFacts.parent], else the latest surface
 * registered before it whose [SurfaceFacts.own] rectangle holds the centre of its [SurfaceFacts.trigger].
 */
fun surfaceParents(surfaces: List<SurfaceFacts>): Map<Any, Any> {
    val parents = HashMap<Any, Any>()
    surfaces.forEachIndexed { index, facts ->
        val explicit = facts.parent
        val inferred = facts.trigger?.let { t ->
            val centre = Offset(t.centerX, t.centerY)
            surfaces.subList(0, index).lastOrNull { above -> above.own?.containsPoint(centre) == true }?.id
        }
        (explicit ?: inferred)?.let { parents[facts.id] = it }
    }
    return parents
}

/**
 * Which surfaces a press at [press] closes. [surfaces] run bottom to top, in opening order; the answer is top-most
 * first. Pure, so it is tested on the JVM.
 *
 *  - A [OpenSurfaceKind.LightDismiss] surface closes when the press is in none of its bounds, nor in the bounds of any
 *    surface that opened from it ([surfaceParents]): a press in a child is a press in its parent.
 *  - A [OpenSurfaceKind.StaysOverCanvas] surface closes like a light-dismiss one, except when [canvasPress] (the press
 *    is on the canvas, not on chrome or a control).
 *  - A [OpenSurfaceKind.Persistent] surface is never closed, and never blocks the ones below it.
 *  - A [OpenSurfaceKind.Modal] surface is never closed by a press and blocks every surface below it.
 *  - [modalActive] is a modal this registry does not know of (a platform dialog): nothing closes.
 */
fun surfacesToClose(
    surfaces: List<SurfaceFacts>,
    press: Offset,
    modalActive: Boolean = false,
    canvasPress: Boolean = false,
): List<Any> {
    if (modalActive) return emptyList()
    val parents = surfaceParents(surfaces)
    fun descendsFrom(id: Any, ancestor: Any): Boolean {
        val seen = HashSet<Any>()
        var at: Any? = parents[id]
        while (at != null && seen.add(at)) {
            if (at == ancestor) return true
            at = parents[at]
        }
        return false
    }
    fun pressedIn(s: SurfaceFacts) = s.bounds.any { r -> r.containsPoint(press) }
    return surfaces.takeLastWhile { it.kind != OpenSurfaceKind.Modal }
        .asReversed()
        .filter { s ->
            (s.kind == OpenSurfaceKind.LightDismiss || (s.kind == OpenSurfaceKind.StaysOverCanvas && !canvasPress)) &&
                !pressedIn(s) &&
                surfaces.none { d -> d.id != s.id && descendsFrom(d.id, s.id) && pressedIn(d) }
        }
        .map { it.id }
}

/**
 * The open surfaces, in the order they opened. It absorbs the old `SurfaceBackStack`: Back calls [closeTop], which
 * closes the most recently opened surface (of any kind) through its own dismiss, exactly as before; a press calls
 * [onPress], which closes the light-dismiss ones the press landed outside of.
 */
@Stable
class OpenSurfaceHost {
    private val entries = mutableStateListOf<OpenSurface>()
    private val controls = LinkedHashMap<Any, () -> DropRect?>()

    val isOpen: Boolean get() = entries.isNotEmpty()

    /**
     * Whether Back has something here to do: a surface that answers Back is open, or a modal is (which holds Back
     * without closing). A surface that closes on a press and not on Back must not claim it, or the layer below it
     * (the active panel, the sheet, a window) would never see Back.
     */
    val backOpen: Boolean get() = entries.any { it.backCloses || it.kind == OpenSurfaceKind.Modal }

    /** How many surfaces are open. */
    val size: Int get() = entries.size

    /** Back: the most recently opened surface's dismiss. */
    fun closeTop() {
        entries.lastOrNull { it.backCloses }?.dismiss?.invoke()
    }

    fun register(surface: OpenSurface) {
        entries.add(surface)
    }

    fun unregister(surface: OpenSurface) {
        entries.remove(surface)
    }

    /**
     * Whether a screen point is on the canvas: not on a rail, the top bar, a docked panel (the host sets it from its
     * chrome obstacles). A press on a registered control is never a canvas press either.
     */
    var canvasAt: (Offset) -> Boolean = { true }

    /** True when [press] lies inside any open surface of any kind (a persistent or modal one too). */
    fun isInsideAnySurface(press: Offset): Boolean =
        entries.toList().any { s -> s.bounds().any { it.containsPoint(press) } }

    // ---- Controls: where the things that open a surface are, so a press on one is "inside" it -------------------

    /** How many controls report themselves ([surfaceTrigger]). */
    val controlCount: Int get() = controls.size

    /** Reports control [key]'s live bounds; replaces an earlier report under the same key. */
    fun registerControl(key: Any, bounds: () -> DropRect?) {
        controls[key] = bounds
    }

    fun unregisterControl(key: Any) {
        controls.remove(key)
    }

    /** The control the latest first press landed on (the smallest one under it), or null. */
    var lastPressedControl: Any? = null
        private set

    private var lastPressAtMs: Long = Long.MIN_VALUE

    /**
     * The control the latest press landed on, but only while that press is recent ([pressIsFresh]): a surface opened
     * without a press (the keyboard, TalkBack's click) must not hang from whatever was tapped long before.
     */
    fun freshPressedControl(): Any? =
        lastPressedControl.takeIf { pressIsFresh(lastPressAtMs, android.os.SystemClock.uptimeMillis()) }

    /** Control [key]'s bounds now; null once it has left composition. */
    fun controlBounds(key: Any): DropRect? = controls[key]?.invoke()

    /** Records which control [press] landed on, for the surface that press opens ([rememberPressedTrigger]). */
    fun notePress(press: Offset) {
        lastPressAtMs = android.os.SystemClock.uptimeMillis()
        lastPressedControl = controls.entries
            .mapNotNull { (key, bounds) -> bounds()?.takeIf { it.containsPoint(press) }?.let { key to it } }
            .minByOrNull { (_, r) -> r.width * r.height }
            ?.first
    }

    /**
     * A press at [press] (screen pixels): closes, top-most first and synchronously, what [surfacesToClose] names.
     * Returns the ids it closed.
     */
    fun onPress(press: Offset): List<Any> {
        notePress(press)
        val open = entries.toList()
        val ids = surfacesToClose(
            open.map { SurfaceFacts(it.id, it.kind, it.bounds(), it.parent, it.own(), it.trigger()) },
            press,
            canvasPress = lastPressedControl == null && canvasAt(press),
        )
        ids.forEach { id -> open.firstOrNull { it.id == id }?.dismiss?.invoke() }
        return ids
    }
}

/** The old name; the registry is the same object. */
typealias SurfaceBackStack = OpenSurfaceHost

/** The host's [OpenSurfaceHost]. The default is one nobody reads, so Back is then the host's. */
val LocalOpenSurfaceHost = staticCompositionLocalOf { OpenSurfaceHost() }

/** The old name for [LocalOpenSurfaceHost]. */
val LocalSurfaceBackStack = LocalOpenSurfaceHost

/**
 * The surface the content being composed lives in, when it has said so ([OpenSurfaceScope]): a surface registered
 * inside it is its child, so a press in the child does not close it.
 */
val LocalOpenSurfaceParent = compositionLocalOf<Any?> { null }

/**
 * Marks [content] as living inside the surface registered under [id] (`Modifier.openSurface(id = id)`): every surface
 * registered in it, a pop-up it posts to the root layer included ([InOverlay]), becomes that surface's child.
 */
@Composable
fun OpenSurfaceScope(id: Any, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalOpenSurfaceParent provides id, content = content)
}

/**
 * Registers this element as an open surface while it is composed: its screen bounds (plus [trigger], the control
 * that opened it, when known) are what a press must land in to leave it open. Apply it to the drawn surface.
 * [dismiss] should be the surface's close button's lambda.
 */
// Every parameter but the kind and dismiss is optional wiring a surface may or may not need.
@Suppress("LongParameterList")
fun Modifier.openSurface(
    kind: OpenSurfaceKind,
    dismiss: () -> Unit,
    trigger: () -> DropRect? = { null },
    id: Any? = null,
    /** False where the host's own Back layer already answers Back for this surface (a menu panel). */
    backCloses: Boolean = true,
    /** The surface this one opened from; null takes [LocalOpenSurfaceParent], else infers it from [trigger]. */
    parent: Any? = null,
    /**
     * The part of the surface's own rectangle that counts as inside: a full-window surface that must not claim the
     * chrome drawn over it (see [subtractRects]). Null is the whole rectangle.
     */
    region: ((DropRect) -> List<DropRect>)? = null,
): Modifier = composed {
    val host = LocalOpenSurfaceHost.current
    val latestRegion = rememberUpdatedState(region)
    val key = id ?: remember { Any() }
    val parentId = parent ?: LocalOpenSurfaceParent.current
    val latestDismiss = rememberUpdatedState(dismiss)
    val latestTrigger = rememberUpdatedState(trigger)
    val own = remember { mutableStateOf<DropRect?>(null) }
    DisposableEffect(host, key, kind, backCloses, parentId) {
        val surface = OpenSurface(
            id = key,
            kind = kind,
            bounds = {
                val r = own.value
                val inside = if (r == null) emptyList() else latestRegion.value?.invoke(r) ?: listOf(r)
                inside + listOfNotNull(latestTrigger.value())
            },
            dismiss = { latestDismiss.value() },
            backCloses = backCloses,
            parent = parentId,
            own = { own.value },
            trigger = { latestTrigger.value() },
        )
        host.register(surface)
        onDispose { host.unregister(surface) }
    }
    Modifier.onGloballyPositioned { own.value = it.screenBounds() }
}

/** [base] with every rectangle of [holes] cut out of it: the pieces left, which together cover what is not a hole. */
fun subtractRects(base: DropRect, holes: List<DropRect>): List<DropRect> {
    var pieces = listOf(base)
    for (h in holes) {
        pieces = pieces.flatMap { p ->
            val cut = p.intersect(h)
            if (cut == null || cut.isEmpty) {
                listOf(p)
            } else {
                listOf(
                    DropRect(p.left, p.top, p.right, cut.top),
                    DropRect(p.left, cut.bottom, p.right, p.bottom),
                    DropRect(p.left, cut.top, cut.left, cut.bottom),
                    DropRect(cut.right, cut.top, p.right, cut.bottom),
                ).filter { !it.isEmpty }
            }
        }
    }
    return pieces
}

/**
 * Reports this control's live screen bounds to the host while it is composed, so a press on it is known to be on the
 * control that opens a surface: [rememberPressedTrigger] hands the surface that rectangle as its trigger, and a press
 * on the control toggles the surface instead of closing and re-opening it. Apply it to the control's own touch target.
 */
fun Modifier.surfaceTrigger(): Modifier = composed {
    val host = LocalOpenSurfaceHost.current
    val key = remember { Any() }
    val bounds = remember { mutableStateOf<DropRect?>(null) }
    DisposableEffect(host, key) {
        host.registerControl(key) { bounds.value }
        onDispose { host.unregisterControl(key) }
    }
    Modifier.onGloballyPositioned { bounds.value = it.screenBounds() }
}

/**
 * The trigger of a surface that is opening now: the control the press that opened it landed on ([surfaceTrigger]), its
 * live bounds (null once it has left composition, so a control that went away leaves no dead zone behind). With
 * [fallbackHalfSize] and no registered control under that press, the press itself padded to a square that size, for
 * an opener that does not report itself.
 */
@Composable
fun rememberPressedTrigger(fallbackHalfSize: Dp? = null): () -> DropRect? {
    val host = LocalOpenSurfaceHost.current
    val key = remember { host.freshPressedControl() }
    val anchorHolder = LocalSurfaceAnchor.current
    val pressed = remember { anchorHolder.freshPress() }
    val half = with(LocalDensity.current) { fallbackHalfSize?.toPx() }
    return {
        key?.let { host.controlBounds(it) }
            ?: if (key == null && pressed != null && half != null) {
                DropRect(pressed.x - half, pressed.y - half, pressed.x + half, pressed.y + half)
            } else {
                null
            }
    }
}

/**
 * Registers a modal (a dialog, the project gate, the quick menu) while it is composed, so nothing under it is
 * closed by a press and a light-dismiss surface below it stays put. It does not change Back: whatever already
 * answers Back for it (its own window, its own BackHandler) still does.
 */
@Composable
fun RegisterModalSurface(dismiss: () -> Unit = {}) =
    RegisterOpenSurface(OpenSurfaceKind.Modal, dismiss, backCloses = false)

@Composable
internal fun RegisterOpenSurface(
    kind: OpenSurfaceKind,
    dismiss: () -> Unit,
    backCloses: Boolean = true,
    bounds: () -> List<DropRect> = { emptyList() },
) {
    val host = LocalOpenSurfaceHost.current
    val latest = rememberUpdatedState(dismiss)
    val latestBounds = rememberUpdatedState(bounds)
    DisposableEffect(host, kind) {
        val surface = OpenSurface(
            id = Any(),
            kind = kind,
            bounds = { latestBounds.value() },
            dismiss = { latest.value() },
            backCloses = backCloses,
        )
        host.register(surface)
        onDispose { host.unregister(surface) }
    }
}

/**
 * The one root observer. It watches the Initial pass, acts on the first DOWN only (a drag that starts inside never
 * closes anything, and a second finger does not either), consumes nothing, so the press goes on to whatever
 * is under it exactly as if no surface were open.
 *
 * The keyboard rule rides on the same press: a press outside every open surface takes focus off whatever text field
 * holds it and hides the soft keyboard ([restoreFocus], when given, takes the focus instead of nothing, so a hardware
 * keyboard's shortcuts keep a target). A press inside a surface leaves the field alone. A text field does not report
 * its bounds to an ancestor, so a press on the field itself drops its focus too and the field's own tap takes it back.
 */
fun Modifier.openSurfaceObserver(host: OpenSurfaceHost, restoreFocus: FocusRequester? = null): Modifier = composed {
    val origin = remember { mutableStateOf(Offset.Zero) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val latestRestore = rememberUpdatedState(restoreFocus)
    Modifier
        .onGloballyPositioned { origin.value = it.positionOnScreen() }
        .pointerInput(host) {
            awaitPointerEventScope {
                var anyDown = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val nowDown = event.changes.any { it.pressed }
                    if (!anyDown && nowDown) {
                        val first = event.changes.firstOrNull { it.pressed }
                        if (first != null) {
                            val at = origin.value + first.position
                            val blur = !host.isInsideAnySurface(at)
                            host.onPress(at)
                            if (blur) {
                                val restore = latestRestore.value
                                if (restore != null) {
                                    runCatching { restore.requestFocus() }
                                } else {
                                    focusManager.clearFocus(force = true)
                                }
                                keyboard?.hide()
                            }
                        }
                    }
                    anyDown = nowDown
                }
            }
        }
}

/** How long after a press a surface opening still counts as that press's doing. */
internal const val PRESS_FRESH_MS = 2000L

/** Whether a press at [pressedAtMs] is recent enough at [nowMs] to be what opened a surface. */
internal fun pressIsFresh(pressedAtMs: Long, nowMs: Long): Boolean = nowMs - pressedAtMs in 0..PRESS_FRESH_MS

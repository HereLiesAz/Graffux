@file:Suppress("FunctionNaming")

package com.hereliesaz.graffitixr.design.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen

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
}

/**
 * One open surface. [bounds] answers live, in screen pixels, every rectangle that counts as "inside" (the surface
 * itself, and the control that opened it, so pressing the trigger does not close and re-open it). [dismiss] is the
 * surface's close button's own lambda, so closing it any way applies whatever closing applies.
 */
class OpenSurface(
    val id: Any,
    val kind: OpenSurfaceKind,
    val bounds: () -> List<DropRect>,
    val dismiss: () -> Unit,
    val closeOnOutsidePress: Boolean = true,
    /** False for a surface whose own window or handler already answers Back: [OpenSurfaceHost.closeTop] skips it. */
    val backCloses: Boolean = true,
)

/** The pure facts [surfacesToClose] decides from. */
data class SurfaceFacts(
    val id: Any,
    val kind: OpenSurfaceKind,
    val bounds: List<DropRect>,
    val closeOnOutsidePress: Boolean = true,
)

/** True when [point] lies in [r] (left/top inclusive, right/bottom exclusive, as [DropRect] is). */
fun DropRect.containsPoint(point: Offset): Boolean =
    point.x >= left && point.x < right && point.y >= top && point.y < bottom

/**
 * Which surfaces a press at [press] closes. [surfaces] run bottom to top, in opening order; the answer is top-most
 * first. Pure, so it is tested on the JVM.
 *
 *  - A [OpenSurfaceKind.LightDismiss] surface closes when the press is in none of its bounds and its
 *    [SurfaceFacts.closeOnOutsidePress] is set.
 *  - A [OpenSurfaceKind.Persistent] surface is never closed, and never blocks the ones below it.
 *  - A [OpenSurfaceKind.Modal] surface is never closed by a press and blocks every surface below it.
 *  - [modalActive] is a modal this registry does not know of (a platform dialog): nothing closes.
 */
fun surfacesToClose(surfaces: List<SurfaceFacts>, press: Offset, modalActive: Boolean = false): List<Any> {
    if (modalActive) return emptyList()
    val closing = ArrayList<Any>()
    for (s in surfaces.asReversed()) {
        when (s.kind) {
            OpenSurfaceKind.Modal -> return closing
            OpenSurfaceKind.Persistent -> Unit
            OpenSurfaceKind.LightDismiss ->
                if (s.closeOnOutsidePress && s.bounds.none { it.containsPoint(press) }) closing += s.id
        }
    }
    return closing
}

/**
 * The open surfaces, in the order they opened. It absorbs the old `SurfaceBackStack`: Back calls [closeTop], which
 * closes the most recently opened surface (of any kind) through its own dismiss, exactly as before; a press calls
 * [onPress], which closes the light-dismiss ones the press landed outside of.
 */
@Stable
class OpenSurfaceHost {
    private val entries = mutableStateListOf<OpenSurface>()

    val isOpen: Boolean get() = entries.isNotEmpty()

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
     * A press at [press] (screen pixels): closes, top-most first and synchronously, what [surfacesToClose] names.
     * Returns the ids it closed.
     */
    fun onPress(press: Offset): List<Any> {
        val open = entries.toList()
        val ids = surfacesToClose(open.map { SurfaceFacts(it.id, it.kind, it.bounds(), it.closeOnOutsidePress) }, press)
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
 * Registers this element as an open surface while it is composed: its screen bounds (plus [trigger], the control
 * that opened it, when known) are what a press must land in to leave it open. Apply it to the drawn surface.
 * [dismiss] should be the surface's close button's lambda.
 */
fun Modifier.openSurface(
    kind: OpenSurfaceKind,
    dismiss: () -> Unit,
    closeOnOutsidePress: Boolean = true,
    trigger: () -> DropRect? = { null },
    id: Any? = null,
): Modifier = composed {
    val host = LocalOpenSurfaceHost.current
    val key = id ?: remember { Any() }
    val latestDismiss = rememberUpdatedState(dismiss)
    val latestTrigger = rememberUpdatedState(trigger)
    val own = remember { mutableStateOf<DropRect?>(null) }
    DisposableEffect(host, key, kind, closeOnOutsidePress) {
        val surface = OpenSurface(
            id = key,
            kind = kind,
            bounds = { listOfNotNull(own.value, latestTrigger.value()) },
            dismiss = { latestDismiss.value() },
            closeOnOutsidePress = closeOnOutsidePress,
        )
        host.register(surface)
        onDispose { host.unregister(surface) }
    }
    Modifier.onGloballyPositioned { own.value = it.screenBounds() }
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
    closeOnOutsidePress: Boolean = true,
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
            closeOnOutsidePress = closeOnOutsidePress,
            backCloses = backCloses,
        )
        host.register(surface)
        onDispose { host.unregister(surface) }
    }
}

/**
 * The one root observer. It watches the Initial pass, acts on the first DOWN only (a drag that starts inside never
 * closes anything, and a second finger does not either), and consumes nothing, so the press goes on to whatever
 * is under it exactly as if no surface were open.
 */
fun Modifier.openSurfaceObserver(host: OpenSurfaceHost): Modifier = composed {
    val origin = remember { mutableStateOf(Offset.Zero) }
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
                        if (first != null) host.onPress(origin.value + first.position)
                    }
                    anyDown = nowDown
                }
            }
        }
}

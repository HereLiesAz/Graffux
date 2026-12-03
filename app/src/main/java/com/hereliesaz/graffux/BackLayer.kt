package com.hereliesaz.graffux

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.hereliesaz.graffitixr.feature.editor.ProjectGateState

/**
 * One piece of chrome that system Back can close: [open] says whether it is up, [close] shuts it.
 *
 * MainActivity lists them topmost first, and a single BackHandler closes the first one open, so
 * Back unwinds menu -> layer menu -> window -> panel -> sheet instead of leaving the app from under
 * an open panel. Only when nothing is open does Back reach the Activity.
 */
internal class BackLayer(val open: Boolean, val close: () -> Unit)

/** Back's layer for the open surfaces: up while one of them answers Back, and then it closes the newest of those. */
internal fun surfaceBackLayer(host: com.hereliesaz.graffitixr.design.components.OpenSurfaceHost): BackLayer =
    BackLayer(host.backOpen) { host.closeTop() }

/** The layer Back should close now, or null when nothing is open. */
internal fun List<BackLayer>.topmost(): BackLayer? = firstOrNull { it.open }

/**
 * When each window flag opened, so Back can close them latest-opened first (the most recently
 * opened is the one on top). Plain (non-state) bookkeeping, updated during
 * composition by [track].
 */
internal class WindowOpenOrder {
    private var next = 0L
    private val openedAt = HashMap<String, Long>()

    /** Records [key] as opened now (the first time [open] is seen true) or forgets it once shut. */
    fun track(key: String, open: Boolean) {
        if (open) openedAt.getOrPut(key) { next++ } else openedAt.remove(key)
    }

    /**
     * [windows] (key to its Back layer), topmost first: the latest opened first; ones not tracked
     * as open go last, in their given order.
     */
    fun topFirst(windows: List<Pair<String, BackLayer>>): List<BackLayer> {
        windows.forEach { (key, layer) -> track(key, layer.open) }
        return windows.sortedByDescending { (key, _) -> openedAt[key] ?: -1L }.map { it.second }
    }
}

/** The workspace toolboxes that are shown (a [shown] flag per id) with their actions panel open in [expansion]. */
internal fun toolboxIdsOpen(shown: List<Pair<String, Boolean>>, expansion: Map<String, Boolean>): List<String> =
    shown.filter { (id, on) -> on && expansion[id] == true }.map { it.first }

/** What is modal over the editor right now, as far as system Back is concerned. */
internal data class ModeBackState(
    /** A long operation (export, merge, flatten, duplicate) is running behind the progress scrim. */
    val loading: Boolean = false,
    /** The interface is hidden for full-screen art (four-finger tap). */
    val uiHidden: Boolean = false,
    /** Animation Assist is open. */
    val animationOpen: Boolean = false,
    /** A Distort or Warp session is open on the active layer (its deformation is already in the pixels). */
    val warpSession: Boolean = false,
)

/** A running operation or hidden UI is up: the modes that outrank every other piece of chrome ([BackOwner.MODE]). */
internal val ModeBackState.aboveChrome: Boolean get() = loading || uiHidden

/** What Back does for each mode in [ModeBackState]: each leaves the mode, asks, or says why it cannot. */
internal class ModeBackActions(
    /** Back during a long operation: ask to stop it when it can be stopped, else say it cannot. */
    val onLoading: () -> Unit,
    /** Back with the interface hidden: bring it back. */
    val restoreUi: () -> Unit,
    val closeAnimation: () -> Unit,
    /** Back inside a Warp or Distort session: ask whether to apply or discard it. */
    val askWarp: () -> Unit,
)

/**
 * The modes that sit above all other chrome: a running operation (its scrim covers everything, so Back must not
 * reach anything under it) and hidden UI (nothing else is on screen to close). Topmost first.
 */
internal fun modeBackLayersAbove(state: ModeBackState, actions: ModeBackActions): List<BackLayer> = listOf(
    BackLayer(state.loading, actions.onLoading),
    BackLayer(state.uiHidden, actions.restoreUi),
)

/**
 * The modes that sit under the menus, sheets and windows (Back closes those first, one level at a time): the
 * Animation window, then a Warp session.
 */
internal fun modeBackLayersBelow(state: ModeBackState, actions: ModeBackActions): List<BackLayer> = listOf(
    BackLayer(state.animationOpen, actions.closeAnimation),
    BackLayer(state.warpSession, actions.askWarp),
)

/**
 * Which way the Settings screen was entered, so a page opened from it hands the user back to it. MainActivity keeps
 * its original shape: Settings is a flag, and a page opened from it first sets the flag false and then raises its own
 * (`showSettings = false; showRailDesigner = true`). Setting the flag false therefore only *parks* Settings
 * ([returnToSettings]); [settle] runs once the frame's flags are in: a page is up, so the return is armed; no page
 * is up, so it was a plain close; the page has gone, so Settings comes back. A page opened from somewhere else (the
 * View menu's Rail designer) never parks Settings, so it is never reopened.
 */
internal data class SettingsNav(
    val settingsOpen: Boolean = false,
    val returnToSettings: Boolean = false,
    val armed: Boolean = false,
) {
    /** What `showSettings = visible` does. */
    fun set(visible: Boolean) =
        if (visible) {
            SettingsNav(settingsOpen = true)
        } else {
            SettingsNav(returnToSettings = settingsOpen || returnToSettings)
        }

    /** What `showSettings` reads: open, or parked and its page has closed. */
    fun visible(pageOpen: Boolean) = settingsOpen || (returnToSettings && armed && !pageOpen)

    /** Resolve a parked Settings against whether one of its pages is up this frame. */
    fun settle(pageOpen: Boolean): SettingsNav = when {
        !returnToSettings -> this
        pageOpen -> if (armed) this else copy(armed = true)
        armed -> SettingsNav(settingsOpen = true)
        else -> SettingsNav()
    }

    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<SettingsNav, Boolean>(
            save = { listOf(it.settingsOpen, it.returnToSettings, it.armed) },
            restore = { SettingsNav(it[0], it[1], it[2]) },
        )
    }
}

/** `var showSettings by SettingsVisibility(...)`: the flag MainActivity has always had, backed by [SettingsNav]. */
internal class SettingsVisibility(private val read: () -> Boolean, private val write: (Boolean) -> Unit) {
    operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): Boolean = read()
    operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Boolean) = write(value)
}

/**
 * Who answers system Back, topmost first. Compose hands Back to the handler registered last, so which of several
 * enabled handlers won used to depend on the order the screens first composed in: Settings, the Rail designer, the
 * project gate and an expanded hero card each registered their own after MainActivity's list, and so shadowed the
 * running-operation and hidden-UI layers that spec/chrome-layout.md puts above all other chrome. Now exactly one owner
 * is the [BackOwners.top], and a handler is enabled only while its own owner is on top ([OwnedBackHandler]).
 */
internal enum class BackOwner {
    /** A running long operation or hidden UI: MainActivity's list (its first two layers) answers, over everything. */
    MODE,

    /**
     * The first-run front door ([FrontDoor]): no project is open, so there is nothing to go back to. No handler is
     * enabled, and Back leaves the app as it does from any root screen (the door is a modal surface, which on its own
     * would hold Back up and swallow it).
     */
    FRONT_DOOR,

    /** The cancellable project dialog (File > New over an open project). */
    PROJECT_GATE,

    /** The New project sheet ([NewProjectSheet]): Back closes the sheet only, whatever is open behind it. */
    NEW_SHEET,

    /** The Rail designer page. */
    RAIL_DESIGNER,

    /** The Settings screen. */
    SETTINGS,

    /** The expanded hero card (a card grown in place inside the sheet). */
    HERO_CARD,

    /** Everything else: MainActivity's list (menus, windows, panels, the sheet, Animation, Warp) and armed prompts. */
    EDITOR,
}

/**
 * The Back layer of the open workspace toolboxes ([toolboxIdsOpen]): one Back folds one toolbox, the last in [open]'s
 * order (the order MainActivity lists them in; the expansion state keeps no opened-at order), not all of them, so Back
 * unwinds one thing at a time.
 */
internal fun toolboxBackLayer(open: List<String>, fold: (String) -> Unit): BackLayer =
    BackLayer(open.isNotEmpty()) { open.lastOrNull()?.let(fold) }

/** What is up now, as far as Back's owner is concerned (see [BackOwner]). */
internal data class BackOwners(
    val longOperationOrHiddenUi: Boolean = false,
    val frontDoor: Boolean = false,
    val cancellableProjectGate: Boolean = false,
    val newSheet: Boolean = false,
    val railDesigner: Boolean = false,
    val settings: Boolean = false,
    val expandedHeroCard: Boolean = false,
) {
    /** The one owner Back goes to: the first of [BackOwner]'s order that is up, else [BackOwner.EDITOR]. */
    val top: BackOwner
        get() = when {
            longOperationOrHiddenUi -> BackOwner.MODE
            frontDoor -> BackOwner.FRONT_DOOR
            cancellableProjectGate -> BackOwner.PROJECT_GATE
            newSheet -> BackOwner.NEW_SHEET
            railDesigner -> BackOwner.RAIL_DESIGNER
            settings -> BackOwner.SETTINGS
            expandedHeroCard -> BackOwner.HERO_CARD
            else -> BackOwner.EDITOR
        }
}

/**
 * The owners that are up, from the state MainActivity (and the tests of its order) hold: the one place that decides
 * what counts as a running operation or hidden UI, the front door, or a cancellable project dialog.
 */
internal fun backOwnersFor(
    modes: ModeBackState,
    gate: ProjectGateState?,
    railDesigner: Boolean,
    settings: Boolean,
    expandedHeroCard: Boolean,
): BackOwners = BackOwners(
    longOperationOrHiddenUi = modes.aboveChrome,
    frontDoor = gate != null && frontDoorApplies(gate),
    cancellableProjectGate = gate?.cancellable == true,
    railDesigner = railDesigner,
    settings = settings,
    expandedHeroCard = expandedHeroCard,
)

/**
 * The current [BackOwner.top], provided by MainActivity; null (a preview or a test of one screen) leaves every
 * handler on.
 */
internal val LocalBackOwner = compositionLocalOf<BackOwner?> { null }

/** Whether [owner] is the one Back goes to under [top]. A null [top] (nobody coordinating) means yes. */
internal fun backOwnedBy(top: BackOwner?, owner: BackOwner): Boolean = top == null || top == owner

/**
 * A [BackHandler] that answers only while [owner] is [LocalBackOwner]'s top, so the order is not the composition
 * order.
 */
@Suppress("FunctionNaming")
@Composable
internal fun OwnedBackHandler(owner: BackOwner, enabled: Boolean = true, onBack: () -> Unit) {
    BackHandler(enabled = enabled && backOwnedBy(LocalBackOwner.current, owner), onBack = onBack)
}

/**
 * MainActivity's one list handler ([BackLayer]s, topmost first). It answers while [top] is [BackOwner.MODE] (the list's
 * first layers are the running operation and hidden UI) or [BackOwner.EDITOR]; a screen above them owns Back itself.
 * With nothing open it is off, so Back reaches the Activity.
 */
@Suppress("FunctionNaming")
@Composable
internal fun EditorBackHandler(layers: List<BackLayer>, top: BackOwner) {
    BackHandler(enabled = (top == BackOwner.MODE || top == BackOwner.EDITOR) && layers.any { it.open }) {
        layers.topmost()?.close?.invoke()
    }
}

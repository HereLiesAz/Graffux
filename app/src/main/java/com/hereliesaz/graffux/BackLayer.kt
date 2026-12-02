package com.hereliesaz.graffux

/**
 * One piece of chrome that system Back can close: [open] says whether it is up, [close] shuts it.
 *
 * MainActivity lists them topmost first, and a single BackHandler closes the first one open, so
 * Back unwinds menu -> layer menu -> window -> panel -> sheet instead of leaving the app from under
 * an open panel. Only when nothing is open does Back reach the Activity.
 */
internal class BackLayer(val open: Boolean, val close: () -> Unit)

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
 * Which way the Settings screen was entered, so a page opened from it hands the user back to it. Settings hides
 * itself while its Canvas size, Background or Rail designer page is up (they open over the editor), and
 * [closeSub] puts it back; a page opened from somewhere else (the View menu's Rail designer) leaves it shut.
 */
internal data class SettingsNav(val settingsOpen: Boolean = false, val returnToSettings: Boolean = false) {
    fun openSettings() = SettingsNav(settingsOpen = true)
    fun closeSettings() = SettingsNav()

    /** A page opened from Settings: Settings steps aside and remembers to come back. */
    fun openSubFromSettings() = SettingsNav(settingsOpen = false, returnToSettings = settingsOpen)

    /** The page closed: back into Settings if that is where it came from. */
    fun closeSub() = SettingsNav(settingsOpen = settingsOpen || returnToSettings, returnToSettings = false)

    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<SettingsNav, Boolean>(
            save = { listOf(it.settingsOpen, it.returnToSettings) },
            restore = { SettingsNav(it[0], it[1]) },
        )
    }
}

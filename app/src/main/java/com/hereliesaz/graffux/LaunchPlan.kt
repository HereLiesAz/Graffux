package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.GraffitiProject
import com.hereliesaz.graffitixr.feature.editor.ProjectGateState

/** How many projects the New sheet's Recent strip shows. */
internal const val RECENT_LIMIT = 4

/** Where a launch lands (spec/chrome-restructure.md, stage 2). */
internal sealed interface LaunchPlan {
    /**
     * No project to open: the first-run door. [loadFailed] is true when a project exists but could not be opened, so
     * the door is shown with the failure noticed rather than as if nothing had ever been made.
     */
    data class FirstRun(val loadFailed: Boolean = false) : LaunchPlan

    /** Open the most recent project directly, no Project dialog. */
    data class Open(val projectId: String) : LaunchPlan
}

/**
 * The projects a launch or the Recent strip may offer: newest first, never one in [trashed] (decision D8, the
 * 14-day trash), at most [limit].
 */
internal fun recentProjects(
    projects: List<GraffitiProject>,
    trashed: Set<String> = emptySet(),
    limit: Int = RECENT_LIMIT,
): List<GraffitiProject> =
    projects.filter { it.id !in trashed }.sortedByDescending { it.lastModified }.take(limit)

/** What a launch does: open the newest live project, else the first-run door ([loadFailed] noticed on it). */
internal fun launchPlan(
    projects: List<GraffitiProject>,
    trashed: Set<String> = emptySet(),
    loadFailed: Boolean = false,
): LaunchPlan {
    val newest = recentProjects(projects, trashed, limit = 1).firstOrNull()
    return if (newest == null || loadFailed) {
        LaunchPlan.FirstRun(loadFailed = loadFailed)
    } else {
        LaunchPlan.Open(newest.id)
    }
}

/**
 * Whether a blank project chosen on the New sheet can be created now: [pending] is set, the project dialog's state
 * is up (the sheet asks the view-model for it), and no create is already running. A project is an empty, unbounded
 * workspace, so there is nothing to size.
 */
internal fun blankDue(pending: Boolean, gate: ProjectGateState?): Boolean =
    pending && gate != null && gate.busyLabel == null

/**
 * [ref] if some layer in [layers] still has that id, else null: a menu or editor opened for a layer that has since
 * gone (deleted, undone, removed by a co-op peer) must close rather than linger on an id nothing answers to.
 */
internal fun staleLayerRef(ref: String?, layers: List<com.hereliesaz.graffitixr.common.model.Layer>): String? =
    ref?.takeIf { id -> layers.any { it.id == id } }

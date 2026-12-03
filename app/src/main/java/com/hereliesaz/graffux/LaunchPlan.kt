package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.GraffitiProject
import com.hereliesaz.graffitixr.feature.editor.DOCUMENT_CATEGORIES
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

/** A canvas size in pixels. */
internal data class PresetSize(val width: Int, val height: Int)

/** The three sizes the New sheet offers; More options keeps the full form. */
internal enum class NewProjectPreset {
    /** This screen's own size, as projects have always opened. */
    SCREEN,

    /** A square: the dialog's own "Post, square" template. */
    SQUARE,

    /** Print size: the dialog's own "Poster" paper template. Nothing wall-mode specific. */
    WALL_POSTER,
    ;

    /** The pixel size of this preset on a screen of [screenWidth] x [screenHeight] (the gate's defaults). */
    fun size(screenWidth: Int, screenHeight: Int): PresetSize = when (this) {
        SCREEN -> PresetSize(screenWidth, screenHeight)
        SQUARE -> template("Instagram", "Post, square") ?: PresetSize(screenWidth, screenWidth)
        WALL_POSTER -> template("Paper", "Poster") ?: PresetSize(screenWidth, screenHeight)
    }

    private fun template(category: String, namePrefix: String): PresetSize? =
        DOCUMENT_CATEGORIES.firstOrNull { it.name == category }
            ?.templates?.firstOrNull { it.name.startsWith(namePrefix) }
            ?.let { PresetSize(it.widthPx, it.heightPx) }

    companion object {
        /** The preset stored under [name] (it survives recreation as its name), or null. */
        fun fromName(name: String?): NewProjectPreset? = entries.firstOrNull { it.name == name }
    }
}

/**
 * The size to create with now for a preset chosen from the New sheet, or null while it must wait: no preset chosen,
 * the project dialog's state not up yet (the sheet asks the view-model for it), or a create already running.
 */
internal fun presetDue(presetName: String?, gate: ProjectGateState?): PresetSize? =
    gate?.takeIf { it.busyLabel == null }?.let { open ->
        NewProjectPreset.fromName(presetName)?.size(open.defaultWidth, open.defaultHeight)
    }

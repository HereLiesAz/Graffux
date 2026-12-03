package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes
import com.hereliesaz.graffitixr.common.model.CarouselItemSettings
import com.hereliesaz.graffitixr.common.model.GraffitiProject
import com.hereliesaz.graffitixr.common.model.SelectionShape
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm
import com.hereliesaz.graffitixr.feature.editor.ProjectGateState
import com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The carousel plan functions (#529, #533) across the old-project -> new-project switch: the new
 * project's LoadedProject drops the tool to NONE (and clears layers/selection) while item settings
 * from project A are still loaded. None of it may throw, whatever order the frames arrive in.
 */
class ProjectSwitchPlanTest {
    private fun inputs(tool: Tool, brush: String?) = CarouselInputs(
        activeTool = tool,
        activeBrushName = brush,
        builtInBrushes = BuiltInBrushes.presets,
        customBrushes = emptyList(),
        extensionBrushes = emptyList(),
        stabilizerLevel = 0,
        stabilizerAlgorithm = StabilizerAlgorithm.STREAMLINE,
        smudgeMode = ColorSmudgeEngine.Mode.DULLING,
        selectionShape = SelectionShape.ELLIPSE,
    )

    @Test
    fun `A open, new project B loads with no tool, then a brush again`() {
        val brush = BuiltInBrushes.presets[1].name
        val states = listOf(
            inputs(Tool.BRUSH, brush), // project A
            inputs(Tool.NONE, brush), // B's LoadedProject
            inputs(Tool.NONE, null),
            inputs(Tool.SMUDGE, null),
            inputs(Tool.BRUSH, brush),
        )
        val sync = CarouselItemSettingsSync()
        val stored = mutableMapOf("builtin.$brush" to CarouselItemSettings(size = 20f))
        var live = CarouselItemSettings(size = 50f)
        for (s in states) {
            for (category in CarouselCategory.entries) carouselEntries(category, s)
            toolOptionsTarget(s)
            when (val d = sync.observe(activeCarouselSettingsKey(s), live, stored)) {
                is ItemSettingsDecision.Apply -> live = d.settings
                is ItemSettingsDecision.Save -> stored[d.key] = d.settings
                ItemSettingsDecision.None -> Unit
            }
            sync.observe(activeCarouselSettingsKey(s), live, null)
        }
        assertEquals(20f, live.size)
    }

    // ---- Launch plan (spec/chrome-restructure.md, stage 2) ----

    private fun project(id: String, modified: Long) = GraffitiProject(id = id, lastModified = modified)

    @Test
    fun `launch with no projects is the first run`() {
        assertEquals(LaunchPlan.FirstRun(), launchPlan(emptyList()))
    }

    @Test
    fun `launch with one project opens it`() {
        assertEquals(LaunchPlan.Open("a"), launchPlan(listOf(project("a", 5))))
    }

    @Test
    fun `launch opens the most recent project`() {
        val projects = listOf(project("old", 1), project("new", 9), project("mid", 4))
        assertEquals(LaunchPlan.Open("new"), launchPlan(projects))
    }

    @Test
    fun `launch never chooses a trashed project`() {
        val projects = listOf(project("old", 1), project("new", 9))
        assertEquals(LaunchPlan.Open("old"), launchPlan(projects, trashed = setOf("new")))
        assertEquals(LaunchPlan.FirstRun(), launchPlan(projects, trashed = setOf("new", "old")))
    }

    @Test
    fun `a project that fails to load falls back to the first run with the failure noticed`() {
        assertEquals(LaunchPlan.FirstRun(loadFailed = true), launchPlan(listOf(project("a", 5)), loadFailed = true))
    }

    @Test
    fun `the Recent strip is four newest first and never lists a trashed project`() {
        val projects = (1..6).map { project("p$it", it.toLong()) }
        assertEquals(listOf("p6", "p5", "p4", "p3"), recentProjects(projects).map { it.id })
        assertEquals(listOf("p5", "p4", "p3", "p2"), recentProjects(projects, trashed = setOf("p6")).map { it.id })
    }

    @Test
    fun `presets size the canvas from the screen and the dialog's own templates`() {
        assertEquals(PresetSize(1080, 2400), NewProjectPreset.SCREEN.size(1080, 2400))
        assertEquals(PresetSize(1080, 1080), NewProjectPreset.SQUARE.size(1080, 2400))
        assertEquals(PresetSize(5400, 7200), NewProjectPreset.WALL_POSTER.size(1080, 2400))
    }

    @Test
    fun `a chosen preset is due only once the dialog state is up and idle`() {
        val up = ProjectGateState("Untitled 2", defaultWidth = 1080, defaultHeight = 2400, cancellable = true)
        assertNull(presetDue(null, up))
        assertNull(presetDue("SQUARE", null))
        assertNull(presetDue("SQUARE", up.copy(busyLabel = "Saving")))
        assertNull(presetDue("NOT_A_PRESET", up))
        assertEquals(PresetSize(1080, 1080), presetDue("SQUARE", up))
    }
}

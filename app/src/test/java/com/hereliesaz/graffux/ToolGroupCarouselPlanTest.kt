package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.SelectionShape
import com.hereliesaz.graffitixr.common.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolGroupCarouselPlanTest {
    @Test
    fun `the same parent rail buttons remain the entry points for nested choices`() {
        assertEquals("grp.transform", carouselGroupRailId(CarouselCategory.TRANSFORM))
        assertEquals("grp.select", carouselGroupRailId(CarouselCategory.SELECTION))
        assertEquals("grp.vector", carouselGroupRailId(CarouselCategory.VECTOR))
        assertEquals(null, carouselGroupRailId(CarouselCategory.BRUSHES))
        // Tool groups are a context of their own, never a tab among the brushes.
        assertEquals(CarouselContext.TOOL_GROUP, carouselContextOf(CarouselCategory.VECTOR))
    }

    @Test
    fun `selecting the selection rail parent exposes its former nested choices`() {
        val state = EditorUiState(activeTool = Tool.SELECT, selectionShape = SelectionShape.ELLIPSE)
        val entries = toolGroupCarouselEntries(CarouselCategory.SELECTION, state)
        assertTrue(entries.any { it.key == "tool.select" })
        assertTrue(entries.any { it.key == "selectShape.RECTANGLE" })
        assertTrue(entries.any { it.key == "selectShape.ELLIPSE" && it.selected })
        assertTrue(entries.none { it.key.startsWith("selectOp.") })
        assertTrue(entries.any { it.key == "tool.quick" })
        assertTrue(entries.any { it.key == "sel.subject" && it.label == "Subject" })
        assertTrue(entries.any { it.key == "tool.deselect" })
        assertEquals(entries.map { it.key }.size, entries.map { it.key }.distinct().size)
    }

    @Test
    fun `vector rail parent reveals the current tool and descriptions`() {
        val entries = toolGroupCarouselEntries(CarouselCategory.VECTOR, EditorUiState(activeTool = Tool.BLUR))
        assertTrue(entries.any { it.key == "tool.blur" && it.selected })
        assertTrue(entries.any { it.key == "tool.pen" })
        assertTrue(entries.any { it.key == "tool.smudge" })
        assertFalse(entries.any { it.description.isNullOrBlank() })
        assertEquals(entries.map { it.key }.size, entries.map { it.key }.distinct().size)
    }

    @Test
    fun `starred nested command persists on the Favorites page`() {
        val group = toolGroupCarouselEntries(CarouselCategory.SELECTION, EditorUiState())
        val inputs = CarouselInputs(
            activeTool = Tool.NONE,
            activeBrushName = null,
            builtInBrushes = emptyList(),
            customBrushes = emptyList(),
            extensionBrushes = emptyList(),
            stabilizerLevel = 0,
            stabilizerAlgorithm = com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm.STREAMLINE,
            smudgeMode = com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine.Mode.DULLING,
            selectionShape = SelectionShape.RECTANGLE,
            groupEntries = group,
            favorites = listOf("tool.quick"),
        )
        val favorites = carouselEntries(CarouselCategory.FAVORITES, inputs)
        assertEquals(listOf("tool.quick"), favorites.map { it.key })
        assertTrue(favorites.single().favorite)
    }

    @Test
    fun `transform parent reveals tools and apply stays conditional`() {
        val entries = toolGroupCarouselEntries(CarouselCategory.TRANSFORM, EditorUiState())
        assertTrue(entries.any { it.key == "adj.transform" })
        assertTrue(entries.any { it.key == "transform.FREEFORM" })
        assertFalse(entries.any { it.key == "transform.apply" })
    }

    @Test
    fun `the transform group offers the Move and Transform tools, lit while armed`() {
        val idle = toolGroupCarouselEntries(CarouselCategory.TRANSFORM, EditorUiState())
        assertTrue(idle.any { it.action == CarouselAction.PickTool(Tool.MOVE) && !it.selected })
        assertTrue(idle.any { it.action == CarouselAction.PickTool(Tool.TRANSFORM) && !it.selected })
        val armed = toolGroupCarouselEntries(CarouselCategory.TRANSFORM, EditorUiState(activeTool = Tool.MOVE))
        assertTrue(armed.single { it.action == CarouselAction.PickTool(Tool.MOVE) }.selected)
        val labelled = toolGroupCarouselEntries(
            CarouselCategory.TRANSFORM, EditorUiState(), ToolGroupLabels(move = "M", transform = "T"),
        )
        assertEquals(listOf("M", "T"), labelled.filter { it.action is CarouselAction.PickTool }.map { it.label })
    }
}

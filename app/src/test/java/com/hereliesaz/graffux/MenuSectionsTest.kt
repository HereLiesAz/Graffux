@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.common.model.SelectionShape
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm
import com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the one menu lists ([carouselMenuSections] and [menuControlEntries]): every page once, no control twice, the
 * conditional controls only when they apply, and the plain layer's own knobs reachable as the Layer photo page.
 */
class MenuSectionsTest {
    private val labels = MenuControlLabels(
        brushSize = "Brush size", axisMake3d = "Make 3D", axis = { "Axis $it" }, axisSurface = "Axis surface",
        axisArmed = "Axis armed", canvasGrid = "Grid", surfaceMesh = "Mesh", fit = "Fit", viewPad = "View pad",
        shown = "on", hidden = "off", guides = "Guides", symmetry = "Symmetry", loft = "Loft",
        render = "Render", dof = "Depth of field", focal = "Focal length",
        gradient = "Gradient fill", curveCopy = "Curve copy",
    )
    private val flat = EditorUiState(layers = listOf(Layer("a", "A")), activeLayerId = "a")
    private val threeD = EditorUiState(layers = listOf(Layer("a", "A", positionZ = 40f)), activeLayerId = "a")
    private fun controls(state: EditorUiState, layout: RailLayout = RailLayout(emptyList())) =
        menuControlEntries(visibleRailControls(layout.unassigned, state), state, labels)

    private fun sections(state: EditorUiState, layout: RailLayout = RailLayout(emptyList())): List<CarouselTabSection> {
        val rows = controls(state, layout)
        val groups = CarouselCategory.entries.filter { it.isToolGroup }.associateWith {
            toolGroupCarouselEntries(it, state) + rows[it].orEmpty()
        }
        val inputs = CarouselInputs(
            activeTool = Tool.NONE, activeBrushName = null, builtInBrushes = BuiltInBrushes.presets,
            customBrushes = emptyList(), extensionBrushes = emptyList(), stabilizerLevel = 0,
            stabilizerAlgorithm = StabilizerAlgorithm.STREAMLINE, smudgeMode = ColorSmudgeEngine.Mode.DULLING,
            selectionShape = SelectionShape.RECTANGLE, groupEntries = groups.values.flatten(),
        )
        return carouselMenuSections(inputs, groups)
    }

    private fun keysOf(set: String, sections: List<CarouselTabSection>) =
        sections.flatMap { it.groups }.first { it.key == set }.entries.map { it.key }

    @Test
    fun `with no rails the Tools page holds the brush size, Fill, Text and the 3D tools, once`() {
        val keys = keysOf("group.TOOLS", sections(flat))
        // Render and Depth of field (and Focal length) are rows only with a 3D group, so not on this flat document.
        val expected = listOf(
            "ctl.brush.size", "tool.fill", "tool.text", "ctl.tool.guides", "ctl.tool.symmetry", "ctl.tool.loft",
            "ctl.tool.gradient",
        )
        assertEquals(expected, keys)
    }

    @Test
    fun `Render, Depth of field and Focal length are Tools rows on a 3D document`() {
        val group = EditorUiState(
            layers = listOf(
                Layer(
                    "g", "G", type = com.hereliesaz.graffitixr.common.model.LayerType.GROUP,
                    surface = com.hereliesaz.graffitixr.common.scene.SurfaceProfile(listOf(0f, 800f, 0f, 600f, 800f, 0f)),
                ),
                Layer("a", "A", parentId = "g"),
            ),
            activeLayerId = "a",
        )
        val keys = keysOf("group.TOOLS", sections(group))
        assertTrue("ctl.tool.render" in keys)
        assertTrue("ctl.tool.dof" in keys)
        assertTrue("ctl.tool.focal" in keys)
        assertTrue("ctl.tool.curvecopy" in keys)
    }

    @Test
    fun `a control on a rail is not also a row`() {
        val layout = LegacyRails.addRail().place(RailControls.FILL, "r1")
        val keys = keysOf("group.TOOLS", sections(flat, layout))
        assertFalse("tool.fill" in keys)
        assertTrue("tool.text" in keys)
        // The default layout's rail holds the brush size.
        assertFalse("ctl.brush.size" in keysOf("group.TOOLS", sections(flat, LegacyRails)))
    }

    @Test
    fun `the axis and the grid are View rows on any layer, the axis reading 3D until the layer is 3D`() {
        val flatView = controls(flat)[CarouselCategory.VIEW].orEmpty().map { it.key }
        assertTrue("ctl.view.grid" in flatView)
        assertTrue("ctl.view.axis" in flatView)
        assertEquals("Make 3D", controls(flat)[CarouselCategory.VIEW].orEmpty().first { it.key == "ctl.view.axis" }.label)
        val threeView = controls(threeD)[CarouselCategory.VIEW].orEmpty().map { it.key }
        assertTrue("ctl.view.axis" in threeView)
        assertTrue("ctl.view.grid" in threeView)
        assertTrue(controls(threeD)[CarouselCategory.VIEW].orEmpty().first { it.key == "ctl.view.axis" }.label.startsWith("Axis"))
    }

    @Test
    fun `Fit shows only once the view has moved`() {
        assertFalse(controls(flat)[CarouselCategory.VIEW].orEmpty().any { it.key == "ctl.view.fit" })
        val moved = flat.copy(viewportZoom = 2f)
        assertTrue(controls(moved)[CarouselCategory.VIEW].orEmpty().any { it.key == "ctl.view.fit" })
    }

    @Test
    fun `the View pad is always a row of a 3D-group project`() {
        val project = EditorUiState(
            layers = listOf(
                Layer("g", "G", surface = com.hereliesaz.graffitixr.common.scene.SurfaceProfile(listOf(0f, 800f, 0f, 600f, 800f, 0f)), type = com.hereliesaz.graffitixr.common.model.LayerType.GROUP),
                Layer("a", "A", parentId = "g"),
            ),
            activeLayerId = "a",
        )
        val row = controls(project)[CarouselCategory.VIEW].orEmpty().first { it.key == "ctl.view.fit" }
        assertEquals("View pad", row.label)
    }

    @Test
    fun `a retouch tool is on the Retouch page and not also on Vector`() {
        val all = sections(flat)
        val vector = keysOf("group.VECTOR", all)
        val retouch = keysOf("fx.tools", all)
        val retouchTools = EFFECT_TOOLS.mapNotNull { TOOL_IDS[it] }
        assertTrue(retouchTools.any { it in retouch })
        for (key in retouchTools) assertFalse("$key not on Vector", key in vector)
    }

    @Test
    fun `no control or tool is listed on two pages`() {
        val all = sections(flat).flatMap { it.groups }.filter { it.key != FAVORITES_SET_KEY && it.category != CarouselCategory.PHOTO }
        val keys = all.filter { it.category in setOf(CarouselCategory.TOOLS, CarouselCategory.VIEW, CarouselCategory.VECTOR, CarouselCategory.SELECTION, CarouselCategory.TRANSFORM) }
            .flatMap { g -> g.entries.map { it.key } }
        assertEquals("a key twice among Tools, View, Vector, Selection, Transform: $keys", keys.size, keys.toSet().size)
    }

    @Test
    fun `an empty page is left out, the photo pages are not`() {
        val layout = LegacyRails.addRail().place(RailControls.AXIS, "r1").place(RailControls.GRID, "r1")
        val sets = sections(flat, layout).flatMap { it.groups }.map { it.key }
        assertFalse("group.VIEW" in sets)
        for (tab in PHOTO_TABS) assertTrue("${tab.key} listed", tab.key in sets)
    }

    @Test
    fun `the Layer page is a photo page and its knobs read the layer`() {
        assertTrue(PhotoTab.LAYER in PHOTO_TABS)
        assertEquals(CarouselCategory.PHOTO, sections(flat).flatMap { it.groups }.first { it.key == PhotoTab.LAYER.key }.category)
        val knobs = LayerKnobs.of(Layer("a", "A", opacity = 0.4f, brightness = 0.2f, contrast = 1.5f, saturation = 0.5f))
        assertEquals(LayerKnobs(0.4f, 0.2f, 1.5f, 0.5f), knobs)
        assertEquals(LayerKnobs.Default, LayerKnobs.of(null))
    }

    @Test
    fun `with a page asked for, the choice falls back inside that page`() {
        val all = sections(flat)
        assertEquals("group.TOOLS", selectedTabGroup(all, null, CarouselCategory.TOOLS)?.key)
        assertEquals(PhotoTab.LAYER.key, selectedTabGroup(all, PhotoTab.LAYER.key, CarouselCategory.PHOTO)?.key)
    }
}

@file:Suppress("MaxLineLength", "LongMethod", "TooManyFunctions")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.LayerType
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.scene.SurfaceProfile
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The control rows of the one menu (the Tools and View pages), composed through the production stack
 * ([UnifiedMenuStack]: the real [SheetDropDown], [BottomCarousel] and [MenuControls]) with real state and a recording
 * view-model: each row does what its rail button did (tap, long-press, the brush size's drag and TalkBack slider, the
 * grid's depth drag, the View pad's popup), and the conditional ones are only there when they apply.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class MenuControlsUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val depthDp = mutableListOf<Float>()
    private val vm = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) { calls += "tool:$tool" }
        override fun onColorClicked() = Unit
        override fun resetViewport() { calls += "reset" }
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) { calls += "size" }
        override fun setBrushFeathering(feathering: Float) { calls += "feather" }
        override fun onAxisSlotTapped() { calls += "axis" }
        override fun onToggleSurfaceGrid() { calls += "surfaceGrid" }
        override fun onToggleCanvasGrid() { calls += "canvasGrid" }
        override fun onDrawDepthDragStart() { calls += "depthStart" }
        override fun onDrawDepthDrag(dragDownDp: Float) { calls += "depth"; depthDp += dragDownDp }
        override fun onDrawDepthDragEnd() { calls += "depthEnd" }
    }
    private val callbacks = ToolRailCallbacks(
        onToolOptions = { calls += "options" }, onToolGroup = {}, onBrushMenu = { calls += "brushMenu" },
        onMeshMenu = { calls += "meshMenu" },
    )
    private var ui by mutableStateOf(CarouselUi(CarouselCategory.TOOLS, true, "group.TOOLS", true))
    private var state by mutableStateOf(EditorUiState(layers = listOf(Layer("a", "A")), activeLayerId = "a"))

    private val floor = SurfaceProfile(listOf(0f, 800f, 0f, 600f, 800f, 0f))
    private val project = listOf(
        Layer("g", "G", surface = floor, type = LayerType.GROUP), Layer("a", "A", parentId = "g"), Layer("b", "B"),
    )

    private fun show() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(
                    LocalChromeObstacles provides remember { ChromeObstacles() },
                    LocalTopChromeBottom provides rememberTopChromeBottom(),
                ) {
                    com.hereliesaz.graffitixr.design.components.OverlayRoot {
                    Box(Modifier.fillMaxSize()) {
                        UnifiedMenuStack(ui, { ui = it }, state, RailLayout(emptyList()), vm, callbacks, remember { SideRailAnchors() })
                    }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun row(key: String) = rule.onNodeWithTag("tool.swipeLibrary.entry.$key")
    private fun exists(key: String) = rule.onAllNodesWithTag("tool.swipeLibrary.entry.$key").fetchSemanticsNodes().isNotEmpty()
    private fun viewPage() { ui = CarouselUi(CarouselCategory.VIEW, true, "group.VIEW", true); rule.waitForIdle() }

    @Test
    fun `the brush size row opens Tool Options on a tap and the brush menu on a long press`() {
        show()
        row("ctl.brush.size").performClick()
        assertEquals(listOf("options"), calls)
        row("ctl.brush.size").performTouchInput { longClick() }
        rule.waitForIdle()
        assertEquals("brushMenu", calls.last())
    }

    @Test
    fun `the brush size row drags the size and keeps its TalkBack slider`() {
        show()
        row("ctl.brush.size").performTouchInput {
            down(center); moveBy(Offset(0f, -80f)); moveBy(Offset(0f, -80f)); up()
        }
        rule.waitForIdle()
        assertTrue("a vertical drag sets the size: $calls", "size" in calls)
        assertTrue(
            "the row is a slider for TalkBack",
            row("ctl.brush.size").fetchSemanticsNode().config.contains(SemanticsProperties.ProgressBarRangeInfo),
        )
    }

    @Test
    fun `Fill and Text rows pick their tool`() {
        show()
        row("tool.fill").performClick()
        row("tool.text").performClick()
        assertEquals(listOf("tool:FILL", "tool:TEXT"), calls)
    }

    @Test
    fun `on a flat layer the grid row toggles the canvas grid, the axis row reads 3D, and the mesh is not offered`() {
        show()
        viewPage()
        assertTrue(exists("ctl.view.grid"))
        assertTrue("the axis row offers 3D on a flat layer", exists("ctl.view.axis"))
        row("ctl.view.grid").performClick()
        assertEquals(listOf("canvasGrid"), calls)
        row("ctl.view.grid").performTouchInput { longClick() }
        rule.waitForIdle()
        assertTrue("no mesh menu without a 3D group: $calls", "meshMenu" !in calls)
    }

    @Test
    fun `on a 3D layer the axis row runs the axis slot, and the grid is still offered`() {
        state = state.copy(layers = listOf(Layer("a", "A", positionZ = 40f)))
        show()
        viewPage()
        assertTrue(exists("ctl.view.axis"))
        assertTrue(exists("ctl.view.grid"))
        row("ctl.view.axis").performClick()
        assertEquals(listOf("axis"), calls)
    }

    @Test
    fun `in a 3D group the grid row toggles the mesh, and long-press opens its menu`() {
        state = state.copy(layers = project, activeLayerId = "b")
        show()
        viewPage()
        row("ctl.view.grid").performClick()
        assertEquals("surfaceGrid", calls.last())
        row("ctl.view.grid").performTouchInput { longClick() }
        rule.waitForIdle()
        assertEquals("meshMenu", calls.last())
    }

    @Test
    fun `in a 3D group a drag on the grid row sets the draw depth`() {
        state = state.copy(layers = project, activeLayerId = "b")
        show()
        viewPage()
        row("ctl.view.grid").performTouchInput { down(center); moveBy(Offset(0f, 60f)); moveBy(Offset(0f, 60f)); up() }
        rule.waitForIdle()
        assertTrue("the depth drag ran: $calls", "depthStart" in calls && "depthEnd" in calls)
    }

    @Test
    fun `the depth drag reports dp, not pixels`() {
        state = state.copy(layers = project, activeLayerId = "b")
        show()
        viewPage()
        // 120 px down at xxhdpi (3 px per dp), less the touch slop the gesture eats first: about 24 dp after the slop, never the raw 72 px.
        row("ctl.view.grid").performTouchInput { down(center); moveBy(Offset(0f, 60f)); moveBy(Offset(0f, 60f)); up() }
        rule.waitForIdle()
        val total = depthDp.sum()
        assertTrue("dp reported, not px: $depthDp", total in 15f..45f)
    }

    @Test
    fun `on a surface group the axis row says surface drawings, not an axis letter`() {
        state = state.copy(layers = project, activeLayerId = "a", activeRotationAxis = com.hereliesaz.graffitixr.common.model.RotationAxis.Y)
        show()
        viewPage()
        assertTrue("the axis row is there on a surface group", exists("ctl.view.axis"))
        rule.onNodeWithText("Surface drawings", useUnmergedTree = true).assertExists()
        assertTrue("no axis letter", rule.onAllNodesWithText("Axis Y", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `on a 3D layer outside a group the axis row names its axis`() {
        state = state.copy(layers = listOf(Layer("a", "A", positionZ = 40f)), activeRotationAxis = com.hereliesaz.graffitixr.common.model.RotationAxis.Y)
        show()
        viewPage()
        rule.onNodeWithText("Axis Y", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `control rows are buttons and never favourites`() {
        show()
        // The Tools page: Fill, Text and Brush size.
        for (key in listOf("tool.fill", "tool.text", "ctl.brush.size")) {
            assertEquals("$key is a button", Role.Button, row(key).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
            assertTrue(
                "$key has no star",
                rule.onAllNodes(hasContentDescription("Add to favorites") and hasAnyAncestor(hasTestTag("tool.swipeLibrary.entry.$key")), useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty(),
            )
        }
        viewPage()
        for (key in listOf("ctl.view.grid")) {
            assertEquals("$key is a button", Role.Button, row(key).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
            assertTrue(
                "$key has no star",
                rule.onAllNodes(hasContentDescription("Add to favorites") and hasAnyAncestor(hasTestTag("tool.swipeLibrary.entry.$key")), useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty(),
            )
        }
    }

    @Test
    fun `Fit is only there once the view moved, and resets it`() {
        show()
        viewPage()
        assertTrue(!exists("ctl.view.fit"))
        state = state.copy(viewportZoom = 2f)
        rule.waitForIdle()
        assertTrue(exists("ctl.view.fit"))
        row("ctl.view.fit").performClick()
        assertEquals(listOf("reset"), calls)
    }

    @Test
    fun `in a 3D group the View pad row opens the orbit pad`() {
        state = state.copy(layers = project, activeLayerId = "b")
        show()
        viewPage()
        row("ctl.view.fit").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rail.view.pad").assertExists()
        assertTrue("it is not Fit: no reset ran", "reset" !in calls)
    }
}

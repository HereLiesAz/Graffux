@file:Suppress("MaxLineLength", "MagicNumber")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.FrameOps
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Rect
import com.hereliesaz.graffitixr.common.model.Tool
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every drop-down the editor opens (the logo menu, and the menus beside the tool rail and the layers rail
 * that the brush, wire-mesh, surface-drawings and layer menus use) stays clear of every rail, the top
 * bar and a docked properties panel, in portrait, landscape, and a mirrored (left-handed) layout, and its
 * rows stay reachable. The chrome is composed as MainActivity composes it, with the real rails.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuAvoidsRailsUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private enum class Which { LOGO, TOOLS, LAYERS, LEGACY_LOGO }

    private val actions = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) = Unit
        override fun onColorClicked() = Unit
        override fun resetViewport() = Unit
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }
    private val design = object : DesignActions {
        override fun setBox(x: Float, y: Float, width: Float, height: Float) = Unit
        override fun setRotation(degrees: Float) = Unit
        override fun setOpacityPercent(percent: Float) = Unit
        override fun setRadius(radius: Float) = Unit
        override fun setClip(clips: Boolean) = Unit
        override fun setFill(argb: Long?) = Unit
        override fun fillWithColorInHand() = Unit
        override fun addFrame() = Unit
    }
    private val layers = listOf(Layer(id = "a", name = "Bottom"), Layer(id = "b", name = "Top"))
    private val pay = FrameOps.create("pay", "Pay", Rect(390f, 70f, 190f, 340f), fillArgb = 0xFF1A1A1DL)
    private val labels = (1..11).map { "Row $it" }

    private var which by mutableStateOf(Which.LOGO)
    private var docked by mutableStateOf(false)
    private var rightHanded by mutableStateOf(true)

    private fun setUp() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val ui = EditorUiState(undoCount = 1, layers = layers, activeLayerId = "b")
                val toolCorner = if (rightHanded) Alignment.TopStart else Alignment.TopEnd
                val layerCorner = if (rightHanded) Alignment.TopEnd else Alignment.TopStart
                var toolBounds by remember { mutableStateOf<DropRect?>(null) }
                var layersBounds by remember { mutableStateOf<DropRect?>(null) }
                val rows = buildMenu { labels.forEach { l -> listItem(l) {} } }
                ChromeSafeArea {
                    ToolRail(
                        vm = actions, uiState = ui, lit = emptySet(), secondary = emptySet(),
                        callbacks = ToolRailCallbacks({}, {}, {}),
                        modifier = Modifier.align(toolCorner).padding(horizontal = RailSideInset)
                            .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                            .onGloballyPositioned { toolBounds = it.boundsInWindow().toDropRect() },
                        section = ToolRailSection.SIDE,
                    )
                    EditorTopBar(
                        vm = actions, uiState = ui, lit = emptySet(), secondary = emptySet(),
                        callbacks = ToolRailCallbacks({}, {}, {}),
                        modifier = Modifier.align(Alignment.TopStart),
                        panelWidth = if (docked) PropertiesPanelWidth else 0.dp,
                        panelOnEnd = rightHanded,
                    )
                    LayersRail(
                        layers = layers, activeLayerId = "b", secondary = emptySet(), expansion = emptyMap(),
                        callbacks = LayersRailCallbacks({}, {}, { _, _ -> }, { _, _ -> }, {}),
                        historyActions = actions, undoCount = 1, redoCount = 0,
                        modifier = (
                            if (docked) {
                                Modifier.align(toolCorner)
                                    .padding(horizontal = RailSideInset + RailWidth + RailSideInset)
                            } else {
                                Modifier.align(layerCorner).padding(horizontal = RailSideInset)
                            }
                            ).padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                            .onGloballyPositioned { layersBounds = it.boundsInWindow().toDropRect() },
                    )
                    if (docked) {
                        PropertiesPanel(
                            target = designTargetOf(pay, Rect(390f, 70f, 190f, 340f)),
                            actions = design, placement = PropertiesPlacement.SIDE_PANEL, onPlacement = {},
                            modifier = Modifier.align(layerCorner).fillMaxHeight(),
                        )
                    }
                    when (which) {
                        Which.LOGO -> LogoMenu(open = true, onOpenChange = {}, rows = rows, fixedTopSlot = true)
                        Which.TOOLS -> AnchoredMenuPanel(toolBounds, rows, {}, title = "Brush")
                        Which.LAYERS -> AnchoredMenuPanel(layersBounds, rows, {}, title = "Layer")
                        // What the logo menu did before the registry: a fixed corner stack over whatever is there.
                        Which.LEGACY_LOGO -> Box(Modifier.align(Alignment.TopEnd).padding(top = TopBarButtonTop + RailTouchSize, end = RailSideInset)) {
                            MenuPanel(rows = rows, onDismiss = {})
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private val obstacleTags = listOf("rail.tools.pill", "rail.layers", "rail.history", "rail.topbar.pill", "design.sidePanel")

    private fun bounds(tag: String): List<androidx.compose.ui.geometry.Rect> =
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun report(label: String, menu: androidx.compose.ui.geometry.Rect): List<String> {
        val d = rule.density.density
        return obstacleTags.flatMap { tag ->
            bounds(tag).filter { it.overlaps(menu) }.map { "$label: menu ${menu.fmt(d)} overlaps $tag ${it.fmt(d)}" }
        }
    }

    private fun androidx.compose.ui.geometry.Rect.fmt(d: Float) =
        "[${(left / d).toInt()},${(top / d).toInt()} ${(right / d).toInt()},${(bottom / d).toInt()}]dp"

    private fun check(label: String): androidx.compose.ui.geometry.Rect {
        rule.waitForIdle()
        val menu = bounds("chrome.menu").single()
        val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val overlaps = report(label, menu)
        println("BOUNDS $label menu=${menu.fmt(rule.density.density)} rails=" +
            obstacleTags.joinToString { t -> "$t=" + bounds(t).joinToString("") { it.fmt(rule.density.density) } })
        assertTrue("$label menu $menu inside $screen", menu.left >= screen.left && menu.right <= screen.right && menu.top >= screen.top && menu.bottom <= screen.bottom + 1f)
        assertTrue(overlaps.toString(), overlaps.isEmpty())
        // Every row is reachable: scrolled into view when the menu had to shrink, and always inside the menu.
        labels.forEach { row ->
            rule.onNodeWithText(row).performScrollTo().assertIsDisplayed()
            val c = rule.onNodeWithText(row).fetchSemanticsNode().boundsInRoot.center
            assertTrue("$label $row at $c in $menu", menu.contains(c))
        }
        return menu
    }

    private fun androidx.compose.ui.geometry.Rect.contains(p: androidx.compose.ui.geometry.Offset) =
        p.x in left..right && p.y in top..bottom

    private fun sweep(dockedCases: List<Boolean>) {
        setUp()
        for (hand in listOf(true, false)) for (dock in dockedCases) for (w in listOf(Which.LOGO, Which.TOOLS, Which.LAYERS)) {
            rightHanded = hand; docked = dock; which = w
            check("$w right=$hand docked=$dock")
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `portrait menus clear every rail`() = sweep(listOf(false))

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xxhdpi", application = Application::class)
    fun `landscape menus clear every rail with and without a docked panel`() = sweep(listOf(false, true))

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the old fixed corner placement does overlap the rails - the check can fail`() {
        setUp()
        which = Which.LEGACY_LOGO
        rule.waitForIdle()
        val menu = bounds("chrome.menu").single()
        println("BOUNDS legacy menu=${menu.fmt(rule.density.density)}")
        assertFalse("the legacy menu should overlap a rail", report("legacy", menu).isEmpty())
    }
}

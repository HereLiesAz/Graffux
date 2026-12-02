@file:Suppress("MaxLineLength", "MagicNumber", "LongMethod", "CyclomaticComplexMethod", "NestedBlockDepth")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.hereliesaz.graffitixr.design.GraffuxIcons
import com.hereliesaz.graffitixr.design.components.AnchoredValuePopover
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalSurfaceAnchor
import com.hereliesaz.graffitixr.design.components.SurfaceAnchor
import com.hereliesaz.graffitixr.design.components.trackSurfaceAnchor
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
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
 * that the brush, wire-mesh, surface-drawings and layer menus use) and the value popover (opened where the
 * control was pressed, from outside the chrome's frame as the editor's own surfaces are) stays clear of every
 * rail, the top bar, a docked properties panel and a floating toolbox, in portrait, landscape, and a mirrored
 * (left-handed) layout, and its rows stay reachable. The chrome is composed as MainActivity composes it, with the
 * real rails, and wires the side rails' anchors through the same [toolRailAnchor] and [layersRailAnchor] it does.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuAvoidsRailsUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private enum class Which {
        LOGO, TOOLS, LAYERS, LEGACY_LOGO, TOOLBOX_BESIDE, TOOLBOX_EDGE, TOOLBOX_TOP, VIEW_LEFT, VIEW_RIGHT,
        VALUE_MIDDLE, VALUE_BY_TOOLS, VALUE_BY_LAYERS, VALUE_IN_BAR, VALUE_BOTTOM, VALUE_BESIDE_TOOLBOX,
    }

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

    private var safeArea: ChromeObstacles? = null
    private val surfaceAnchor = SurfaceAnchor()
    private var which by mutableStateOf(Which.LOGO)
    private var docked by mutableStateOf(false)
    private var rightHanded by mutableStateOf(true)

    private fun setUp() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val ui = EditorUiState(undoCount = 1, layers = layers, activeLayerId = "b")
                val toolCorner = if (rightHanded) Alignment.TopStart else Alignment.TopEnd
                val layerCorner = if (rightHanded) Alignment.TopEnd else Alignment.TopStart
                val anchors = remember { SideRailAnchors() }
                // As MainActivity provides them: one registry for everything, and the surfaces compose outside the frame.
                val registry = remember { ChromeObstacles() }
                SideEffect { safeArea = registry }
                val rows = buildMenu { labels.forEach { l -> listItem(l) {} } }
                CompositionLocalProvider(
                    LocalChromeObstacles provides registry,
                    LocalSurfaceAnchor provides surfaceAnchor,
                    LocalTopChromeBottom provides rememberTopChromeBottom(),
                ) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(surfaceAnchor)) {
                if (which.name.startsWith("VALUE")) {
                    // A fresh popover per case: it reads the press once, when it opens.
                    androidx.compose.runtime.key(which) {
                        AnchoredValuePopover("Value", onDismiss = {}) { Box(Modifier.fillMaxWidth().height(400.dp)) }
                    }
                }
                ChromeSafeArea {
                    ToolRail(
                        vm = actions, uiState = ui, lit = emptySet(), secondary = emptySet(),
                        callbacks = ToolRailCallbacks({}, {}, {}),
                        modifier = Modifier.align(toolCorner).padding(horizontal = RailSideInset)
                            .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                            .toolRailAnchor(anchors),
                        section = ToolRailSection.SIDE,
                    )
                    // The tools the rail gave up live in the Adjust drop-down, which is not an obstacle; the View button
                    // is one of them, so it is composed here, through the same section the drop-down uses.
                    ToolRail(
                        vm = actions, uiState = ui, lit = emptySet(), secondary = emptySet(),
                        callbacks = ToolRailCallbacks({}, {}, {}),
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = RailWidth * 2),
                        section = ToolRailSection.MENU_TOOLS,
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
                            .layersRailAnchor(anchors),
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
                        Which.TOOLS -> AnchoredMenuPanel(anchors.tools, rows, {}, title = "Brush")
                        Which.LAYERS -> AnchoredMenuPanel(anchors.layers, rows, {}, title = "Layer")
                        // What the logo menu did before the registry: a fixed corner stack over whatever is there.
                        Which.TOOLBOX_BESIDE, Which.TOOLBOX_EDGE, Which.TOOLBOX_TOP -> {
                            val density = LocalDensity.current
                            val screenW = LocalConfiguration.current.screenWidthDp
                            val at = when (which) {
                                Which.TOOLBOX_BESIDE -> 76 to 100
                                Which.TOOLBOX_EDGE -> (screenW - 60) to 200
                                else -> 200 to 0
                            }
                            FloatingToolbox(
                                spec = ToolboxSpec(which.name, "Box", GraffuxIcons.RotateView, false, labels.map { ToolboxAction(it) {} }),
                                expanded = true, onExpandedChange = {},
                                initialOffset = with(density) { IntOffset(at.first.dp.roundToPx(), at.second.dp.roundToPx()) },
                            )
                        }
                        Which.VIEW_LEFT -> Box(Modifier.align(Alignment.TopStart).padding(start = 76.dp, top = 200.dp)) { ViewControlButtons(actions, "p") }
                        Which.VIEW_RIGHT -> Box(Modifier.align(Alignment.TopEnd).padding(end = 76.dp, top = 200.dp)) { ViewControlButtons(actions, "p") }
                        Which.LEGACY_LOGO -> Box(Modifier.align(Alignment.TopEnd).padding(top = TopBarButtonTop + RailTouchSize, end = RailSideInset)) {
                            MenuPanel(rows = rows, onDismiss = {})
                        }
                        // The value popover is composed above, outside the frame; a floating toolbox beside one case.
                        Which.VALUE_BESIDE_TOOLBOX -> {
                            val density = LocalDensity.current
                            FloatingToolbox(
                                spec = ToolboxSpec("VALUE", "Box", GraffuxIcons.RotateView, false, labels.take(3).map { ToolboxAction(it) {} }),
                                expanded = false, onExpandedChange = {},
                                initialOffset = with(density) { IntOffset(150.dp.roundToPx(), 330.dp.roundToPx()) },
                            )
                        }
                        else -> Unit
                    }
                }
                }
                }
            }
        }
        rule.waitForIdle()
    }

    private val obstacleTags = listOf(
        "rail.tools.pill", "rail.layers", "rail.history", "rail.topbar.pill", "design.sidePanel", "toolbox.VALUE.pill",
    )

    private fun menuTag(w: Which) = when {
        w == Which.VIEW_LEFT || w == Which.VIEW_RIGHT -> "rail.view.pad"
        w.name.startsWith("VALUE") -> "surface.popover"
        else -> "chrome.menu"
    }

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
        val menu = bounds(menuTag(which)).single()
        val screen = rule.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot
        val overlaps = report(label, menu).toMutableList()
        // Its own anchor too: a dragged toolbox's pill.
        if (which.name.startsWith("TOOLBOX")) {
            bounds("toolbox.${which.name}.pill").filter { it.overlaps(menu) }.forEach { overlaps += "$label overlaps its own pill" }
        }
        // Inside the safe area (below the status bar), not merely the window.
        val safe = safeArea?.safeArea
        if (safe != null) {
            assertTrue("$label menu $menu inside safe area $safe",
                menu.left >= safe.left - 1f && menu.right <= safe.right + 1f && menu.top >= safe.top - 1f && menu.bottom <= safe.bottom + 1f)
        }
        println("BOUNDS $label menu=${menu.fmt(rule.density.density)} rails=" +
            obstacleTags.joinToString { t -> "$t=" + bounds(t).joinToString("") { it.fmt(rule.density.density) } })
        assertTrue("$label menu $menu inside $screen", menu.left >= screen.left && menu.right <= screen.right && menu.top >= screen.top && menu.bottom <= screen.bottom + 1f)
        assertTrue(overlaps.toString(), overlaps.isEmpty())
        // A value popover hangs from the press that opened it: it never covers it.
        surfaceAnchor.lastPress?.takeIf { which.name.startsWith("VALUE") }?.let { p ->
            assertFalse("$label popover $menu covers the press $p", p.x > menu.left && p.x < menu.right && p.y > menu.top && p.y < menu.bottom)
        }
        if (menuTag(which) != "chrome.menu") return menu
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

    /** A real status bar of [dp]: the safe area, and so every menu's container, starts below it. */
    private fun statusBar(dp: Int) {
        val px = (dp * rule.density.density).toInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
            .setVisible(WindowInsetsCompat.Type.statusBars(), true)
            .build()
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, insets) }
        rule.waitForIdle()
    }

    private fun sweep(dockedCases: List<Boolean>) {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        setUp()
        statusBar(24)
        val cases = listOf(
            Which.LOGO, Which.TOOLS, Which.LAYERS, Which.TOOLBOX_BESIDE, Which.TOOLBOX_EDGE, Which.TOOLBOX_TOP,
            Which.VIEW_LEFT, Which.VIEW_RIGHT,
            Which.VALUE_MIDDLE, Which.VALUE_BY_TOOLS, Which.VALUE_BY_LAYERS, Which.VALUE_IN_BAR, Which.VALUE_BOTTOM,
            Which.VALUE_BESIDE_TOOLBOX,
        )
        val d = rule.density.density
        val screenW = rule.activity.resources.configuration.screenWidthDp
        val screenH = rule.activity.resources.configuration.screenHeightDp
        fun pressFor(w: Which): Offset? = when (w) {
            Which.VALUE_MIDDLE -> Offset(screenW / 2f * d, screenH / 2f * d)
            Which.VALUE_BY_TOOLS -> Offset(38f * d, screenH / 2f * d)
            Which.VALUE_BY_LAYERS -> Offset((screenW - 38f) * d, screenH / 2f * d)
            Which.VALUE_IN_BAR -> Offset(screenW / 2f * d, 54f * d)
            Which.VALUE_BOTTOM -> Offset(screenW / 2f * d, (screenH - 10f) * d)
            Which.VALUE_BESIDE_TOOLBOX -> Offset(180f * d, 345f * d)
            else -> null
        }
        for (hand in listOf(true, false)) for (dock in dockedCases) for (w in cases) {
            // A real press, recorded by the same tracker MainActivity installs at its root.
            pressFor(w)?.let { at -> rule.onRoot().performTouchInput { down(at); up() } }
            rightHanded = hand; docked = dock; which = w
            rule.waitForIdle()
            if (w == Which.VIEW_LEFT || w == Which.VIEW_RIGHT) rule.onNodeWithTag("rail.view").performClick()
            check("$w right=$hand docked=$dock")
            if (w == Which.VIEW_LEFT || w == Which.VIEW_RIGHT) rule.onNodeWithTag("rail.view.reset").performClick()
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

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-352dpi", application = Application::class)
    fun `portrait at 352dpi`() = sweep(listOf(false))

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-352dpi", application = Application::class)
    fun `landscape at 352dpi`() = sweep(listOf(false, true))

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-384dpi", application = Application::class)
    fun `portrait at 384dpi`() = sweep(listOf(false))

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-384dpi", application = Application::class)
    fun `landscape at 384dpi`() = sweep(listOf(false, true))

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-408dpi", application = Application::class)
    fun `portrait at 408dpi`() = sweep(listOf(false))

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-408dpi", application = Application::class)
    fun `landscape at 408dpi`() = sweep(listOf(false, true))

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-440dpi", application = Application::class)
    fun `portrait at 440dpi`() = sweep(listOf(false))

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-440dpi", application = Application::class)
    fun `landscape at 440dpi`() = sweep(listOf(false, true))
}

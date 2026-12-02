@file:Suppress("MaxLineLength", "MagicNumber")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The top bar does not overflow its pill, and none of its 48dp targets overlaps another or leaves it, at any phone
 * width from 320dp up, with the sheet button shown or not, mirrored (RTL), at 1.3x font scale and in a narrow
 * landscape. It composes the real [EditorTopBar] with the real [SheetMenuButton] and [LogoMenu] over its end slots,
 * placed as `MainActivity` places them. "Overflow" is how far (dp) the farthest target sticks out of the pill's inside,
 * and "overlap" how far (dp) the worst two targets run into each other.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TopBarOverflowUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val actions = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) = Unit
        override fun onColorClicked() = Unit
        override fun resetViewport() = Unit
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }
    private val callbacks = ToolRailCallbacks(onToolOptions = {}, onToolGroup = {}, onBrushMenu = {})

    private var layout by mutableStateOf(TopBarLayout())

    private fun show(sheetButton: Boolean, rtl: Boolean = false, fontScale: Float = 1f) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalDensity provides Density(density.density, fontScale),
                LocalChromeObstacles provides remember { ChromeObstacles() },
                LocalTopBarToggleInMenu provides layout.toggleInMenu,
            ) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.fillMaxSize()) {
                        ChromeSafeArea {
                            EditorTopBar(
                                vm = actions, uiState = EditorUiState(), lit = emptySet(), secondary = emptySet(),
                                callbacks = callbacks, modifier = Modifier.align(Alignment.TopStart),
                                sheetButtonSlot = sheetButton,
                                onLayout = { layout = it },
                            )
                            if (sheetButton) {
                                SheetMenuButton(
                                    open = false, onToggle = {}, onAnchor = {},
                                    modifier = Modifier.align(Alignment.TopStart)
                                        .padding(top = TopBarButtonTop, start = RailSideInset + layout.pillPadding),
                                )
                            }
                            // The Adjust drop-down's tools, as AdjustHost draws them, off to the side of the bar.
                            ToolRail(
                                vm = actions, uiState = EditorUiState(), lit = emptySet(), secondary = emptySet(),
                                callbacks = callbacks, section = ToolRailSection.MENU_TOOLS,
                                modifier = Modifier.align(Alignment.BottomStart),
                            )
                            LogoMenu(open = false, onOpenChange = {}, rows = emptyList(), fixedTopSlot = true, pillPadding = layout.pillPadding)
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    /** [tag]'s node in the bar, not the Adjust tools the harness also composes (which hold the other grid / axis control). */
    private fun inBar(tag: String) = hasTestTag(tag) and hasAnyAncestor(hasTestTag("rail.topbar"))

    private fun node(tag: String): SemanticsNode =
        if (tag == "logo.menu" || tag == "sheet.menu" || tag.startsWith("rail.topbar")) {
            rule.onNodeWithTag(tag).fetchSemanticsNode()
        } else {
            rule.onAllNodes(inBar(tag)).fetchSemanticsNodes().single()
        }

    /** [left, right] of a node's layout box, in dp, unclipped by the pill that would hide the overflow. */
    private fun span(n: SemanticsNode): Pair<Float, Float> {
        val d = rule.density.density
        return n.positionInRoot.x / d to (n.positionInRoot.x + n.size.width) / d
    }

    private val controlTags = listOf("rail.tool.color", "rail.area.photo", "rail.tool.eraser", "rail.tool.brush", "logo.menu")

    private fun targetTags(sheetButton: Boolean): List<String> {
        val toggle = listOf("rail.view.axis", "rail.view.canvasGrid", "rail.view.surfaceMesh")
            .filter { rule.onAllNodes(inBar(it)).fetchSemanticsNodes().isNotEmpty() }
        return controlTags + toggle + listOfNotNull("sheet.menu".takeIf { sheetButton })
    }

    /** (overflow, overlap) in dp for the bar as composed. */
    private fun measure(sheetButton: Boolean): Pair<Float, Float> {
        val pill = span(node("rail.topbar.pill"))
        val spans = targetTags(sheetButton).associateWith { span(node(it)) }
        val overflow = spans.values.maxOf { maxOf(pill.first - it.first, it.second - pill.second) }.coerceAtLeast(0f)
        val sorted = spans.values.sortedBy { it.first }
        val overlap = sorted.zipWithNext { a, b -> a.second - b.first }.maxOrNull()?.coerceAtLeast(0f) ?: 0f
        println("MEASURED overflow=$overflow overlap=$overlap ${spans.entries.joinToString { "${it.key}=${it.value}" }}")
        return overflow to overlap
    }

    private fun assertFits(sheetButton: Boolean, rtl: Boolean = false, fontScale: Float = 1f) {
        show(sheetButton, rtl, fontScale)
        val (overflow, overlap) = measure(sheetButton)
        assertTrue("overflows the pill by ${overflow}dp", overflow < 0.5f)
        assertTrue("targets overlap by ${overlap}dp", overlap < 0.5f)
        val d = rule.density.density
        for (tag in targetTags(sheetButton)) {
            val size = node(tag).size
            assertTrue("$tag target under 48dp", size.width >= 48f * d - 1f && size.height >= 48f * d - 1f)
        }
    }

    private fun count(vararg tags: String) = tags.sumOf { rule.onAllNodesWithTag(it).fetchSemanticsNodes().size }

    /** The grid / axis control is reachable, in the bar or else in the Adjust drop-down's tools: both, once the bar gave it up. */
    private fun assertToggleReachable() {
        val axis = count("rail.view.axis")
        val grid = count("rail.view.canvasGrid", "rail.view.surfaceMesh")
        assertTrue("axis reachable", axis >= 1)
        assertTrue("grid reachable", grid >= 1)
        val inBar = rule.onAllNodesWithTag("rail.primary").fetchSemanticsNodes().isNotEmpty() &&
            node("rail.primary").size.width > 2 * 48 * rule.density.density + 1f
        assertEquals("the slot is in the bar exactly when the layout keeps it there", !layout.toggleInMenu, inBar)
    }

    private fun assertFitsReachable(sheetButton: Boolean, rtl: Boolean = false, fontScale: Float = 1f) {
        assertFits(sheetButton, rtl, fontScale)
        assertToggleReachable()
    }

    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `411dp with the sheet button`() = assertFitsReachable(true)

    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `411dp keeps the grid slot in the bar`() {
        show(true)
        assertFalse(layout.toggleInMenu)
        assertEquals(RailPillPadding, layout.pillPadding)
    }

    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `411dp without the sheet button`() = assertFitsReachable(false)

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
    fun `360dp with the sheet button`() = assertFitsReachable(true)

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
    fun `360dp without the sheet button`() = assertFitsReachable(false)

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xxhdpi", application = Application::class)
    fun `320dp with the sheet button`() = assertFitsReachable(true)

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xxhdpi", application = Application::class)
    fun `320dp without the sheet button`() = assertFitsReachable(false)

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xxhdpi", application = Application::class)
    fun `320dp mirrored`() = assertFitsReachable(true, rtl = true)

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
    fun `360dp mirrored`() = assertFitsReachable(true, rtl = true)

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xxhdpi", application = Application::class)
    fun `320dp at 1_3x font scale`() = assertFitsReachable(true, fontScale = 1.3f)

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
    fun `360dp mirrored at 1_3x font scale`() = assertFitsReachable(true, rtl = true, fontScale = 1.3f)

    @Test @Config(sdk = [34], qualifiers = "w568dp-h320dp-xxhdpi", application = Application::class)
    fun `narrow landscape`() = assertFitsReachable(true)

    @Test @Config(sdk = [34], qualifiers = "w568dp-h320dp-xxhdpi", application = Application::class)
    fun `narrow landscape mirrored`() = assertFitsReachable(true, rtl = true)

    @Test @Config(sdk = [34], application = Application::class)
    fun `the layout gives up padding, then the slot, then the rest of the padding`() {
        // With both end buttons: 7 targets and the least padding need 344dp of bar.
        assertEquals(TopBarLayout(RailPillPadding, false), topBarLayout(387.dp, sheetSlot = true, logoSlot = true))
        assertEquals(TopBarLayout(4.dp, false), topBarLayout(344.dp, sheetSlot = true, logoSlot = true))
        assertEquals(TopBarLayout(5.dp, true), topBarLayout(336.dp, sheetSlot = true, logoSlot = true))
        assertEquals(TopBarLayout(4.dp, true), topBarLayout(296.dp, sheetSlot = true, logoSlot = true))
        assertEquals(TopBarLayout(0.dp, true), topBarLayout(288.dp, sheetSlot = true, logoSlot = true))
        // Without the sheet button one target less is needed everywhere.
        assertEquals(TopBarLayout(4.dp, false), topBarLayout(296.dp, sheetSlot = false, logoSlot = true))
    }

    @Test @Config(sdk = [34], application = Application::class)
    fun `the menu draws both the axis and the grid once the bar has given them up`() {
        val ui = EditorUiState()
        val both = listOf(com.hereliesaz.graffitixr.common.model.RailControls.AXIS, com.hereliesaz.graffitixr.common.model.RailControls.GRID)
        assertEquals(listOf(both[1]), visibleRailControls(both, ui))
        assertEquals(both, visibleRailControls(both, ui, topBarToggleInMenu = true))
    }
}

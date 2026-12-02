@file:Suppress("MaxLineLength", "MagicNumber", "LongMethod", "CyclomaticComplexMethod", "NestedBlockDepth", "TooManyFunctions")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect as UiRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The two drop-downs that hang from the top bar, the sheet's ([SheetDropDown], from [SheetMenuButton]) and Adjust's
 * ([AdjustHost], from the bar's Adjust button): opening one shuts the other, each is placed clear of the rails and of
 * the other's button, both anchors are reported, and the bar's start slots (sheet button, colour, Adjust) do not
 * overlap. The state logic is MainActivity's (`SheetDropDownWiringTest` and `AdjustMenuWiringTest` fail if the app
 * stops matching it); the overflow of the bar at narrow widths is measured here and printed.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetAdjustCooperationUiTest {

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
    private val photoActions = object : PhotoActions {
        override fun gestureStart(tool: PhotoTool) = Unit
        override fun slider(tool: PhotoTool, slider: PhotoSlider, value: Float) = Unit
        override fun gestureEnd() = Unit
        override fun resetSlider(tool: PhotoTool, slider: PhotoSlider) = Unit
        override fun reset(tool: PhotoTool) = Unit
        override fun compare(comparing: Boolean) = Unit
    }
    private val layers = listOf(Layer(id = "a", name = "Bottom"), Layer(id = "b", name = "Top"))
    private val adjust = AdjustState()
    private val anchors = SideRailAnchors()
    private var ui by mutableStateOf(CarouselUi(CarouselCategory.BRUSHES, sheetOpen = false, showingCarousel = false))
    private var sheetAnchor by mutableStateOf<DropRect?>(null)
    private var registry: ChromeObstacles? = null

    private fun setUp() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val state = EditorUiState(undoCount = 1, layers = layers, activeLayerId = "b")
                val chrome = remember { ChromeObstacles().also { registry = it } }
                val openAdjust: () -> Unit = {
                    adjust.toggle { ui = ui.copy(sheetOpen = false, showingCarousel = false) }
                }
                val callbacks = ToolRailCallbacks(
                    {}, {}, {},
                    onAdjust = openAdjust,
                    adjustAnchor = Modifier.adjustButtonAnchor(anchors),
                )
                CompositionLocalProvider(
                    LocalChromeObstacles provides chrome,
                    LocalTopChromeBottom provides rememberTopChromeBottom(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        if (ui.sheetOpen) {
                            Box(Modifier.fillMaxSize()) {
                                SheetDropDown(
                                    open = true, anchor = sheetAnchor,
                                    onOpenChange = { ui = ui.copy(sheetOpen = it, showingCarousel = false) },
                                ) { Box(Modifier.fillMaxWidth().height(200.dp)) }
                            }
                        }
                        AdjustHost(
                            state = adjust, activeTool = Tool.NONE, otherMenuOpen = ui.sheetOpen,
                            hideUiForCapture = false, anchor = anchors.adjust, adjustment = { null },
                            actions = photoActions, drag = PhotoDrag(), sheet = PhotoSheetState(),
                            crop = null, retouch = null,
                        )
                        ChromeSafeArea {
                            ToolRail(
                                vm = actions, uiState = state, lit = emptySet(), secondary = emptySet(),
                                callbacks = callbacks,
                                modifier = Modifier.align(Alignment.TopStart).padding(horizontal = RailSideInset)
                                    .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                                    .toolRailAnchor(anchors),
                                section = ToolRailSection.SIDE,
                            )
                            EditorTopBar(
                                vm = actions, uiState = state, lit = emptySet(), secondary = emptySet(),
                                callbacks = callbacks, modifier = Modifier.align(Alignment.TopStart),
                                sheetButtonSlot = true,
                            )
                            SheetMenuButton(
                                open = ui.sheetOpen,
                                onToggle = {
                                    if (!ui.sheetOpen) adjust.close()
                                    ui = ui.copy(sheetOpen = !ui.sheetOpen, showingCarousel = false)
                                },
                                onAnchor = { sheetAnchor = it },
                                modifier = Modifier.align(Alignment.TopStart)
                                    .padding(top = TopBarButtonTop, start = RailSideInset + RailPillPadding),
                            )
                            LayersRail(
                                layers = layers, activeLayerId = "b", secondary = emptySet(), expansion = emptyMap(),
                                callbacks = LayersRailCallbacks({}, {}, { _, _ -> }, { _, _ -> }, {}),
                                historyActions = actions, undoCount = 1, redoCount = 0,
                                modifier = Modifier.align(Alignment.TopEnd).padding(horizontal = RailSideInset)
                                    .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                                    .layersRailAnchor(anchors),
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val px = (24 * rule.density.density).toInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
            .setVisible(WindowInsetsCompat.Type.statusBars(), true)
            .build()
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, insets) }
        rule.waitForIdle()
        rule.waitForIdle()
    }

    private fun bounds(tag: String): List<UiRect> = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().map { it.boundsInRoot }
    private fun sheetShown() = bounds("carousel.sheet").isNotEmpty()
    private fun adjustShown() = bounds("adjust.menu").isNotEmpty()
    private fun click(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle(); rule.waitForIdle() }

    private val obstacleTags = listOf("rail.tools.pill", "rail.layers", "rail.history", "rail.topbar.pill")

    private fun assertClear(label: String, tag: String) {
        val menu = bounds(tag).single()
        val overlaps = obstacleTags.flatMap { t -> bounds(t).filter { it.overlaps(menu) }.map { "$label: $tag $menu overlaps $t $it" } }
        assertTrue(overlaps.toString(), overlaps.isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `opening one shuts the other and each clears the rails`() {
        setUp()
        assertNotNull("the Adjust button reports its anchor", anchors.adjust)
        assertNotNull("the sheet button reports its anchor", sheetAnchor)
        assertNotNull("the tool rail reports its anchor", anchors.tools)
        assertNotNull("the layers rail reports its anchor", anchors.layers)
        click("sheet.menu")
        assertTrue(sheetShown()); assertFalse(adjustShown())
        assertClear("sheet", "carousel.sheet")
        click("rail.area.photo")
        assertTrue("Adjust opens", adjustShown()); assertFalse("the sheet makes way", sheetShown())
        assertClear("adjust", "adjust.menu")
        click("sheet.menu")
        assertTrue("the sheet opens again", sheetShown()); assertFalse("Adjust makes way", adjustShown())
        assertFalse(adjust.open)
        click("rail.area.photo")
        click("rail.area.photo")
        assertFalse("the button shuts it", adjustShown())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the bar's start slots do not overlap`() {
        setUp()
        val sheet = bounds("sheet.menu").single()
        val adjustButton = bounds("rail.area.photo").single()
        val colour = bounds("rail.primary.start").single()
        assertFalse("sheet button $sheet and Adjust $adjustButton", sheet.overlaps(adjustButton))
        assertTrue("the sheet button leads the start row: $sheet vs $colour", sheet.right <= colour.left + 1f)
        val registered = registry!!.snapshot()
        assertTrue("the bar is registered", registered.isNotEmpty())
    }

    /** How far the bar's contents (sheet slot, start row, primary row, logo slot) run past the bar, in dp (0 when they fit). */
    private fun overflowDp(): Float {
        val d = rule.density.density
        val screenW = rule.activity.resources.configuration.screenWidthDp.toFloat()
        var natural = 0f
        val state = EditorUiState(undoCount = 1, layers = layers, activeLayerId = "b")
        rule.runOnUiThread {
            rule.activity.setContentView(androidx.compose.ui.platform.ComposeView(rule.activity).apply {
                setContent {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        Box(Modifier.fillMaxSize()) {
                            Row(Modifier.wrapContentWidth(align = Alignment.Start, unbounded = true).testTag("natural")) {
                                ToolRail(actions, state, emptySet(), emptySet(), ToolRailCallbacks({}, {}, {}), section = ToolRailSection.PRIMARY_START)
                                ToolRail(actions, state, emptySet(), emptySet(), ToolRailCallbacks({}, {}, {}), section = ToolRailSection.PRIMARY)
                            }
                        }
                    }
                }
            })
        }
        rule.waitForIdle()
        natural = bounds("natural").single().width / d
        val required = natural + RailTouchSize.value * 2 + RailPillPadding.value * 2
        val available = screenW - RailSideInset.value * 2
        return maxOf(0f, required - available)
    }

    private fun reportOverflow(): Float {
        val o = overflowDp()
        println("TOPBAR_OVERFLOW width=${rule.activity.resources.configuration.screenWidthDp}dp overflow=${o}dp")
        return o
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the bar fits at 411dp with both buttons`() = assertEquals(0f, reportOverflow(), 0.5f)

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
    fun `overflow at 360dp is measured`() { reportOverflow() }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", application = Application::class)
    fun `overflow at 320dp is measured`() { reportOverflow() }
}

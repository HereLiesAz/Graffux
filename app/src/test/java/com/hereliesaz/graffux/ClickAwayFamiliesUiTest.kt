@file:Suppress("MaxLineLength", "LongMethod")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes
import com.hereliesaz.graffitixr.common.model.CarouselItemSettings
import com.hereliesaz.graffitixr.common.model.SelectionShape
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.LocalOpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.LocalSurfaceAnchor
import com.hereliesaz.graffitixr.design.components.OpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.OverlayRoot
import com.hereliesaz.graffitixr.design.components.SurfaceAnchor
import com.hereliesaz.graffitixr.design.components.screenBounds
import com.hereliesaz.graffitixr.design.components.trackSurfaceAnchor
import com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine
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
 * Outside-press tests for the families the click-away rule reaches in the app module, with the real root observer:
 * each surface is gone the same frame as the press AND the target beneath receives that press; a press on its own
 * trigger toggles it exactly once; a press inside leaves it up.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class ClickAwayFamiliesUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = OpenSurfaceHost()
    private val anchor = SurfaceAnchor()
    private var open by mutableStateOf(false)
    private var dismissals = 0
    private var opens = 0
    private var targetPresses = 0
    private var openerRect by mutableStateOf<DropRect?>(null)

    private fun root(content: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent {
        MaterialTheme(colorScheme = darkColorScheme()) {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                OverlayRoot {
                    Box(Modifier.fillMaxSize().background(Color(0xFF202020)).trackSurfaceAnchor(anchor)) {
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp).testTag("target").clickable { targetPresses++ })
                        content()
                    }
                }
            }
        }
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performTouchInput { click(center) }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // ---- AnchoredMenuPanel: the logo, View, poster, brush, mesh, surface-views and layer menus ----------------------

    private fun menuPanel() = root {
        Box(
            Modifier.offset(x = 20.dp, y = 60.dp).size(48.dp).testTag("opener")
                .onGloballyPositioned { openerRect = it.screenBounds() }
                .clickable { opens++; open = !open },
        )
        if (open) {
            AnchoredMenuPanel(
                anchor = openerRect, rows = buildMenu { listItem("Row") {} }, onDismiss = { dismissals++; open = false },
                title = "Menu",
            )
        }
    }

    @Test
    fun `a menu panel closes on an outside press the same frame, and the target gets the press`() {
        open = true
        menuPanel()
        rule.waitForIdle()
        assertEquals(1, host.size)
        tap("target")
        assertFalse(open)
        assertEquals(0, host.size)
        assertEquals(1, dismissals)
        assertEquals("the press went through", 1, targetPresses)
    }

    @Test
    fun `a press on a menu panel's own button toggles it exactly once`() {
        open = true
        menuPanel()
        rule.waitForIdle()
        tap("opener")
        assertEquals("the button's own click ran once", 1, opens)
        assertFalse("and it shut the menu: it was not closed and re-opened", open)
        assertEquals(0, host.size)
    }

    @Test
    fun `a press inside a menu panel leaves it open`() {
        open = true
        menuPanel()
        rule.waitForIdle()
        rule.onNodeWithTag("chrome.menu", useUnmergedTree = true).performTouchInput { click(androidx.compose.ui.geometry.Offset(4f, 4f)) }
        rule.waitForIdle()
        assertTrue(open)
        assertEquals(0, targetPresses)
    }

    // ---- The View pad: no platform Popup, so the press passes through ------------------------------------------------

    private val vm = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) = Unit
        override fun onColorClicked() = Unit
        override fun resetViewport() = Unit
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }

    private fun pad() = root {
        Box(
            Modifier.offset(x = 20.dp, y = 60.dp).size(48.dp).testTag("opener")
                .onGloballyPositioned { openerRect = it.screenBounds() }
                .clickable { opens++; open = !open },
        )
        val rect = openerRect
        if (open && rect != null) ViewPadPopup(vm, rect) { dismissals++; open = false }
    }

    @Test
    fun `an outside press closes the view pad and passes through to the target`() {
        pad()
        rule.waitForIdle()
        tap("opener")
        assertTrue(open)
        rule.waitForIdle()
        assertTrue("the pad is up", exists("rail.view.pad"))
        tap("target")
        assertFalse(open)
        assertFalse("the pad is gone", exists("rail.view.pad"))
        assertEquals("the first outside press was not swallowed", 1, targetPresses)
    }

    @Test
    fun `a press on the view button toggles the pad exactly once`() {
        pad()
        rule.waitForIdle()
        tap("opener")
        rule.waitForIdle()
        assertTrue(open)
        tap("opener")
        assertEquals("two clicks, two toggles", 2, opens)
        assertFalse(open)
    }

    @Test
    fun `a press on the pad leaves it open`() {
        pad()
        rule.waitForIdle()
        tap("opener")
        rule.waitForIdle()
        // The pad's edge (its centre is the Reset button, which shuts it).
        rule.onNodeWithTag("rail.view.pad", useUnmergedTree = true).performTouchInput { click(androidx.compose.ui.geometry.Offset(3f, 3f)) }
        rule.waitForIdle()
        assertTrue(open)
        assertEquals(0, targetPresses)
    }

    @Test
    fun `Back closes the view pad`() {
        pad()
        rule.waitForIdle()
        tap("opener")
        rule.waitForIdle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertFalse(open)
    }

    // ---- The expanded hero card ----------------------------------------------------------------------------------

    private val selectedName = BuiltInBrushes.presets[2].name
    private val heroKey = "builtin.$selectedName"
    private val stored = androidx.compose.runtime.mutableStateMapOf(heroKey to CarouselItemSettings(size = 20f))

    private fun hero() = rule.setContent {
        val expansion = remember { HeroExpansion() }
        MaterialTheme(colorScheme = darkColorScheme()) {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().background(Color(0xFF8A8A8A)).trackSurfaceAnchor(anchor)) {
                    Box(Modifier.fillMaxWidth().height(100.dp).testTag("target").clickable { targetPresses++ })
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        BottomCarousel(
                            ui = CarouselUi(CarouselCategory.BRUSHES, sheetOpen = true),
                            onUiChange = {},
                            content = CarouselContent(
                                entries = carouselEntries(
                                    CarouselCategory.BRUSHES,
                                    CarouselInputs(
                                        activeTool = Tool.BRUSH, activeBrushName = selectedName,
                                        builtInBrushes = BuiltInBrushes.presets, customBrushes = emptyList(),
                                        extensionBrushes = emptyList(), stabilizerLevel = 0,
                                        stabilizerAlgorithm = StabilizerAlgorithm.STREAMLINE,
                                        smudgeMode = ColorSmudgeEngine.Mode.DULLING, selectionShape = SelectionShape.ELLIPSE,
                                    ),
                                ),
                                brushColor = Color.White, secondaryColor = Color.Red, extensionPreviews = emptyMap(),
                                heroState = HeroAdjustmentState(
                                    brushSize = 50f, brushFlow = 1f, brushOpacity = 1f, brushFeathering = 0f,
                                    smudgeRate = 0.5f, stabilizerLevel = 0, magicWandTolerance = 32,
                                ),
                                itemSettings = { e -> carouselSettingsKey(e)?.let { carouselItemSettingsFor(it, stored) } },
                                onAdjust = { _, _, _ -> },
                                onMore = {},
                            ),
                            onEntryClick = {},
                            onToggleFavorite = {},
                            expansion = expansion,
                        )
                    }
                    ExpandedHeroLayer(expansion)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun grow() {
        rule.onNodeWithTag("carousel.card.HERO", useUnmergedTree = true).performTouchInput {
            swipeUp(startY = bottom - 10f, endY = top - 200f, durationMillis = 150)
        }
        rule.waitForIdle()
    }

    @Test
    fun `an outside press folds the expanded hero card at once and the target gets the press`() {
        hero()
        grow()
        assertTrue("the card is grown", exists("carousel.expanded"))
        tap("target")
        assertFalse("the card folded in the same frame", exists("carousel.expanded"))
        assertEquals(1, targetPresses)
    }

    @Test
    fun `a press inside the expanded hero card leaves it grown`() {
        hero()
        grow()
        tap("carousel.expanded")
        assertTrue(exists("carousel.expanded"))
        assertEquals(0, targetPresses)
    }
}

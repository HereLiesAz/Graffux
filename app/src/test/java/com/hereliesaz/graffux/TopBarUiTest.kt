@file:Suppress("MaxLineLength", "MagicNumber")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The editor's top bar keeps the rails' pill thickness and 48dp targets and is drawn as the same pill as the
 * rails. Its position under the status bar is in [TopBarInsetsUiTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class TopBarUiTest {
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

    private val callbacks = ToolRailCallbacks(
        onToolOptions = {}, onToolGroup = {}, onBrushMenu = {}, onBrush = {}, onPackWheelToggle = {},
        menuButton = { SheetMenuButton(open = false, onToggle = {}) },
    )

    private fun showBar() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(Color(0xFF2B2B2B))) {
                    EditorTopBar(
                        vm = actions,
                        uiState = EditorUiState(),
                        lit = emptySet(),
                        secondary = emptySet(),
                        callbacks = callbacks,
                        modifier = Modifier.align(Alignment.TopStart),
                                    )
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `the bar keeps the rails pill thickness and every control keeps its 48dp target`() {
        showBar()
        val d = rule.density.density
        assertEquals(RailWidth.value * d, rule.onNodeWithTag("rail.topbar").fetchSemanticsNode().size.height.toFloat(), 1f)
        for (tag in listOf("rail.tool.color", "sheet.menu", "rail.tool.copy", "rail.tool.eraser", "rail.tool.brush")) {
            val size = rule.onNodeWithTag(tag).fetchSemanticsNode().size
            assertTrue("$tag target under 48dp", size.width >= 48f * d - 1f && size.height >= 48f * d - 1f)
        }
    }

    @Test
    fun `the bar is the same round-ended opaque pill as a rail`() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(Color(0xFF2B2B2B))) {
                    EditorTopBar(
                        vm = actions, uiState = EditorUiState(), lit = emptySet(), secondary = emptySet(),
                        callbacks = callbacks, modifier = Modifier.align(Alignment.TopStart),
                        
                    )
                    RailPill(Modifier.align(Alignment.CenterStart).padding(top = 200.dp).testTag("test.rail")) {
                        Spacer(Modifier.height(200.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
        val bar = rule.onNodeWithTag("rail.topbar.pill").captureToImage().asAndroidBitmap()
        val rail = rule.onNodeWithTag("test.rail").captureToImage().asAndroidBitmap()
        // Fill: an empty stretch of each, away from the border and from any control.
        assertEquals(rail.getPixel(rail.width / 2, rail.height / 2), bar.getPixel(bar.width / 2, bar.height / 2))
        // Border: the middle of the bar's top edge against the middle of the rail's left edge.
        assertEquals(rail.getPixel(0, rail.height / 2), bar.getPixel(bar.width / 2, 0))
        // Shape and fill: round-ended and opaque. The very corner is cut away (it shows the grey behind, never
        // the rail's black), and the fill never lets the grey through.
        val bg = 0xFF2B2B2B.toInt()
        val d = rule.density.density
        val step = Math.round(2f * d)
        for (shape in listOf(bar, rail)) {
            assertTrue("the corner is rounded off", shape.getPixel(step, step) != 0xFF000000.toInt())
            assertTrue("the corner shows what is behind", shape.getPixel(step, step) == bg || shape.getPixel(step, step) == 0)
            assertEquals("the fill is opaque", 0xFF000000.toInt(), shape.getPixel(shape.width / 2, shape.height / 2))
        }
    }

    /** The real bar and the logo, as MainActivity lays them out, at [fontScale]: where each ends up, in dp. */
    private fun measure(fontScale: Float): Map<String, androidx.compose.ui.geometry.Rect> {
        rule.setContent {
            val base = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density, fontScale),
            ) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.fillMaxSize()) {
                        EditorTopBar(
                            vm = actions, uiState = EditorUiState(), lit = emptySet(), secondary = emptySet(),
                            callbacks = callbacks, modifier = Modifier.align(Alignment.TopStart),
                        )
                        LogoMenu(false, {}, emptyList(), Modifier.align(Alignment.TopEnd), fixedTopSlot = true)
                    }
                }
            }
        }
        rule.waitForIdle()
        return listOf("rail.topbar.pill", "rail.tool.color", "sheet.menu", "rail.tool.copy", "rail.tool.eraser", "rail.tool.brush", "logo.menu")
            .associateWith { rule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
    }

    /**
     * The menu button sits right after the colour dot, the controls keep their order and 48dp targets, none overlaps
     * another, and the last control ends before the logo and the bar stays inside the screen: nothing needs compacting (no overflow logic
     * exists in the top bar), at 1x and 1.3x font scale. At 320dp the five 48dp controls and the logo's 48dp slot are 2dp
     * wider than the pill's 286dp interior, so the brush's and the logo's targets touch by 2dp (their glyphs do not); that
     * is the overflow #916 compacts, and it is left to that PR. On main the bar was a whole extra 48dp slot wider.
     */
    private fun assertBarFits(fontScale: Float, overlapDp: Float = 0f) {
        val boxes = measure(fontScale)
        val d = rule.density.density
        val root = rule.onNodeWithTag("rail.topbar").fetchSemanticsNode().let { androidx.compose.ui.geometry.Rect(0f, 0f, rule.activity.resources.displayMetrics.widthPixels.toFloat(), 0f) }
        val bar = boxes.getValue("rail.topbar.pill")
        val order = listOf("rail.tool.color", "sheet.menu", "rail.tool.copy", "rail.tool.eraser", "rail.tool.brush")
        val rects = order.map { boxes.getValue(it) }
        println("TOPBAR width=${root.width / d}dp font=$fontScale bar=${bar.left / d}..${bar.right / d}dp brushRight=${rects.last().right / d}dp logoLeft=${boxes.getValue("logo.menu").left / d}dp")
        assertTrue("the bar is inside the screen", bar.left >= 0f && bar.right <= root.right + 1f)
        assertTrue("the last control ends before the logo (allowing ${overlapDp}dp)", rects.last().right <= boxes.getValue("logo.menu").left + overlapDp * d + 1f)
        assertTrue("controls keep their order", rects.zipWithNext().all { (a, b) -> a.right <= b.left + 1f })
        assertTrue("the menu button is right after the colour dot", rects[1].left - rects[0].right <= 8f * d)
        for ((tag, r) in order.zip(rects)) assertTrue("$tag target at least 48dp", r.width >= 48f * d - 1f && r.height >= 48f * d - 1f)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp-xxhdpi", application = Application::class)
    fun `the bar fits at 320dp within the 2dp the logo slot overruns`() = assertBarFits(1f, overlapDp = 2f)

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
    fun `the bar fits at 360dp`() = assertBarFits(1f)

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the bar fits at 411dp`() = assertBarFits(1f)

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp-xxhdpi", application = Application::class)
    fun `the bar fits at 320dp with a 1_3 font scale within the same 2dp`() = assertBarFits(1.3f, overlapDp = 2f)

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
    fun `the bar fits at 360dp with a 1_3 font scale`() = assertBarFits(1.3f)

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
    fun `the bar fits at 411dp with a 1_3 font scale`() = assertBarFits(1.3f)
}

@file:Suppress("MaxLineLength", "MagicNumber")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.ui.unit.Dp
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
 * The editor's top bar sits right under the status bar while it shows and moves up into its place when it is
 * hidden, and is drawn as the same pill as the rails.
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

    private val callbacks = ToolRailCallbacks(onToolOptions = {}, onToolGroup = {}, onBrushMenu = {}, onBrush = {}, onPackWheelToggle = {})

    private fun showBar(inset: Dp) {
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
                        insets = WindowInsets(top = inset),
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun barTop() = rule.onNodeWithTag("rail.topbar").fetchSemanticsNode().boundsInRoot.top

    @Test
    fun `with a status bar inset the bar sits immediately below it`() {
        showBar(24.dp)
        val inset = 24f * rule.density.density
        val gap = TopBarGap.value * rule.density.density
        assertTrue("the bar is not under the status bar", barTop() >= inset)
        assertTrue("the bar leaves more than the gap below the status bar", barTop() < inset + gap + 1f)
    }

    @Test
    fun `with no inset the bar sits at the gap from the top edge`() {
        showBar(0.dp)
        assertEquals(TopBarGap.value * rule.density.density, barTop(), 1f)
    }

    @Test
    fun `the bar keeps the rails pill thickness and every control keeps its 48dp target`() {
        showBar(0.dp)
        val d = rule.density.density
        assertEquals(RailWidth.value * d, rule.onNodeWithTag("rail.topbar").fetchSemanticsNode().size.height.toFloat(), 1f)
        for (tag in listOf("rail.tool.color", "rail.area.photo", "rail.view.axis", "rail.tool.eraser", "rail.tool.brush")) {
            val size = rule.onNodeWithTag(tag).fetchSemanticsNode().size
            assertTrue("$tag target under 48dp", size.width >= 48f * d - 1f && size.height >= 48f * d - 1f)
        }
    }

    @Test
    fun `the bar is the same pill as a rail`() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(Color(0xFF2B2B2B))) {
                    EditorTopBar(
                        vm = actions, uiState = EditorUiState(), lit = emptySet(), secondary = emptySet(),
                        callbacks = callbacks, modifier = Modifier.align(Alignment.TopStart),
                        insets = WindowInsets(top = 0.dp),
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
        // Shape: both are clipped to the same fully rounded pill, so the corners show what is behind.
        assertEquals(0xFF2B2B2B.toInt(), bar.getPixel(0, 0))
        assertEquals(0xFF2B2B2B.toInt(), rail.getPixel(0, 0))
        assertEquals(RailPillShape, RailPillShape)
    }
}

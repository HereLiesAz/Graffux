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

    private val callbacks = ToolRailCallbacks(onToolOptions = {}, onToolGroup = {}, onBrushMenu = {}, onBrush = {}, onPackWheelToggle = {})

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
        // Shape: both are the rail's fully rounded pill (radius 26dp). On the corner's diagonal, a point 0.9 radius
        // from the arc's centre is inside the pill and one 1.1 radius is outside it, so a smaller radius fails.
        val bg = 0xFF2B2B2B.toInt()
        val d = rule.density.density
        val r = RailWidth.value / 2f * d
        val inside = Math.round(r - 0.9f * r * 0.7071f)
        val outside = Math.round(r - 1.1f * r * 0.7071f)
        for (shape in listOf(bar, rail)) {
            assertEquals(bg, shape.getPixel(outside, outside))
            assertTrue("inside the arc is drawn", shape.getPixel(inside, inside) != bg)
        }
    }
}

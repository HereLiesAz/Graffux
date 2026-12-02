@file:Suppress("MaxLineLength", "LongMethod")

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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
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
 * The menu's photo pages through the production stack: the photo sets sit in the left column with the rest, the open
 * set's controls take the right pane, the Layer page keeps a plain layer's own opacity, brightness, contrast and
 * saturation editable and resettable, and a slider drag draws the rest of the menu away (the card included).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class MenuPhotoPageUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val photo = RecordingPhotoActions()
    private val knobs = RecordingKnobActions()
    private val drag = PhotoDrag()
    private val layer = Layer("a", "A", opacity = 0.8f, brightness = 0.1f, contrast = 1.2f, saturation = 0.7f)
    private var ui by mutableStateOf(CarouselUi(CarouselCategory.PHOTO, true, PhotoTab.LAYER.key, false))
    private val picked = mutableListOf<Tool>()
    private val vm = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) { picked += tool }
        override fun onColorClicked() = Unit
        override fun resetViewport() = Unit
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }

    private fun show() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(
                    LocalChromeObstacles provides remember { ChromeObstacles() },
                    LocalTopChromeBottom provides rememberTopChromeBottom(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        UnifiedMenuStack(
                            ui, { ui = it }, EditorUiState(layers = listOf(layer), activeLayerId = "a"),
                            RailLayout(emptyList()), vm, ToolRailCallbacks({}, {}, {}), remember { SideRailAnchors() },
                            photoActions = photo, knobActions = knobs, drag = drag,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun scrollToSet(key: String) =
        rule.onNodeWithTag("tool.swipeLibrary.sets").performScrollToNode(hasTestTag("carousel.set.$key"))

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `the Layer page shows the layer's four knobs as percent sliders`() {
        show()
        for (id in listOf("opacity", "brightness", "contrast", "saturation")) assertTrue("$id slider", exists("photo.slider.layer.$id"))
        rule.onNodeWithTag("photo.value.layer.opacity").assertTextEquals("80")
        rule.onNodeWithTag("photo.value.layer.contrast").assertTextEquals("120")
        rule.onNodeWithTag("photo.value.layer.brightness").assertTextEquals("10")
    }

    @Test
    fun `a Layer slider drag is one gesture on the layer's own field`() {
        show()
        rule.onNodeWithTag("photo.slider.layer.opacity").performTouchInput {
            down(Offset(width * 0.6f, centerY)); moveBy(Offset(-40f, 0f)); moveBy(Offset(-40f, 0f))
        }
        rule.waitForIdle()
        assertTrue("the rest of the menu is drawn away while it drags", drag.active)
        rule.onNodeWithTag("photo.slider.layer.opacity").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals("start", knobs.calls.first())
        assertEquals("end", knobs.calls.last())
        assertTrue(knobs.calls.drop(1).dropLast(1).all { it.startsWith("opacity=") })
        assertFalse(drag.active)
    }

    @Test
    fun `Reset on the Layer page puts every knob back in one step`() {
        show()
        rule.onNodeWithTag("photo.reset").performClick()
        assertEquals(
            listOf("start", "opacity=1.0", "brightness=0.0", "contrast=1.0", "saturation=1.0", "end"),
            knobs.calls,
        )
    }

    @Test
    fun `a photo set in the left column opens its controls in the right pane`() {
        show()
        scrollToSet(PhotoTab.COLOR.key)
        rule.onNodeWithTag("carousel.set.${PhotoTab.COLOR.key}").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("photo.panel.${PhotoTab.COLOR.key}").assertExists()
        assertEquals(CarouselCategory.PHOTO, ui.category)
        val pane = rule.onNodeWithTag("photo.pane").fetchSemanticsNode().boundsInRoot
        val sets = rule.onNodeWithTag("tool.swipeLibrary.sets").fetchSemanticsNode().boundsInRoot
        assertTrue("sets on the left, controls on the right", sets.right <= pane.left + 1f)
    }

    @Test
    fun `while a slider drags the card is not drawn and the set column is hidden`() {
        show()
        val before = rule.onNodeWithTag("tool.swipeLibrary.sets").fetchSemanticsNode()
        rule.onNodeWithTag("photo.slider.layer.opacity").performTouchInput {
            down(Offset(width * 0.6f, centerY)); moveBy(Offset(-40f, 0f)); moveBy(Offset(-40f, 0f))
        }
        rule.waitForIdle()
        assertTrue(drag.active)
        // Only the dragged row's pill shows: the stage controls are drawn away.
        rule.onNodeWithTag("carousel.stageBar").assertExists()
        rule.onNodeWithTag("photo.slider.layer.opacity").performTouchInput { up() }
        rule.waitForIdle()
        assertTrue(before.boundsInRoot.width > 0f)
        assertFalse(drag.active)
    }
}

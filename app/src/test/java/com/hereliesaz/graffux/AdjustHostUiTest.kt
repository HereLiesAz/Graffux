@file:Suppress("MagicNumber", "LongMethod")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import com.hereliesaz.graffitixr.design.components.DropRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The production state and host the editor drives ([AdjustState], [AdjustHost]), and the anchor modifier it reports
 * the button through: picking a tool or opening another menu shuts it, a capture hides it, an adjustment layer's tile
 * opens it on that layer's tab, the button toggles it and makes way for the other menus, and the anchor goes when the
 * button does.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class AdjustHostUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val state = AdjustState()
    private var activeTool by mutableStateOf(Tool.NONE)
    private var otherMenu by mutableStateOf(false)
    private var capture by mutableStateOf(false)
    private val photoActions = object : PhotoActions {
        override fun gestureStart(tool: PhotoTool) = Unit
        override fun slider(tool: PhotoTool, slider: PhotoSlider, value: Float) = Unit
        override fun gestureEnd() = Unit
        override fun resetSlider(tool: PhotoTool, slider: PhotoSlider) = Unit
        override fun reset(tool: PhotoTool) = Unit
        override fun compare(comparing: Boolean) = Unit
    }

    private fun setUp() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize()) {
                    AdjustHost(
                        state = state, activeTool = activeTool, otherMenuOpen = otherMenu, hideUiForCapture = capture,
                        anchor = DropRect(40f, 40f, 140f, 140f), adjustment = { null }, actions = photoActions,
                        drag = PhotoDrag(), sheet = PhotoSheetState(), crop = null, retouch = null,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shown() = rule.onAllNodesWithTag("adjust.menu").fetchSemanticsNodes().size == 1

    private fun open() {
        rule.runOnUiThread { state.toggle {} }
        rule.waitForIdle()
    }

    @Test
    fun `picking another tool shuts it and leaving the tool alone does not`() {
        setUp()
        open()
        assertTrue(shown())
        rule.runOnUiThread { activeTool = Tool.BRUSH }
        rule.waitForIdle()
        assertTrue("a tool was picked", !state.open && !shown())
        // Back to no tool: opening it again stays open.
        rule.runOnUiThread { activeTool = Tool.NONE }
        open()
        assertTrue(shown())
    }

    @Test
    fun `opening any other menu shuts it`() {
        setUp()
        open()
        rule.runOnUiThread { otherMenu = true }
        rule.waitForIdle()
        assertTrue(!state.open && !shown())
    }

    @Test
    fun `a capture hides it and it returns when the capture ends`() {
        setUp()
        open()
        rule.runOnUiThread { capture = true }
        rule.waitForIdle()
        assertTrue("hidden for capture", !shown())
        assertTrue("still open underneath", state.open)
        rule.runOnUiThread { capture = false }
        rule.waitForIdle()
        assertTrue(shown())
    }

    @Test
    fun `an adjustment layer's tile opens it on that layer's tab`() {
        setUp()
        rule.runOnUiThread { state.openOn(PhotoTab.COLOR) }
        rule.waitForIdle()
        assertTrue(shown())
        rule.onNodeWithTag("photo.title").assertTextEquals("Colour")
    }

    @Test
    fun `the layer menu's row always opens it, making way first, on the adjustment layer's tab or the last one`() {
        setUp()
        var madeWay = 0
        rule.runOnUiThread { state.tab = PhotoTab.LIGHT }
        // A plain layer: keeps the last tab used.
        rule.runOnUiThread { state.openForLayer(null) { madeWay++ } }
        rule.waitForIdle()
        assertEquals(1, madeWay)
        assertTrue(shown())
        rule.onNodeWithTag("photo.title").assertTextEquals("Light")
        // An adjustment layer: its own tab, and a second pick does not toggle it shut.
        rule.runOnUiThread { state.openForLayer(PhotoTab.COLOR) { madeWay++ } }
        rule.waitForIdle()
        assertEquals(2, madeWay)
        assertTrue("still open, never toggled", state.open && shown())
        rule.onNodeWithTag("photo.title").assertTextEquals("Colour")
        // Every other way it shuts still applies to a layer-menu opening.
        rule.runOnUiThread { otherMenu = true }
        rule.waitForIdle()
        assertTrue(!state.open && !shown())
    }

    @Test
    fun `the button toggles it, making way for the other menus only when it opens, and keeps the tab`() {
        setUp()
        var madeWay = 0
        rule.runOnUiThread { state.toggle { madeWay++ } }
        rule.waitForIdle()
        assertEquals(1, madeWay)
        assertTrue(state.open)
        rule.runOnUiThread { state.tab = PhotoTab.LIGHT }
        rule.runOnUiThread { state.toggle { madeWay++ } }
        rule.waitForIdle()
        assertEquals("shutting it makes way for nothing", 1, madeWay)
        assertTrue(!state.open)
        assertEquals(PhotoTab.LIGHT, state.tab)
    }

    @Test
    fun `its state survives a restore`() {
        val saver = AdjustState.Saver
        val scope = SaverScope { true }
        val saved = with(saver) { scope.save(AdjustState(open = true, tab = PhotoTab.LIGHT)) }
        val back = saver.restore(saved!!)
        assertNotNull(back)
        assertTrue(back!!.open)
        assertEquals(PhotoTab.LIGHT, back.tab)
        assertNull(saver.restore(with(saver) { scope.save(AdjustState()) }!!)!!.tab)
    }

    @Test
    fun `the anchor goes when the button leaves composition`() {
        val anchors = SideRailAnchors()
        var present by mutableStateOf(true)
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                if (present) Box(Modifier.adjustButtonAnchor(anchors).fillMaxSize())
            }
        }
        rule.waitForIdle()
        assertNotNull("reported while the button is there", anchors.adjust)
        rule.runOnUiThread { present = false }
        rule.waitForIdle()
        assertNull("cleared once it is gone", anchors.adjust)
    }
}

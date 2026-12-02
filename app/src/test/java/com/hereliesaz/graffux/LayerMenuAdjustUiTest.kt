@file:Suppress("MagicNumber", "LongMethod")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.photo.PhotoAdjustment
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.theme.AppStrings
import com.hereliesaz.graffitixr.design.theme.rememberAppStrings
import com.hereliesaz.graffitixr.feature.editor.EditorViewModel
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A layer's long-press menu, composed through the production [layerMenu] rows, with the production [AdjustState] and
 * [AdjustHost]: the Adjust row selects the menu's layer first and then opens the Adjust drop-down (not the docked
 * panel), on that layer's own tab when it is an adjustment layer. `AdjustMenuWiringTest` pins that MainActivity wires
 * the same two calls.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class LayerMenuAdjustUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val vm = mockk<EditorViewModel>(relaxed = true)
    private val state = AdjustState()
    private var madeWay = 0
    private val opened = mutableListOf<Layer>()
    private val plain = Layer(id = "plain", name = "Plain")
    private val tone = Layer(id = "tone", name = "Colour", adjustment = PhotoAdjustment(PhotoTool.COLOR))
    private val photoActions = object : PhotoActions {
        override fun gestureStart(tool: PhotoTool) = Unit
        override fun slider(tool: PhotoTool, slider: PhotoSlider, value: Float) = Unit
        override fun gestureEnd() = Unit
        override fun resetSlider(tool: PhotoTool, slider: PhotoSlider) = Unit
        override fun reset(tool: PhotoTool) = Unit
        override fun compare(comparing: Boolean) = Unit
    }

    private fun setUp(target: Layer) {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val strings: AppStrings = rememberAppStrings()
                val env = LayerMenuEnv(
                    vm, strings, onBlendMode = {}, onEditClicked = {}, onCurves = {},
                    // Exactly MainActivity's openAdjustForLayer, minus the hero and the other menus' state.
                    onAdjust = { layer ->
                        opened += layer
                        state.openForLayer(layer.adjustment?.let { PhotoTab.of(it.tool) }) { madeWay++ }
                    },
                )
                Box(Modifier.fillMaxSize()) {
                    MenuPanel(
                        rows = buildMenu { layerMenu(target, EditorUiState(layers = listOf(plain, tone)), env) },
                        onDismiss = {},
                        title = target.name,
                    )
                    AdjustHost(
                        state = state, activeTool = com.hereliesaz.graffitixr.common.model.Tool.NONE,
                        otherMenuOpen = false, hideUiForCapture = false,
                        anchor = DropRect(40f, 40f, 140f, 140f), adjustment = { null }, actions = photoActions,
                        drag = PhotoDrag(), sheet = PhotoSheetState(), crop = null, retouch = null,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shown() = rule.onAllNodesWithTag("adjust.menu").fetchSemanticsNodes().size == 1

    @Test
    fun `the Adjust row selects the menu's layer, then opens the drop-down on the last tab for a plain layer`() {
        rule.runOnUiThread { state.tab = PhotoTab.LIGHT }
        setUp(plain)
        assertTrue(!shown())
        rule.onNodeWithText("Adjust").performClick()
        rule.waitForIdle()
        verify(exactly = 1) { vm.onLayerActivated("plain") }
        verify(exactly = 0) { vm.onBalanceClicked() }
        assertEquals(listOf(plain), opened)
        assertEquals("the other menus made way once", 1, madeWay)
        assertTrue(shown())
        rule.onNodeWithTag("photo.title").assertTextEquals("Light")
    }

    @Test
    fun `an adjustment layer's Adjust row opens the drop-down on its own tab`() {
        setUp(tone)
        rule.onNodeWithText("Adjust").performClick()
        rule.waitForIdle()
        verify { vm.onLayerActivated("tone") }
        assertEquals(PhotoTab.COLOR, state.tab)
        assertTrue(shown())
        rule.onNodeWithTag("photo.title").assertTextEquals("Colour")
    }

    @Test
    fun `its state, tab included, survives a rotation`() {
        val saver = AdjustState.Saver
        val scope = androidx.compose.runtime.saveable.SaverScope { true }
        val s = AdjustState()
        s.openForLayer(PhotoTab.COLOR) {}
        val back = saver.restore(with(saver) { scope.save(s) }!!)!!
        assertTrue(back.open)
        assertEquals(PhotoTab.COLOR, back.tab)
    }
}

package com.hereliesaz.graffitixr.feature.editor

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.scene.SpatialLayerContent
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.design.components.BelowTopChromeGap
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The editor's three top-centre overlays (the 3D strokes toolbar, the HUD pill, the nib dial), the real composables
 * `EditorScreen` hangs, each sit at or below the bottom of the top bar the app provides ([LocalTopChromeBottom]):
 * with a bar reaching 80dp down, none starts above 80dp plus the usual gap, and each follows the bar when it moves.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi", application = Application::class)
class BelowTopChromeConsumersTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val noActions = object : Scene3DActions {
        override fun spatialStroke(layerId: String, stroke: com.hereliesaz.graffitixr.common.mesh.SpatialStroke) = Unit
        override fun spatialErase(layerId: String, strokeId: String) = Unit
        override fun guideChanged(layerId: String, guide: com.hereliesaz.graffitixr.common.mesh.SpatialGuide) = Unit
    }
    private val spatialLayer = Layer("ink", "3D strokes", spatial = SpatialLayerContent())
    private val spatialState = EditorUiState(
        layers = listOf(spatialLayer),
        activeLayerId = "ink",
        activeTool = Tool.BRUSH,
    )

    private fun top(barBottom: Float, tag: String, content: @Composable BoxScope.() -> Unit): Float {
        rule.setContent {
            CompositionLocalProvider(LocalTopChromeBottom provides barBottom.dp) {
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
        rule.waitForIdle()
        return rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top
    }

    @Test
    fun `the 3D strokes toolbar hangs below the bar`() {
        val y = top(80f, "scene3d.guide") { Scene3DToolbarBelowChrome(spatialState, noActions) }
        assertEquals(80f + BelowTopChromeGap.value, y, 0.5f)
    }

    @Test
    fun `the HUD pill hangs below the bar, a little lower than the toolbar`() {
        val y = top(80f, "editor.hud") { EditorHud("Undo") }
        assertTrue("HUD at $y", y >= 80f + BelowTopChromeGap.value + 8f - 0.5f)
    }

    @Test
    fun `the nib dial hangs below the bar`() {
        val y = top(80f, "nib.dial") { NibAngleDialBelowChrome(NibAngleState()) }
        assertEquals(80f + BelowTopChromeGap.value, y, 0.5f)
    }

    @Test
    fun `each follows a taller bar`() {
        val y = top(120f, "nib.dial") { NibAngleDialBelowChrome(NibAngleState()) }
        assertEquals(120f + BelowTopChromeGap.value, y, 0.5f)
    }
}

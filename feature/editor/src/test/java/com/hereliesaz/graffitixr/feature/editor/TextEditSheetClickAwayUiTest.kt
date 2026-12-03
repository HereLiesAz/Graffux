package com.hereliesaz.graffitixr.feature.editor

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.LocalOpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.LocalSurfaceAnchor
import com.hereliesaz.graffitixr.design.components.OpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.SurfaceAnchor
import com.hereliesaz.graffitixr.design.components.trackSurfaceAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The text edit sheet is an open surface: a press outside it closes it through its own onDismiss (so what was typed is
 * applied, exactly as Done applies it) and the press still reaches the canvas beneath. A press inside it changes
 * nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TextEditSheetClickAwayUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = OpenSurfaceHost()
    private val anchor = SurfaceAnchor()
    private var open by mutableStateOf(true)
    private var dismissed = 0
    private var canvasPresses = 0

    private fun show() {
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    Box(Modifier.fillMaxWidth().height(200.dp).testTag("canvas").clickable { canvasPresses++ })
                    if (open) {
                        TextEditDialog(
                            initialText = "Hi", initialFontName = "Roboto", initialSizeDp = 24f, initialKerningEm = 0f,
                            initialColorArgb = 0xFFFFFFFF.toInt(), initialBold = false, initialItalic = false,
                            initialHasOutline = false, initialHasDropShadow = false,
                initialBoxWidthDp = null, initialTextAlign = com.hereliesaz.graffitixr.common.model.TextBoxAlign.LEFT,
                            onTextChange = {}, onFontChange = {}, onSizeChange = {}, onSizeStart = {},
                            onSizeCommit = {},
                            onKerningChange = {}, onKerningStart = {}, onKerningCommit = {}, onColorChange = {},
                            onStyleChange = { _, _, _, _ -> }, onAlign = {}, onBoxWidthChange = {}, onTextAlignChange = {},
                            onDismiss = { dismissed++; open = false },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `an outside press closes the sheet at once, applies it once, and reaches the canvas`() {
        show()
        assertTrue(host.isOpen)
        rule.onNodeWithTag("canvas").performTouchInput { click(center) }
        rule.waitForIdle()
        assertFalse("the sheet is gone", open)
        assertEquals("closed through its own dismiss, once", 1, dismissed)
        assertEquals("the press reached the canvas", 1, canvasPresses)
        assertEquals("nothing is left registered", 0, host.size)
    }

    @Test
    fun `a press inside the sheet leaves it open`() {
        show()
        rule.onNodeWithTag("surface.sheet").performTouchInput { click(center) }
        rule.waitForIdle()
        assertTrue(open)
        assertEquals(0, dismissed)
        assertEquals(0, canvasPresses)
    }
}

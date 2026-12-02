package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.AdjustmentsPanel
import com.hereliesaz.graffitixr.design.components.AdjustmentsState
import com.hereliesaz.graffitixr.design.components.LocalOpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.LocalSurfaceAnchor
import com.hereliesaz.graffitixr.design.components.OpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind
import com.hereliesaz.graffitixr.design.components.SurfaceAnchor
import com.hereliesaz.graffitixr.design.components.openSurface
import com.hereliesaz.graffitixr.design.components.trackSurfaceAnchor
import com.hereliesaz.graffitixr.design.theme.rememberAppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Back through the real [surfaceBackLayer] and [topmost], as MainActivity stacks them: a surface that closes on a
 * press and not on Back (the Transform, Extensions and Adjust/Color panels, the menus, the pad) must not swallow Back,
 * or the layer below it (activePanel, the sheet, a window) is shadowed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SurfaceBackUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = OpenSurfaceHost()
    private val anchor = SurfaceAnchor()
    private var panelOpen by mutableStateOf(true)
    private var panelClosed = 0
    private var surfaceClosed = 0

    private fun show(kind: OpenSurfaceKind, backCloses: Boolean) = rule.setContent {
        CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
            Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                Box(Modifier.size(100.dp).openSurface(kind, { surfaceClosed++ }, backCloses = backCloses))
            }
        }
    }

    private fun layers() = listOf(
        surfaceBackLayer(host),
        BackLayer(panelOpen) { panelClosed++; panelOpen = false },
    )

    @Test
    fun `a panel that closes on a press and not on Back leaves Back to the layer below`() {
        show(OpenSurfaceKind.LightDismiss, backCloses = false)
        rule.waitForIdle()
        assertEquals(1, host.size)
        layers().topmost()!!.close()
        assertEquals("Back reached the active panel's layer", 1, panelClosed)
        assertEquals("the surface itself was not Back's", 0, surfaceClosed)
    }

    @Test
    fun `the real Adjust and Colour panel registers without claiming Back`() {
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    AdjustmentsPanel(
                        state = AdjustmentsState(hasImage = true),
                        showKnobs = true, showColorBalance = false, isLandscape = false, screenHeight = 891.dp,
                        onOpacityChange = {}, onBrightnessChange = {}, onContrastChange = {},
                        onSaturationChange = {}, onColorBalanceRChange = {}, onColorBalanceGChange = {},
                        onColorBalanceBChange = {}, onAdjustmentStart = {}, onAdjustmentEnd = {},
                        onDismiss = { surfaceClosed++ },
                        strings = rememberAppStrings(),
                    )
                }
            }
        }
        rule.waitForIdle()
        assertEquals("the panel is a registered surface", 1, host.size)
        layers().topmost()!!.close()
        assertEquals("Back reached the layer below the panel", 1, panelClosed)
        assertEquals(0, surfaceClosed)
    }

    @Test
    fun `a surface that answers Back is closed by Back before the layer below`() {
        show(OpenSurfaceKind.LightDismiss, backCloses = true)
        rule.waitForIdle()
        layers().topmost()!!.close()
        assertEquals(1, surfaceClosed)
        assertEquals(0, panelClosed)
    }

    @Test
    fun `a modal still holds Back`() {
        show(OpenSurfaceKind.Modal, backCloses = false)
        rule.waitForIdle()
        layers().topmost()!!.close()
        assertEquals("Back is swallowed by the modal, as before", 0, panelClosed)
    }

    @Test
    fun `with nothing open the surface layer is down`() {
        assertFalse(surfaceBackLayer(host).open)
        assertTrue(layers().topmost()!!.open)
    }
}

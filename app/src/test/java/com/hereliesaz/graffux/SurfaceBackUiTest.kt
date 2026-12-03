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
import com.hereliesaz.graffitixr.common.model.Layer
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
import com.hereliesaz.graffitixr.feature.editor.ExtensionsPanel
import com.hereliesaz.graffitixr.feature.editor.TransformPanel
import com.hereliesaz.graffitixr.feature.editor.dockedPanelSurface
import io.mockk.mockk
import androidx.compose.ui.unit.IntOffset
import com.hereliesaz.graffitixr.design.GraffuxIcons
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

    /**
     * The real Transform and Extensions panels with the registration EditorUi gives them
     * ([dockedPanelSurface], the one definition), under the layers MainActivity stacks. A press-only surface must not
     * swallow Back: `activePanel`'s layer is what closes them.
     */
    @Test
    fun `the real Transform panel registers without claiming Back`() {
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    TransformPanel(
                        activeLayer = Layer("a", "A"),
                        actions = mockk(relaxed = true),
                        modifier = Modifier.dockedPanelSurface({ null }) { surfaceClosed++ },
                    )
                }
            }
        }
        rule.waitForIdle()
        assertEquals("the panel is a registered surface", 1, host.size)
        layers().topmost()!!.close()
        assertEquals("Back reached activePanel's layer", 1, panelClosed)
        assertEquals("not the surface's own dismiss", 0, surfaceClosed)
    }

    @Test
    fun `the real Extensions panel registers without claiming Back`() {
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    Box(Modifier.dockedPanelSurface({ null }) { surfaceClosed++ }) {
                        ExtensionsPanel(
                            extensions = emptyList(), activeExtension = null, contributionsOf = { emptyList() },
                            onSelect = {}, onSelectContribution = { _, _ -> }, onBack = {}, onClose = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        assertEquals("the panel is a registered surface", 1, host.size)
        layers().topmost()!!.close()
        assertEquals("Back reached activePanel's layer", 1, panelClosed)
        assertEquals(0, surfaceClosed)
    }

    @Test
    fun `an outside press closes the Transform panel through its own dismiss, not through Back`() {
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    Box(Modifier.size(100.dp).dockedPanelSurface({ null }) { surfaceClosed++ })
                }
            }
        }
        rule.waitForIdle()
        host.onPress(androidx.compose.ui.geometry.Offset(900f, 1800f))
        assertEquals(1, surfaceClosed)
        assertEquals(0, panelClosed)
    }

    /**
     * The #925 review said a floating toolbox had no openSurface registration. It has one: the open actions panel is an
     * [AnchoredMenuPanel], which registers (the pill is its trigger, not a surface). What it lacked was Back: a
     * press-only surface leaves Back to the layer that owns its open flag, and none owned the toolbox's, so Back left
     * the app from under an open toolbox. MainActivity's [toolboxIdsOpen] layer now closes it.
     */
    @Test
    fun `an open toolbox panel is a registered surface and Back folds it through its own layer`() {
        var expanded by mutableStateOf(true)
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    FloatingToolbox(
                        spec = ToolboxSpec(
                            "area.model", "3D", GraffuxIcons.GuideIsometric, false, listOf(ToolboxAction("Row") {}),
                        ),
                        expanded = expanded, onExpandedChange = { expanded = it }, initialOffset = IntOffset(100, 100),
                    )
                }
            }
        }
        rule.waitForIdle()
        assertEquals("the panel registers as a surface", 1, host.size)
        assertFalse("and does not hold the surface Back layer", surfaceBackLayer(host).open)
        val layers = listOf(
            surfaceBackLayer(host),
            toolboxBackLayer(toolboxIdsOpen(listOf("area.model" to true), mapOf("area.model" to expanded))) {
                expanded = false
            },
        )
        layers.topmost()!!.close()
        rule.waitForIdle()
        assertFalse("Back folded the toolbox", expanded)
        assertEquals("the panel left the registry", 0, host.size)
    }

    @Test
    fun `one Back folds one toolbox, and a popover over a toolbox panel closes first`() {
        val folded = mutableListOf<String>()
        val open = listOf("area.model", "area.figma")
        val toolbox = toolboxBackLayer(open) { folded += it }
        // MainActivity's order: the surface layer, then the toolbox layer.
        show(OpenSurfaceKind.LightDismiss, backCloses = true)
        rule.waitForIdle()
        val list = listOf(surfaceBackLayer(host), toolbox)
        list.topmost()!!.close()
        assertEquals("the popover answered first", 1, surfaceClosed)
        assertEquals(emptyList<String>(), folded)
        listOf(toolbox).topmost()!!.close()
        assertEquals("one toolbox per Back", listOf("area.figma"), folded)
    }

    @Test
    fun `a toolbox that is not shown, or not expanded, holds no Back layer`() {
        assertEquals(emptyList<String>(), toolboxIdsOpen(listOf("area.model" to false), mapOf("area.model" to true)))
        assertEquals(emptyList<String>(), toolboxIdsOpen(listOf("area.model" to true), mapOf("area.model" to false)))
        assertEquals(emptyList<String>(), toolboxIdsOpen(listOf("area.model" to true), emptyMap()))
        val both = listOf("area.model" to true, "area.figma" to true)
        assertEquals(listOf("area.figma"), toolboxIdsOpen(both, mapOf("area.figma" to true)))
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

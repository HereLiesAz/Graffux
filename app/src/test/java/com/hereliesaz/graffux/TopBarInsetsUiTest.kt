@file:Suppress("MaxLineLength", "MagicNumber")

package com.hereliesaz.graffux

import android.app.Application
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import com.hereliesaz.graffitixr.design.components.belowTopChrome
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.graphics.Insets
import androidx.core.view.DisplayCutoutCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The production inset path: the chrome inside the editor's safe-drawing parent, the top bar with its
 * default insets, and REAL window insets dispatched to the window (status bar shown, then hidden, with
 * and without a display cutout). Nothing is injected by hand.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class TopBarInsetsUiTest {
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

    private val d get() = rule.density.density

    private fun show() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(Color(0xFF2B2B2B))) {
                    // The same frame MainActivity draws its chrome in.
                    ChromeSafeArea {
                        EditorTopBar(
                            vm = actions, uiState = EditorUiState(), lit = emptySet(), secondary = emptySet(),
                            callbacks = callbacks, modifier = Modifier.align(Alignment.TopStart),
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    /** Dispatches a real insets change to the window: [statusDp] shown or hidden, [cutoutDp] of display cutout. */
    private fun dispatch(statusDp: Int, statusVisible: Boolean, cutoutDp: Int) {
        val status = Insets.of(0, (statusDp * d).toInt(), 0, 0)
        val cutout = Insets.of(0, (cutoutDp * d).toInt(), 0, 0)
        val builder = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), if (statusVisible) status else Insets.NONE)
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), status)
            .setVisible(WindowInsetsCompat.Type.statusBars(), statusVisible)
        if (cutoutDp > 0) {
            builder.setInsets(WindowInsetsCompat.Type.displayCutout(), cutout)
            builder.setDisplayCutout(DisplayCutoutCompat(Rect(0, cutout.top, 0, 0), listOf(Rect(0, 0, 100, cutout.top))))
        }
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, builder.build()) }
        rule.waitForIdle()
    }

    private fun belowTopBarBox() {
        rule.activityRule.scenario.onActivity { WindowCompat.setDecorFitsSystemWindows(it.window, false) }
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalTopChromeBottom provides rememberTopChromeBottom()) {
                    Box(Modifier.fillMaxSize()) {
                        ChromeSafeArea {
                            EditorTopBar(
                                vm = actions, uiState = EditorUiState(), lit = emptySet(), secondary = emptySet(),
                                callbacks = callbacks, modifier = Modifier.align(Alignment.TopStart),
                            )
                        }
                        // Full-bleed content outside the safe area (the editor's HUD, 3D toolbar, nib dial).
                        Box(Modifier.align(Alignment.TopCenter).belowTopChrome(0.dp).size(10.dp).testTag("below"))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `full-bleed content below the bar starts exactly at the bar's bottom for every inset`() {
        belowTopBarBox()
        for ((status, visible, cutout) in listOf(Triple(24, true, 0), Triple(24, false, 0), Triple(24, false, 30), Triple(24, true, 30))) {
            dispatch(statusDp = status, statusVisible = visible, cutoutDp = cutout)
            val bar = rule.onNodeWithTag("rail.topbar").fetchSemanticsNode().boundsInRoot
            val below = rule.onNodeWithTag("below").fetchSemanticsNode().boundsInRoot
            assertEquals("status=$status visible=$visible cutout=$cutout", bar.bottom, below.top, 1f)
        }
    }

    private fun topDp() = rule.onNodeWithTag("rail.topbar").fetchSemanticsNode().boundsInRoot.top / d

    @Test
    fun `the bar follows the real insets from status bar shown to hidden`() {
        show()
        val gap = TopBarGap.value
        dispatch(statusDp = 24, statusVisible = true, cutoutDp = 0)
        println("MEASURED status visible: ${topDp()}")
        assertEquals("status bar shown: its height + gap", 24f + gap, topDp(), 0.6f)
        dispatch(statusDp = 24, statusVisible = false, cutoutDp = 0)
        println("MEASURED hidden no cutout: ${topDp()}")
        assertEquals("hidden, no cutout: the gap", gap, topDp(), 0.6f)
        dispatch(statusDp = 24, statusVisible = false, cutoutDp = 30)
        println("MEASURED hidden cutout 30: ${topDp()}")
        assertEquals("hidden with a 30dp cutout: below it", 30f + gap, topDp(), 0.6f)
        dispatch(statusDp = 24, statusVisible = true, cutoutDp = 30)
        println("MEASURED visible + cutout 30: ${topDp()}")
        assertEquals("shown with a taller cutout: the larger of the two", 30f + gap, topDp(), 0.6f)
        dispatch(statusDp = 24, statusVisible = true, cutoutDp = 0)
        assertEquals("shown again", 24f + gap, topDp(), 0.6f)
    }
}

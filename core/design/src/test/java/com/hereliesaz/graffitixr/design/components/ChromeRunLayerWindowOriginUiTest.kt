@file:Suppress("MagicNumber", "MaxLineLength")

package com.hereliesaz.graffitixr.design.components

import android.app.Application
import android.view.Gravity
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * In split-screen / freeform the window's top is not the screen's top. [LocalTopChromeBottom] is measured from
 * the window's top, so a [ChromeRunLayer] whose window sits at a nonzero screen y must put its content below
 * `windowTop + clearance`, not below `max(layerScreenTop, clearance)` (which drops the clearance entirely).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class ChromeRunLayerWindowOriginUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun offsetWindow() {
        val windowY = (600 * rule.density.density).toInt()
        rule.runOnUiThread {
            val w = rule.activity.window
            w.setGravity(Gravity.TOP)
            val lp = w.attributes
            lp.y = windowY
            rule.activity.windowManager.updateViewLayout(w.decorView, lp)
        }
    }

    @Test
    fun withoutARegistryAnOffsetWindowAddsNoClearance() {
        offsetWindow()
        rule.setContent {
            CompositionLocalProvider(LocalTopChromeBottom provides 0.dp) {
                Box(Modifier.fillMaxSize()) {
                    ChromeRunLayer(vertical = RunVertical.TOP, dock = RunDock.FILL) {
                        Box(Modifier.fillMaxWidth().height(20.dp).testTag("c"))
                    }
                }
            }
        }
        rule.waitForIdle()
        val top = rule.onNodeWithTag("c").fetchSemanticsNode().positionInRoot.y
        assertTrue("content top $top should be 0 with no chrome and no registry", top <= 1f)
    }

    @Test
    fun contentClearsTopBarWhenTheWindowIsOffsetOnScreen() {
        val d = rule.density.density
        val windowY = (600 * d).toInt()
        rule.runOnUiThread {
            val w = rule.activity.window
            w.setGravity(Gravity.TOP)
            val lp = w.attributes
            lp.y = windowY
            rule.activity.windowManager.updateViewLayout(w.decorView, lp)
        }
        var layerScreenTop = 0f
        rule.setContent {
            CompositionLocalProvider(LocalChromeObstacles provides ChromeObstacles(), LocalTopChromeBottom provides 80.dp) {
                Box(Modifier.fillMaxSize().onGloballyPositioned { layerScreenTop = it.positionOnScreen().y }) {
                    ChromeRunLayer(vertical = RunVertical.TOP, dock = RunDock.FILL) {
                        Box(Modifier.fillMaxWidth().height(20.dp).testTag("c"))
                    }
                }
            }
        }
        rule.waitForIdle()
        val windowTop = layerScreenTop
        val contentTopInWindow = rule.onNodeWithTag("c").fetchSemanticsNode().positionInRoot.y
        val limit = (80 + BelowTopChromeGap.value) * d
        assertTrue("content top $contentTopInWindow (window) is above the top bar limit $limit; screen offset $windowTop", contentTopInWindow >= limit - 1f)
    }
}

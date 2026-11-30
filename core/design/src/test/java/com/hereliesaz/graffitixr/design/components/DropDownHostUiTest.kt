@file:Suppress("MagicNumber", "MaxLineLength")

package com.hereliesaz.graffitixr.design.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** [AnchoredDropDown] on its own: its container is the registered safe area, not the whole layer it fills. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class DropDownHostUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a menu opened over a popup-sized layer stays inside the safe area`() {
        val d = rule.density.density
        val registry = ChromeObstacles()
        registry.safeArea = DropRect(0f, 100f * d, 411f * d, 860f * d)
        val anchor = DropRect(300f * d, 700f * d, 348f * d, 748f * d)
        rule.setContent {
            CompositionLocalProvider(LocalChromeObstacles provides registry) {
                Box(Modifier.fillMaxSize()) {
                    AnchoredDropDown(anchor, preferredSide = DropSide.ABOVE) {
                        Box(Modifier.size(200.dp, 1200.dp).testTag("menu"))
                    }
                }
            }
        }
        rule.waitForIdle()
        val b = rule.onNodeWithTag("menu").fetchSemanticsNode().boundsInRoot
        assertTrue("top ${b.top} not above the safe area's ${100f * d}", b.top >= 100f * d - 1f)
        assertTrue(b.bottom <= 860f * d + 1f)
        assertTrue("clear of the anchor", !DropRect(b.left, b.top, b.right, b.bottom).overlaps(anchor))
    }
}

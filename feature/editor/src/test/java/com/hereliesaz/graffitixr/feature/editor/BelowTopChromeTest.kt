package com.hereliesaz.graffitixr.feature.editor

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
import com.hereliesaz.graffitixr.design.components.BelowTopChromeGap
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import com.hereliesaz.graffitixr.design.components.belowTopChrome
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Full-bleed editor content (HUD, 3D toolbar, nib dial) hangs below whatever the app says the top bar's bottom is. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi", application = Application::class)
class BelowTopChromeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `content starts the gap below the provided bar bottom`() {
        rule.setContent {
            CompositionLocalProvider(LocalTopChromeBottom provides 80.dp) {
                Box(Modifier.fillMaxSize()) { Box(Modifier.belowTopChrome().size(10.dp).testTag("c")) }
            }
        }
        val top = rule.onNodeWithTag("c").fetchSemanticsNode().boundsInRoot.top
        assertEquals(80f + BelowTopChromeGap.value, top, 0.5f)
    }
}

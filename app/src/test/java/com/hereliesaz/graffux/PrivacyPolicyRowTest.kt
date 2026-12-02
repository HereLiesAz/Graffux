package com.hereliesaz.graffux

import android.app.Application
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * E-05: the privacy policy has to be reachable from inside the app. The row opens the hosted copy; the URL is the one
 * the README documents as the deployed policy.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PrivacyPolicyRowTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun `tapping Privacy policy opens the hosted policy in the browser`() {
        rule.setContent { MaterialTheme(colorScheme = darkColorScheme()) { PrivacyPolicyRow() } }
        rule.onNodeWithText("Privacy policy").performClick()
        val started = shadowOf(rule.activity).nextStartedActivity
        assertNotNull("tapping the row started nothing", started)
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals("https://graffux.hereliesaz.workers.dev/PRIVACY_POLICY.md", started.dataString)
    }

    @Test fun `the policy address is the one the README documents as deployed`() {
        val readme = listOf(File("../README.md"), File("README.md")).first { it.exists() }.readText()
        val url = rule.activity.getString(R.string.privacy_policy_url)
        assertTrue("README does not document $url", readme.contains(url))
    }
}

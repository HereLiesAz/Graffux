@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The launch update check used to run on every launch with no way to turn it off, behind a modal that came back every
 * time it was dismissed. It now has a switch in Settings > Privacy and a Later that holds it back for a week.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class UpdatePromptTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication()

    private val available = UpdateStatus.Available(UpdateChannel.GITHUB, "9.9.9", "https://example.com/r".toUri())

    @Test fun `the check runs at launch by default`() {
        assertTrue(PrivacyConsent.shouldCheckForUpdateOnLaunch(app, now = 0L))
    }

    @Test fun `switched off, the launch makes no check`() {
        PrivacyConsent.setUpdateCheckEnabled(app, false)
        assertFalse(PrivacyConsent.updateCheckEnabled(app))
        assertFalse(PrivacyConsent.shouldCheckForUpdateOnLaunch(app, now = Long.MAX_VALUE))
    }

    @Test fun `Later holds the check back for a week, then it resumes`() {
        PrivacyConsent.snoozeUpdatePrompt(app, now = 1_000L)
        assertFalse(PrivacyConsent.shouldCheckForUpdateOnLaunch(app, now = 1_000L + 1))
        assertFalse(PrivacyConsent.shouldCheckForUpdateOnLaunch(app, now = 1_000L + PrivacyConsent.UPDATE_SNOOZE_MS - 1))
        assertTrue(PrivacyConsent.shouldCheckForUpdateOnLaunch(app, now = 1_000L + PrivacyConsent.UPDATE_SNOOZE_MS))
    }

    @Test fun `the modal offers Later, and Later is not the same as Update`() {
        var dismissed = 0
        var later = 0
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                UpdateDialog(available, onDismiss = { dismissed++ }, onLater = { later++ })
            }
        }
        rule.onNodeWithText("Later").assertExists()
        rule.onNodeWithTag("update.later").performClick()
        assertEquals(1, later)
        assertEquals(0, dismissed)
    }

    @Test fun `the Settings privacy section has the update switch and it writes the choice`() {
        rule.setContent { MaterialTheme(colorScheme = darkColorScheme()) { androidx.compose.foundation.layout.Column { PrivacyConsentRows() } } }
        assertTrue(PrivacyConsent.updateCheckEnabled(app))
        rule.onNodeWithText("Check for updates at launch").performClick()
        rule.waitForIdle()
        assertFalse(PrivacyConsent.updateCheckEnabled(app))
    }
}

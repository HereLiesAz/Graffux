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
 * time it was dismissed. It now has a switch in Settings > Privacy and a Later that holds it back for a week; Back and a
 * tap outside only close the dialog, they do not snooze (docs/PRIVACY_POLICY.md says exactly this).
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

    /** A real Back key (down then up) into the dialog window's root, as the system delivers it. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    private fun pressBackInDialog() {
        val root = rule.onNodeWithTag("update.later").fetchSemanticsNode().root
        val view = (root as androidx.compose.ui.platform.ViewRootForTest).view.rootView
        rule.runOnUiThread {
            view.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
            view.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        }
        rule.waitForIdle()
    }

    @Test fun `Back on the modal dismisses it without the snooze that only Later sets`() {
        var dismissed = 0
        var later = 0
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                UpdateDialog(available, onDismiss = { dismissed++ }, onLater = { later++ })
            }
        }
        pressBackInDialog()
        assertEquals("Back closes the dialog", 1, dismissed)
        assertEquals("and is not Later", 0, later)
    }

    @Test fun `the launch prompt snoozes on Later and not on Back`() {
        var closed = 0
        rule.setContent { MaterialTheme(colorScheme = darkColorScheme()) { LaunchUpdateDialog(available) { closed++ } } }
        pressBackInDialog()
        assertEquals(1, closed)
        assertTrue("Back did not snooze the launch check", PrivacyConsent.shouldCheckForUpdateOnLaunch(app, now = 1L))
        rule.onNodeWithTag("update.later").performClick()
        assertEquals(2, closed)
        assertFalse("Later did", PrivacyConsent.shouldCheckForUpdateOnLaunch(app, now = System.currentTimeMillis() + 1L))
    }

    @Test fun `the Settings privacy section has the update switch and it writes the choice`() {
        rule.setContent { MaterialTheme(colorScheme = darkColorScheme()) { androidx.compose.foundation.layout.Column { PrivacyConsentRows() } } }
        assertTrue(PrivacyConsent.updateCheckEnabled(app))
        rule.onNodeWithText("Check for updates at launch").performClick()
        rule.waitForIdle()
        assertFalse(PrivacyConsent.updateCheckEnabled(app))
    }
}

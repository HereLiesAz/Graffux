@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.hereliesaz.graffitixr.feature.editor.ProjectGateState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The front door's photo path through a process recreation (the saved state, not just the readiness predicate): the
 * picked photos start the project once, and a process that comes back after that must not send them into a later one.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class FrontDoorPhotoRestoreUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val uri = android.net.Uri.parse("content://x/1")
    private val door = ProjectGateState("Untitled 1", cancellable = false)
    private var gate by mutableStateOf<ProjectGateState?>(null)
    private val sends = mutableListOf<List<android.net.Uri>>()
    private lateinit var state: FrontDoorPhotoState

    private fun host(tester: StateRestorationTester) {
        tester.setContent {
            state = rememberFrontDoorPhotoState()
            // The same effect MainActivity runs.
            LaunchedEffect(gate, state.photos, state.sent) {
                state.settle(gate)?.let { sends += it }
            }
        }
        rule.waitForIdle()
    }

    @Test fun `a pick is sent once and not again`() {
        val tester = StateRestorationTester(rule)
        gate = door
        host(tester)
        state.pick(listOf(uri))
        rule.waitForIdle()
        assertEquals(listOf(listOf(uri)), sends)
        rule.waitForIdle()
        assertEquals("not in a loop", 1, sends.size)
    }

    @Test fun `a pick made before the door is up survives recreation and is sent when it is`() {
        val tester = StateRestorationTester(rule)
        gate = null
        host(tester)
        state.pick(listOf(uri))
        rule.waitForIdle()
        assertTrue("nothing to send into yet", sends.isEmpty())
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertEquals(listOf(uri), state.photos)
        gate = door
        rule.waitForIdle()
        assertEquals(listOf(listOf(uri)), sends)
    }

    @Test fun `photos already sent do not follow a recreated process into a later new project`() {
        val tester = StateRestorationTester(rule)
        gate = door
        host(tester)
        state.pick(listOf(uri))
        rule.waitForIdle()
        assertEquals(1, sends.size)
        // The process dies after the create went out, before the gate cleared the photos.
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertTrue("the sent mark is restored with the photos", state.sent)
        // The project exists (no gate); a later File > New and then the door again must not re-send.
        gate = null
        rule.waitForIdle()
        assertTrue("dropped once the project exists", state.photos.isEmpty())
        gate = door
        rule.waitForIdle()
        assertEquals("still only the first send", 1, sends.size)
    }

    @Test fun `a failed create keeps the photos and does not loop, and a new pick sends again`() {
        val tester = StateRestorationTester(rule)
        gate = door
        host(tester)
        state.pick(listOf(uri))
        rule.waitForIdle()
        // The create is under way (the gate goes busy), then it failed and the door is up again, as
        // onProjectGateSave leaves it. The gate really changes twice; the photos must not be sent again.
        gate = door.copy(busyLabel = "Saving…")
        rule.waitForIdle()
        assertEquals("busy: nothing more sent", 1, sends.size)
        gate = door.copy(busyLabel = null)
        rule.waitForIdle()
        assertEquals("door back after a failed create: no resend loop", 1, sends.size)
        assertTrue("the send mark stays set", state.sent)
        assertEquals(listOf(uri), state.photos)
        val second = android.net.Uri.parse("content://x/2")
        state.pick(listOf(second))
        rule.waitForIdle()
        assertEquals(listOf(listOf(uri), listOf(second)), sends)
    }

    @Test fun `choosing Draw drops a pick that was waiting`() {
        val tester = StateRestorationTester(rule)
        gate = null
        host(tester)
        state.pick(listOf(uri))
        state.discard()
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertTrue(state.photos.isEmpty())
        assertEquals(false, state.sent)
    }
}

@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.hereliesaz.graffitixr.design.theme.Gx
import com.hereliesaz.graffitixr.feature.editor.ProjectGateState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The launch with no project is one line and two ways in, not the New project form; the form stays for File > New.
 * (A launch with a project on disk never raises the gate at all: the view-model reopens the most recent project.)
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class FrontDoorUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var draws = 0
    private var photos = 0
    private var busy by mutableStateOf(false)
    private var belowTouches = 0

    private fun show() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize()) {
                    // What is under the door: the editor, which must not get a touch.
                    Box(Modifier.fillMaxSize().clickable { belowTouches++ })
                    FrontDoor(busy = busy, onDraw = { draws++ }, onPhoto = { photos++ })
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun `it says one line and offers drawing or a photo`() {
        show()
        rule.onNodeWithText("Draw. Or pull in a photo.").assertExists()
        rule.onNodeWithTag(FrontDoorTags.DRAW).assertIsEnabled().performClick()
        rule.onNodeWithTag(FrontDoorTags.PHOTO).assertIsEnabled().performClick()
        assertEquals(1, draws)
        assertEquals(1, photos)
    }

    @Test fun `the two ways in are large and say Photo and Blank`() {
        show()
        rule.onNodeWithTag(FrontDoorTags.PHOTO).assertHeightIsAtLeast(Gx.Hit.Large)
        rule.onNodeWithTag(FrontDoorTags.DRAW).assertHeightIsAtLeast(Gx.Hit.Large)
        rule.onNodeWithText("Photo").assertExists()
        rule.onNodeWithText("Blank").assertExists()
    }

    @Test fun `while the project is being made both wait`() {
        busy = true
        show()
        rule.onNodeWithTag(FrontDoorTags.DRAW).assertIsNotEnabled()
        rule.onNodeWithTag(FrontDoorTags.PHOTO).assertIsNotEnabled()
        busy = false
        rule.waitForIdle()
        rule.onNodeWithTag(FrontDoorTags.DRAW).assertIsEnabled()
    }

    @Test fun `it takes every touch, so the editor under it is unreachable`() {
        show()
        rule.onNodeWithTag(FrontDoorTags.PAGE).performTouchInput { click(topLeft) }
        assertEquals(0, belowTouches)
    }

    @Test fun `the door is for a launch with no project, the form for File New over one`() {
        assertTrue(frontDoorApplies(ProjectGateState("Untitled 1", cancellable = false)))
        assertFalse(frontDoorApplies(ProjectGateState("Untitled 2", cancellable = true)))
    }

    /** MainActivity is not composed in tests (Hilt and the engine), so its wiring is read from source. */
    @Test fun `MainActivity shows the door for a first run and keeps the form for New project`() {
        val main = listOf(File("src/main/java/com/hereliesaz/graffux/MainActivity.kt"), File("app/src/main/java/com/hereliesaz/graffux/MainActivity.kt"))
            .first { it.exists() }.readText()
        assertTrue(main.contains("if (frontDoorApplies(gate)) {"))
        assertTrue(main.contains("FrontDoor("))
        assertTrue("the form is still composed (File > New)", main.contains("} else ProjectGateDialog("))
        assertTrue(main.contains("vm.onProjectGateSave(gate.defaultName, gate.defaultWidth, gate.defaultHeight)"))
    }

    @Test fun `a failed create is shown on the door, above it, and Draw stays usable`() {
        val alerts = MessageController()
        draws = 0
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize()) {
                    FrontDoor(
                        busy = false,
                        onDraw = {
                            draws++
                            alerts.show(kind = MessageKind.WARNING, title = "Could not create", message = "Disk is full")
                        },
                        onPhoto = {},
                        alerts = alerts,
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(FrontDoorTags.DRAW).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("chrome.message").assertIsDisplayed()
        rule.onNodeWithContentDescription("Could not create Disk is full").assertExists()
        // On the door, not under it: the message sits inside the door's own bounds.
        val door = rule.onNodeWithTag(FrontDoorTags.PAGE).fetchSemanticsNode().boundsInRoot
        val message = rule.onNodeWithTag("chrome.message").fetchSemanticsNode().boundsInRoot
        assertTrue("message $message is on the door $door", door.contains(message.center))
        rule.onNodeWithTag(FrontDoorTags.DRAW).assertIsEnabled()
        // Read it, and it goes.
        rule.onNodeWithTag("chrome.message.ok").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("chrome.message").assertCountEquals(0)
    }

    @Test fun `the door names itself for accessibility`() {
        show()
        val node = rule.onNodeWithTag(FrontDoorTags.PAGE).fetchSemanticsNode()
        assertTrue(node.config.contains(androidx.compose.ui.semantics.SemanticsProperties.PaneTitle))
    }

    @Test fun `photos picked before the door is up are kept, then used once it is`() {
        val uri = android.net.Uri.parse("content://x/1")
        val door = ProjectGateState("Untitled 1", cancellable = false)
        assertFalse("no gate yet: kept", frontDoorPhotosReady(listOf(uri), null))
        assertFalse("a form over a project is not the door", frontDoorPhotosReady(listOf(uri), door.copy(cancellable = true)))
        assertFalse("nothing picked", frontDoorPhotosReady(emptyList(), door))
        assertFalse("already making the project", frontDoorPhotosReady(listOf(uri), door.copy(busyLabel = "Creating")))
        assertTrue(frontDoorPhotosReady(listOf(uri), door))
    }
}

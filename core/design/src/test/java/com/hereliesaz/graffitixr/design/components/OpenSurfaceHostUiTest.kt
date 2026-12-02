@file:Suppress("MagicNumber", "MaxLineLength", "LongMethod")

package com.hereliesaz.graffitixr.design.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The owner rule through real touches: a press outside an open ToolSurface closes it in the same frame AND reaches
 * the control under it; a press inside, or on a modal, does not close anything.
 */
abstract class OpenSurfaceHostUiTest(private val kind: SurfaceKind, private val surfaceTag: String) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = OpenSurfaceHost()
    private val anchor = SurfaceAnchor()
    private var open by mutableStateOf(true)
    private var modal by mutableStateOf(false)
    private var targetPresses = 0
    private var dismissCalls = 0

    private fun setUp() {
        open = true
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                // The production path: the root modifier MainActivity uses, which installs the outside-press observer.
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    Box(
                        Modifier.fillMaxWidth().height(100.dp).testTag("target")
                            .clickable { targetPresses++ },
                    )
                    if (open) {
                        ToolSurface(kind, "T", onDismiss = { dismissCalls++; open = false }) {
                            Box(Modifier.fillMaxWidth().height(40.dp).testTag("inside"))
                        }
                    }
                    if (modal) RegisterModalSurface()
                }
            }
        }
        rule.waitForIdle()
    }

    private fun tapTarget() {
        rule.onNodeWithTag("target", useUnmergedTree = true).performTouchInput { click(center) }
        rule.waitForIdle()
    }

    @Test fun `a press outside closes the surface and the target beneath receives it`() {
        setUp()
        rule.onNodeWithTag(surfaceTag, useUnmergedTree = true).assertExists()
        tapTarget()
        assertFalse("surface should be closed", open)
        rule.onNodeWithTag(surfaceTag, useUnmergedTree = true).assertDoesNotExist()
        assertEquals("the press must reach the target", 1, targetPresses)
        assertEquals(1, dismissCalls)
    }

    @Test fun `a press inside does not close it`() {
        setUp()
        rule.onNodeWithTag("inside", useUnmergedTree = true).performTouchInput { click(center) }
        rule.waitForIdle()
        assertTrue(open)
        assertEquals(0, dismissCalls)
        assertEquals(0, targetPresses)
    }

    @Test fun `a modal above it stays and keeps it open`() {
        setUp()
        modal = true
        rule.waitForIdle()
        tapTarget()
        assertTrue("a modal blocks closing", open)
        assertEquals(0, dismissCalls)
    }

    @Test fun `a drag that starts inside never closes it`() {
        setUp()
        rule.onNodeWithTag("inside", useUnmergedTree = true).performTouchInput {
            down(center)
            moveTo(Offset(center.x, -2000f))
            up()
        }
        rule.waitForIdle()
        assertTrue(open)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class PopoverOpenSurfaceUiTest : OpenSurfaceHostUiTest(SurfaceKind.VALUE, "surface.popover")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class BottomSheetOpenSurfaceUiTest : OpenSurfaceHostUiTest(SurfaceKind.FORM, "surface.sheet")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w840dp-h1200dp-xxhdpi", application = Application::class)
class CenteredSheetOpenSurfaceUiTest : OpenSurfaceHostUiTest(SurfaceKind.FORM, "surface.centered")

/** Pins current behaviour: a press inside a child surface that lies outside its parent's bounds closes the parent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class OpenSurfaceHostNestedUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = OpenSurfaceHost()
    private val anchor = SurfaceAnchor()
    private var parentOpen by mutableStateOf(true)
    private var childOpen by mutableStateOf(true)

    @Test fun `a press in a child outside the parent closes the parent but not the child`() {
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    if (parentOpen) {
                        Box(
                            Modifier.size(100.dp).openSurface(OpenSurfaceKind.LightDismiss, { parentOpen = false })
                                .testTag("parent"),
                        )
                    }
                    if (childOpen) {
                        Box(
                            Modifier.offset(y = 300.dp).size(100.dp)
                                .openSurface(OpenSurfaceKind.LightDismiss, { childOpen = false })
                                .testTag("child"),
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("child", useUnmergedTree = true).performTouchInput { click(center) }
        rule.waitForIdle()
        assertFalse("the parent closes", parentOpen)
        assertTrue("the child stays", childOpen)
    }
}

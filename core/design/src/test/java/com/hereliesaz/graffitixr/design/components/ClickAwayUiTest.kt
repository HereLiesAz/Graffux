@file:Suppress("MagicNumber", "MaxLineLength", "LongMethod", "FunctionNaming", "TooManyFunctions")

package com.hereliesaz.graffitixr.design.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
 * The owner rule, per mechanism, through real touches: "if I click away from something that is open, it should be
 * closed immediately". Each test composes the production root observer ([trackSurfaceAnchor]) over real surfaces and
 * presses with real touches; what a press closes is checked in the same frame, and so is whether the control beneath
 * received it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class ClickAwayUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = OpenSurfaceHost()
    private val anchor = SurfaceAnchor()
    private var open by mutableStateOf(false)
    private var opens = 0
    private var closes = 0
    private var targetPresses = 0

    private fun tap(tag: String, at: (androidx.compose.ui.test.TouchInjectionScope.() -> Offset)? = null) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performTouchInput { click(at?.invoke(this) ?: center) }
        rule.waitForIdle()
    }

    // ---- The trigger: pressing the control that opened a surface toggles it exactly once -------------------------

    private fun triggerHost(content: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
            Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                Box(Modifier.offset(y = 400.dp).fillMaxWidth().height(100.dp).testTag("target").clickable { targetPresses++ })
                // A wide trigger: a second press far from where the first landed is still on the control.
                Box(
                    Modifier.width(300.dp).height(48.dp).surfaceTrigger().testTag("trigger")
                        .clickable { open = !open; if (open) opens++ },
                )
                content()
            }
        }
    }

    @Test fun `pressing the trigger of an open popover closes it exactly once and does not re-open it`() {
        open = false
        triggerHost {
            if (open) ToolSurface(SurfaceKind.VALUE, "T", onDismiss = { closes++; open = false }) { Box(Modifier.height(40.dp)) }
        }
        rule.waitForIdle()
        tap("trigger") { Offset(10f, center.y) }
        assertTrue("the first tap opens it", open)
        assertEquals(1, host.size)
        // Far from where the first tap landed: the real bounds of the control count, not a square around the press.
        tap("trigger") { Offset(width - 10f, center.y) }
        assertFalse("the second tap on the trigger closes it", open)
        assertEquals("opened once, never re-opened", 1, opens)
        assertEquals("the observer never closed it; the trigger's own toggle did", 0, closes)
        assertEquals(0, host.size)
    }

    @Test fun `the registry is empty once a surface closes`() {
        open = true
        triggerHost {
            if (open) ToolSurface(SurfaceKind.VALUE, "T", onDismiss = { open = false }) { Box(Modifier.height(40.dp)) }
        }
        rule.waitForIdle()
        assertEquals(1, host.size)
        assertTrue(host.isOpen)
        tap("target")
        assertFalse(open)
        assertEquals("no surface is left registered", 0, host.size)
        assertFalse(host.isOpen)
        assertEquals("the press reached the target", 1, targetPresses)
    }

    @Test fun `a control that left composition leaves no dead zone behind`() {
        var shown by mutableStateOf(true)
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host) {
                Box(Modifier.fillMaxSize()) {
                    if (shown) Box(Modifier.size(80.dp).surfaceTrigger().testTag("ctl"))
                }
            }
        }
        rule.waitForIdle()
        assertEquals(1, host.controlCount)
        shown = false
        rule.waitForIdle()
        assertEquals("the control unregistered itself", 0, host.controlCount)
    }

    // ---- A window origin that is not (0, 0) ---------------------------------------------------------------------

    @Test fun `with the root away from the window origin a press inside stays and a press outside closes`() {
        open = true
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                // The root is not at (0, 0): split-screen, a cutout, an inset above it.
                Box(Modifier.padding(start = 60.dp, top = 150.dp).fillMaxSize().trackSurfaceAnchor(anchor)) {
                    Box(Modifier.offset(y = 400.dp).fillMaxWidth().height(100.dp).testTag("target").clickable { targetPresses++ })
                    if (open) {
                        Box(
                            Modifier.offset(x = 20.dp, y = 20.dp).size(120.dp)
                                .openSurface(OpenSurfaceKind.LightDismiss, { open = false })
                                .testTag("card"),
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        tap("card")
        assertTrue("a press in the card stays", open)
        tap("target")
        assertFalse("a press outside closes it", open)
        assertEquals(1, targetPresses)
    }

    // ---- Nested surfaces ---------------------------------------------------------------------------------------

    private var parentOpen by mutableStateOf(true)
    private var openerRect: DropRect? = null
    private var childOpen by mutableStateOf(true)

    private fun nested(explicit: Boolean) = rule.setContent {
        CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
            Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                Box(Modifier.offset(y = 600.dp).fillMaxWidth().height(100.dp).testTag("target").clickable { targetPresses++ })
                val parentId = remember { Any() }
                if (parentOpen) {
                    Box(
                        Modifier.size(100.dp).openSurface(OpenSurfaceKind.LightDismiss, { parentOpen = false }, id = parentId)
                            .testTag("parent"),
                    ) {
                        // The row in the parent that opens the child: where its trigger is, for the inferred link.
                        Box(Modifier.size(40.dp).surfaceTrigger().onGloballyPositioned { openerRect = it.screenBounds() }.testTag("opener"))
                    }
                }
                if (childOpen) {
                    val child = Modifier.offset(y = 300.dp).size(100.dp)
                    Box(
                        (if (explicit) child.openSurface(OpenSurfaceKind.LightDismiss, { childOpen = false }, parent = parentId)
                        else child.openSurface(OpenSurfaceKind.LightDismiss, { childOpen = false }, trigger = { openerRect }))
                            .testTag("child"),
                    )
                }
            }
        }
    }

    @Test fun `a press inside a child does not close its parent (explicit link)`() {
        nested(explicit = true)
        rule.waitForIdle()
        tap("child")
        assertTrue("the parent stays", parentOpen)
        assertTrue("the child stays", childOpen)
    }

    @Test fun `a press in neither closes the child and the parent`() {
        nested(explicit = true)
        rule.waitForIdle()
        tap("target")
        assertFalse(parentOpen)
        assertFalse(childOpen)
        assertEquals(1, targetPresses)
    }

    @Test fun `a press in the parent but outside the child closes only the child`() {
        nested(explicit = true)
        rule.waitForIdle()
        tap("parent")
        assertTrue("the parent stays", parentOpen)
        assertFalse("the child closes", childOpen)
    }

    @Test fun `a child opened from a control inside the parent is its child without being told`() {
        nested(explicit = false)
        rule.waitForIdle()
        // Press the opener inside the parent: it becomes the child's trigger, which lies in the parent's bounds.
        tap("opener")
        assertTrue(parentOpen)
        tap("child")
        assertTrue("a press in a child opened from the parent keeps the parent", parentOpen)
    }

    // ---- A gesture that begins outside closes the surface and still acts ----------------------------------------

    @Test fun `a drag that starts outside closes the surface and the drag still reaches what is beneath`() {
        open = true
        var dragged = Offset.Zero
        var started = 0
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    Box(
                        Modifier.offset(y = 400.dp).fillMaxWidth().height(300.dp).testTag("canvas")
                            .pointerInput(Unit) {
                                detectDragGestures(onDragStart = { started++ }) { change, drag ->
                                    change.consume()
                                    dragged += drag
                                }
                            },
                    )
                    if (open) {
                        Box(Modifier.size(100.dp).openSurface(OpenSurfaceKind.LightDismiss, { open = false }).testTag("card"))
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("canvas", useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(60f, 40f))
            moveBy(Offset(60f, 40f))
            up()
        }
        rule.waitForIdle()
        assertFalse("the press closed it", open)
        assertEquals("the drag began", 1, started)
        assertTrue("the drag moved something: $dragged", dragged.x > 0f && dragged.y > 0f)
    }

    @Test fun `a stroke that starts outside closes the surface and every point of it reaches the canvas`() {
        open = true
        val points = mutableListOf<Offset>()
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    Box(
                        Modifier.offset(y = 400.dp).fillMaxWidth().height(300.dp).testTag("canvas")
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val e = awaitPointerEvent(PointerEventPass.Main)
                                        e.changes.firstOrNull { it.pressed }?.let { points += it.position }
                                    }
                                }
                            },
                    )
                    if (open) {
                        Box(Modifier.size(100.dp).openSurface(OpenSurfaceKind.LightDismiss, { open = false }).testTag("card"))
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("canvas", useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(30f, 0f))
            moveBy(Offset(30f, 0f))
            up()
        }
        rule.waitForIdle()
        assertFalse(open)
        assertEquals("the down and both moves reached the canvas", 3, points.size)
    }

    @Test fun `a second finger down never closes a surface a first finger began inside`() {
        open = true
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    if (open) {
                        Box(Modifier.size(200.dp).openSurface(OpenSurfaceKind.LightDismiss, { open = false }).testTag("card"))
                    }
                    Box(Modifier.offset(y = 400.dp).fillMaxWidth().height(100.dp).testTag("target"))
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("card", useUnmergedTree = true).performTouchInput {
            down(0, Offset(20f, 20f))
            down(1, Offset(20f, 1200f))
            up(1)
            up(0)
        }
        rule.waitForIdle()
        assertTrue("only the first finger's down counts", open)
    }

    @Test fun `a drag that starts inside a surface and moves outside never closes it, only a new press does`() {
        open = true
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    if (open) {
                        Box(Modifier.size(200.dp).openSurface(OpenSurfaceKind.LightDismiss, { open = false }).testTag("card"))
                    }
                    Box(Modifier.offset(y = 400.dp).fillMaxWidth().height(100.dp).testTag("target"))
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("card", useUnmergedTree = true).performTouchInput {
            down(Offset(20f, 20f))
            // Every move is outside the card, and none of them is a press: only the first DOWN counts.
            moveTo(Offset(20f, 900f))
            moveTo(Offset(40f, 1000f))
            up()
        }
        rule.waitForIdle()
        assertTrue("a slider dragged off its panel keeps the panel", open)
        rule.onNodeWithTag("target", useUnmergedTree = true).performTouchInput { click(center) }
        rule.waitForIdle()
        assertFalse("a fresh press outside closes it", open)
    }

    @Test fun `a rectangle with the chrome cut out leaves exactly what is not chrome`() {
        val window = DropRect(0f, 0f, 100f, 100f)
        val bar = DropRect(0f, 0f, 100f, 10f)
        val rail = DropRect(0f, 20f, 15f, 80f)
        val pieces = subtractRects(window, listOf(bar, rail))
        fun inside(x: Float, y: Float) = pieces.any { x >= it.left && x < it.right && y >= it.top && y < it.bottom }
        assertFalse("on the bar", inside(50f, 5f))
        assertFalse("on the rail", inside(5f, 50f))
        assertTrue("on the photo", inside(50f, 50f))
        assertTrue("beside the rail, under the bar", inside(5f, 15f))
        assertTrue("below the rail", inside(5f, 90f))
        assertEquals("no hole, no cut", listOf(window), subtractRects(window, emptyList()))
    }

    // ---- The keyboard rule -------------------------------------------------------------------------------------

    private var text by mutableStateOf("")

    private val keys = androidx.compose.ui.focus.FocusRequester()

    // Like the app: the root takes the focus back (a hardware keyboard's shortcuts keep a target) when a press outside
    // every surface takes it off the field.
    private fun keyboardRoot(surface: Boolean = false) = rule.setContent {
        CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
            Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor, restoreFocus = keys)) {
                Box(
                    Modifier.size(1.dp).focusRequester(keys)
                        .focusable().testTag("keys"),
                )
                BasicTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.width(200.dp).height(48.dp).testTag("field"),
                )
                Box(Modifier.offset(y = 400.dp).fillMaxWidth().height(100.dp).testTag("target").clickable { targetPresses++ })
                if (surface) {
                    Box(
                        Modifier.offset(y = 200.dp).size(100.dp)
                            .openSurface(OpenSurfaceKind.Persistent, {}).testTag("panel"),
                    )
                }
            }
        }
    }

    @Test fun `a press outside a focused text field and outside every surface clears its focus`() {
        keyboardRoot()
        rule.waitForIdle()
        rule.onNodeWithTag("field").performClick()
        rule.onNodeWithTag("field").assertIsFocused()
        tap("target")
        rule.onNodeWithTag("field").assertIsNotFocused()
        assertEquals("the press still reached the target", 1, targetPresses)
    }

    @Test fun `a press on the focused field keeps its focus`() {
        keyboardRoot()
        rule.waitForIdle()
        rule.onNodeWithTag("field").performClick()
        tap("field")
        rule.onNodeWithTag("field").assertIsFocused()
    }

    @Test fun `a press inside an open surface leaves the field focused`() {
        keyboardRoot(surface = true)
        rule.waitForIdle()
        rule.onNodeWithTag("field").performClick()
        tap("panel")
        rule.onNodeWithTag("field").assertIsFocused()
    }

    // ---- StaysOverCanvas: the brush sheet in hand survives the canvas only ----------------------------------------------

    @Test fun `a stays-over-canvas surface survives a canvas press and closes on any other outside press`() {
        val surfaces = listOf(SurfaceFacts("a", OpenSurfaceKind.StaysOverCanvas, listOf(DropRect(0f, 0f, 10f, 10f))))
        val away = androidx.compose.ui.geometry.Offset(50f, 50f)
        assertEquals(emptyList<Any>(), surfacesToClose(surfaces, away, canvasPress = true))
        assertEquals(listOf<Any>("a"), surfacesToClose(surfaces, away, canvasPress = false))
        assertEquals("a press inside is never outside", emptyList<Any>(), surfacesToClose(surfaces, androidx.compose.ui.geometry.Offset(5f, 5f)))
    }

    @Test fun `the host decides what the canvas is, and a registered control is never the canvas`() {
        // The canvas is everything below y = 500 px; a rail is above it.
        host.canvasAt = { it.y > 500f }
        var shut = false
        rule.setContent {
            CompositionLocalProvider(LocalOpenSurfaceHost provides host, LocalSurfaceAnchor provides anchor) {
                Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                    if (!shut) Box(Modifier.size(100.dp).openSurface(OpenSurfaceKind.StaysOverCanvas, { shut = true }).testTag("card"))
                    Box(Modifier.offset(y = 100.dp).fillMaxWidth().height(50.dp).testTag("rail"))
                    Box(Modifier.offset(y = 300.dp).fillMaxWidth().height(100.dp).testTag("canvas"))
                }
            }
        }
        rule.waitForIdle()
        tap("canvas")
        assertFalse("a canvas press leaves it up", shut)
        tap("rail")
        assertTrue("a press on chrome closes it", shut)
    }
}

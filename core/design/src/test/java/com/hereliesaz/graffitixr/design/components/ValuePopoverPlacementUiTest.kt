@file:Suppress("MagicNumber", "MaxLineLength", "LongMethod", "TooManyFunctions")

package com.hereliesaz.graffitixr.design.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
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
 * The value popover (`SurfaceKind.VALUE`, and a tablet's pickers) opens beside the control that was pressed and
 * never intersects the top bar, either rail, a docked panel or a floating toolbox, with the status bar showing or
 * hidden, in a mirrored layout and at every density the editor is tested at. The chrome is a [ChromeScene].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class ValuePopoverPlacementUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val registry = ChromeObstacles()
    private val anchor = SurfaceAnchor()
    private var open by mutableStateOf(false)
    private var topChrome by mutableStateOf(0f)
    private var rtl by mutableStateOf(false)
    private var tall by mutableStateOf(true)
    private val keys = ArrayList<Any>()

    private val d get() = rule.density.density

    private fun setUp() {
        rule.setContent {
            CompositionLocalProvider(
                LocalChromeObstacles provides registry,
                LocalSurfaceAnchor provides anchor,
                LocalTopChromeBottom provides topChrome.dp,
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize()) {
                        if (open) {
                            AnchoredValuePopover("Value", onDismiss = {}) {
                                Box(Modifier.fillMaxWidth().height(if (tall) 520.dp else 80.dp))
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    /** Shows the chrome of [scene], presses at [press] (dp; null: no press) and opens the popover. */
    private fun openIn(scene: ChromeScene, press: Offset?, tallContent: Boolean = true): DropRect {
        rule.runOnIdle { open = false }
        rule.waitForIdle()
        keys.forEach { registry.remove(it) }
        keys.clear()
        scene.obstacles().forEachIndexed { i, o -> registry.update("o$i".also { k -> keys += k }, o.scale(d)) }
        registry.safeArea = scene.safe.scale(d)
        anchor.lastPress = press?.let { Offset(it.x * d, it.y * d) }
        rule.runOnIdle {
            topChrome = scene.topChromeBottom
            rtl = scene.mirrored
            tall = tallContent
            open = true
        }
        rule.waitForIdle()
        val b = rule.onNodeWithTag("surface.popover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        return b.toDropRect()
    }

    private fun assertPlacedWell(label: String, scene: ChromeScene, press: Offset?, placed: DropRect) {
        // Inside the safe area, 16dp from each of its edges.
        val safe = scene.safe.scale(d).inflate(-16f * d)
        assertTrue("$label: $placed not inside the safe area less its margin $safe",
            placed.left >= safe.left - 1f && placed.right <= safe.right + 1f && placed.top >= safe.top - 1f && placed.bottom <= safe.bottom + 1f)
        val gap = DropDownGap.value * d
        scene.obstacles().map { it.scale(d) }.forEach {
            assertFalse("$label: $placed intersects $it", placed.overlaps(it.inflate(gap - 1f)))
        }
        if (press != null) {
            val p = Offset(press.x * d, press.y * d)
            assertFalse("$label: $placed covers the press $p",
                p.x > placed.left && p.x < placed.right && p.y > placed.top && p.y < placed.bottom)
        }
    }

    private fun presses(scene: ChromeScene) = listOf(
        null,
        scene.press(205f, 445f), // middle
        scene.press(395f, 400f), // by the end rail
        scene.press(25f, 400f), // by the start rail
        scene.press(205f, scene.statusBar + 30f), // in the top bar
        scene.press(205f, 880f), // at the bottom
        scene.press(100f, 330f), // by the toolbox
        scene.press(5f, 5f), // in a corner
    )

    private fun sweep(scenes: List<ChromeScene>) {
        setUp()
        for (scene in scenes) for (press in presses(scene)) for (t in listOf(true, false)) {
            val placed = openIn(scene, press, t)
            assertPlacedWell("$scene press=$press tall=$t", scene, press, placed)
        }
    }

    private val chromes = listOf(
        ChromeScene(startRail = false, endRail = false, topBar = false),
        ChromeScene(topBar = false, endRail = false), // an obstacle on one side only: the start
        ChromeScene(topBar = false, startRail = false), // and only the end
        ChromeScene(startRail = false, endRail = false), // the top bar alone
        ChromeScene(),
        ChromeScene(toolbox = true),
        ChromeScene(dockedPanel = true),
        ChromeScene(toolbox = true, dockedPanel = true),
    )

    private fun everywhere() = chromes.flatMap { c ->
        listOf(c, c.copy(statusBar = 0f), c.copy(mirrored = true), c.copy(mirrored = true, statusBar = 0f))
    }

    @Test fun `never intersects the chrome, status bar showing or hidden, mirrored or not`() = sweep(everywhere())

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-352dpi", application = Application::class)
    fun `at 352dpi`() = sweep(everywhere())

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-384dpi", application = Application::class)
    fun `at 384dpi`() = sweep(everywhere())

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-408dpi", application = Application::class)
    fun `at 408dpi`() = sweep(everywhere())

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-440dpi", application = Application::class)
    fun `at 440dpi`() = sweep(everywhere())

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-480dpi", application = Application::class)
    fun `at 480dpi`() = sweep(everywhere())

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xxhdpi", application = Application::class)
    fun `landscape`() = sweep(everywhere().map { it.copy(width = 891f, height = 411f) })

    @Test
    fun `a press by the end rail puts the card beside the rail not under it, level with the press`() {
        setUp()
        val scene = ChromeScene(topBar = false, startRail = false)
        val press = scene.press(395f, 400f)
        val placed = openIn(scene, press, tallContent = false)
        val rail = scene.obstacles().single().scale(d)
        assertTrue("left of the end rail: $placed vs $rail", placed.right <= rail.left - DropDownGap.value * d + 1f)
        assertTrue("near the press: ${placed.top}", placed.top >= press.y * d - 1f)
    }

    @Test
    fun `a press by the start rail puts the card beside it on the free side`() {
        setUp()
        val scene = ChromeScene(topBar = false, endRail = false)
        val placed = openIn(scene, scene.press(25f, 400f), tallContent = false)
        val rail = scene.obstacles().single().scale(d)
        assertTrue("right of the start rail: $placed vs $rail", placed.left >= rail.right + DropDownGap.value * d - 1f)
    }

    @Test
    fun `a press in the top bar puts the card below the bar`() {
        setUp()
        val scene = ChromeScene(startRail = false, endRail = false)
        val placed = openIn(scene, scene.press(205f, scene.statusBar + 30f), tallContent = false)
        val bar = scene.obstacles().single().scale(d)
        assertTrue("below the bar: $placed vs $bar", placed.top >= bar.bottom + DropDownGap.value * d - 1f)
    }

    @Test
    fun `between two rails the card narrows to the room beside the press instead of jumping below them`() {
        setUp()
        val scene = ChromeScene(topBar = false)
        val press = scene.press(395f, 400f)
        val placed = openIn(scene, press, tallContent = false)
        val rails = scene.obstacles().map { it.scale(d) }
        assertTrue("next to the press, not below the rails: $placed", placed.top < press.y * d + 40f * d)
        assertTrue("at least the card's minimum width: ${placed.width}", placed.width >= 240f * d - 1f)
        assertTrue("between the rails: $placed", placed.left >= rails.first().right && placed.right <= rails.last().left)
        assertPlacedWell("between", scene, press, placed)
    }

    @Test
    fun `where there is room the card is its natural width`() {
        setUp()
        val scene = ChromeScene(topBar = false, startRail = false, endRail = false)
        val placed = openIn(scene, scene.press(205f, 300f), tallContent = false)
        assertEquals(320f * d, placed.width, 1.5f)
    }

    @Test
    fun `with a docked panel the card stays out of it and out of the rails`() {
        setUp()
        val scene = ChromeScene(dockedPanel = true)
        val placed = openIn(scene, scene.press(300f, 500f), tallContent = false)
        val panel = scene.obstacles().last().scale(d)
        assertFalse("clear of the docked panel: $placed vs $panel", placed.overlaps(panel))
        assertPlacedWell("docked", scene, scene.press(300f, 500f), placed)
    }

    @Test
    fun `a mirrored layout mirrors the answer`() {
        setUp()
        for (c in chromes.filter { !it.dockedPanel }) for (press in listOf(Offset(205f, 445f), Offset(395f, 400f), Offset(25f, 400f))) {
            val plain = openIn(c, c.press(press.x, press.y), tallContent = false)
            val mirrored = openIn(c.copy(mirrored = true), c.copy(mirrored = true).press(press.x, press.y), tallContent = false)
            val w = 411f * d
            assertEquals("$c $press left", w - plain.right, mirrored.left, 1.5f)
            assertEquals("$c $press right", w - plain.left, mirrored.right, 1.5f)
            assertEquals("$c $press top", plain.top, mirrored.top, 1.5f)
        }
    }

    @Test
    fun `with no chrome it still opens at the press, inside the window`() {
        setUp()
        val scene = ChromeScene(topBar = false, startRail = false, endRail = false, statusBar = 0f)
        val placed = openIn(scene, scene.press(205f, 300f), tallContent = false)
        assertTrue(placed.top >= 300f * d)
        assertTrue(placed.bottom <= (891f - 16f) * d + 1f)
    }
}

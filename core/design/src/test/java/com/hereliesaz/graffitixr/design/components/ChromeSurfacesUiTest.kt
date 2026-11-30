@file:Suppress("MagicNumber", "MaxLineLength", "LongMethod", "TooManyFunctions", "NestedBlockDepth")

package com.hereliesaz.graffitixr.design.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
 * Every container a `ToolSurface` opens in keeps clear of the chrome: a phone's sheets and a tablet's centred
 * card, docked panels and popovers sit between the rails, below the top bar, out of a docked panel and a floating
 * toolbox, wherever those are; a full-screen page is the whole screen by definition and is not checked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class ChromeSurfacesUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val registry = ChromeObstacles()
    private val anchor = SurfaceAnchor()
    private var open by mutableStateOf(false)
    private var kind by mutableStateOf(SurfaceKind.VALUE)
    private var topChrome by mutableStateOf(0f)
    private var rtl by mutableStateOf(false)
    private var bodyHeight by mutableStateOf(120)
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
                        if (open) ToolSurface(kind, "Title", onDismiss = {}, content = body())
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun body(): @Composable ColumnScope.() -> Unit = { Box(Modifier.fillMaxWidth().height(bodyHeight.dp)) }

    private fun tagOf(k: SurfaceKind, phone: Boolean) = when (containerFor(k, phone)) {
        SurfaceContainer.POPOVER -> "surface.popover"
        SurfaceContainer.BOTTOM_SHEET -> "surface.sheet"
        SurfaceContainer.CENTERED_SHEET -> "surface.centered"
        SurfaceContainer.FULL_SCREEN -> "surface.page"
        SurfaceContainer.DOCKED_SIDE, SurfaceContainer.DOCKED_BOTTOM -> "surface.docked"
    }

    private fun show(scene: ChromeScene, k: SurfaceKind, phone: Boolean, press: Offset?, body: Int): DropRect? {
        rule.runOnIdle { open = false }
        rule.waitForIdle()
        keys.forEach { registry.remove(it) }
        keys.clear()
        scene.obstacles().forEachIndexed { i, o -> registry.update("o$i".also { key -> keys += key }, o.scale(d)) }
        registry.safeArea = scene.safe.scale(d)
        anchor.lastPress = press?.let { Offset(it.x * d, it.y * d) }
        rule.runOnIdle {
            topChrome = scene.topChromeBottom
            rtl = scene.mirrored
            bodyHeight = body
            kind = k
            open = true
        }
        rule.waitForIdle()
        val tag = tagOf(k, phone)
        if (tag == "surface.page") return null
        return rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.toDropRect()
    }

    private fun assertClear(label: String, scene: ChromeScene, placed: DropRect, belowBar: Boolean) {
        val safe = scene.safe.scale(d)
        val gap = DropDownGap.value * d
        assertTrue("$label: $placed horizontally outside the safe area $safe", placed.left >= safe.left - 1f && placed.right <= safe.right + 1f)
        scene.obstacles().map { it.scale(d) }.forEach {
            assertFalse("$label: $placed intersects $it", placed.overlaps(it.inflate(gap - 1f)))
        }
        if (belowBar) {
            val limit = (scene.topChromeBottom + BelowTopChromeGap.value) * d
            assertTrue("$label: $placed starts above the top bar's limit $limit", placed.top >= limit - 1f)
        }
    }

    private val chromes = listOf(
        ChromeScene(),
        ChromeScene(toolbox = true),
        ChromeScene(dockedPanel = true),
        ChromeScene(startRail = false),
        ChromeScene(endRail = false),
        ChromeScene(startRail = false, endRail = false),
    )

    private fun everywhere() = chromes.flatMap { c ->
        listOf(c, c.copy(statusBar = 0f), c.copy(mirrored = true), c.copy(mirrored = true, statusBar = 0f))
    }

    private fun sweep(phone: Boolean, width: Float, height: Float) {
        setUp()
        for (scene in everywhere().map { it.copy(width = width, height = height) }) for (k in SurfaceKind.values()) {
            for (press in listOf(null, scene.press(width / 2f, height / 2f), scene.press(width - 16f, 400f), scene.press(24f, 400f))) {
                for (body in listOf(60, 1200)) {
                    val placed = show(scene, k, phone, press, body) ?: continue
                    // A popover is anchored and placed by the drop-down rules, which bound it by the safe area on
                    // every side; the others are bound by the bar vertically.
                    val popover = containerFor(k, phone) == SurfaceContainer.POPOVER
                    assertClear("$k phone=$phone $scene press=$press body=$body", scene, placed, belowBar = !popover)
                    if (popover) {
                        val safe = scene.safe.scale(d)
                        assertTrue("popover $placed vertically outside $safe", placed.top >= safe.top - 1f && placed.bottom <= safe.bottom + 1f)
                    }
                }
            }
        }
    }

    @Test fun `a phone's surfaces keep clear of the chrome`() = sweep(phone = true, width = 411f, height = 891f)

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h1000dp-xxhdpi", application = Application::class)
    fun `a tablet's surfaces keep clear of the chrome`() = sweep(phone = false, width = 840f, height = 1000f)

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xxhdpi", application = Application::class)
    fun `a landscape tablet-width screen keeps its surfaces clear too`() = sweep(phone = false, width = 891f, height = 411f)

    @Test
    fun `a bottom sheet fills the width between the rails and no more`() {
        setUp()
        val scene = ChromeScene(topBar = false)
        val placed = show(scene, SurfaceKind.FORM, phone = true, press = null, body = 200)!!
        val rails = scene.obstacles().map { it.scale(d) }
        val gap = DropDownGap.value * d
        assertEquals(rails.first().right + gap, placed.left, 1.5f)
        assertEquals(rails.last().left - gap, placed.right, 1.5f)
        assertEquals(891f * d, placed.bottom, 1.5f)
    }

    @Test
    fun `with no rail a bottom sheet is as wide as the safe area`() {
        setUp()
        val scene = ChromeScene(topBar = false, startRail = false, endRail = false)
        val placed = show(scene, SurfaceKind.FORM, phone = true, press = null, body = 200)!!
        assertEquals(0f, placed.left, 1.5f)
        assertEquals(411f * d, placed.right, 1.5f)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h1000dp-xxhdpi", application = Application::class)
    fun `a docked side panel sits beside the rails, below the bar, at the end when the free width is symmetric`() {
        setUp()
        val scene = ChromeScene(width = 840f, height = 1000f)
        val placed = show(scene, SurfaceKind.EDITOR, phone = false, press = null, body = 200)!!
        val rails = scene.obstacles().map { it.scale(d) }
        val endRail = rails.last()
        assertEquals("flush against the end rail's clearance", endRail.left - DropDownGap.value * d, placed.right, 1.5f)
        assertEquals(380f * d, placed.width, 1.5f)
        val mirrored = show(scene.copy(mirrored = true), SurfaceKind.EDITOR, phone = false, press = null, body = 200)!!
        // Mirrored chrome, mirrored layout: the panel is on the same relative side (the end of a right-to-left layout).
        assertEquals(380f * d, mirrored.width, 1.5f)
        val mirroredEndRail = scene.copy(mirrored = true).obstacles().last().scale(d)
        assertEquals(mirroredEndRail.right + DropDownGap.value * d, mirrored.left, 1.5f)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h1000dp-xxhdpi", application = Application::class)
    fun `a docked panel moves to the side with room when the rails are not symmetric`() {
        setUp()
        val scene = ChromeScene(width = 840f, height = 1000f, endRail = false)
        val placed = show(scene, SurfaceKind.EDITOR, phone = false, press = null, body = 200)!!
        assertEquals("against the end screen edge, the only free edge", 840f * d, placed.right, 1.5f)
        val none = ChromeScene(width = 840f, height = 1000f, startRail = false, endRail = false)
        val bare = show(none, SurfaceKind.EDITOR, phone = false, press = null, body = 200)!!
        assertEquals(840f * d, bare.right, 1.5f)
    }
}

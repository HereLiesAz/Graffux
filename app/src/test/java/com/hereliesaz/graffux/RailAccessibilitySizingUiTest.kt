@file:Suppress("MaxLineLength", "FunctionNaming")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.hereliesaz.graffitixr.design.theme.Gx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The accessibility sizing contract (spec/chrome-layout.md, "Touch targets and font scale"): every rail and menu
 * primitive is at least [Gx.Hit.Min] square, [Gx.Hit.Large] once the font scale reaches [Gx.Hit.LARGE_FONT_SCALE],
 * and the pill around the targets grows with them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class RailAccessibilitySizingUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val scales = listOf(1f, 1.3f, 1.5f, 2f)

    private fun expectedTouch(scale: Float): Dp = if (scale >= Gx.Hit.LARGE_FONT_SCALE) Gx.Hit.Large else Gx.Hit.Min

    private var scale by mutableStateOf(1f)

    /** Composes [content] once, then walks the font scales, running [check] at each. */
    private fun atEachScale(content: @Composable () -> Unit, check: (Float) -> Unit) {
        rule.setContent { AtScale(scale, content) }
        for (s in scales) {
            scale = s
            rule.waitForIdle()
            check(s)
        }
    }

    /** What MainActivity does: the density carries the font scale, and the rails' growth follows from it. */
    @Composable
    private fun AtScale(scale: Float, content: @Composable () -> Unit) {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalRailGrowth provides rememberRailGrowth(), content = content)
            }
        }
    }

    @Test fun `the target is 48dp up to large text and 64dp from 1_5x`() {
        assertEquals(48.dp, railTouchFor(1f))
        assertEquals(48.dp, railTouchFor(1.49f))
        assertEquals(64.dp, railTouchFor(1.5f))
        assertEquals(64.dp, railTouchFor(1f, bigControls = true))
        assertEquals(0.dp, railGrowthFor(1f))
        assertEquals(16.dp, railGrowthFor(2f))
        // Never under the accessible minimum, whatever the token says.
        assertTrue(scales.all { railTouchFor(it) >= Gx.Hit.Min })
    }

    @Test fun `a rail button keeps its target at every font scale`() {
        atEachScale({ RailButton("Undo", onClick = {}, testTag = "btn") { Box(Modifier.size(10.dp)) } }) { s ->
            val want = expectedTouch(s)
            rule.onNodeWithTag("btn").assertWidthIsAtLeast(want).assertHeightIsAtLeast(want)
        }
    }

    @Test fun `the pill grows with the target so the target still fits`() {
        atEachScale({
            RailPill(Modifier.testTag("pill")) { RailButton("A", onClick = {}, testTag = "a") { Box(Modifier.size(10.dp)) } }
        }) { s ->
            val pill = rule.onNodeWithTag("pill").getUnclippedBoundsInRoot()
            val button = rule.onNodeWithTag("a").getUnclippedBoundsInRoot()
            assertEquals("pill width at $s", RailWidth + (expectedTouch(s) - Gx.Hit.Min), pill.width)
            assertTrue("the ${expectedTouch(s)} target fits inside the ${pill.width} pill at $s", button.width <= pill.width)
        }
    }

    @Test fun `the horizontal pill is as tall as its targets`() {
        atEachScale({
            RailPillRow(Modifier.testTag("row")) { RailButton("A", onClick = {}, testTag = "a") { Box(Modifier.size(10.dp)) } }
        }) { s ->
            val row = rule.onNodeWithTag("row").getUnclippedBoundsInRoot()
            assertEquals("row height at $s", RailWidth + (expectedTouch(s) - Gx.Hit.Min), row.height)
        }
    }

    @Test fun `the sheet menu button keeps its target`() {
        atEachScale({ SheetMenuButton(open = false, onToggle = {}, modifier = Modifier.testTag("sheet")) }) { s ->
            val want = expectedTouch(s)
            rule.onNodeWithTag("sheet").assertWidthIsAtLeast(want).assertHeightIsAtLeast(want)
        }
    }

    @Test fun `every menu row is at least the target high`() {
        atEachScale({
            MenuPanel(
                rows = buildMenu {
                    listItem("Action row") {}
                    page("Page row") {}
                },
                onDismiss = {},
            )
        }) { s ->
            val want = expectedTouch(s)
            for (text in listOf("Action row", "Page row")) {
                // The clickable row is the text's parent: at least the target tall.
                val row = rule.onNodeWithText(text).fetchSemanticsNode().parent!!
                val dp = row.size.height / rule.density.density
                assertTrue("$text ${dp}dp at $s", dp >= want.value - 0.5f)
            }
        }
    }

    @Test fun `the room around the rails grows with them`() {
        val plain = RailSurroundings()
        val grown = RailSurroundings(railGrowth = 16.dp)
        assertEquals(railRowClearance(RailSlot.START, plain) + 16.dp, railRowClearance(RailSlot.START, grown))
        val layersEnd = RailSurroundings(layersSlot = RailSlot.END, railGrowth = 16.dp)
        assertEquals(RailWidth + 16.dp + RailSideInset, railInnerInset(RailSlot.END, layersEnd))
        assertEquals(
            railSurroundings(true, true, false, 0.dp, railGrowth = 16.dp).railGrowth, 16.dp,
        )
    }

    /** The call-site sums MainActivity and RailHost use, at 1.5x text (growth 16dp) against normal text. */
    @Test fun `the call-site room grows by the rail growth at 1_5x`() {
        val g = railGrowthFor(1.5f)
        assertEquals(16.dp, g)
        assertEquals(railBottomInset(0.dp) + g, railBottomInset(g))
        assertEquals(layersRailTopInset(0.dp) + g, layersRailTopInset(g))
        assertEquals(besideRailRoom(0.dp) + g, besideRailRoom(g))
        assertEquals(layersBesideToolsInset(0.dp) + g, layersBesideToolsInset(g))
        assertEquals(toolboxStartDp(0.dp) + g, toolboxStartDp(g))
        assertEquals(toolboxStepDp(0.dp) + g, toolboxStepDp(g))
        assertEquals(logoClearanceFor(0.dp) + g, logoClearanceFor(g))
        // The layers rail stands clear of the grown tool rail beside it.
        assertTrue(layersBesideToolsInset(g) >= RailSideInset + RailWidth + g)
        assertEquals(RailWidth + g + RailEdgeGap * 2, besideRailRoom(g))
    }

    /** ConfiguredRails' side-rail padding is built from the same helpers, so it grows too. */
    @Test fun `the side rails' padding in the rail host grows with the rails`() {
        val g = railGrowthFor(1.5f)
        val around = RailSurroundings(railGrowth = g)
        assertEquals(layersRailTopInset(g), LayersRailTopInset + around.railGrowth)
        assertEquals(railBottomInset(g), RailWidth + around.railGrowth + RailEdgeGap * 2)
        val src = java.io.File("src/main/java/com/hereliesaz/graffux/RailHost.kt").readText()
        assertTrue(src.contains("railBottomInset(around.railGrowth)"))
        assertTrue(src.contains("layersRailTopInset(around.railGrowth)"))
        assertTrue(!src.contains("LayersRailTopInset + around.railGrowth"))
    }

    @Test fun `MainActivity takes its rail room from the helpers`() {
        val src = java.io.File("src/main/java/com/hereliesaz/graffux/MainActivity.kt").readText()
        for (call in listOf(
            "railBottomInset(railGrowth)", "layersRailTopInset(railGrowth)", "besideRailRoom(railGrowth)",
            "layersBesideToolsInset(railGrowth)", "toolboxStartDp(railGrowth)", "toolboxStepDp(railGrowth)",
            "logoClearanceFor(railGrowth)",
        )) assertTrue("MainActivity should call $call", src.contains(call))
    }
}

@file:Suppress("MagicNumber", "MaxLineLength", "LongMethod")

package com.hereliesaz.graffitixr.feature.editor

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.model.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.DropDownGap
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalSurfaceAnchor
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import com.hereliesaz.graffitixr.design.components.SurfaceAnchor
import com.hereliesaz.graffitixr.design.components.trackSurfaceAnchor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The real value dialogs (`SurfaceKind.VALUE`) and the tablet's pickers (`SurfaceKind.PICKER`, which open as the same
 * popover) open beside the control that was pressed and clear of both rails, the top bar and a floating toolbox,
 * whichever of them is pressed beside. The tablet's Colour picker composes during layout (it cannot answer an
 * intrinsic size), so it also checks the popover still lands clear when its content gives no size to place by.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w840dp-h1000dp-xxhdpi", application = Application::class)
class ValueSurfacesAvoidChromeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val registry = ChromeObstacles()
    private val anchor = SurfaceAnchor()
    private var opened by mutableIntStateOf(0)
    private val d get() = rule.density.density

    private val dialogs: Map<String, @Composable () -> Unit> = mapOf(
        "ShapeSize" to { ShapeSizeDialog(120f, 80f, isLine = false, onConfirm = { _, _ -> }, onDismiss = {}) },
        "VectorStroke" to { VectorStrokeDialog(4f, onApply = {}, onDismiss = {}) },
        "PolygonSides" to { PolygonSidesDialog(5, onApply = {}, onDismiss = {}) },
        "CornerRadius" to { CornerRadiusDialog(12f, onApply = {}, onDismiss = {}) },
        "BlendMode" to { BlendModePicker(BlendMode.entries.first(), onSelect = {}, onDismiss = {}) },
        "Background" to { BackgroundColorDialog(Color.White, onSelect = {}, onDismiss = {}) },
        "Colour" to {
            TouchColorPicker(
                currentColor = Color(0xFF3366CC), onSelectColor = {}, onCommitColor = {},
                recentColors = (1..9).map { Color(0xFF000000 or (it * 0x131313).toLong()) },
                onDeleteRecentColor = {}, onDismiss = {},
            )
        },
    )

    // dp, on an 840 x 1000 tablet with the status bar showing.
    private val chrome = listOf(
        DropRect(12f, 28f, 828f, 80f), // top bar
        DropRect(12f, 88f, 64f, 600f), // start rail
        DropRect(776f, 88f, 828f, 500f), // end rail
        DropRect(400f, 300f, 460f, 360f), // a floating toolbox
    )

    private fun setUp(content: @Composable () -> Unit) {
        registry.safeArea = DropRect(0f, 24f * d, 840f * d, 1000f * d)
        chrome.forEachIndexed { i, r -> registry.update("c$i", DropRect(r.left * d, r.top * d, r.right * d, r.bottom * d)) }
        rule.setContent {
            CompositionLocalProvider(
                LocalChromeObstacles provides registry,
                LocalSurfaceAnchor provides anchor,
                LocalTopChromeBottom provides 80.dp,
            ) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                        if (opened > 0) key(opened) { content() }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun pressAndOpen(dpX: Float, dpY: Float): DropRect {
        rule.onRoot().performTouchInput { down(Offset(dpX * d, dpY * d)); up() }
        rule.runOnIdle { opened += 1 }
        rule.waitForIdle()
        val b = rule.onNodeWithTag("surface.popover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        return DropRect(b.left, b.top, b.right, b.bottom)
    }

    private fun assertClear(label: String, placed: DropRect, press: Offset) {
        val safe = registry.safeArea!!
        assertTrue("$label: $placed outside the safe area $safe",
            placed.left >= safe.left - 1f && placed.right <= safe.right + 1f && placed.top >= safe.top - 1f && placed.bottom <= safe.bottom + 1f)
        chrome.forEach {
            val o = DropRect(it.left * d, it.top * d, it.right * d, it.bottom * d).inflate(DropDownGap.value * d - 1f)
            assertFalse("$label: $placed intersects $it", placed.overlaps(o))
        }
        val p = Offset(press.x * d, press.y * d)
        assertFalse("$label: $placed covers the press $p", p.x > placed.left && p.x < placed.right && p.y > placed.top && p.y < placed.bottom)
    }

    private val presses = listOf(
        Offset(420f, 700f), // free middle
        Offset(38f, 300f), // in the start rail
        Offset(800f, 300f), // in the end rail
        Offset(430f, 330f), // in the toolbox
        Offset(420f, 54f), // in the bar
        Offset(420f, 990f), // at the bottom edge
        Offset(700f, 700f),
    )

    private fun sweep(name: String) {
        setUp(dialogs.getValue(name))
        for (press in presses) assertClear("$name press=$press", pressAndOpen(press.x, press.y), press)
    }

    @Test fun `the shape size dialog lands clear of the chrome`() = sweep("ShapeSize")

    @Test fun `the stroke width dialog lands clear of the chrome`() = sweep("VectorStroke")

    @Test fun `the polygon sides dialog lands clear of the chrome`() = sweep("PolygonSides")

    @Test fun `the corner radius dialog lands clear of the chrome`() = sweep("CornerRadius")

    @Test fun `the blend mode picker lands clear of the chrome`() = sweep("BlendMode")

    @Test fun `the background picker lands clear of the chrome`() = sweep("Background")

    @Test fun `the colour picker lands clear of the chrome even though it gives no intrinsic size`() = sweep("Colour")
}

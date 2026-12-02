@file:Suppress("MagicNumber", "LongMethod", "MaxLineLength")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.AnchoredDropDown
import com.hereliesaz.graffitixr.design.components.DropRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** [WrapRow]: wrapping, the line gap, vertical centring (in the line and in the minimum height), RTL, constraints. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class WrapRowTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun px(dp: Int) = dp * rule.density.density
    private fun x(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x
    private fun y(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y
    private fun h(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().size.height.toFloat()

    /** A chip like the crop actions: a clickable row with an icon-sized box and a label, at least 44dp tall. */
    @Composable
    private fun Action(tag: String, label: String) = Row(
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        modifier = Modifier.heightIn(min = 44.dp).clickable {}.padding(horizontal = 10.dp).testTag(tag),
    ) {
        Box(Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); androidx.compose.material3.Text(label, maxLines = 1)
    }

    @Composable
    private fun Chip(tag: String, w: Int, h: Int) = Box(Modifier.size(w.dp, h.dp).testTag(tag))

    private fun host(width: Dp, content: @Composable () -> Unit) {
        rule.setContent { Box(Modifier.width(width)) { content() } }
        rule.waitForIdle()
    }

    @Test
    fun `a single short row is centred in the minimum height`() {
        host(300.dp) {
            WrapRow(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(6.dp)) {
                Chip("a", 40, 36); Chip("b", 40, 20)
            }
        }
        assertEquals(px(4), y("a"), 1f)
        assertEquals(px(12), y("b"), 1f)
        assertEquals(px(44), h("a") + 2 * y("a"), 1f)
    }

    @Test
    fun `children are centred on their line and lines keep the gap`() {
        host(100.dp) {
            WrapRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), verticalSpacing = 10.dp) {
                Chip("a", 40, 20); Chip("b", 40, 30); Chip("c", 40, 20)
            }
        }
        // a and b share a line 30dp tall; c wraps below it, 10dp lower.
        assertEquals(px(5), y("a"), 1f)
        assertEquals(px(0), y("b"), 1f)
        assertEquals(px(40), y("c"), 1f)
        assertEquals(px(0), x("c"), 1f)
        assertEquals(px(46), x("b"), 1f)
    }

    @Test
    fun `it wraps only when a child does not fit`() {
        host(92.dp) {
            WrapRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), verticalSpacing = 0.dp) {
                Chip("a", 40, 10); Chip("b", 40, 10); Chip("c", 40, 10)
            }
        }
        assertEquals(y("a"), y("b"), 0.5f)
        assertTrue(y("c") > y("a"))
    }

    @Test
    fun `the default line gap is the 6dp the rows keep between children`() {
        host(60.dp) {
            WrapRow(Modifier.fillMaxWidth()) { Chip("a", 40, 20); Chip("b", 40, 20) }
        }
        assertEquals(px(26), y("b") - y("a") , 1f)
    }

    @Test
    fun `right to left starts at the right edge`() {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(Modifier.width(200.dp)) {
                    WrapRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { Chip("a", 40, 20); Chip("b", 40, 20) }
                }
            }
        }
        rule.waitForIdle()
        assertEquals(px(160), x("a"), 1f)
        assertEquals(px(114), x("b"), 1f)
    }

    @Test
    fun `zero width puts each child on its own line without failing`() {
        rule.setContent {
            Box(Modifier.width(0.dp)) { WrapRow { Chip("a", 40, 20); Chip("b", 40, 20) } }
        }
        rule.waitForIdle()
        // Nothing fits in no width: both are laid out (zero wide) rather than the layout failing.
        assertEquals(0f, rule.onNodeWithTag("a").fetchSemanticsNode().size.width.toFloat(), 0f)
        assertEquals(0f, rule.onNodeWithTag("b").fetchSemanticsNode().size.width.toFloat(), 0f)
    }

    @Test
    fun `unbounded width is one line as wide as its children`() {
        rule.setContent {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                WrapRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Chip("a", 40, 20); Chip("b", 40, 20); Chip("c", 40, 20) }
            }
        }
        rule.waitForIdle()
        assertEquals(y("a"), y("c"), 0.5f)
        assertEquals(px(92), x("c"), 1f)
    }

    @Test
    fun `unbounded height does not clip a tall column of lines`() {
        rule.setContent {
            Box(Modifier.width(50.dp).verticalScroll(rememberScrollState())) {
                WrapRow(Modifier.fillMaxWidth(), verticalSpacing = 0.dp) { Chip("a", 40, 100); Chip("b", 40, 100) }
            }
        }
        rule.waitForIdle()
        assertEquals(px(100), y("b") - y("a"), 1f)
    }

    @Test
    fun `wrapped lines do not overlap inside the drop-down host`() {
        rule.setContent {
            AnchoredDropDown(DropRect(0f, 0f, 10f, 10f), minWidth = 240.dp) {
                // A BoxWithConstraints (the slider rows have one) cannot answer an intrinsic query, so the host measures
                // its content without intrinsics.
                androidx.compose.foundation.layout.Column(Modifier.width(240.dp).verticalScroll(rememberScrollState())) {
                    androidx.compose.foundation.layout.BoxWithConstraints { Box(Modifier.size(10.dp)) }
                    WrapRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                        Action("a", "Rotate 90"); Action("b", "Flip"); Action("c", "Flip"); Action("d", "Auto level")
                    }
                }
            }
        }
        rule.waitForIdle()
        assertTrue("the last line sits below the first", y("d") >= y("a") + h("a") - 1f)
    }
}

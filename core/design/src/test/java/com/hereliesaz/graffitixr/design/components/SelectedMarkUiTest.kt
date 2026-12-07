@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package com.hereliesaz.graffitixr.design.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.theme.Black
import com.hereliesaz.graffitixr.design.theme.DarkColorScheme
import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.material3.MaterialTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Selection is never told by colour alone: the shared primitives draw a shape too. [selectedBar] paints a leading ink
 * bar; [GraffuxChoiceChip] adds a leading check mark (which pushes its label right by the mark's width).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class SelectedMarkUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Composable
    private fun Themed(content: @Composable () -> Unit) = MaterialTheme(colorScheme = DarkColorScheme, content = content)

    @Test fun `a selected row draws the ink bar and an unselected one does not`() {
        var selected by mutableStateOf(true)
        rule.setContent {
            Themed { Box(Modifier.size(100.dp, 48.dp).background(Black).selectedBar(selected).testTag("row")) }
        }
        val on = rule.onNodeWithTag("row").captureToImage()
        val x = (Gx.Space.s2.value * rule.density.density).toInt()
        val y = on.height / 2
        val pixels = IntArray(on.width * on.height).also { on.readPixels(it) }
        assertEquals("the bar is the ink", DarkColorScheme.primary.toArgb(), pixels[y * on.width + x])
        selected = false
        rule.waitForIdle()
        val off = rule.onNodeWithTag("row").captureToImage()
        val offPixels = IntArray(off.width * off.height).also { off.readPixels(it) }
        assertEquals("no bar", Black.toArgb(), offPixels[y * off.width + x])
    }

    @Test fun `a selected choice chip carries a check mark that an unselected one does not`() {
        var selected by mutableStateOf(false)
        rule.setContent {
            Themed { GraffuxChoiceChip(selected = selected, onClick = {}, label = "Edge") }
        }
        val plain = rule.onNodeWithText("Edge", useUnmergedTree = true).getUnclippedBoundsInRoot().left
        selected = true
        rule.waitForIdle()
        val marked = rule.onNodeWithText("Edge", useUnmergedTree = true).getUnclippedBoundsInRoot().left
        assertTrue("the check shifts the label right by its width ($plain -> $marked)", marked - plain >= Gx.Icon.Small)
    }
}

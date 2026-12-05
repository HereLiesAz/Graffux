package com.hereliesaz.graffitixr.design.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import com.hereliesaz.graffitixr.design.theme.DarkColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The shared ScrubField is Convey's ConveyScrubField in Graffux's theme (spec/text-entry-audit.md): it shows the number,
 * is named by its label, and a change from the screen reader's set-progress action reaches the caller clamped into the
 * range and snapped to the step. Dragging and typing are the library's own and are tested there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class ScrubFieldUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var value by mutableFloatStateOf(24f)
    private val changes = mutableListOf<Float>()

    private fun show(range: ClosedFloatingPointRange<Float> = -100f..100f, step: Float = 1f) {
        rule.setContent {
            MaterialTheme(colorScheme = DarkColorScheme) {
                ScrubField(
                    value = value,
                    onValueChange = { changes += it; value = it },
                    label = "Move X",
                    valueRange = range,
                    step = step,
                )
            }
        }
    }

    @Test fun `it is one node named by its label and showing the number`() {
        show()
        rule.onNodeWithContentDescription("Move X").assertContentDescriptionEquals("Move X")
            .assert(hasStateDescription("24"))
    }

    @Test fun `a set-progress action reaches the caller clamped into the range`() {
        show()
        rule.onNodeWithContentDescription("Move X")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(250f) }
        assertEquals(listOf(100f), changes)
        assertEquals(100f, value, 0f)
    }

    @Test fun `a set-progress action is snapped to the step from the range start`() {
        show(range = 0f..100f, step = 5f)
        rule.onNodeWithContentDescription("Move X")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(32f) }
        assertEquals(listOf(30f), changes)
    }

    @Test fun `it reports its range to the screen reader`() {
        show()
        val info = rule.onNodeWithContentDescription("Move X").fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(-100f, info.range.start, 0f)
        assertEquals(100f, info.range.endInclusive, 0f)
        assertTrue(info.current == 24f)
    }
}

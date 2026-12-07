@file:Suppress("MaxLineLength")

package com.hereliesaz.graffitixr.feature.editor

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import com.hereliesaz.graffitixr.common.model.TextBoxAlign
import com.hereliesaz.graffitixr.design.components.LocalOpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.LocalSurfaceAnchor
import com.hereliesaz.graffitixr.design.components.OpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.SurfaceAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The text sheet's box controls (spec/text-box.md): "Auto width" and a width slider drive
 * EditorViewModel.onTextBoxWidthChanged, and the three "Text left/center/right" buttons drive onTextAlignChanged.
 * Each change is one call (one undo step); the slider reports when its drag ends.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TextBoxControlsUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val widths = mutableListOf<Float?>()
    private val aligns = mutableListOf<TextBoxAlign>()

    private fun show(initialWidth: Float? = null, initialAlign: TextBoxAlign = TextBoxAlign.LEFT) {
        rule.setContent {
            CompositionLocalProvider(
                LocalOpenSurfaceHost provides OpenSurfaceHost(),
                LocalSurfaceAnchor provides SurfaceAnchor(),
            ) {
                TextEditDialog(
                    initialText = "Hi", initialFontName = "Roboto", initialSizeDp = 24f, initialKerningEm = 0f,
                    initialColorArgb = 0xFFFFFFFF.toInt(), initialBold = false, initialItalic = false,
                    initialHasOutline = false, initialHasDropShadow = false,
                    initialBoxWidthDp = initialWidth, initialTextAlign = initialAlign,
                    onTextChange = {}, onFontChange = {}, onSizeChange = {}, onSizeStart = {}, onSizeCommit = {},
                    onKerningChange = {}, onKerningStart = {}, onKerningCommit = {}, onColorChange = {},
                    onStyleChange = { _, _, _, _ -> },
                    onBoxWidthChange = { widths += it }, onTextAlignChange = { aligns += it },
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `auto width is on for a layer with no width and the slider waits`() {
        show()
        rule.onNodeWithTag("text.box.auto").performScrollTo().assertIsSelected()
        rule.onNodeWithTag("text.box.width").assertIsNotEnabled()
        assertTrue(widths.isEmpty())
    }

    @Test
    fun `turning auto off sets the default width and turning it on again clears it`() {
        show()
        rule.onNodeWithTag("text.box.auto").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf<Float?>(TEXT_BOX_DEFAULT_DP), widths)
        rule.onNodeWithTag("text.box.auto").assertIsNotSelected()
        rule.onNodeWithTag("text.box.width").assertIsEnabled()

        rule.onNodeWithTag("text.box.auto").performClick()
        rule.waitForIdle()
        assertNull(widths.last())
        assertEquals(2, widths.size)
    }

    @Test
    fun `a slider drag is reported once, when it ends, within the slider's range`() {
        show(initialWidth = 100f)
        rule.onNodeWithTag("text.box.width").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(600f) }
        rule.waitForIdle()
        assertEquals("one undo step for the whole drag", 1, widths.size)
        val width = widths.single()
        assertNotNull(width)
        assertTrue("dragged right of where it started", width!! > 100f)
        assertTrue(width in TEXT_BOX_SLIDER_RANGE)
    }

    @Test
    fun `the align buttons report the chosen alignment and show the current one`() {
        show(initialAlign = TextBoxAlign.CENTER)
        rule.onNodeWithTag("text.align.center").performScrollTo().assertIsSelected()
        rule.onNodeWithTag("text.align.right").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(TextBoxAlign.RIGHT), aligns)
        rule.onNodeWithTag("text.align.right").assertIsSelected()
        rule.onNodeWithTag("text.align.center").assertIsNotSelected()
        rule.onNodeWithTag("text.align.left").performClick()
        rule.waitForIdle()
        assertEquals(listOf(TextBoxAlign.RIGHT, TextBoxAlign.LEFT), aligns)
    }
}

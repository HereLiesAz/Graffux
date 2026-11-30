package com.hereliesaz.graffitixr.feature.editor

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.BelowTopChromeGap
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A phone's pinned reference thumbnail hangs below the top bar the app provides and beside the rails, with no offset
 * or side of its own: it used to carry a bare 72dp and the side opposite the tool rail.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi", application = Application::class)
class ReferenceWindowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(barBottom: Float, rails: List<DropRect>) {
        val registry = ChromeObstacles().apply {
            safeArea = DropRect(0f, 24f, 411f, 891f)
            rails.forEachIndexed { i, r -> update("r$i", r) }
        }
        rule.setContent {
            CompositionLocalProvider(
                LocalChromeObstacles provides registry,
                LocalTopChromeBottom provides barBottom.dp,
            ) {
                MaterialTheme { ReferenceWindow(Uri.parse("content://reference/1"), onPickImage = {}, onDismiss = {}) }
            }
        }
        rule.waitForIdle()
    }

    private fun thumb() = rule.onNodeWithTag("surface.thumbnail").fetchSemanticsNode().boundsInRoot

    private val start = DropRect(12f, 88f, 64f, 700f)
    private val end = DropRect(347f, 88f, 399f, 700f)

    @Test
    fun `it hangs the usual gap below the bar`() {
        show(80f, listOf(start, end))
        assertEquals(80f + BelowTopChromeGap.value, thumb().top, 0.5f)
    }

    @Test
    fun `a taller bar moves it down with it`() {
        show(120f, listOf(start, end))
        assertEquals(120f + BelowTopChromeGap.value, thumb().top, 0.5f)
    }

    @Test
    fun `it sits between the rails, at the end when they are equally near`() {
        show(80f, listOf(start, end))
        val t = thumb()
        assertTrue("clear of the start rail: $t", t.left >= start.right)
        assertTrue("clear of the end rail: $t", t.right <= end.left)
        assertTrue("at the end of the free width: $t", t.right > 411f / 2f)
    }

    @Test
    fun `with the rail on the other side it goes to the free edge`() {
        show(80f, listOf(end))
        assertTrue("start side: ${thumb()}", thumb().left < 411f / 2f)
        show2()
    }

    private fun show2() {
        assertFalse(thumb().overlaps(androidx.compose.ui.geometry.Rect(347f, 88f, 399f, 700f)))
    }
}

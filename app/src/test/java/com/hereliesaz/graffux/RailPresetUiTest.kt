@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.hereliesaz.graffitixr.common.model.RailAlign
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailEdge
import com.hereliesaz.graffitixr.common.model.RailLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The one-hand layout is a layout, stored by the rail designer's own storage: a button in the real designer applies it,
 * and the real rails (the harness shares one layout between them, as MainActivity does through the settings view-model)
 * stand low on the holding hand's edge (RailEdge.HAND), six controls.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class RailPresetUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val h = RailTestHarness()
    private var stored: RailLayout? = null
    private var ready = true

    private fun show() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                h.Content {
                    RailDesigner(
                        layout = h.layout, rightHanded = h.rightHanded,
                        onChange = { h.layout = it; stored = it }, onReset = {}, onClose = {},
                        modifier = Modifier, ready = ready,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private val six = listOf("rail.adj.brush", "rail.tool.fill", "rail.tool.text", "rail.grp.vector", "rail.grp.select", "rail.grp.transform")

    @Test fun `the preset is one thumb-side rail of six known controls, kept in the normal layout form`() {
        run {
            val layout = RailPresets.oneHand()
            assertEquals(1, layout.rails.size)
            val rail = layout.rails.single()
            assertEquals("hand-relative, not a fixed screen side", RailEdge.HAND, rail.edge)
            assertEquals(RailAlign.END, rail.align)
            assertEquals(6, rail.controls.size)
            assertTrue(rail.controls.all { RailControls.isKnown(it) })
            assertEquals("normalised as stored", layout, layout.normalized())
            assertEquals("round trips the stored text", layout, RailLayout.decode(layout.encode()))
            assertFalse(layout.isDefault)
            // Nothing is lost: what the rail does not hold is in the menu.
            assertEquals(RailControls.ALL.toSet(), (rail.controls + layout.unassigned).toSet())
        }
    }

    @Test fun `the designer button applies it through the designer's storage and the real rail stands low on the holding hand's (left) edge`() {
        h.rightHanded = true
        show()
        rule.onNodeWithTag(RailDesignerTags.ONE_HAND).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(RailPresets.oneHand(), stored)
        val pill = bounds("rail.tools.pill")
        val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("low, in thumb reach: $pill in $screen", pill.bottom > screen.height * 0.85f && pill.center.y > screen.height * 0.5f)
        assertTrue("on the left edge, the holding hand's side: $pill in $screen", pill.center.x < screen.width * 0.35f)
        // All six are on screen, none scrolled out of the rail.
        for (tag in six) {
            assertTrue("$tag is on the rail", pill.contains(bounds(tag).center))
            assertTrue("$tag is fully on screen: ${bounds(tag)}", bounds(tag).top >= 0f && bounds(tag).bottom <= screen.height)
        }
    }

    @Test fun `left-handed it follows the hand to the right edge`() {
        h.rightHanded = false
        show()
        rule.onNodeWithTag(RailDesignerTags.ONE_HAND).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(RailPresets.oneHand(), stored)
        val pill = bounds("rail.tools.pill")
        val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("low, in thumb reach: $pill in $screen", pill.bottom > screen.height * 0.85f && pill.center.y > screen.height * 0.5f)
        assertTrue("on the right edge, the holding hand's side: $pill in $screen", pill.center.x > screen.width * 0.65f)
    }

    @Test fun `until the stored layout has been read the button is off, like every other control`() {
        ready = false
        show()
        rule.onNodeWithTag(RailDesignerTags.ONE_HAND).performScrollTo().assertIsNotEnabled()
    }

    @Test fun `the preset can be taken back, keeping a custom layout`() {
        val custom = RailLayout.DEFAULT.addRail()
        h.layout = custom
        show()
        rule.onNodeWithTag(RailDesignerTags.RESTORE).assertDoesNotExist()
        rule.onNodeWithTag(RailDesignerTags.ONE_HAND).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(RailPresets.oneHand(), stored)
        rule.onNodeWithTag(RailDesignerTags.RESTORE).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("the layout the preset replaced is back", custom, stored)
        assertEquals(custom, h.layout)
        rule.onNodeWithTag(RailDesignerTags.RESTORE).assertDoesNotExist()
    }

    private fun press(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test fun `a second press after edits does not overwrite the original, so Restore returns it`() {
        val a = RailLayout.DEFAULT.addRail()
        h.layout = a
        show()
        press(RailDesignerTags.ONE_HAND)
        // An edit of the preset (as a user nudging it), then the preset again.
        h.layout = h.layout.addRail()
        stored = h.layout
        press(RailDesignerTags.ONE_HAND)
        press(RailDesignerTags.RESTORE)
        assertEquals("the layout before the first press", a, stored)
        rule.onNodeWithTag(RailDesignerTags.RESTORE).assertDoesNotExist()
    }

    @Test fun `Reset hides Restore, so nothing undoes the default silently`() {
        h.layout = RailLayout.DEFAULT.addRail()
        show()
        press(RailDesignerTags.ONE_HAND)
        rule.onNodeWithTag(RailDesignerTags.RESTORE).assertExists()
        press(RailDesignerTags.RESET)
        rule.onNodeWithTag(RailDesignerTags.RESTORE).assertDoesNotExist()
    }

    @Test fun `Restore survives a rotation or recreation`() {
        val custom = RailLayout.DEFAULT.addRail()
        h.layout = custom
        val tester = androidx.compose.ui.test.junit4.StateRestorationTester(rule)
        tester.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                h.Content {
                    RailDesigner(
                        layout = h.layout, rightHanded = h.rightHanded,
                        onChange = { h.layout = it; stored = it }, onReset = {}, onClose = {},
                        modifier = Modifier, ready = true,
                    )
                }
            }
        }
        rule.waitForIdle()
        press(RailDesignerTags.ONE_HAND)
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        press(RailDesignerTags.RESTORE)
        assertEquals(custom, stored)
    }
}

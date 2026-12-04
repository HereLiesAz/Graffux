package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.Layer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The layers rail's multi-select: the Select button, tap to toggle, the range switch, Duplicate (rail only). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi", application = Application::class)
class LayersRailSelectUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val activated = mutableListOf<String>()
    private val toggled = mutableListOf<String>()
    private val ranges = mutableListOf<Pair<String, String>>()
    private var cleared = 0
    private var duplicated = 0

    private fun show(selected: Set<String> = setOf("a")) {
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                LayersRail(
                    layers = listOf("a", "b", "c").map { Layer(id = it, name = it.uppercase()) },
                    activeLayerId = "a", secondary = emptySet(), expansion = emptyMap(),
                    selectedIds = selected,
                    callbacks = LayersRailCallbacks(
                        onActivate = { activated += it }, onOpenMenu = {}, onExpand = { _, _ -> },
                        onRelocate = { _, _ -> }, onAdd = {},
                        onToggleSelect = { toggled += it },
                        onSelectRange = { from, to -> ranges += from to to },
                        onClearSelection = { cleared++ },
                        onDuplicateSelected = { duplicated++ },
                    ),
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 48.dp, end = 8.dp),
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `outside select mode a tap activates and there is no duplicate-selected button`() {
        show()
        rule.onNodeWithTag("rail.layer.duplicateSelected").assertDoesNotExist()
        rule.onNodeWithTag("rail.layer.b").performClick()
        rule.waitForIdle()
        assertEquals(listOf("b"), activated)
        assertTrue(toggled.isEmpty())
    }

    @Test
    fun `in select mode a tap toggles instead of activating`() {
        show()
        rule.onNodeWithTag("rail.layer.select").performClick()
        rule.onNodeWithTag("rail.layer.b").performClick()
        rule.waitForIdle()
        assertEquals(listOf("b"), toggled)
        assertTrue(activated.isEmpty())
    }

    @Test
    fun `with the range switch on a tap selects from the first selected, once`() {
        show()
        rule.onNodeWithTag("rail.layer.select").performClick()
        rule.onNodeWithTag("rail.layer.selectRange").performClick()
        rule.onNodeWithTag("rail.layer.c").performClick()
        rule.onNodeWithTag("rail.layer.b").performClick()
        rule.waitForIdle()
        assertEquals(listOf("a" to "c"), ranges)
        assertEquals(listOf("b"), toggled)
    }

    @Test
    fun `duplicate runs the selected layers' copy and leaving select mode clears the selection`() {
        show(selected = setOf("a", "b"))
        rule.onNodeWithTag("rail.layer.select").performClick()
        rule.onNodeWithTag("rail.layer.duplicateSelected").performClick()
        rule.waitForIdle()
        assertEquals(1, duplicated)
        rule.onNodeWithTag("rail.layer.select").performClick()
        rule.waitForIdle()
        assertEquals(1, cleared)
    }

}

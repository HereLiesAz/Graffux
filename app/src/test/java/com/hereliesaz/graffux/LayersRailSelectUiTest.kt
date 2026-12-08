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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The layers rail holds no select mode: no Select toggle (the dotted square), no range switch and no Duplicate. Copy
 * is the top bar's ([ToolRailSection.PRIMARY]); a tap on a tile only activates.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi", application = Application::class)
class LayersRailSelectUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val activated = mutableListOf<String>()

    private fun show() {
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                LayersRail(
                    layers = listOf("a", "b", "c").map { Layer(id = it, name = it.uppercase()) },
                    activeLayerId = "a", secondary = emptySet(), expansion = emptyMap(),
                    selectedIds = setOf("a"),
                    callbacks = LayersRailCallbacks(
                        onActivate = { activated += it }, onOpenMenu = {}, onExpand = { _, _ -> },
                        onRelocate = { _, _ -> }, onAdd = {},
                    ),
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 48.dp, end = 8.dp),
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `the rail has no select toggle, range switch or duplicate button`() {
        show()
        for (tag in listOf("rail.layer.select", "rail.layer.selectRange", "rail.layer.duplicateSelected")) {
            rule.onNodeWithTag(tag).assertDoesNotExist()
        }
        rule.onNodeWithTag("rail.layer.add").assertExists()
    }

    @Test
    fun `a tap on a layer tile activates it`() {
        show()
        rule.onNodeWithTag("rail.layer.b").performClick()
        rule.waitForIdle()
        assertEquals(listOf("b"), activated)
    }
}

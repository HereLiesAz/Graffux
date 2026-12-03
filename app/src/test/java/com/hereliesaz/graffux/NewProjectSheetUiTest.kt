@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.hereliesaz.graffitixr.common.model.GraffitiProject
import com.hereliesaz.graffitixr.design.components.LocalOpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.OpenSurfaceHost
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The New project sheet: the Recent strip, a blank project and More options, pressed through the composed surface. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class NewProjectSheetUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val log = mutableListOf<String>()
    private val actions = NewProjectActions(
        onBlank = { log += "blank" },
        onOpenRecent = { log += "open:$it" },
        onMoreOptions = { log += "more" },
        onDismiss = { log += "dismiss" },
    )

    private fun show(recent: List<GraffitiProject>) {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalOpenSurfaceHost provides OpenSurfaceHost()) {
                    Box(Modifier.fillMaxSize()) { NewProjectSheet(recent = recent, actions = actions) }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun `blank reports itself when pressed, and no size is offered`() {
        show(emptyList())
        rule.onNodeWithTag(NewProjectTags.BLANK).performClick()
        assertEquals(listOf("blank"), log)
        rule.onNodeWithText("Square").assertDoesNotExist()
        rule.onNodeWithText("Wall or poster").assertDoesNotExist()
    }

    @Test fun `More options keeps the full form one press away`() {
        show(emptyList())
        rule.onNodeWithTag(NewProjectTags.MORE).performClick()
        assertEquals(listOf("more"), log)
    }

    @Test fun `with no projects there is no Recent strip`() {
        show(emptyList())
        rule.onAllNodesWithTag(NewProjectTags.RECENT).assertCountEquals(0)
    }

    @Test fun `a recent project opens when pressed`() {
        show(listOf(GraffitiProject(id = "a", name = "Wall", lastModified = 2), GraffitiProject(id = "b", lastModified = 1)))
        rule.onNodeWithTag(NewProjectTags.RECENT).assertExists()
        rule.onNodeWithTag(NewProjectTags.recent("b")).performClick()
        assertEquals(listOf("open:b"), log)
    }
}

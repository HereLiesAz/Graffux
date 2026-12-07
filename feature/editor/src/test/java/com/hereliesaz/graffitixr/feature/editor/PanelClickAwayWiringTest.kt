@file:Suppress("MaxLineLength")

package com.hereliesaz.graffitixr.feature.editor

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Transform and Extensions panels (`activePanel`) are open surfaces: an outside press closes them through
 * `onDismissPanel`, the tool in hand stays. EditorUi is not composable in a test, so this reads its source.
 */
class PanelClickAwayWiringTest {
    private fun source(): String =
        listOf(
            File("src/main/java/com/hereliesaz/graffitixr/feature/editor/EditorUi.kt"),
            File("feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/EditorUi.kt"),
        ).first { it.isFile }.readText()
            .replace(Regex("(?s)/\\*.*?\\*/"), "")
            .replace(Regex("(?m)(?<!:)//.*$"), "")

    /** Panels that register through [dockedPanelSurface] and close through onDismissPanel, with the trigger bounds. */
    private fun registrations(text: String) =
        Regex("""\.dockedPanelSurface\(\w+Trigger\) \{ actions\.onDismissPanel\(\) \}""").findAll(text).count()

    /** The one definition they share: a light-dismiss surface with the trigger bounds that leaves Back alone. */
    private fun definitionOk(text: String) =
        Regex(
            """fun Modifier\.dockedPanelSurface\(.*\): Modifier =\s*""" +
                """openSurface\(OpenSurfaceKind\.LightDismiss, dismiss, trigger = trigger, backCloses = false\)""",
        ).containsMatchIn(text)

    @Test
    fun `both activePanel panels register as light-dismiss surfaces that close through onDismissPanel`() {
        assertEquals(2, registrations(source()))
        assertTrue("the shared registration is a light-dismiss surface that leaves Back alone", definitionOk(source()))
    }

    @Test
    fun `dropping a registration is noticed`() {
        val mutated = source().replaceFirst(".dockedPanelSurface(transformTrigger) { actions.onDismissPanel() }", "")
        assertTrue(registrations(mutated) != 2)
    }

    @Test
    fun `a panel that does not close through onDismissPanel is noticed`() {
        assertTrue(registrations(source().replace("{ actions.onDismissPanel() }", "{ }")) != 2)
    }

    @Test
    fun `a registration that takes Back or loses its bounds is noticed`() {
        assertTrue(!definitionOk(source().replace("backCloses = false)", "backCloses = true)")))
        assertTrue(!definitionOk(source().replace("trigger = trigger, ", "")))
        val persistent = source().replace("OpenSurfaceKind.LightDismiss, dismiss", "OpenSurfaceKind.Persistent, dismiss")
        assertTrue(!definitionOk(persistent))
    }
}

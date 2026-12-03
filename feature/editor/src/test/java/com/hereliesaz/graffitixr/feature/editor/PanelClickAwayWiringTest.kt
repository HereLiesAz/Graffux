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

    private fun registrations(text: String) =
        Regex("""dockedPanelSurface\(\w+\) \{ actions\.onDismissPanel\(\) \}""").findAll(text).count()

    @Test
    fun `both activePanel panels register as light-dismiss surfaces that close through onDismissPanel`() {
        assertEquals(2, registrations(source()))
    }

    @Test
    fun `dropping a registration is noticed`() {
        val mutated = source()
            .replaceFirst("dockedPanelSurface(extensionsTrigger) { actions.onDismissPanel() }", "")
        assertTrue(registrations(mutated) != 2)
    }

    @Test
    fun `a panel that does not close through onDismissPanel is noticed`() {
        val mutated = source().replace(
            "dockedPanelSurface(transformTrigger) { actions.onDismissPanel() }",
            "dockedPanelSurface(transformTrigger) { }",
        )
        assertTrue(registrations(mutated) != 2)
    }

    @Test
    fun `a panel with no trigger bounds is noticed`() {
        val mutated = source().replace("dockedPanelSurface(transformTrigger)", "dockedPanelSurface({ null })")
        assertTrue(registrations(mutated) != 2)
    }
}

@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `RailDesignerUiTest` composes the real [RailDesigner] and rails; this fails if MainActivity stops wiring them the
 * way it does: one designer, fed by the stored layout, writing back through the settings view-model, reachable from
 * both the View menu and Settings, and closing itself.
 */
class RailDesignerWiringTest {
    private fun source(name: String): String =
        listOf(
            File("src/main/java/com/hereliesaz/graffux/$name"),
            File("app/src/main/java/com/hereliesaz/graffux/$name"),
        ).first { it.isFile }.readText()
            .replace(Regex("(?s)/\\*.*?\\*/"), "")
            .replace(Regex("(?m)(?<!:)//.*$"), "")

    /** The file as written: a block-comment opener inside a string (a MIME type) would make [source] drop code after it. */
    private fun raw(name: String): String =
        listOf(
            File("src/main/java/com/hereliesaz/graffux/$name"),
            File("app/src/main/java/com/hereliesaz/graffux/$name"),
        ).first { it.isFile }.readText()

    private val main get() = source("MainActivity.kt")

    private fun count(src: String, pattern: String) = Regex(pattern).findAll(src).count()

    @Test
    fun `the designer is composed once, from the stored layout, and writes back through the view-model`() {
        val designer = Regex("""RailDesigner\((.*?)\n\s{12,}\)""", RegexOption.DOT_MATCHES_ALL).findAll(main).toList()
        assertEquals(1, designer.size)
        val call = designer.single().value
        assertEquals(1, count(call, """layout = railLayout"""))
        assertEquals(1, count(call, """onChange = settingsVm::setRailLayout"""))
        assertEquals(1, count(call, """onReset = settingsVm::resetRailLayout"""))
        assertEquals(1, count(call, """onClose = \{ showRailDesigner = false \}"""))
        // The designer is disabled until the store answers and says so when a save fails.
        assertEquals(1, count(call, """ready = railReady"""))
        assertEquals(1, count(call, """saveFailed = railSaveFailed"""))
        assertEquals(1, count(call, """loadFailed = railLoadFailed"""))
        assertEquals(1, count(main, """val railLoadFailed by settingsVm\.railLoadFailed\.collectAsState"""))
        assertEquals(1, count(main, """val railReady by settingsVm\.railReady\.collectAsState"""))
        assertEquals(1, count(main, """val railSaveFailed by settingsVm\.railSaveFailed\.collectAsState"""))
        assertEquals(1, count(main, """val railLayout by settingsVm\.railLayout\.collectAsState"""))
    }

    @Test
    fun `the designer is reachable from the View menu and from Settings`() {
        assertEquals(1, count(raw("MainActivity.kt"), """listItem\(railDesignerEntry\) \{\s*menuOpen = false; showViewMenu = false; showRailDesigner = true"""))
        assertEquals(1, count(main, """onRailDesigner = \{ showSettings = false; showRailDesigner = true \}"""))
        assertEquals(1, count(source("SettingsScreen.kt"), """onClick = onRailDesigner"""))
    }
}

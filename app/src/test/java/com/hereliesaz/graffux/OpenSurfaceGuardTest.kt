@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The lint-style guard behind "click away closes whatever is open" (spec/chrome-layout.md, "Open surfaces"): a file of
 * production source that opens a platform `Dialog(`, `Popup(`, `AlertDialog(`, `DropdownMenu(` or `ModalBottomSheet(`
 * must register what it opens with the registry (`openSurface`, `RegisterModalSurface`, `RegisterOpenSurface`,
 * `InOverlay`), or carry an entry in [allowed] saying why it is not an open surface. A new pop-up that skips the
 * registry would otherwise stay open under a press outside it, which is the defect the registry exists to end.
 * Each rule has mutation tests: the guard is run against sources broken the way a careless change would break them.
 */
class OpenSurfaceGuardTest {
    private val rawCall = Regex("""(?<!fun )(?<![\w.])(Dialog|Popup|AlertDialog|DropdownMenu|ModalBottomSheet)\(""")
    private val registration = Regex("""\b(openSurface|RegisterModalSurface|RegisterOpenSurface|InOverlay|OpenSurfaceScope)\b""")

    /** File name to why it opens a platform window without being an open surface. */
    private val allowed = mapOf(
        // The drag ghost: decorative (clearAndSetSemantics), not focusable, takes no touch; it is the carried layer.
        "LayersRail.kt" to "decorative drag ghost, takes no input",
    )

    private fun strip(source: String) = source
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .replace(Regex("(?m)(?<!:)//.*$"), "")
        .replace(Regex("\"\"\"(?s).*?\"\"\""), "")

    /** The files of [sources] (name to text) that open a platform window and register nothing, and are not allowed. */
    private fun offenders(sources: Map<String, String>): List<String> = sources.filter { (name, text) ->
        val code = strip(text)
        rawCall.containsMatchIn(code) && !registration.containsMatchIn(code) && name !in allowed
    }.keys.sorted()

    private fun productionSources(): Map<String, String> {
        val roots = listOf(File("."), File("..")).first { File(it, "core").isDirectory || File(it, "app").isDirectory }
            .let { if (File(it, "core").isDirectory) it else File("..") }
        val dirs = buildList {
            add(File(roots, "app/src/main"))
            File(roots, "core").listFiles()?.forEach { add(File(it, "src/main")) }
            File(roots, "feature").listFiles()?.forEach { add(File(it, "src/main")) }
        }.filter { it.isDirectory }
        return dirs.flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension == "kt" }.toList() }
            .associate { it.name to it.readText() }
    }

    @Test
    fun `every file that opens a platform window registers it or says why not`() {
        val all = productionSources()
        assertTrue("the guard sees the source tree (${all.size} files)", all.size > 100)
        assertEquals("these open a Dialog/Popup/sheet without registering it", emptyList<String>(), offenders(all))
    }

    @Test
    fun `an allowed file still opens a window, so the list does not go stale`() {
        val all = productionSources()
        for (name in allowed.keys) {
            assertTrue("$name is allowed but no longer opens a platform window", all[name]?.let { rawCall.containsMatchIn(strip(it)) } == true)
        }
    }

    // ---- Mutations of the guard: it must notice each careless change ----------------------------------------------------

    private val registered = "fun A() { RegisterModalSurface()\n Dialog(onDismissRequest = {}) {} }"

    @Test
    fun `a Dialog with no registration is caught`() {
        assertEquals(listOf("A.kt"), offenders(mapOf("A.kt" to registered.replace("RegisterModalSurface()", ""))))
    }

    @Test
    fun `a Popup with no registration is caught`() {
        assertEquals(listOf("A.kt"), offenders(mapOf("A.kt" to "fun A() { Popup(onDismissRequest = {}) {} }")))
    }

    @Test
    fun `a ModalBottomSheet with no registration is caught`() {
        assertEquals(listOf("A.kt"), offenders(mapOf("A.kt" to "fun A() { ModalBottomSheet(onDismissRequest = {}) {} }")))
    }

    @Test
    fun `an AlertDialog and a DropdownMenu with no registration are caught`() {
        assertEquals(listOf("A.kt"), offenders(mapOf("A.kt" to "fun A() { AlertDialog(onDismissRequest = {}) }")))
        assertEquals(listOf("B.kt"), offenders(mapOf("B.kt" to "fun B() { DropdownMenu(expanded = true, onDismissRequest = {}) {} }")))
    }

    @Test
    fun `a registered window is fine, whichever way it registers`() {
        for (marker in listOf("RegisterModalSurface()", "Modifier.openSurface(k, {})", "InOverlay { }", "RegisterOpenSurface(k, {})")) {
            assertEquals(marker, emptyList<String>(), offenders(mapOf("A.kt" to registered.replace("RegisterModalSurface()", marker))))
        }
    }

    @Test
    fun `a registration that only a comment mentions does not count`() {
        assertEquals(listOf("A.kt"), offenders(mapOf("A.kt" to "// RegisterModalSurface()\n/* openSurface */\nfun A() { Dialog(onDismissRequest = {}) {} }")))
    }

    @Test
    fun `a window that only a comment mentions is not flagged`() {
        assertEquals(emptyList<String>(), offenders(mapOf("A.kt" to "// opens a Dialog(...) later\nfun A() = Unit")))
    }

    @Test
    fun `the wrapper is not a raw call, a member is not either`() {
        assertEquals(emptyList<String>(), offenders(mapOf("A.kt" to "fun A() { GraffuxAlertDialog(onDismissRequest = {}) {}\n x.Dialog(1) }")))
    }

    @Test
    fun `a function that is merely named Popup is not a call`() {
        assertEquals(emptyList<String>(), offenders(mapOf("A.kt" to "fun Popup() { }")))
    }

    @Test
    fun `an allowed file is not flagged and an unlisted twin is`() {
        val source = "fun A() { Popup(onDismissRequest = {}) {} }"
        assertEquals(emptyList<String>(), offenders(mapOf("LayersRail.kt" to source)))
        assertEquals(listOf("Other.kt"), offenders(mapOf("Other.kt" to source)))
    }
}

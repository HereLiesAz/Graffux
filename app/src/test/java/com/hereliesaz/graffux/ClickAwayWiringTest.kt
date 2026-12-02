@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MainActivity is not composable in a test, so the click-away wiring that lives in it is checked in its source, with a
 * mutation test per rule that breaks that piece of the real file and expects the rule to notice.
 */
class ClickAwayWiringTest {
    private fun source(name: String): String =
        listOf(File("src/main/java/com/hereliesaz/graffux/$name"), File("app/src/main/java/com/hereliesaz/graffux/$name"))
            .first { it.isFile }.readText()
            .replace(Regex("(?s)/\\*.*?\\*/"), "")
            .replace(Regex("(?m)(?<!:)//.*$"), "")

    private fun problems(main: String): List<String> = buildList {
        if (Regex("""PhotoOverlaySurface\(sheetSurfaceId\)""").findAll(main).count() != 5) {
            add("each of the five photo overlays (crop, heal, red-eye, local, eyedropper) is wrapped in PhotoOverlaySurface(sheetSurfaceId)")
        }
        if (!main.contains("surfaceId = sheetSurfaceId")) add("the sheet registers under the id the overlays are children of")
        if (!main.contains("surfaceBackStack.canvasAt =")) add("the host knows what the canvas is (the brush sheet stays over it only)")
        if (!main.contains(".trackSurfaceAnchor(surfaceAnchor, restoreFocus = keysFocus)")) add("the root observer is installed")
        if (main.contains("afterCanvasTouch") || main.contains("closeMenusOnCanvas") || main.contains("dismissOnOutside")) {
            add("MainActivity keeps no hand-maintained list of closers")
        }
        // The call is wrapped over lines (the line limit), so it is read with its whitespace and trailing comma folded.
        val folded = main.replace(Regex("\\s+"), " ").replace("( ", "(").replace(", )", ")").replace(" )", ")")
        if (!Regex("""LaunchedEffect\(menuOpen, showViewMenu, showPosterMenu, brushMenuOpen, meshMenuOpen, uiState\.surfaceViewsMenuOpen, layerMenuFor\)""").containsMatchIn(folded)) {
            add("every menu opening shuts the sheet, one already open included")
        }
    }

    private val real get() = source("MainActivity.kt")

    @Test
    fun `MainActivity is wired for click-away`() {
        assertEquals(emptyList<String>(), problems(real))
    }

    @Test
    fun `an unwrapped overlay is noticed`() {
        assertTrue(problems(real.replaceFirst("PhotoOverlaySurface(sheetSurfaceId)", "Box")).isNotEmpty())
    }

    @Test
    fun `a sheet that does not name its id is noticed`() {
        assertTrue(problems(real.replace("surfaceId = sheetSurfaceId", "")).isNotEmpty())
    }

    @Test
    fun `a host that cannot tell the canvas is noticed`() {
        assertTrue(problems(real.replace("surfaceBackStack.canvasAt =", "surfaceBackStack.unused =")).isNotEmpty())
    }

    @Test
    fun `a missing root observer is noticed`() {
        assertTrue(problems(real.replace(".trackSurfaceAnchor(surfaceAnchor, restoreFocus = keysFocus)", "")).isNotEmpty())
    }

    @Test
    fun `a hand-maintained closer is noticed`() {
        assertTrue(problems(real + "\nfun afterCanvasTouch() {}").isNotEmpty())
    }

    @Test
    fun `a menu-opening effect keyed by any-menu only is noticed`() {
        val mutated = real.replaceFirst(Regex("""LaunchedEffect\(\s*menuOpen,[^)]*layerMenuFor,?\s*\)"""), "LaunchedEffect(otherMenuOpen)")
        assertTrue("the effect was replaced", mutated != real)
        assertTrue(problems(mutated).isNotEmpty())
    }
}

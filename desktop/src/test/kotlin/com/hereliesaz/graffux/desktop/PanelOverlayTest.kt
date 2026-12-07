package com.hereliesaz.graffux.desktop

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Floating panels must overlay the canvas. Compose UI cannot be run here, so this guards the
 * structure as text: in a `Column` the panels took layout height, opening one shrank the canvas,
 * and the resize cropped the committed bitmap for good (undo cannot bring it back).
 */
class PanelOverlayTest {

    private val main = findRoot().resolve("desktop/src/main/kotlin/com/hereliesaz/graffux/desktop/Main.kt")

    @Test
    fun `canvas and panels share a Box so panels take no layout height`() {
        val text = main.readText()
        val firstPanel = text.indexOf("FloatingWindow(")
        val canvas = text.indexOf("DesktopStampCanvas(")
        assertTrue("FloatingWindow and DesktopStampCanvas must both be in Main.kt", firstPanel >= 0 && canvas >= 0)
        assertTrue("the canvas is declared before the panels so they draw over it", canvas < firstPanel)
        assertFalse(
            "a Column around the panels and canvas makes panels shrink the canvas",
            text.contains("Column(modifier = Modifier.fillMaxSize())"),
        )
    }

    private fun findRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").isFile) dir = dir.parentFile
        return dir ?: error("repo root not found")
    }
}

package com.hereliesaz.graffitixr.feature.editor

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tool windows (Brush Studio, Animation, Store, Figma, Text, the add-on chooser) read their text
 * from string resources. Same scan as the app module's NoHardCodedChromeTextTest, held at zero for
 * these files: a literal handed to `Text(`, or to `title`, `message`, `text`, `label`, ... fails.
 */
class NoHardCodedWindowTextTest {
    private val literal = Regex(
        """(?<!val )(?<!var )(?<![A-Za-z.])""" +
            """(?:Text\(|(?:contentDescription|stateDescription|title|message|subtitle|text|label|placeholder|""" +
            """hint|confirmLabel|onClickLabel|onLongClickLabel)\s*=|ParamSlider\(|EnumButtons\()""" +
            """\s*(?:if\s*\([^)]*\)\s*)?\{?\s*(?:Text\()?"[A-Z]""",
    )

    private val windows = listOf(
        "BrushStudioWindow.kt", "AnimationWindow.kt", "StoreWindow.kt", "FigmaWindow.kt",
        "TextEditDialog.kt", "StoreChooserDialog.kt",
    )

    private fun root(): File =
        listOf(
            File("src/main/java/com/hereliesaz/graffitixr/feature/editor"),
            File("feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor"),
        ).first { it.isDirectory }

    @Test fun `the tool windows hold no literal user-facing text`() {
        val found = windows.flatMap { name ->
            val code = File(root(), name).readText()
                .replace(Regex("(?s)/\\*.*?\\*/")) { m -> m.value.filter { it == '\n' } }
                .replace(Regex("(?m)(?<!:)//.*$"), "")
            literal.findAll(code).map { "$name: ${it.value.trim().replace('\n', ' ')}" }.toList()
        }
        assertTrue("literals left in the windows:\n" + found.joinToString("\n"), found.isEmpty())
    }
}

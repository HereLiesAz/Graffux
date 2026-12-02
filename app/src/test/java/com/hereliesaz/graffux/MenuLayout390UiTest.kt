@file:Suppress("MaxLineLength", "LongMethod")

package com.hereliesaz.graffux

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performScrollToIndex
import org.junit.Assert.assertEquals
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The menu at 390 dp, the width the reviewer rendered it at: no set label breaks inside a word and no photo panel's
 * title is cut with an ellipsis. Set MENU_SCREENSHOTS to a directory to save the renders.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi", application = Application::class)
class MenuLayout390UiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var ui by mutableStateOf(CarouselUi(CarouselCategory.PHOTO, true, PhotoTab.LIGHT.key, false))
    private val vm = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) = Unit
        override fun onColorClicked() = Unit
        override fun resetViewport() = Unit
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }

    private fun show() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(
                    // Both side rails up, as on the phone: the card takes the room they leave (about 250dp at 390dp).
                    LocalChromeObstacles provides remember {
                        ChromeObstacles().also {
                            it.update("tools", DropRect(0f, 0f, 150f, 1688f))
                            it.update("layers", DropRect(630f, 0f, 780f, 1688f))
                        }
                    },
                    LocalTopChromeBottom provides rememberTopChromeBottom(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        UnifiedMenuStack(
                            ui, { ui = it }, EditorUiState(), RailLayout(emptyList()), vm, ToolRailCallbacks({}, {}, {}),
                            remember { SideRailAnchors() },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun save(name: String) {
        val dir = System.getenv("MENU_SCREENSHOTS") ?: return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun layoutOf(node: SemanticsNode): TextLayoutResult? {
        val out = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        return out.firstOrNull()
    }

    private fun textNodes(root: SemanticsNode): List<SemanticsNode> =
        (listOf(root) + root.children.flatMap { textNodes(it) }).filter { layoutOf(it) != null }

    /** No line ends inside a word. */
    private fun assertWholeWords(what: String, layout: TextLayoutResult) {
        val text = layout.layoutInput.text.text
        for (i in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(i, visibleEnd = false)
            val ok = end >= text.length || text[end - 1].isWhitespace() || text[end].isWhitespace() || text[end - 1] == '-'
            assertTrue("$what breaks inside a word at $end: '$text'", ok)
        }
    }

    @Test
    fun `no set label breaks inside a word at 390dp`() {
        show()
        save("menu-photo-sets")
        val list = rule.onNodeWithTag("tool.swipeLibrary.sets", useUnmergedTree = true)
        val rows = list.fetchSemanticsNode().config.getOrNull(SemanticsProperties.CollectionInfo)?.rowCount ?: 40
        var seen = 0
        for (i in 0 until rows) {
            list.performScrollToIndex(i)
            rule.waitForIdle()
            for (node in textNodes(list.fetchSemanticsNode())) {
                assertWholeWords("set row $i", layoutOf(node)!!)
                seen++
            }
        }
        assertTrue("the whole list was checked ($seen labels over $rows rows)", seen >= rows)
    }

    @Test
    fun `no photo panel title or value is cut at 390dp`() {
        show()
        var titles = 0
        for (tab in PHOTO_TABS) {
            ui = CarouselUi(CarouselCategory.PHOTO, true, tab.key, false)
            rule.waitForIdle()
            save("menu-photo-${tab.key}")
            val title = rule.onAllNodesWithTag("photo.title", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
                ?: error("${tab.label} has no title")
            val layout = layoutOf(title) ?: error("${tab.label}'s title has no layout")
            assertTrue("${tab.label}: the title is cut (${layout.layoutInput.text.text})", !layout.didOverflowWidth && !layout.isLineEllipsized(layout.lineCount - 1))
            assertWholeWords("title ${tab.label}", layout)
            titles++
            // Every slider value lies inside the pane ("0." for "0.00" was the defect), clear of its row's label.
            val pane = rule.onNodeWithTag("photo.pane", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            rule.onAllNodes(SemanticsMatcher("a slider value") { n -> n.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("photo.value.") == true }, useUnmergedTree = true)
                .fetchSemanticsNodes().forEach { v ->
                    val b = v.boundsInRoot
                    if (b.width > 0f && b.top < pane.bottom - 1f) {
                        assertTrue("${tab.label}: a value sticks out of the pane: $b vs $pane", b.left >= pane.left - 1f && b.right <= pane.right + 1f)
                    }
                }
        }
        assertEquals(PHOTO_TABS.size, titles)
    }
}

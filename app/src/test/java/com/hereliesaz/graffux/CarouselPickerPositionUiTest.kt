package com.hereliesaz.graffux

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes
import com.hereliesaz.graffitixr.common.model.SelectionShape
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm
import com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
/**
 * The brush sheet has no picker strip (its packs are on the rail's pack wheel, RailPackWheel.kt), and nothing
 * reserves the strip's room: the cards sit in the drop-down card at the offsets below, with nothing under them, so the
 * card's lower edge is the cards' lower edge. Also writes build/sheet-shots for visual comparison.
 */
class CarouselPickerPositionUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun probe(detent: CarouselDetent, tag: String, name: String, expectedTopInSheet: Float) {
        val inputs = CarouselInputs(
            activeTool = Tool.BRUSH, activeBrushName = BuiltInBrushes.presets[2].name,
            builtInBrushes = BuiltInBrushes.presets, customBrushes = emptyList(), extensionBrushes = emptyList(),
            stabilizerLevel = 0, stabilizerAlgorithm = StabilizerAlgorithm.STREAMLINE,
            smudgeMode = ColorSmudgeEngine.Mode.DULLING, selectionShape = SelectionShape.ELLIPSE,
        )
        val tabs = carouselTabSections(CarouselContext.BRUSHES, CarouselCategory.BRUSHES, inputs)
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize()) {
                    SheetDropDown(open = true, onOpenChange = {}) {
                        BottomCarousel(
                            ui = CarouselUi(
                                CarouselCategory.BRUSHES, sheetOpen = true, showingCarousel = true, detent = detent,
                            ),
                            onUiChange = {},
                            content = CarouselContent(
                                entries = carouselEntries(CarouselCategory.BRUSHES, inputs),
                                brushColor = Color.White, secondaryColor = Color.Red, extensionPreviews = emptyMap(),
                                heroState = HeroAdjustmentState(
                                    brushSize = 40f, brushFlow = 1f, brushOpacity = 1f, brushFeathering = 0f,
                                    smudgeRate = 0.5f, stabilizerLevel = 0, magicWandTolerance = 32,
                                ),
                            ),
                            onEntryClick = {}, onToggleFavorite = {}, tabs = tabs,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val cards = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
        val sheet = rule.onNodeWithTag("carousel.sheet", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals("$name cards' top in the card", expectedTopInSheet, cards.minOf { it.top } - sheet.top, 1f)
        assertEquals("$name nothing under the cards", sheet.bottom, cards.maxOf { it.bottom }, 1f)
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/sheet-shots").mkdirs()
        File("build/sheet-shots/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `at peek the cards sit in the card with no strip under them`() =
        probe(CarouselDetent.SHORT, "carousel.card.HERO", "peek", PEEK_TOP)

    @Test
    fun `at half the cards sit in the card with no strip under them`() =
        probe(CarouselDetent.HALF, "carousel.grid.card", "half", HALF_TOP)

    @Test
    fun `the brush sheet shows no picker and nothing pushes the cards up`() {
        probe(CarouselDetent.SHORT, "carousel.card.HERO", "peek", PEEK_TOP)
        rule.onNodeWithTag("carousel.tabs").assertDoesNotExist()
        rule.onNodeWithTag("carousel.wheel").assertDoesNotExist()
        rule.onNodeWithTag("carousel.quick.favorites").assertDoesNotExist()
        rule.onNodeWithTag("carousel.quick.previous").assertDoesNotExist()
    }

    private companion object {
        /** Where the cards start inside the card (px at 420dpi), pinned for the 411dp x 914dp fixture. */
        const val PEEK_TOP = 232f
        const val HALF_TOP = 147f
    }
}

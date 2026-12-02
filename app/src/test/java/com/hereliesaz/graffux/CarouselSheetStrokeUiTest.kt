@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes
import com.hereliesaz.graffitixr.common.model.CarouselItemSettings
import com.hereliesaz.graffitixr.common.model.SelectionShape
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm
import com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Assert.assertFalse
import androidx.compose.ui.test.onAllNodesWithTag

/**
 * The carousel sheet as composed: it drops out of the way the moment a stroke starts and comes back
 * [DRAWING_UI_RETURN_DELAY_MS] after it ends (unless the user had shut it), and a hero slider edits only its own item.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class CarouselSheetStrokeUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val selectedName = BuiltInBrushes.presets[2].name
    private val heroKey = "builtin.$selectedName"
    private val otherKey = "builtin.${BuiltInBrushes.presets[1].name}"

    private var stroke by mutableStateOf(false)
    private var userOpen by mutableStateOf(true)
    private val expansion = HeroExpansion()
    private val stored = mutableStateMapOf(
        heroKey to CarouselItemSettings(size = 20f),
        otherKey to CarouselItemSettings(size = 150f, flow = 0.3f),
    )

    private val inputs = CarouselInputs(
        activeTool = Tool.BRUSH,
        activeBrushName = selectedName,
        builtInBrushes = BuiltInBrushes.presets,
        customBrushes = emptyList(),
        extensionBrushes = emptyList(),
        stabilizerLevel = 0,
        stabilizerAlgorithm = StabilizerAlgorithm.STREAMLINE,
        smudgeMode = ColorSmudgeEngine.Mode.DULLING,
        selectionShape = SelectionShape.ELLIPSE,
    )

    private fun compose() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(Color(0xFF8A8A8A)), contentAlignment = Alignment.BottomCenter) {
                    val hidden by rememberDrawingUiHidden { stroke }
                    SheetDropDown(
                        open = userOpen,
                        onOpenChange = { userOpen = it },
                        hiddenForDrawing = { hidden },
                    ) {
                        BottomCarousel(
                            ui = CarouselUi(CarouselCategory.BRUSHES, sheetOpen = userOpen),
                            onUiChange = {},
                            content = CarouselContent(
                                entries = carouselEntries(CarouselCategory.BRUSHES, inputs),
                                brushColor = Color.White,
                                secondaryColor = Color.Red,
                                extensionPreviews = emptyMap(),
                                heroState = HeroAdjustmentState(
                                    brushSize = 50f, brushFlow = 1f, brushOpacity = 1f, brushFeathering = 0f,
                                    smudgeRate = 0.5f, stabilizerLevel = 0, magicWandTolerance = 32,
                                ),
                                itemSettings = { e -> carouselSettingsKey(e)?.let { carouselItemSettingsFor(it, stored) } },
                                // As MainActivity does for an item: store the adjusted settings under its key.
                                onMore = {},
                                strokeActive = { stroke },
                                onAdjust = { e, setter, v ->
                                    carouselSettingsKey(e)?.let { key ->
                                        carouselItemSettingsFor(key, stored).adjusted(setter, v)?.let { stored[key] = it }
                                    }
                                },
                            ),
                            onEntryClick = {},
                            onToggleFavorite = {},
                            expansion = expansion,
                        )
                    }
                    ExpandedHeroLayer(expansion)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun sheetShown() =
        rule.onAllNodesWithTag("carousel.sheet", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `the sheet is gone the moment a stroke starts and comes back after the hold`() {
        compose()
        assertTrue("open to begin with", sheetShown())

        rule.mainClock.autoAdvance = false
        stroke = true
        // Gone at once, not animated away: the stroke must not wait on it.
        repeat(STROKE_FRAMES) { rule.mainClock.advanceTimeByFrame(); sheetShown() }
        assertFalse("gone within $STROKE_FRAMES frames", sheetShown())
        assertTrue("the user's choice is untouched", userOpen)

        stroke = false
        // Still gone during the hold.
        val holdEnd = rule.mainClock.currentTime + DRAWING_UI_RETURN_DELAY_MS - 100
        while (rule.mainClock.currentTime < holdEnd) { rule.mainClock.advanceTimeByFrame(); sheetShown() }
        assertFalse("still gone during the hold", sheetShown())
        // Past the hold, with a frame of slack.
        val end = rule.mainClock.currentTime + 100 + 50L
        while (rule.mainClock.currentTime < end) { rule.mainClock.advanceTimeByFrame(); sheetShown() }
        assertTrue("back where it was", sheetShown())
        rule.mainClock.autoAdvance = true
    }

    private companion object {
        const val STROKE_FRAMES = 3
    }

    @Test
    fun `a sheet the user shut stays shut after a stroke`() {
        compose()
        userOpen = false
        rule.waitForIdle()
        assertFalse(sheetShown())

        stroke = true
        rule.waitForIdle()
        stroke = false
        rule.waitForIdle()
        assertFalse(sheetShown())
    }

    @Test
    fun `a hero slider changes only its own item's settings`() {
        compose()
        val before = stored.getValue(otherKey)
        // Brush cards have no More: a swipe up on the hero grows it in place.
        rule.onNodeWithTag("carousel.card.HERO", useUnmergedTree = true).performTouchInput {
            swipeUp(startY = bottom - 10f, endY = top - 200f, durationMillis = 150)
        }
        rule.waitForIdle()
        rule.onNodeWithTag("carousel.expanded.slider.size", useUnmergedTree = true).performTouchInput {
            swipe(Offset(width * 0.1f, centerY), Offset(width * 0.9f, centerY), durationMillis = 600)
        }
        rule.waitForIdle()
        assertTrue("hero size rose from 20, was ${stored.getValue(heroKey).size}", stored.getValue(heroKey).size > 100f)
        assertEquals("the other brush is untouched", before, stored.getValue(otherKey))
    }
}

@file:Suppress("MaxLineLength", "MagicNumber")

package com.hereliesaz.graffux

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.photo.PhotoAdjustment
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.photo.PhotoSliders
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import androidx.compose.ui.test.performScrollTo
import com.hereliesaz.graffitixr.design.components.DropRect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The photo sheet as MainActivity composes it (rails, logo, sheet), in the approved mockup's photo
 * boards (390 x 844): Adjust · enter (tab list), Light tab, and a slider mid-drag. Checks the flows
 * (a drag is one gesture, double-tap resets, hold compares, a tab opens its controls) and where
 * things sit. Set PHOTO_SCREENSHOTS to a directory to save each render; with the mockup's
 * background renders (bg-<Board>.png) in PHOTO_BACKGROUNDS the shots sit on the same photo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi", application = Application::class)
class PhotoSheetUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var adjustment by mutableStateOf<PhotoAdjustment?>(null)
    private val actions = object : PhotoActions {
        override fun gestureStart(tool: PhotoTool) {
            calls += "start:$tool"
            if (adjustment == null) adjustment = PhotoAdjustment(tool)
        }
        override fun slider(tool: PhotoTool, slider: PhotoSlider, value: Float) {
            calls += "slider:${slider.id}"
            adjustment = (adjustment ?: PhotoAdjustment(tool)).with(slider, value)
        }
        override fun gestureEnd() { calls += "end" }
        override fun resetSlider(tool: PhotoTool, slider: PhotoSlider) {
            calls += "reset:${slider.id}"
            adjustment = adjustment?.with(slider, slider.default)
        }
        override fun reset(tool: PhotoTool) { calls += "resetAll:$tool" }
        override fun compare(comparing: Boolean) { calls += "compare:$comparing" }
        override fun update(tool: PhotoTool, change: (PhotoAdjustment) -> PhotoAdjustment) {
            calls += "update:$tool"
            adjustment = change(adjustment ?: PhotoAdjustment(tool))
        }
        override fun eyedropper(armed: Boolean) { calls += "eyedropper:$armed" }
    }
    private val railActions = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) = Unit
        override fun onColorClicked() = Unit
        override fun resetViewport() = Unit
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }

    private fun solid(argb: Int): Bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(argb) }

    private val drag = PhotoDrag()
    private val sheet = PhotoSheetState()
    private var tab by mutableStateOf<PhotoTab?>(null)

    /** The mockup's layers: the photo, the pink tag, and (once a slider moved) the Light layer. */
    private fun layers(): List<Layer> = listOfNotNull(
        Layer(id = "photo", name = "Photo", bitmap = solid(0xFF3C3C40.toInt())),
        Layer(id = "tag", name = "Tag", bitmap = solid(0xFFFF3EA5.toInt())),
        adjustment?.let { Layer(id = "light", name = it.tool.label, adjustment = it) },
    )

    private fun compose(board: String) {
        val bg = System.getenv("PHOTO_BACKGROUNDS")?.let { File(it, "bg-$board.png") }?.takeIf { it.isFile }
            ?.let { BitmapFactory.decodeFile(it.absolutePath) }
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                // The rails report themselves as the app's do, so the drop-down is placed clear of them.
                CompositionLocalProvider(LocalChromeObstacles provides remember { ChromeObstacles() }) {
                Box(Modifier.fillMaxSize().background(Color(0xFF0E0E0F))) {
                    if (bg != null) {
                        Image(bg.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    }
                    PhotoMenuStack(
                        tab = tab, onSelectTab = { tab = it }, adjustment = adjustment, actions = actions, drag = drag,
                        state = sheet, anchor = DropRect(40f, 40f, 140f, 140f),
                    )
                    if (!drag.active) {
                        val state = EditorUiState(
                            undoCount = 1, layers = layers(), activeLayerId = if (adjustment != null) "light" else "photo",
                            brushSize = 24f, activeColor = Color(0xFFFF3EA5),
                        )
                        ToolRail(
                            vm = railActions,
                            uiState = state,
                            lit = emptySet(),
                            secondary = emptySet(),
                            callbacks = ToolRailCallbacks({}, {}, {}),
                            modifier = Modifier.align(Alignment.TopStart).padding(start = RailSideInset, top = RailTopInset),
                        )
                        LayersRail(
                            layers = state.layers,
                            activeLayerId = state.activeLayerId,
                            secondary = emptySet(),
                            expansion = emptyMap(),
                            callbacks = LayersRailCallbacks({}, {}, { _, _ -> }, { _, _ -> }, {}),
                            historyActions = railActions, undoCount = state.undoCount, redoCount = state.redoCount,
                            modifier = Modifier.align(Alignment.TopEnd).padding(end = RailSideInset, top = LayersRailTopInset),
                        )
                        LogoMenu(open = false, onOpenChange = {}, rows = buildMenu { listItem("Settings") {} }, modifier = Modifier.align(Alignment.TopEnd))
                    }
                }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun save(name: String) {
        val dir = System.getenv("PHOTO_SCREENSHOTS") ?: return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun dp(px: Float) = Math.round(px / rule.density.density)

    private fun scrollToSet(key: String) {
        rule.onNodeWithTag("tool.swipeLibrary.sets").performScrollToNode(androidx.compose.ui.test.hasTestTag("carousel.set.$key"))
    }

    @Test
    fun `entry rests at the photo tab list and a tab opens its sliders`() {
        compose("PhotoEntry")
        save("app-PhotoEntry")
        // The set column is the menu's own, with the photo sets at its end.
        scrollToSet(PhotoTab.LIGHT.key)
        rule.onNodeWithTag("carousel.set.${PhotoTab.LIGHT.key}").assertExists()
        // The set table's cell for the tab carries the click (its label is a child text with no action of its own).
        scrollToSet(PhotoTab.COLOR.key)
        rule.onNodeWithTag("carousel.set.${PhotoTab.COLOR.key}")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithTag("photo.title").assertTextEquals("Colour")
        rule.onNodeWithTag("photo.slider.temperature").assertExists()
        rule.onNodeWithTag("photo.value.temperature").assertTextEquals("6500 K")
    }

    @Test
    fun `the Light controls sit below the set table and history below layers`() {
        tab = PhotoTab.LIGHT
        adjustment = PhotoAdjustment(PhotoTool.LIGHT)
            .with(PhotoSliders.EXPOSURE, 0.35f).with(PhotoSliders.CONTRAST, 12f).with(PhotoSliders.HIGHLIGHTS, -38f)
            .with(PhotoSliders.SHADOWS, 41f).with(PhotoSliders.WHITES, 8f).with(PhotoSliders.BLACKS, -14f)
        compose("PhotoLight")
        save("app-PhotoLight")
        rule.onNodeWithTag("photo.value.exposure").assertTextEquals("+0.35")
        rule.onNodeWithTag("photo.value.highlights").assertTextEquals("−38")
        // Rows: 48 tall in a pane that fits label, track and value in a line; 72 (the label's 24 over the 48 track) in the
        // menu's narrow card between the rails. The first one 48 below the panel's top (header 48 + 4; 80 + 4 stacked).
        val panel = rule.onNodeWithTag("photo.panel.photo.light").fetchSemanticsNode().boundsInRoot
        val exposure = rule.onNodeWithTag("photo.slider.exposure").fetchSemanticsNode().boundsInRoot
        val stacked = dp(exposure.width) < PhotoSheetStyle.StackedRow.value
        assertEquals(if (stacked) 72 else 48, dp(exposure.height))
        // The header's buttons go under its title in a pane that is too narrow for them beside it: 80 tall, not 48.
        val headerStacked = dp(panel.width) < PhotoSheetStyle.StackedHeader.value
        assertEquals(if (headerStacked) 84 else 52, dp(exposure.top - panel.top))
        // The set column is beside the Light controls, on their left: the controls are the right pane.
        val table = rule.onNodeWithTag("tool.swipeLibrary.sets").fetchSemanticsNode().boundsInRoot
        assertTrue("set column ends before the Light controls", table.right <= panel.left)
        // Undo and Redo have their own pill directly below the Layers rail.
        val layers = rule.onNodeWithTag("rail.layers").fetchSemanticsNode().boundsInRoot
        val history = rule.onNodeWithTag("rail.history").fetchSemanticsNode().boundsInRoot
        assertTrue("history sits below layers", history.top >= layers.bottom)
    }

    @Test
    fun `a drag is one gesture, hides the rest and shows its live value`() {
        tab = PhotoTab.LIGHT
        compose("PhotoDrag")
        val row = rule.onNodeWithTag("photo.slider.exposure")
        row.performTouchInput {
            down(androidx.compose.ui.geometry.Offset(width * 0.6f, centerY))
            moveBy(androidx.compose.ui.geometry.Offset(40f, 0f))
            moveBy(androidx.compose.ui.geometry.Offset(40f, 0f))
        }
        rule.waitForIdle()
        assertTrue(drag.active)
        rule.onNodeWithTag("rail.tools").assertDoesNotExist()
        save("app-PhotoDrag")
        row.performTouchInput { up() }
        rule.waitForIdle()
        assertEquals("start:LIGHT", calls.first())
        assertEquals("end", calls.last())
        assertTrue(calls.drop(1).dropLast(1).all { it == "slider:exposure" })
        assertTrue((adjustment?.value(PhotoSliders.EXPOSURE) ?: 0f) > 0f)
        rule.onNodeWithTag("rail.tools").assertExists()
    }

    @Test
    fun `double-tap resets a slider and holding compare compares`() {
        tab = PhotoTab.LIGHT
        adjustment = PhotoAdjustment(PhotoTool.LIGHT).with(PhotoSliders.CONTRAST, 30f)
        compose("PhotoLight")
        rule.onNodeWithTag("photo.slider.contrast").performTouchInput {
            // On the track: in the narrower drop-down the row's centre can fall on the label.
            val onTrack = androidx.compose.ui.geometry.Offset(width * 0.6f, centerY)
            click(onTrack)
            advanceEventTime(100)
            click(onTrack)
        }
        rule.waitForIdle()
        assertTrue(calls.contains("reset:contrast"))
        rule.onNodeWithTag("photo.compare").performTouchInput { down(center) }
        rule.waitForIdle()
        assertEquals("compare:true", calls.last())
        rule.onNodeWithTag("photo.compare").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals("compare:false", calls.last())
        rule.onNodeWithTag("photo.reset").performClick()
        assertEquals("resetAll:LIGHT", calls.last())
    }

    private fun adjusted(tool: PhotoTool, vararg values: Pair<com.hereliesaz.graffitixr.common.photo.PhotoSlider, Float>) =
        values.fold(PhotoAdjustment(tool)) { a, (sl, v) -> a.with(sl, v) }

    @Test
    fun `HSL shows the picked range's three sliders under eight swatches`() {
        tab = PhotoTab.HSL
        sheet.hslRange = com.hereliesaz.graffitixr.common.photo.HueRange.ORANGE
        val orange = com.hereliesaz.graffitixr.common.photo.HueRange.ORANGE
        adjustment = adjusted(
            PhotoTool.HSL, PhotoSliders.hsl(orange, 0) to 6f, PhotoSliders.hsl(orange, 1) to 24f, PhotoSliders.hsl(orange, 2) to -12f,
        )
        compose("PhotoHSL")
        save("app-PhotoHSL")
        rule.onNodeWithTag("photo.title").assertTextEquals("HSL \u00b7 Orange")
        rule.onNodeWithTag("photo.value.hsl.orange.saturation").assertTextEquals("+24")
        rule.onNodeWithTag("photo.hsl.blue").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("photo.title").assertTextEquals("HSL \u00b7 Blue")
        rule.onNodeWithTag("photo.value.hsl.blue.hue").assertTextEquals("0")
        rule.onNodeWithTag("photo.eyedropper").performClick()
        assertEquals("eyedropper:true", calls.last())
        assertTrue(sheet.eyedropperArmed)
    }

    @Test
    fun `Curves edits the channel's curve and Levels sits underneath`() {
        tab = PhotoTab.CURVES
        sheet.histogram = FloatArray(64) { i -> (kotlin.math.sin(i / 63f * 3.14159f * 2.2f) * 0.4f + 0.5f).coerceIn(0f, 1f) * (1f - kotlin.math.abs(i - 32) / 40f) }
        adjustment = PhotoAdjustment(
            PhotoTool.CURVES,
            curves = mapOf(
                com.hereliesaz.graffitixr.common.photo.CurveChannel.RGB to listOf(
                    com.hereliesaz.graffitixr.common.photo.CurvePoint(0f, 0f),
                    com.hereliesaz.graffitixr.common.photo.CurvePoint(88f / 350f, 1f - 108f / 140f),
                    com.hereliesaz.graffitixr.common.photo.CurvePoint(262f / 350f, 1f - 28f / 140f),
                    com.hereliesaz.graffitixr.common.photo.CurvePoint(1f, 1f),
                ),
            ),
        ).with(PhotoSliders.LEVELS_BLACK, 12f).with(PhotoSliders.LEVELS_MID, 1.1f).with(PhotoSliders.LEVELS_WHITE, 241f)
        compose("PhotoCurves")
        save("app-PhotoCurves")
        rule.onNodeWithTag("photo.levels.value").assertTextEquals("12 \u00b7 1.10 \u00b7 241")
        // The pane scrolls inside the card: bring the whole graph into view before measuring it.
        rule.onNodeWithTag("photo.curve").performScrollTo()
        val graph = rule.onNodeWithTag("photo.curve").fetchSemanticsNode().boundsInRoot
        // The graph takes the column's width less its 20dp padding each side, whatever width the drop-down got.
        val column = rule.onNodeWithTag("photo.panel.photo.curves").fetchSemanticsNode().boundsInRoot
        assertEquals(dp(column.width) - 40, dp(graph.width))
        // The body is 408dp tall; in the narrow pane the channel chips wrap onto more rows and the graph gives up
        // the difference (never more than its 140dp, never under 100dp).
        val graphHeight = dp(rule.onNodeWithTag("photo.curve").fetchSemanticsNode().size.height.toFloat())
        assertTrue("graph height $graphHeight", graphHeight in 100..140)
        // A tap on the line (at x = 0.5 the curve is about where y is) adds a point.
        val before = adjustment!!.curves.getValue(com.hereliesaz.graffitixr.common.photo.CurveChannel.RGB).size
        val lut = com.hereliesaz.graffitixr.common.photo.CurveLut.build(adjustment!!.curves.getValue(com.hereliesaz.graffitixr.common.photo.CurveChannel.RGB))
        rule.onNodeWithTag("photo.curve").performTouchInput {
            val x = left + width * 0.5f
            val y = top + height * (1f - lut[128])
            down(androidx.compose.ui.geometry.Offset(x, y))
            up()
        }
        rule.waitForIdle()
        assertEquals(before + 1, adjustment!!.curves.getValue(com.hereliesaz.graffitixr.common.photo.CurveChannel.RGB).size)
        assertTrue(calls.contains("start:CURVES") && calls.last() == "end")
        // Another channel starts straight.
        rule.onNodeWithTag("photo.channel.red").performClick()
        rule.waitForIdle()
        assertEquals(com.hereliesaz.graffitixr.common.photo.CurveChannel.RED, sheet.curveChannel)
        rule.onNodeWithTag("photo.levels.white").performScrollTo()
        // Dragging the white point left lowers it.
        rule.onNodeWithTag("photo.levels.white").performTouchInput {
            down(center); moveBy(androidx.compose.ui.geometry.Offset(-60f, 0f)); up()
        }
        rule.waitForIdle()
        assertTrue(adjustment!!.value(PhotoSliders.LEVELS_WHITE) < 241f)
    }

    @Test
    fun `Detail and Effects are slider lists, the unipolar ones from zero`() {
        tab = PhotoTab.DETAIL
        adjustment = adjusted(
            PhotoTool.DETAIL, PhotoSliders.CLARITY to 18f, PhotoSliders.TEXTURE to 10f, PhotoSliders.DEHAZE to 22f,
            PhotoSliders.NOISE_REDUCTION to 30f, PhotoSliders.SHARPEN to 25f,
        )
        compose("PhotoDetail")
        save("app-PhotoDetail")
        rule.onNodeWithTag("photo.value.noise").assertTextEquals("30")
        rule.onNodeWithTag("photo.value.clarity").assertTextEquals("+18")
        tab = PhotoTab.EFFECTS
        rule.waitForIdle()
        rule.onNodeWithTag("photo.value.vignette.mid").assertTextEquals("50")
        rule.onNodeWithTag("photo.value.grain").assertTextEquals("0")
    }

    @Test
    fun `Effects lists the outline and sketch sliders after grain`() {
        tab = PhotoTab.EFFECTS
        adjustment = adjusted(
            PhotoTool.EFFECTS, PhotoSliders.OUTLINE to 80f, PhotoSliders.OUTLINE_PAPER to 60f, PhotoSliders.SKETCH to 40f,
        )
        compose("PhotoEffects")
        save("app-PhotoEffectsOutline")
        rule.onNodeWithTag("photo.value.outline").performScrollTo().assertTextEquals("80")
        rule.onNodeWithTag("photo.value.outline.threshold").performScrollTo().assertTextEquals("20")
        rule.onNodeWithTag("photo.value.outline.paper").performScrollTo().assertTextEquals("60")
        rule.onNodeWithTag("photo.value.sketch").performScrollTo().assertTextEquals("40")
        rule.onNodeWithTag("photo.value.sketch.softness").performScrollTo().assertTextEquals("30")
        rule.onNodeWithTag("photo.value.sketch.darkness").performScrollTo().assertTextEquals("20")
        save("app-PhotoEffectsSketch")
    }

    @Test
    fun `the eyedropper picks a range from the photo and drags its saturation`() {
        val picked = com.hereliesaz.graffitixr.common.photo.HueRange.GREEN
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                HslEyedropperOverlay(sheet, actions, hueAt = { picked }, saturationOf = { 10f }, modifier = Modifier.fillMaxSize())
            }
        }
        rule.onNodeWithTag("photo.eyedropper.overlay").performTouchInput {
            down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, -100f)); up()
        }
        rule.waitForIdle()
        assertEquals(picked, sheet.hslRange)
        assertEquals(calls.toString(), "start:HSL", calls.first())
        assertEquals("end", calls.last())
        // 100px up at xhdpi is 50dp: +25 on top of 10.
        assertEquals(calls.toString(), 35f, adjustment!!.value(PhotoSliders.hsl(picked, 1)))
    }

    @Test
    @org.robolectric.annotation.Config(sdk = [34], qualifiers = "w320dp-h800dp-xhdpi", application = android.app.Application::class)
    fun `the longest header title is ellipsized, not clipped, at 320dp and 200 percent font`() {
        val d = androidx.compose.ui.unit.Density(2f, fontScale = 2f)
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides d) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        PhotoHeader(title = "Local \u00b7 mask on Light", tool = null, actions = actions)
                    }
                }
            }
        }
        rule.waitForIdle()
        val title = rule.onNodeWithTag("photo.title", useUnmergedTree = true).fetchSemanticsNode()
        val reset = rule.onNodeWithTag("photo.reset", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("title under Reset", !title.boundsInRoot.overlaps(reset))
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        title.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val layout = layouts.single()
        // Either it fits, or it is cut with an ellipsis (didExceedMaxLines is true for an ellipsized line too).
        val fits = !layout.didOverflowWidth && !layout.didOverflowHeight
        assertTrue("clipped rather than ellipsized", fits || layout.isLineEllipsized(layout.lineCount - 1))
        assertTrue("it must be the ellipsis that shows, in one line", layout.lineCount == 1)
    }
}

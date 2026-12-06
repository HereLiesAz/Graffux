@file:Suppress("MaxLineLength", "LongMethod")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.geometry.Rect
import com.hereliesaz.graffitixr.design.components.screenBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.click
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.photo.DocumentCrop
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalOpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.LocalSurfaceAnchor
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom
import com.hereliesaz.graffitixr.design.components.OpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.SurfaceAnchor
import com.hereliesaz.graffitixr.design.components.trackSurfaceAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The photo overlays (Crop frame, Heal spots, Red-eye circles, Local mask brush, HSL eyedropper) under the root
 * outside-press observer, composed as MainActivity composes them: only while their photo tab is up, each wrapped in
 * [PhotoOverlaySurface] under the menu's registry id. A press on one is a press in the menu, so the menu stays, the
 * overlay stays, and the gesture runs from its start to its end instead of being cut after "start".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class PhotoOverlayClickAwayUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = OpenSurfaceHost()
    private val anchor = SurfaceAnchor()
    private val menuId = Any()
    private var ui by mutableStateOf(CarouselUi(CarouselCategory.PHOTO, true, PhotoTab.CROP.key, false))
    private var crop by mutableStateOf(DocumentCrop())
    private val calls = mutableListOf<String>()
    private val sheet = PhotoSheetState()
    private val retouch = RetouchState()
    private val camera = CanvasCamera(1f, Offset.Zero, 0f)
    private var wrapOverlays = true
    private val obstacles = ChromeObstacles()
    private var topBarPresses = 0

    private val cropActions = object : CropActions {
        override fun gestureStart() { calls += "start" }
        override fun set(crop: DocumentCrop) { calls += "set"; this@PhotoOverlayClickAwayUiTest.crop = crop }
        override fun gestureEnd() { calls += "end" }
        override fun apply(change: (DocumentCrop) -> DocumentCrop) { calls += "apply" }
        override fun autoLevel() = Unit
    }
    private val retouchActions = object : RetouchActions {
        override fun healSpot(x: Float, y: Float, radius: Float, feather: Float, opacity: Float, clone: Boolean) { calls += "heal" }
        override fun healSourceStart() { calls += "srcStart" }
        override fun moveHealSource(index: Int, x: Float, y: Float) = Unit
        override fun healSourceEnd() { calls += "srcEnd" }
        override fun setHealClone(clone: Boolean) = Unit
        override fun redEye(x: Float, y: Float, radius: Float) { calls += "redEye" }
        override fun maskStart(x: Float, y: Float, radius: Float, feather: Float, flow: Float, erase: Boolean) { calls += "maskStart" }
        override fun maskTo(x: Float, y: Float, radius: Float, feather: Float, flow: Float, erase: Boolean) { calls += "maskTo" }
        override fun maskEnd() { calls += "maskEnd" }
        override fun maskFromSelection() = Unit
        override fun maskInvert() = Unit
        override fun maskReset() = Unit
        override fun maskOverlay(on: Boolean) = Unit
    }
    private val photoActions = object : PhotoActions {
        override fun gestureStart(tool: PhotoTool) { calls += "hslStart" }
        override fun slider(tool: PhotoTool, slider: com.hereliesaz.graffitixr.common.photo.PhotoSlider, value: Float) { calls += "hslSlider" }
        override fun gestureEnd() { calls += "hslEnd" }
        override fun resetSlider(tool: PhotoTool, slider: com.hereliesaz.graffitixr.common.photo.PhotoSlider) = Unit
        override fun reset(tool: PhotoTool) = Unit
        override fun compare(comparing: Boolean) = Unit
    }
    private val vm = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) = Unit
        override fun onColorClicked() = Unit
        override fun resetViewport() = Unit
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }

    private val squareBounds = CropBounds(
        rect = { _, _ -> Rect(0f, 0f, 1000f, 1000f) },
        size = { _, _ -> 1000 to 1000 },
    )

    @Composable
    private fun Wrapped(content: @Composable () -> Unit) {
        if (wrapOverlays) PhotoOverlaySurface(menuId, content) else content()
    }

    private fun show(tab: PhotoTab) {
        ui = CarouselUi(CarouselCategory.PHOTO, true, tab.key, false)
        sheet.eyedropperArmed = tab == PhotoTab.HSL
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(
                    LocalChromeObstacles provides obstacles,
                    LocalTopChromeBottom provides rememberTopChromeBottom(),
                    LocalOpenSurfaceHost provides host,
                    LocalSurfaceAnchor provides anchor,
                ) {
                    // The observer is on the root, as in MainActivity; the overlay is composed only while its tab shows.
                    Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                        val shown = ui.photoTabShown
                        if (shown == PhotoTab.CROP) Wrapped {
                            CropOverlay(crop, squareBounds, zoom = 1f, offset = Offset.Zero, rotation = 0f, actions = cropActions)
                        }
                        val ctx = RetouchContext(retouch, retouchActions, null)
                        when (shown) {
                            PhotoTab.HEAL -> Wrapped { HealOverlay(emptyList(), camera, ctx) }
                            PhotoTab.RED_EYE -> Wrapped { RedEyeOverlay(emptyList(), camera, ctx) }
                            PhotoTab.LOCAL -> Wrapped { LocalMaskOverlay(null, camera, ctx) }
                            else -> Unit
                        }
                        if (sheet.eyedropperArmed && shown == PhotoTab.HSL) Wrapped {
                            HslEyedropperOverlay(sheet, photoActions, hueAt = { null }, saturationOf = { 0f }, modifier = Modifier.fillMaxSize())
                        }
                        // The top bar, a chrome obstacle as in the app, drawn over the overlays like the app's rails.
                        Box(
                            Modifier.align(androidx.compose.ui.Alignment.TopStart).fillMaxWidth().height(56.dp).testTag("topbar")
                                .onGloballyPositioned { obstacles.update("topbar", it.screenBounds()) }
                                .clickable { topBarPresses++ },
                        )
                        UnifiedMenuStack(
                            ui, { ui = it }, EditorUiState(), RailLayout(emptyList()), vm, ToolRailCallbacks({}, {}, {}),
                            remember { SideRailAnchors() }, surfaceId = menuId,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** A gesture on [overlay] well away from the menu card: down, two moves, up. */
    private fun gesture(overlay: String, at: (androidx.compose.ui.test.TouchInjectionScope) -> Offset) {
        val card = rule.onNodeWithTag("carousel.sheet").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag(overlay).performTouchInput {
            val p = at(this)
            assertFalse("the press is outside the menu card", card.contains(p))
            down(p); moveBy(Offset(30f, 20f)); moveBy(Offset(30f, 20f)); up()
        }
        rule.waitForIdle()
    }

    private fun lowerRight(scope: androidx.compose.ui.test.TouchInjectionScope) =
        Offset(scope.width * 0.8f, scope.height * 0.85f)

    private fun survives(tab: PhotoTab, overlay: String) {
        assertTrue("the menu is up on ${tab.name}", ui.sheetOpen)
        assertTrue("$overlay is composed", exists(overlay))
        assertTrue("the menu and its overlay are registered: ${host.size}", host.size >= 2)
    }

    @Test
    fun `a press on the top bar with an overlay up closes the menu and reaches the bar, while a press on the overlay does not`() {
        show(PhotoTab.CROP)
        gesture("photo.crop.overlay", ::lowerRight)
        assertTrue("a press on the overlay keeps the menu", ui.sheetOpen)
        assertEquals(0, topBarPresses)
        rule.onNodeWithTag("topbar").performTouchInput { click(center) }
        rule.waitForIdle()
        assertFalse("a press on the top bar shuts the menu", ui.sheetOpen)
        assertEquals("and reaches the bar", 1, topBarPresses)
    }

    @Test
    fun `a crop gesture that starts on the frame completes and the overlay and the menu stay`() {
        show(PhotoTab.CROP)
        survives(PhotoTab.CROP, "photo.crop.overlay")
        gesture("photo.crop.overlay", ::lowerRight)
        // The history step starts with the first change to the frame (a press that moves nothing pushes none).
        assertTrue("start comes first when there was one: $calls", "start" !in calls || calls.first() == "start")
        assertEquals("end", calls.last())
        assertTrue("the menu stays", ui.sheetOpen)
        assertTrue("the overlay stays", exists("photo.crop.overlay"))
    }

    @Test
    fun `a heal drag completes, and the overlay and the menu stay`() {
        show(PhotoTab.HEAL)
        gesture("photo.heal.overlay", ::lowerRight)
        assertTrue("the spot was made: $calls", "heal" in calls)
        assertTrue(ui.sheetOpen)
        assertTrue(exists("photo.heal.overlay"))
    }

    @Test
    fun `a red-eye press registers its circle, and the overlay and the menu stay`() {
        show(PhotoTab.RED_EYE)
        gesture("photo.redeye.overlay", ::lowerRight)
        assertTrue("the circle was made: $calls", "redEye" in calls)
        assertTrue(ui.sheetOpen)
        assertTrue(exists("photo.redeye.overlay"))
    }

    @Test
    fun `a local mask stroke runs from its start to its end, and the overlay and the menu stay`() {
        show(PhotoTab.LOCAL)
        gesture("photo.mask.canvas", ::lowerRight)
        assertEquals("maskStart", calls.first())
        assertTrue("it painted: $calls", "maskTo" in calls)
        assertEquals("maskEnd", calls.last())
        assertTrue(ui.sheetOpen)
        assertTrue(exists("photo.mask.canvas"))
    }

    @Test
    fun `an eyedropper drag runs from its start to its end, and the overlay and the menu stay`() {
        show(PhotoTab.HSL)
        gesture("photo.eyedropper.overlay", ::lowerRight)
        assertEquals("hslStart", calls.first())
        assertTrue("it dragged: $calls", "hslSlider" in calls)
        assertEquals("hslEnd", calls.last())
        assertTrue(ui.sheetOpen)
        assertTrue(exists("photo.eyedropper.overlay"))
    }

    // ---- Negative: the surface is what keeps the menu, so without it the old defect is back --------------------------

    @Test
    fun `an overlay that is not registered under the menu loses its menu and its gesture on the first press`() {
        wrapOverlays = false
        show(PhotoTab.CROP)
        gesture("photo.crop.overlay", ::lowerRight)
        assertFalse("the menu was shut by the press", ui.sheetOpen)
        assertFalse("which took the overlay with it", exists("photo.crop.overlay"))
    }

    @Test
    fun `a press outside the menu and with no overlay up still shuts the menu`() {
        show(PhotoTab.LIGHT)
        val p = Offset(rule.onRoot().fetchSemanticsNode().boundsInRoot.width * 0.8f, rule.onRoot().fetchSemanticsNode().boundsInRoot.height * 0.9f)
        rule.onRoot().performTouchInput { down(p); up() }
        rule.waitForIdle()
        assertFalse(ui.sheetOpen)
    }
}

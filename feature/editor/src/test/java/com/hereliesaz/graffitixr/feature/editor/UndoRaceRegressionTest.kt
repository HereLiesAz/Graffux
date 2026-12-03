package com.hereliesaz.graffitixr.feature.editor

import android.graphics.Color
import androidx.compose.ui.unit.IntSize
import com.hereliesaz.graffitixr.common.DispatcherProvider
import com.hereliesaz.graffitixr.common.azphalt.AzphaltBrush
import com.hereliesaz.graffitixr.common.azphalt.BrushSample
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.data.azphalt.ExtensionRepository
import com.hereliesaz.graffitixr.data.brush.CustomBrushRepository
import com.hereliesaz.graffitixr.data.figma.FigmaRepository
import com.hereliesaz.graffitixr.domain.repository.ProjectRepository
import com.hereliesaz.graffitixr.domain.repository.SettingsRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.runner.RunWith

/**
 * A glee audit found that a stroke's async commit coroutine (`commitStampStroke`)
 * was never registered in `rebuildJobs` -- the map
 * `rebuildLayerBitmap`/`applyTileDeltaFastPath` use to cancel each other's stale publishes. So a
 * fast Undo landing right after a stroke commit could race that commit's own in-flight publish:
 * if the commit coroutine happened to take longer than undo's own rebuild, its never-cancelled
 * publish could land after undo's and silently resurrect the just-undone stroke's pixels.
 *
 * The undo tests check the mechanism -- that the commit's job is (a) registered in `rebuildJobs`
 * and (b) cancelled by an immediately following undo -- because under `StandardTestDispatcher`
 * undo's rebuild always publishes last by enqueue order, fix or no fix. They also check what the
 * layer finally shows. The back-to-back test needs no such caveat: losing the first commit is
 * visible in the pixels.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class UndoRaceRegressionTest {

    @Suppress("EXPERIMENTAL_API_USAGE")
    private val dispatcher = StandardTestDispatcher()
    private lateinit var vm: EditorViewModel
    private val canvasSize = IntSize(48, 48)
    private val brush = AzphaltBrush(name = "Solid", hardness = 1f, opacity = 1f)
    private val exportManager = mockk<com.hereliesaz.graffitixr.feature.editor.export.ExportManager>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        RenderTestBase.stubNativeLibs()

        val settings = mockk<SettingsRepository>(relaxed = true) {
            every { backgroundColor } returns MutableStateFlow(0)
            every { inputSampleRateHz } returns MutableStateFlow(0)
            every { canvasRenderScale } returns MutableStateFlow(1f)
            every { isRightHanded } returns MutableStateFlow(true)
            every { isImperialUnits } returns MutableStateFlow(false)
            every { gestureMapping } returns MutableStateFlow(emptyMap())
            every { savedPalette } returns MutableStateFlow(emptyList())
        }
        val projects = mockk<ProjectRepository>(relaxed = true) {
            every { currentProject } returns MutableStateFlow(null)
            every { this@mockk.projects } returns MutableStateFlow(emptyList())
        }
        val extensions = mockk<ExtensionRepository>(relaxed = true) {
            every { installed } returns MutableStateFlow(emptyList())
        }
        val brushes = mockk<CustomBrushRepository>(relaxed = true) {
            every { this@mockk.brushes } returns MutableStateFlow(emptyList())
            every { load("solid") } returns brush
        }
        val figma = mockk<FigmaRepository>(relaxed = true) {
            every { isAuthenticated } returns MutableStateFlow(false)
        }
        val dispatchers = object : DispatcherProvider {
            override val main = dispatcher
            override val io = dispatcher
            override val default = dispatcher
            override val unconfined = dispatcher
        }

        vm = EditorViewModel(
            projectRepository = projects,
            settingsRepository = settings,
            projectManager = mockk(relaxed = true),
            exportManager = exportManager,
            context = org.robolectric.RuntimeEnvironment.getApplication(),
            liquifyEngine = mockk(relaxed = true),
            dispatchers = dispatchers,
            opEmitter = mockk(relaxed = true),
            extensionRepository = extensions,
            repositoryApiClient = mockk(relaxed = true),
            customBrushRepository = brushes,
            figmaRepository = figma,
            projectFileScanner = mockk(relaxed = true),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun `undo called immediately after a stroke commit cancels that commit's still-pending rebuild job`() = runTest(dispatcher) {
        val original = RenderTestBase.filled(canvasSize.width, canvasSize.height, Color.TRANSPARENT)
        val layer = Layer(id = "L", name = "Layer", bitmap = original)
        vm.dispatchForTest(EditorIntent.SetLayers(listOf(layer)))
        vm.putLayerBaseForTest("L", original)
        vm.onLayerActivated("L")
        vm.dispatchForTest(EditorIntent.SetCanvasSize(canvasSize))
        vm.selectCustomBrush("solid")
        vm.setActiveTool(Tool.BRUSH)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onStrokeStart(BrushSample(12f, 12f, uptimeMillis = 0L), canvasSize)
        vm.onStrokePoint(BrushSample(18f, 12f, uptimeMillis = 16L))
        vm.onStrokeEnd()

        // StandardTestDispatcher only enqueues -- nothing has run yet, so this is exactly the
        // commit coroutine the fix is supposed to have registered before it ever got a chance to
        // execute.
        val commitJob = vm.rebuildJobForTest("L")
        assertNotNull(
            "the stroke commit's coroutine must be tracked in rebuildJobs so a following undo can cancel it",
            commitJob,
        )
        assertFalse("the commit job must not already be cancelled before undo runs", commitJob!!.isCancelled)

        // Neither the commit's own coroutine nor undo's rebuild has run yet. Calling onUndoClicked
        // here, before advancing, is exactly the race: undo should synchronously cancel whatever
        // commit job is currently registered for this layer, before that job ever gets to run.
        vm.onUndoClicked()

        assertTrue(
            "onUndoClicked must cancel the still-in-flight commit job so its late publish can't " +
                "resurrect the undone stroke",
            commitJob.isCancelled,
        )

        dispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `undo called immediately after Clear Layer cancels that clear's still-pending publish job`() = runTest(dispatcher) {
        val original = RenderTestBase.filled(canvasSize.width, canvasSize.height, Color.RED)
        val layer = Layer(id = "L", name = "Layer", bitmap = original)
        vm.dispatchForTest(EditorIntent.SetLayers(listOf(layer)))
        vm.putLayerBaseForTest("L", original)
        vm.onLayerActivated("L")
        vm.dispatchForTest(EditorIntent.SetCanvasSize(canvasSize))
        dispatcher.scheduler.advanceUntilIdle()

        vm.onClearLayer()

        // Same shape as the stroke-commit case above: onClearLayer's own feathered-clear publish
        // is registered but hasn't run yet under StandardTestDispatcher.
        val clearJob = vm.rebuildJobForTest("L")
        assertNotNull(
            "onClearLayer's publish coroutine must be tracked in rebuildJobs so a following undo can cancel it",
            clearJob,
        )
        assertFalse("the clear job must not already be cancelled before undo runs", clearJob!!.isCancelled)

        vm.onUndoClicked()

        assertTrue(
            "onUndoClicked must cancel the still-in-flight clear job so its late publish can't " +
                "resurrect the undone clear",
            clearJob.isCancelled,
        )

        dispatcher.scheduler.advanceUntilIdle()
        // What the user sees: the layer is red again, not cleared.
        val shown = vm.uiState.value.layers.first { it.id == "L" }.bitmap!!
        assertEquals(Color.RED, shown.getPixel(10, 10))
        assertEquals(0, vm.uiState.value.undoCount)
    }

    @Test
    fun `two commits on a layer back to back both land, in order`() = runTest(dispatcher) {
        // The second commit used to cancel the first (whose publish then never ran) and render from
        // the layer as it was before either: the first stroke vanished from the screen and the
        // saved file while history and the replay list kept it.
        val original = RenderTestBase.filled(canvasSize.width, canvasSize.height, Color.TRANSPARENT)
        val layer = Layer(id = "L", name = "Layer", bitmap = original)
        vm.dispatchForTest(EditorIntent.SetLayers(listOf(layer)))
        vm.putLayerBaseForTest("L", original)
        vm.onLayerActivated("L")
        vm.dispatchForTest(EditorIntent.SetCanvasSize(canvasSize))
        dispatcher.scheduler.advanceUntilIdle()

        vm.setActiveColor(androidx.compose.ui.graphics.Color(1f, 0f, 0f, 0.5f))
        vm.onColorFillSelection()
        vm.setActiveColor(androidx.compose.ui.graphics.Color(0f, 0f, 1f, 0.5f))
        vm.onColorFillSelection()
        dispatcher.scheduler.advanceUntilIdle()

        val pixel = vm.uiState.value.layers.first { it.id == "L" }.bitmap!!.getPixel(10, 10)
        assertTrue("the first (red) fill is missing: ${Integer.toHexString(pixel)}", Color.red(pixel) > 40)
        assertTrue("the second (blue) fill is missing: ${Integer.toHexString(pixel)}", Color.blue(pixel) > 40)
        assertTrue("blue went on last, over red", Color.blue(pixel) > Color.red(pixel))
        assertEquals(2, vm.uiState.value.undoCount)
    }

    @Test
    fun `while time-lapse records, every committed change captures a frame`() = runTest(dispatcher) {
        // Frames used to be captured only by a stroke path nothing called: a recording held the one
        // frame taken at start, however much was painted.
        val original = RenderTestBase.filled(canvasSize.width, canvasSize.height, Color.TRANSPARENT)
        vm.dispatchForTest(EditorIntent.SetLayers(listOf(Layer(id = "L", name = "Layer", bitmap = original))))
        vm.putLayerBaseForTest("L", original)
        vm.onLayerActivated("L")
        vm.dispatchForTest(EditorIntent.SetCanvasSize(canvasSize))
        vm.dispatchForTest(EditorIntent.SetExportRegion(
            com.hereliesaz.graffitixr.common.model.ExportRegion.explicit(canvasSize.width, canvasSize.height),
        ))
        vm.dispatchForTest(EditorIntent.ToggleTimeLapseRecording)
        dispatcher.scheduler.advanceUntilIdle()

        repeat(2) {
            vm.onColorFillSelection()
            dispatcher.scheduler.advanceUntilIdle()
        }

        io.mockk.verify(exactly = 2) {
            exportManager.compositeToDocument(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `a stroke that cannot be painted leaves the undo history as it was`() = runTest(dispatcher) {
        // No GPU in a JVM test, so the stamp stroke's commit fails. It used to stay in history
        // (and the replay list) although the layer never showed it; Undo then "undid" nothing.
        val original = RenderTestBase.filled(canvasSize.width, canvasSize.height, Color.TRANSPARENT)
        val layer = Layer(id = "L", name = "Layer", bitmap = original)
        vm.dispatchForTest(EditorIntent.SetLayers(listOf(layer)))
        vm.putLayerBaseForTest("L", original)
        vm.onLayerActivated("L")
        vm.dispatchForTest(EditorIntent.SetCanvasSize(canvasSize))
        vm.selectCustomBrush("solid")
        vm.setActiveTool(Tool.BRUSH)
        dispatcher.scheduler.advanceUntilIdle()
        val undoBefore = vm.uiState.value.undoCount

        vm.onStrokeStart(BrushSample(12f, 12f, uptimeMillis = 0L), canvasSize)
        val shownBefore = vm.uiState.value.layers.first { it.id == "L" }.bitmap
        vm.onStrokePoint(BrushSample(18f, 12f, uptimeMillis = 16L))
        vm.onStrokeEnd()
        assertEquals(undoBefore + 1, vm.uiState.value.undoCount)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(undoBefore, vm.uiState.value.undoCount)
        assertTrue(vm.uiState.value.layers.first { it.id == "L" }.bitmap === shownBefore)
    }
}

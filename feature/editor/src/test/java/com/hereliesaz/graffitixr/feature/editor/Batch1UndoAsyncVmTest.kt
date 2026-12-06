@file:Suppress("MaxLineLength")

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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import com.hereliesaz.graffitixr.common.model.Op
import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.model.isPlacedIn3D
import com.hereliesaz.graffitixr.common.scene.planePose
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import kotlinx.coroutines.launch
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.scene.ScaleAxis
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.runner.RunWith

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
/**
 * Tier B batch 1: ViewModel paths of the undo/async fixes (invariant 2). Same fixture as [PoseToolTest].
 * Written without the ability to run Gradle here: the assertions only use state the ViewModel already exposes.
 */
class Batch1UndoAsyncVmTest {

    @Suppress("EXPERIMENTAL_API_USAGE")
    private val dispatcher = StandardTestDispatcher()
    private lateinit var vm: EditorViewModel
    private val projectFlow = MutableStateFlow<com.hereliesaz.graffitixr.common.model.GraffitiProject?>(null)
    private val projectRepo = mockk<ProjectRepository>(relaxed = true)
    private val emitter = mockk<com.hereliesaz.graffitixr.common.coop.OpEmitter>(relaxed = true)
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
        val projects = projectRepo.also {
            every { it.currentProject } returns projectFlow
            every { it.projects } returns MutableStateFlow(emptyList())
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
            opEmitter = emitter,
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

    private fun ui() = vm.uiState.value

    private fun load(vararg layers: Layer) {
        val bmp = { RenderTestBase.filled(canvasSize.width, canvasSize.height, Color.RED) }
        val withBitmaps = layers.map { it.copy(bitmap = bmp(), uri = android.net.Uri.parse("file:///${it.id}.png")) }
        vm.dispatchForTest(EditorIntent.SetCanvasSize(canvasSize))
        vm.dispatchForTest(EditorIntent.LoadedProject("p", withBitmaps))
        withBitmaps.forEach { vm.putLayerBaseForTest(it.id, it.bitmap!!) }
        dispatcher.scheduler.advanceUntilIdle()
    }



    private fun layer(id: String, x: Float = 0f) = Layer(id = id, name = id, offset = Offset(x, 0f))

    private fun select(vararg ids: String, tool: Tool = Tool.MOVE) {
        vm.dispatchForTest(EditorIntent.SetLayerSelection(ids.toSet(), ids.last()))
        vm.dispatchForTest(EditorIntent.SetActiveTool(tool))
    }

    @Test
    fun `a cancelled Move drag leaves Redo as it found it`() = runTest(dispatcher) {
        load(layer("a"))
        select("a")
        vm.onMoveGizmoSlide(RotationAxis.X, 10f)
        vm.onRotationGizmoEnd()
        vm.onUndoClicked()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, ui().redoCount)

        vm.onMoveGizmoSlide(RotationAxis.X, 30f)
        assertEquals("redo is set aside while the drag is live", 0, ui().redoCount)
        vm.dispatchForTest(EditorIntent.SetActiveTool(Tool.BRUSH))   // cancels the drag
        assertFalse(vm.gizmoDragLive)
        assertEquals(1, ui().redoCount)
    }

    @Test
    fun `a kept Move drag discards Redo like any edit`() = runTest(dispatcher) {
        load(layer("a"))
        select("a")
        vm.onMoveGizmoSlide(RotationAxis.X, 10f)
        vm.onRotationGizmoEnd()
        vm.onUndoClicked()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, ui().redoCount)

        vm.onMoveGizmoSlide(RotationAxis.X, 30f)
        vm.onRotationGizmoEnd()
        assertEquals(0, ui().redoCount)
    }

    @Test
    fun `resetting a rotation already at zero adds no undo entry and keeps Redo`() = runTest(dispatcher) {
        load(layer("a"), layer("b"))
        vm.dispatchForTest(EditorIntent.SetLayerSelection(setOf("b"), "b"))
        vm.onLayerActivated("b")
        vm.onToggleVisibility("a")                  // something to undo, so Redo can be made non-empty
        vm.onUndoClicked()
        dispatcher.scheduler.advanceUntilIdle()
        val undo = ui().undoCount
        val redo = ui().redoCount
        assertEquals(1, redo)
        assertEquals(0f, vm.rotationSliderValue()!!, 0f)

        vm.onRotationSliderReset()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(undo, ui().undoCount)
        assertEquals(redo, ui().redoCount)
    }

    @Test
    fun `a flatten that fails leaves no undo entry, no spinner and the layers as they were`() = runTest(dispatcher) {
        load(layer("a"), layer("b"))
        assertTrue(ui().projectId != null)
        every { exportManager.compositeLayers(any(), any(), any(), camera = any()) } throws RuntimeException("boom")
        val undo = ui().undoCount

        vm.onFlattenAllLayers()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(undo, ui().undoCount)
        assertFalse(ui().isLoading)
        assertEquals(listOf("a", "b"), ui().layers.map { it.id })
    }

    @Test
    fun `a warp release after the active layer changed never writes into the other layer`() = runTest(dispatcher) {
        load(layer("a"), layer("b"))
        vm.dispatchForTest(EditorIntent.ActivateLayer("a"))
        vm.onSetTransformMode(com.hereliesaz.graffitixr.common.model.TransformMode.DISTORT)
        val bBefore = ui().layers.first { it.id == "b" }.bitmap

        // Bypasses onLayerActivated on purpose: whatever switched the layer, the session stays on "a".
        vm.dispatchForTest(EditorIntent.ActivateLayer("b"))
        vm.onWarpHandleReleased()
        dispatcher.scheduler.advanceUntilIdle()

        assertSame(bBefore, ui().layers.first { it.id == "b" }.bitmap)
    }

    @Test
    fun `switching layers through the layer list settles the open warp session first`() = runTest(dispatcher) {
        load(layer("a"), layer("b"))
        vm.dispatchForTest(EditorIntent.ActivateLayer("a"))
        vm.onSetTransformMode(com.hereliesaz.graffitixr.common.model.TransformMode.DISTORT)
        val bBefore = ui().layers.first { it.id == "b" }.bitmap

        vm.onLayerActivated("b")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(com.hereliesaz.graffitixr.common.model.TransformMode.FREEFORM, ui().transformMode)
        assertEquals("b", ui().activeLayerId)
        assertSame(bBefore, ui().layers.first { it.id == "b" }.bitmap)
    }
}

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
class PoseToolTest {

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

    private fun layerOf(id: String) = ui().layers.first { it.id == id }

    @Test
    fun `the triangle is up only for Move or Transform with an unlocked selection`() = runTest(dispatcher) {
        load(layer("a"), layer("b").copy(isImageLocked = true))
        vm.dispatchForTest(EditorIntent.SetLayerSelection(setOf("a"), "a"))
        assertFalse(vm.rotationGizmoVisible())
        vm.dispatchForTest(EditorIntent.SetActiveTool(Tool.MOVE))
        assertTrue(vm.rotationGizmoVisible())
        vm.dispatchForTest(EditorIntent.SetActiveTool(Tool.TRANSFORM))
        assertTrue(vm.rotationGizmoVisible())
        vm.dispatchForTest(EditorIntent.SetActiveTool(Tool.BRUSH))
        assertFalse(vm.rotationGizmoVisible())
        select("b")
        assertFalse("locked", vm.rotationGizmoVisible())
    }

    @Test
    fun `a Move slide along X moves the selection one to one at the default camera, one undo entry`() =
        runTest(dispatcher) {
            load(layer("a"), layer("b", 50f))
            select("a", "b")
            val undo = ui().undoCount
            vm.onMoveGizmoSlide(RotationAxis.X, 10f)
            vm.onMoveGizmoSlide(RotationAxis.X, 5f)
            assertTrue(vm.gizmoDragLive)
            assertEquals(15f, layerOf("a").offset.x, 0.05f)
            assertEquals(65f, layerOf("b").offset.x, 0.05f)
            assertEquals(15f, ui().poseHud!!.value, 0.05f)
            vm.onRotationGizmoEnd()
            assertFalse(vm.gizmoDragLive)
            assertNull(ui().poseHud)
            assertEquals(undo + 1, ui().undoCount)
            vm.onUndoClicked()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(0f, layerOf("a").offset.x, 0f)
        }

    @Test
    fun `the Z side is disabled edge-on at the default camera and moves nothing`() = runTest(dispatcher) {
        load(layer("a"))
        select("a")
        assertTrue(ui().moveAxisReadings()!![2].edgeOn)
        assertFalse(ui().moveAxisReadings()!![0].edgeOn)
        val undo = ui().undoCount
        vm.onMoveGizmoSlide(RotationAxis.Z, 40f)
        assertFalse(vm.gizmoDragLive)
        assertEquals(0f, layerOf("a").positionZ, 0f)
        assertEquals(undo, ui().undoCount)
    }

    @Test
    fun `Z moves once the view is turned, and a drag that goes edge-on freezes`() = runTest(dispatcher) {
        load(layer("a"))
        select("a")
        vm.setSceneCameraForTest(com.hereliesaz.graffitixr.common.scene.SceneCamera(yaw = 0.8f))
        vm.onMoveGizmoSlide(RotationAxis.Z, 20f)
        val z = layerOf("a").positionZ
        assertTrue(z > 0f)
        vm.setSceneCameraForTest(com.hereliesaz.graffitixr.common.scene.SceneCamera())
        vm.onMoveGizmoSlide(RotationAxis.Z, 20f)
        assertEquals("frozen while edge-on", z, layerOf("a").positionZ, 1e-4f)
        vm.onRotationGizmoEnd()
    }

    @Test
    fun `the world chip changes the frame`() = runTest(dispatcher) {
        load(layer("a").copy(rotationZ = 90f))
        select("a")
        vm.onMoveGizmoSlide(RotationAxis.X, 10f)
        vm.onRotationGizmoEnd()
        assertEquals(10f, layerOf("a").offset.y, 0.05f)
        vm.onSetMoveFrameWorld(true)
        vm.onMoveGizmoSlide(RotationAxis.X, 10f)
        vm.onRotationGizmoEnd()
        assertEquals(10f, layerOf("a").offset.x, 0.05f)
    }

    @Test
    fun `cancel restores the start poses and leaves no undo entry`() = runTest(dispatcher) {
        load(layer("a"))
        select("a")
        val undo = ui().undoCount
        vm.onMoveGizmoSlide(RotationAxis.X, 30f)
        assertEquals(30f, layerOf("a").offset.x, 0.05f)
        vm.dispatchForTest(EditorIntent.SetActiveTool(Tool.BRUSH))
        assertFalse(vm.gizmoDragLive)
        assertEquals(0f, layerOf("a").offset.x, 0f)
        assertEquals(undo, ui().undoCount)
        assertNull(ui().poseHud)
    }

    @Test
    fun `locking or losing the selection ends the drag too`() = runTest(dispatcher) {
        load(layer("a"), layer("b"))
        select("a")
        vm.onMoveGizmoSlide(RotationAxis.X, 30f)
        vm.dispatchForTest(EditorIntent.ToggleImageLock)
        assertFalse(vm.gizmoDragLive)
        assertEquals(0f, layerOf("a").offset.x, 0f)
    }

    @Test
    fun `Transform turns about X, Y and Z and Move ignores a turn`() = runTest(dispatcher) {
        load(layer("a"))
        select("a", tool = Tool.TRANSFORM)
        vm.onRotationGizmoTurn(RotationAxis.Z, 20f)
        vm.onRotationGizmoTurn(RotationAxis.Z, 10f)
        vm.onRotationGizmoEnd()
        assertEquals(30f, layerOf("a").rotationZ, 0.05f)
        vm.onRotationGizmoTurn(RotationAxis.Y, 40f)
        vm.onRotationGizmoEnd()
        assertEquals(40f, layerOf("a").rotationY, 0.05f)
        assertEquals(0f, ui().sceneCamera.yaw, 0f)
        vm.dispatchForTest(EditorIntent.SetActiveTool(Tool.MOVE))
        vm.onRotationGizmoTurn(RotationAxis.X, 40f)
        assertFalse(vm.gizmoDragLive)
    }

    @Test
    fun `scale is per-axis for one layer and shared-pivot or each in place for several`() = runTest(dispatcher) {
        load(layer("a", -100f), layer("b", 100f))
        select("a", tool = Tool.TRANSFORM)
        vm.onTransformScale(2f, ScaleAxis.X)
        vm.onRotationGizmoEnd()
        assertEquals(2f, layerOf("a").scaleX, 1e-4f)
        assertEquals(1f, layerOf("a").scale, 0f)
        select("a", "b", tool = Tool.TRANSFORM)
        vm.onTransformScale(2f)
        vm.onRotationGizmoEnd()
        assertEquals("the arrangement doubles", 400f, layerOf("b").offset.x - layerOf("a").offset.x, 0.1f)
        vm.onSetScaleEachInPlace(true)
        vm.onTransformScale(2f)
        vm.onRotationGizmoEnd()
        assertEquals("offsets stay", 400f, layerOf("b").offset.x - layerOf("a").offset.x, 0.1f)
        assertEquals(4f, layerOf("a").scale, 1e-3f)
    }

    @Test
    fun `nudges and readout sets are one undo entry each`() = runTest(dispatcher) {
        load(layer("a"))
        select("a")
        val undo = ui().undoCount
        vm.onMoveNudge(RotationAxis.X, 2)
        assertEquals(20f, layerOf("a").offset.x, 0.05f)
        assertEquals(undo + 1, ui().undoCount)
        val readout = ui().moveReadout(0)!!
        vm.onMoveReadoutSet(RotationAxis.X, readout + 7f)
        assertEquals(27f, layerOf("a").offset.x, 0.05f)
        assertEquals(undo + 2, ui().undoCount)
        vm.dispatchForTest(EditorIntent.SetActiveTool(Tool.TRANSFORM))
        vm.onTransformReadoutSet(RotationAxis.Z, 45f)
        assertEquals(45f, layerOf("a").rotationZ, 0.05f)
        vm.onScaleReadoutSet(ScaleAxis.UNIFORM, 3f)
        assertEquals(3f, layerOf("a").scale, 1e-3f)
        vm.onMoveReadoutSet(RotationAxis.X, 0f)
        assertEquals("not the active tool", 3f, layerOf("a").scale, 1e-3f)
        assertEquals(undo + 4, ui().undoCount)
    }

    @Test
    fun `a drag that changes nothing leaves no undo entry`() = runTest(dispatcher) {
        load(layer("a"))
        select("a")
        val undo = ui().undoCount
        vm.onMoveNudge(RotationAxis.X, 0)
        assertEquals(undo, ui().undoCount)
    }

    @Test
    fun `the drag is sent to peers once at its end`() = runTest(dispatcher) {
        load(layer("a"))
        select("a")
        io.mockk.clearMocks(emitter, answers = false)
        vm.onMoveGizmoSlide(RotationAxis.X, 10f)
        vm.onMoveGizmoSlide(RotationAxis.X, 10f)
        io.mockk.verify(exactly = 0) { emitter.emit(match { it is Op.LayerTransform }) }
        vm.onRotationGizmoEnd()
        io.mockk.verify(exactly = 1) { emitter.emit(match { it is Op.LayerTransform }) }
    }
}

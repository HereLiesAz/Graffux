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
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.runner.RunWith

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class DuplicateSelectedTest {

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

    private fun placed(id: String, z: Float, rx: Float, scale: Float) =
        Layer(id = id, name = id, positionZ = z, rotationX = rx, scale = scale, offset = Offset(z, 2f * z))

    @Test
    fun `one layer duplicates as a plain copy beside the same parent, one undo step`() = runTest(dispatcher) {
        load(placed("a", 5f, 10f, 1.5f), placed("b", 0f, 0f, 1f))
        vm.onLayerActivated("a")
        val undo = ui().undoCount
        vm.onDuplicateSelected()
        dispatcher.scheduler.advanceUntilIdle()
        val copy = ui().layers.single { it.name == "a Copy" }
        assertEquals(3, ui().layers.size)
        assertNull(copy.parentId)
        assertEquals(5f, copy.positionZ, 0f)
        assertEquals(10f, copy.rotationX, 0f)
        assertEquals(1.5f, copy.scale, 0f)
        assertTrue("no wrapper group", ui().layers.none { it.type == com.hereliesaz.graffitixr.common.model.LayerType.GROUP })
        assertEquals(undo + 1, ui().undoCount)
        vm.onUndoClicked()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf("a", "b"), ui().layers.map { it.id })
    }

    @Test
    fun `several layers duplicate into one new group directly below the bottom-most source, poses cloned`() =
        runTest(dispatcher) {
            load(placed("a", 5f, 10f, 1.5f), placed("b", 1f, 0f, 1f), placed("c", 7f, 20f, 0.5f))
            vm.dispatchForTest(EditorIntent.SetLayerSelection(setOf("a", "c"), "c"))
            val undo = ui().undoCount
            vm.onDuplicateSelected()
            dispatcher.scheduler.advanceUntilIdle()
            val layers = ui().layers
            assertEquals(6, layers.size)
            val group = layers[0]
            assertEquals(com.hereliesaz.graffitixr.common.model.LayerType.GROUP, group.type)
            assertEquals("a group", group.name)
            assertEquals(listOf("a Copy", "c Copy"), layers.subList(1, 3).map { it.name })
            assertEquals(listOf("a", "b", "c"), layers.drop(3).map { it.id })
            assertTrue(layers.subList(1, 3).all { it.parentId == group.id })
            val c = layers[2]
            assertEquals(7f, c.positionZ, 0f)
            assertEquals(20f, c.rotationX, 0f)
            assertEquals("the copy keeps its size", 0.5f, c.scale, 0f)
            assertEquals(group.id, ui().activeLayerId)
            assertEquals(setOf(group.id, layers[1].id, c.id), ui().selectedLayerIds)
            assertEquals("one undo entry", undo + 1, ui().undoCount)
            vm.onUndoClicked()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf("a", "b", "c"), ui().layers.map { it.id })
        }

    @Test
    fun `a layer selected with its group is copied once, inside the copied group`() = runTest(dispatcher) {
        load(
            Layer(id = "g", name = "g", type = com.hereliesaz.graffitixr.common.model.LayerType.GROUP),
            placed("a", 5f, 0f, 1f).copy(parentId = "g"),
        )
        vm.dispatchForTest(EditorIntent.SetLayerSelection(setOf("g", "a"), "g"))
        vm.onDuplicateSelected()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("g Copy", ui().layers.single { it.name == "g Copy" }.name)
        val groupCopy = ui().layers.single { it.name == "g Copy" }
        val aCopy = ui().layers.single { it.name == "a" && it.id != "a" }
        assertEquals(groupCopy.id, aCopy.parentId)
        assertEquals(4, ui().layers.size)
    }

    private fun worldModel(id: String) = com.hereliesaz.graffitixr.common.scene.SceneMath.chainModel(
        com.hereliesaz.graffitixr.common.scene.planeChain(ui().layers, id), 48f, 48f,
    )

    private fun assertSameWorld(expected: com.hereliesaz.graffitixr.common.scene.Affine3, id: String) {
        val actual = worldModel(id)
        for (i in 0 until 12) assertEquals("m[$i]", expected.m[i], actual.m[i], 1e-2f)
    }

    private fun group(id: String, pose: Layer) = pose.copy(id = id, name = id, type = com.hereliesaz.graffitixr.common.model.LayerType.GROUP)

    @Test
    fun `a copy of a layer inside a posed group keeps its world pose in the new duplicate group`() =
        runTest(dispatcher) {
            val posed = Layer(
                id = "x", name = "x", offset = Offset(30f, 10f), positionZ = 15f, rotationX = 10f, rotationZ = 20f,
                scale = 2f,
            )
            // "b" first: the new group goes where the first listed source is, here the top level.
            load(
                placed("b", 1f, 0f, 1f),
                group("g", posed),
                placed("a", 5f, 0f, 0.5f).copy(parentId = "g", rotationZ = 12f),
            )
            val before = worldModel("a")
            vm.dispatchForTest(EditorIntent.SetLayerSelection(setOf("a", "b"), "b"))
            vm.onDuplicateSelected()
            dispatcher.scheduler.advanceUntilIdle()
            val newGroup = ui().layers.first { it.type == com.hereliesaz.graffitixr.common.model.LayerType.GROUP && it.id != "g" }
            assertEquals("the new group has the identity pose", com.hereliesaz.graffitixr.common.scene.PlanePose(), newGroup.planePose)
            val aCopy = ui().layers.single { it.name == "a Copy" }
            assertEquals(newGroup.id, aCopy.parentId)
            assertNotEquals("the local pose changed to compensate", 5f, aCopy.positionZ, 1e-3f)
            assertSameWorld(before, aCopy.id)
            assertSameWorld(before, "a")
            val bCopy = ui().layers.single { it.name == "b Copy" }
            assertEquals("a top-level source is already in scene space", 1f, bCopy.positionZ, 1e-3f)
        }

    @Test
    fun `a copy out of a group stretched on one axis keeps its world pose and the stretch`() = runTest(dispatcher) {
        load(
            placed("b", 0f, 0f, 1f),
            group("g", Layer(id = "x", name = "x", scaleX = 2f, scaleY = 3f, offset = Offset(4f, 6f))),
            placed("a", 0f, 0f, 1f).copy(parentId = "g", offset = Offset(8f, 2f)),
        )
        val before = worldModel("a")
        vm.dispatchForTest(EditorIntent.SetLayerSelection(setOf("a", "b"), "b"))
        vm.onDuplicateSelected()
        dispatcher.scheduler.advanceUntilIdle()
        val aCopy = ui().layers.single { it.name == "a Copy" }
        assertEquals(2f, aCopy.scaleX, 1e-4f)
        assertEquals(3f, aCopy.scaleY, 1e-4f)
        assertSameWorld(before, aCopy.id)
    }

    @Test
    fun `a copied subtree keeps its inner poses and only the copied group moves`() = runTest(dispatcher) {
        val posed = Layer(id = "x", name = "x", offset = Offset(30f, 10f), rotationZ = 20f, scale = 2f)
        load(
            group("g", posed),
            placed("a", 5f, 0f, 0.5f).copy(parentId = "g"),
            placed("b", 1f, 0f, 1f),
        )
        val before = worldModel("a")
        vm.dispatchForTest(EditorIntent.SetLayerSelection(setOf("g", "b"), "b"))
        vm.onDuplicateSelected()
        dispatcher.scheduler.advanceUntilIdle()
        val gCopy = ui().layers.single { it.name == "g Copy" }
        val aCopy = ui().layers.single { it.name == "a" && it.id != "a" }
        assertEquals(gCopy.id, aCopy.parentId)
        assertEquals("inner pose cloned as is", 5f, aCopy.positionZ, 0f)
        assertSameWorld(before, aCopy.id)
    }

    @Test
    fun `the duplicate group takes the parent of the bottom-most source by stack order, not list order`() =
        runTest(dispatcher) {
            // List order is y, x, g; stack order (what draws first) is x, g, y, so x is the bottom-most source.
            load(placed("y", 1f, 0f, 1f).copy(parentId = "g"), placed("x", 2f, 0f, 1f), group("g", Layer(id = "g", name = "g")))
            vm.dispatchForTest(EditorIntent.SetLayerSelection(setOf("x", "y"), "y"))
            vm.onDuplicateSelected()
            dispatcher.scheduler.advanceUntilIdle()
            val newGroup = ui().layers.first { it.type == com.hereliesaz.graffitixr.common.model.LayerType.GROUP && it.id != "g" }
            assertNull("x is top level", newGroup.parentId)
            val kids = ui().layers.filter { it.parentId == newGroup.id }.map { it.name }
            assertEquals(listOf("x Copy", "y Copy"), kids)
        }

    @Test
    fun `the public selection members drive the selection through the reducer`() = runTest(dispatcher) {
        load(Layer(id = "a", name = "a"), Layer(id = "b", name = "b"), Layer(id = "c", name = "c"))
        vm.dispatchForTest(EditorIntent.ActivateLayer("a"))
        dispatcher.scheduler.advanceUntilIdle()
        vm.onToggleLayerSelect("c")
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(setOf("a", "c"), ui().selectedLayerIds)
        vm.onClearLayerSelection()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(setOfNotNull(ui().activeLayerId), ui().selectedLayerIds)
        vm.onSelectLayerRange("a", "c")
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(setOf("a", "b", "c"), ui().selectedLayerIds)
    }
}


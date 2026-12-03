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
}

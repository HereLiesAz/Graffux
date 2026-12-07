package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.model.CarouselItemSettings
import com.hereliesaz.graffitixr.common.model.GraffitiProject
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.data.azphalt.ExtensionRepository
import com.hereliesaz.graffitixr.data.brush.CustomBrushRepository
import com.hereliesaz.graffitixr.data.figma.FigmaRepository
import com.hereliesaz.graffitixr.domain.repository.ProjectRepository
import com.hereliesaz.graffitixr.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Tier B batch 2 (races/state) through the ViewModel: one implicit project, one layer for a double tool pick,
 * one brush from a double Save (and none reopened), and a failed settings read that never wipes the stored map.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Batch2EditorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val current = MutableStateFlow<GraffitiProject?>(null)
    private val created = mutableListOf<GraffitiProject>()
    private var publishCreates = true
    private lateinit var settings: SettingsRepository
    private lateinit var brushes: CustomBrushRepository

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun build(): EditorViewModel {
        settings = mockk<SettingsRepository>(relaxed = true) {
            every { backgroundColor } returns MutableStateFlow(0)
            every { inputSampleRateHz } returns MutableStateFlow(120)
            every { canvasRenderScale } returns MutableStateFlow(1f)
            every { isRightHanded } returns MutableStateFlow(true)
            every { isImperialUnits } returns MutableStateFlow(false)
            every { gestureMapping } returns MutableStateFlow(emptyMap())
            every { savedPalette } returns MutableStateFlow(emptyList())
            every { carouselFavorites } returns MutableStateFlow(emptyList())
        }
        val projects = mockk<ProjectRepository>(relaxed = true) {
            every { currentProject } returns current
            every { this@mockk.projects } returns MutableStateFlow(emptyList())
            coEvery { getProjects() } answers { created.toList() }
            // Slow, like the real disk write: a second implicit create can start while the first is still out.
            coEvery { createProject(any<GraffitiProject>()) } coAnswers {
                delay(50)
                val p = firstArg<GraffitiProject>(); created += p; if (publishCreates) current.value = p
            }
            coEvery { updateProject(any<(GraffitiProject) -> GraffitiProject>()) } answers {
                current.value?.let { current.value = firstArg<(GraffitiProject) -> GraffitiProject>()(it) }
            }
            coEvery { saveArtifact(any(), any(), any()) } returns "/tmp/layer.png"
        }
        val extensions = mockk<ExtensionRepository>(relaxed = true) {
            every { installed } returns MutableStateFlow(emptyList())
        }
        brushes = mockk<CustomBrushRepository>(relaxed = true) {
            every { this@mockk.brushes } returns MutableStateFlow(emptyList())
            every { save(any(), any()) } returns true
        }
        val figma = mockk<FigmaRepository>(relaxed = true) {
            every { isAuthenticated } returns MutableStateFlow(false)
        }
        return EditorViewModel(
            projectRepository = projects, settingsRepository = settings,
            projectManager = mockk(relaxed = true), exportManager = mockk(relaxed = true),
            context = RuntimeEnvironment.getApplication(), liquifyEngine = mockk(relaxed = true),
            dispatchers = EditorViewModelFixture.dispatchers(dispatcher), opEmitter = mockk(relaxed = true),
            extensionRepository = extensions, repositoryApiClient = mockk(relaxed = true),
            customBrushRepository = brushes, figmaRepository = figma, projectFileScanner = mockk(relaxed = true),
        )
    }

    private fun settle() {
        repeat(SETTLE_ROUNDS) {
            dispatcher.scheduler.advanceUntilIdle()
            Thread.sleep(SETTLE_SLEEP_MS)
        }
        dispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `an implicit create that never publishes times out and does not hang later creates`() {
        val vm = build()
        settle()
        publishCreates = false
        vm.onAddBlankLayer()
        settle() // virtual time runs past the publish timeout
        val ui = vm.uiState.value
        // The CI log shows only the failing line, so each fact gets its own line to read the cause off it.
        org.junit.Assert.assertEquals(1, created.size) // the create ran
        org.junit.Assert.assertNull(current.value) // and never published
        org.junit.Assert.assertNull(ui.projectId) // so the view-model has no project
        assertEquals(
            "no layer without a project (layers=${ui.layers.map { it.name }}, projectId=${ui.projectId}, " +
                "created=${created.size}, current=${current.value?.id})",
            0, ui.layers.size,
        )
        publishCreates = true
        current.value = null
        vm.onAddBlankLayer()
        settle()
        assertEquals(
            "the lock was released: the next create goes through (projectId=${vm.uiState.value.projectId}, created=${created.size})",
            1, vm.uiState.value.layers.size,
        )
    }

    @Test
    fun `two implicit creates race into one project`() {
        val vm = build()
        settle()
        vm.onAddBlankLayer()
        vm.onAddBlankLayer() // the first create is still on its disk write
        settle()
        assertEquals("one Untitled project, not two", 1, created.size)
        assertEquals(2, vm.uiState.value.layers.size)
    }

    @Test
    fun `picking two tools on an empty project adds one layer and the last pick wins`() {
        current.value = GraffitiProject(name = "P")
        val vm = build()
        settle()
        assertEquals(0, vm.uiState.value.layers.size)

        vm.setActiveTool(Tool.BRUSH)
        vm.setActiveTool(Tool.ERASER) // the layer for the first pick has not landed yet
        settle()

        assertEquals(1, vm.uiState.value.layers.size)
        assertEquals(Tool.ERASER, vm.uiState.value.activeTool)
    }

    @Test
    fun `a double tap on Save stores the brush once`() {
        val vm = build()
        settle()
        vm.onOpenBrushStudio()
        vm.onSaveBrushDraft()
        vm.onSaveBrushDraft()
        settle()
        verify(exactly = 1) { brushes.save(any(), any()) }
    }

    @Test
    fun `a Studio closed while its Save was out stays closed`() {
        val vm = build()
        settle()
        vm.onOpenBrushStudio()
        vm.onSaveBrushDraft()
        vm.onCloseBrushStudio()
        settle()
        assertNull(vm.uiState.value.brushStudioDraft)
    }

    @Test
    fun `a failed settings read never wipes the stored per-item settings`() {
        val vm = build()
        every { settings.carouselItemSettings } returns flow { throw java.io.IOException("datastore") }
        vm.loadCarouselItemSettings()
        vm.setCarouselItemSettings("builtin.Round", CarouselItemSettings())
        settle()
        coVerify(exactly = 0) { settings.setCarouselItemSettings(any()) }
        // The edit itself is still held in memory for the session.
        assertEquals(setOf("builtin.Round"), vm.carouselItemSettings.value?.keys)
    }

    private companion object {
        const val SETTLE_ROUNDS = 20
        const val SETTLE_SLEEP_MS = 25L
    }
}

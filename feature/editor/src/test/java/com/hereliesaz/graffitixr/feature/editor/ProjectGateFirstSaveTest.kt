package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.model.legacyHeight
import com.hereliesaz.graffitixr.common.model.legacyWidth
import com.hereliesaz.graffitixr.common.model.GraffitiProject
import com.hereliesaz.graffitixr.data.azphalt.ExtensionRepository
import com.hereliesaz.graffitixr.data.brush.CustomBrushRepository
import com.hereliesaz.graffitixr.data.figma.FigmaRepository
import com.hereliesaz.graffitixr.domain.repository.ProjectRepository
import com.hereliesaz.graffitixr.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.launch
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The first save of a brand-new project, through the mandatory project dialog (Graffux's path). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProjectGateFirstSaveTest {
    private val dispatcher = StandardTestDispatcher()
    private val current = MutableStateFlow<GraffitiProject?>(null)
    private val saved = mutableListOf<GraffitiProject>()
    /** Set to make ProjectRepository.createProject / updateProject throw it. */
    private var createFailure: Throwable? = null

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        EditorViewModel.projectGateEnabled = true
    }

    @After fun tearDown() {
        EditorViewModel.projectGateEnabled = false
        Dispatchers.resetMain()
    }

    private fun build(): EditorViewModel {
        val settings = mockk<SettingsRepository>(relaxed = true) {
            every { backgroundColor } returns MutableStateFlow(0)
            every { inputSampleRateHz } returns MutableStateFlow(120)
            every { canvasRenderScale } returns MutableStateFlow(1f)
            every { isRightHanded } returns MutableStateFlow(true)
            every { isImperialUnits } returns MutableStateFlow(false)
            every { gestureMapping } returns MutableStateFlow(emptyMap())
            every { savedPalette } returns MutableStateFlow(emptyList())
        }
        val projects = mockk<ProjectRepository>(relaxed = true) {
            every { currentProject } returns current
            every { this@mockk.projects } returns MutableStateFlow(emptyList())
            coEvery { getProjects() } answers { saved.toList() }
            coEvery { createProject(any<GraffitiProject>()) } answers {
                createFailure?.let { throw it }
                val p = firstArg<GraffitiProject>(); saved += p; current.value = p
            }
            coEvery { updateProject(any<(GraffitiProject) -> GraffitiProject>()) } answers {
                current.value?.let { current.value = firstArg<(GraffitiProject) -> GraffitiProject>()(it) }
            }
            coEvery { saveArtifact(any(), any(), any()) } returns "/tmp/layer.png"
        }
        val extensions = mockk<ExtensionRepository>(relaxed = true) {
            every { installed } returns MutableStateFlow(emptyList())
        }
        val brushes = mockk<CustomBrushRepository>(relaxed = true) {
            every { this@mockk.brushes } returns MutableStateFlow(emptyList())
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

    @Test
    fun `first save from the project dialog creates the project with its background layer`() {
        val vm = build()
        settle()
        assertNotNull(vm.projectGate.value)

        vm.onProjectGateSave("Wall piece")
        settle()

        assertNull(vm.projectGate.value)
        val state = vm.uiState.value
        assertEquals(current.value?.id, state.projectId)
        assertEquals("Wall piece", current.value?.name)
        // The Background layer survives the project's own LoadedProject, and is what got saved.
        assertEquals(listOf("Background"), state.layers.map { it.name })
        assertEquals(listOf("Background"), current.value?.layers?.map { it.name })
    }

    @Test
    fun `the canvas size chosen in the project dialog is the project's document size`() {
        val vm = build()
        settle()

        vm.onProjectGateSave("Poster", width = 2480, height = 3508)
        settle()

        assertEquals(2480, current.value?.documentWidth)
        assertEquals(3508, current.value?.documentHeight)
        assertEquals(2480, vm.uiState.value.exportRegion.legacyWidth)
        assertEquals(3508, vm.uiState.value.exportRegion.legacyHeight)
    }

    @Test
    fun `new project over an open one keeps only its own Background layer`() {
        val old = GraffitiProject(name = "Old")
        saved += old
        current.value = old
        val vm = build()
        settle()
        vm.onAddBlankLayer()
        settle()
        assertEquals(1, vm.uiState.value.layers.size)

        vm.showProjectGate()
        settle()
        vm.onProjectGateSave("Second")
        settle()

        assertNull(vm.projectGate.value)
        assertEquals("Second", current.value?.name)
        assertEquals(listOf("Background"), vm.uiState.value.layers.map { it.name })
        assertEquals(listOf("Background"), current.value?.layers?.map { it.name })
    }

    @Test
    fun `an Error while creating the project is reported, not fatal, and the dialog stays`() {
        val vm = build()
        val errors = mutableListOf<String>()
        kotlinx.coroutines.CoroutineScope(dispatcher).launchCollect(vm, errors)
        settle()
        createFailure = OutOfMemoryError("test OOM")

        vm.onProjectGateSave("Boom")
        settle()

        val gate = vm.projectGate.value
        assertNotNull("the dialog stays: there is still no project", gate)
        assertNull("and can be used again", gate?.busyLabel)
        assertEquals(1, errors.size)
        // Plain words on screen (PlainFailure); the class name goes to the breadcrumbs below.
        assertTrue(errors.single().contains("memory"))
        assertTrue(!errors.single().contains("OutOfMemoryError"))
        val crumbs = com.hereliesaz.graffitixr.common.crash.Breadcrumbs.snapshot()
        assertTrue(crumbs.any { it.endsWith("project gate: save pressed") })
        assertTrue(crumbs.any { it.contains("Create project failed: java.lang.OutOfMemoryError") })
    }

    private fun kotlinx.coroutines.CoroutineScope.launchCollect(vm: EditorViewModel, into: MutableList<String>) {
        launch { vm.saveErrors.collect { into += it } }
    }

    /**
     * Runs the test scheduler to idle, several times over a few real milliseconds: the GPU tuning
     * controller's calibration runs on the real Default dispatcher (its engine cannot start under
     * Robolectric), and Save's stopForCanvas resumes on the test dispatcher only once it ends.
     */
    private fun settle() {
        repeat(SETTLE_ROUNDS) {
            dispatcher.scheduler.advanceUntilIdle()
            Thread.sleep(SETTLE_SLEEP_MS)
        }
        dispatcher.scheduler.advanceUntilIdle()
    }

    private companion object {
        const val SETTLE_ROUNDS = 20
        const val SETTLE_SLEEP_MS = 25L
    }
}

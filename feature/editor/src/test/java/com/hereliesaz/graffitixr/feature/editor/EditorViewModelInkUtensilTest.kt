package com.hereliesaz.graffitixr.feature.editor

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.model.Op
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.data.ProjectManager
import com.hereliesaz.graffitixr.domain.repository.ProjectRepository
import com.hereliesaz.graffitixr.domain.repository.SettingsRepository
import com.hereliesaz.graffitixr.common.coop.OpEmitter
import com.hereliesaz.graffitixr.common.util.NativeLibLoader
import com.hereliesaz.graffitixr.nativebridge.LiquifyEngine
import com.hereliesaz.graffitixr.data.azphalt.ExtensionRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import com.hereliesaz.graffitixr.common.model.GraffitiProject
import org.junit.Assert.assertNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

import com.hereliesaz.graffitixr.common.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import com.hereliesaz.graffitixr.common.model.TextLayerParams
import com.hereliesaz.graffitixr.common.model.VectorShape
import com.hereliesaz.graffitixr.common.model.ShapeKind

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelInkUtensilTest {

    private lateinit var viewModel: EditorViewModel
    private val projectRepository: ProjectRepository = mockk(relaxed = true)
    private val settingsRepository: SettingsRepository = mockk(relaxed = true)
    private val currentProjectFlow = kotlinx.coroutines.flow.MutableStateFlow<GraffitiProject?>(null)
    private val context: Context = mockk(relaxed = true)
    private val projectManager: ProjectManager = mockk(relaxed = true)
    private val exportManager: com.hereliesaz.graffitixr.feature.editor.export.ExportManager = mockk(relaxed = true)
    private val liquifyEngine: LiquifyEngine = mockk(relaxed = true)
    private val opEmitter: OpEmitter = mockk(relaxed = true)
    private val extensionRepository: ExtensionRepository = mockk(relaxed = true)
    private val customBrushRepository: com.hereliesaz.graffitixr.data.brush.CustomBrushRepository =
        mockk(relaxed = true)
    private val figmaRepository: com.hereliesaz.graffitixr.data.figma.FigmaRepository = mockk(relaxed = true)
    private val projectFileScanner: com.hereliesaz.graffitixr.data.ProjectFileScanner = mockk(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        // A relaxed mock returns a mocked Flow whose collect never completes normally, and the
        // view-model collects this one in its init block — give it a real flow to collect.
        every { figmaRepository.isAuthenticated } returns kotlinx.coroutines.flow.MutableStateFlow(false)
        // The OpenCV-backed singletons (ImageProcessor, SketchProcessor, etc.) call
        // NativeLibLoader.loadAll() in their init blocks; on a host JVM that throws (the .so is
        // Android-arm only). No-op it so those objects can initialise and have their methods mocked.
        mockkObject(NativeLibLoader)
        every { NativeLibLoader.loadAll() } returns Unit
        // Emit a test project so projectId is non-null, enabling onAddLayer to work
        val testProject = GraffitiProject(id = "test-project")
        currentProjectFlow.value = testProject
        every { projectRepository.currentProject } returns currentProjectFlow
        every { settingsRepository.backgroundColor } returns kotlinx.coroutines.flow.flowOf(0xFF000000.toInt())
        
        // Mock static methods for Bitmap and Uri
        mockkStatic(BitmapFactory::class)
        mockkStatic(android.graphics.Bitmap::class)
        mockkStatic(Uri::class)
        mockkObject(com.hereliesaz.graffitixr.common.util.ImageUtils)
        mockkObject(TextRasterizer)
        mockkObject(GoogleFontCache)

        val mockBitmap = mockk<Bitmap>(relaxed = true)
        every { mockBitmap.width } returns 100
        every { mockBitmap.height } returns 100
        every { mockBitmap.copy(any(), any()) } returns mockBitmap
        every { BitmapFactory.decodeStream(any()) } returns mockBitmap
        every { android.graphics.Bitmap.createBitmap(any<Int>(), any<Int>(), any()) } returns mockBitmap

        // Mock ImageUtils so ImageDecoder/BitmapFactory isn't invoked in unit tests
        coEvery {
            com.hereliesaz.graffitixr.common.util.ImageUtils.getBitmapDimensions(any(), any())
        } returns Pair(100, 100)
        coEvery {
            com.hereliesaz.graffitixr.common.util.ImageUtils.loadBitmapAsync(any(), any(), any())
        } returns mockBitmap
        coEvery { projectRepository.saveArtifact(any(), any(), any()) } returns "/path/to/artifact.png"
        coEvery { projectRepository.deleteArtifact(any(), any()) } returns true
        every { com.hereliesaz.graffitixr.common.util.ImageUtils.bitmapToByteArray(any()) } returns ByteArray(0)

        // Mock TextRasterizer and GoogleFontCache to avoid Android dependencies
        every { TextRasterizer.rasterize(any(), any(), any()) } returns mockBitmap
        coEvery { GoogleFontCache.getTypeface(any(), any(), any(), any()) } returns mockk(relaxed = true)

        every { Uri.parse(any()) } answers {
            val uriString = it.invocation.args[0] as String
            val mUri = mockk<Uri>()
            every { mUri.toString() } returns uriString
            every { mUri.scheme } returns if (uriString.contains("://")) uriString.split("://")[0] else null
            every { mUri.path } returns if (uriString.contains("://")) uriString.split("://")[1] else uriString
            mUri
        }

        // Mock Context and ContentResolver
        val contentResolver = mockk<ContentResolver>()
        val inputStream = ByteArrayInputStream(ByteArray(0))
        every { context.contentResolver } returns contentResolver
        every { contentResolver.openInputStream(any()) } returns inputStream

        viewModel = newViewModel()
    }

    private val testDispatcherProvider = object : DispatcherProvider {
        override val main: CoroutineDispatcher = testDispatcher
        override val io: CoroutineDispatcher = testDispatcher
        override val default: CoroutineDispatcher = testDispatcher
        override val unconfined: CoroutineDispatcher = testDispatcher
    }

    private fun newViewModel() = EditorViewModel(
        projectRepository, settingsRepository, projectManager, exportManager, context,
        liquifyEngine, testDispatcherProvider, opEmitter, extensionRepository,
        mockk(relaxed = true), customBrushRepository,
        figmaRepository, projectFileScanner,
        // The surface guide is off by default; the Ink tests that follow the camera-facing rule need it on.
    ).also { it.onToggleSurfaceGrid() }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkStatic(BitmapFactory::class)
        unmockkStatic(android.graphics.Bitmap::class)
        unmockkStatic(Uri::class)
        unmockkObject(com.hereliesaz.graffitixr.common.util.ImageUtils)
        unmockkObject(TextRasterizer)
        unmockkObject(GoogleFontCache)
        unmockkObject(NativeLibLoader)
    }

    // ── Jetpack Ink utensils ─────────────────────────────────────────────────────────────────────

    /** A raster tool activates only once there's a layer to paint on (see setActiveTool). */
    private fun withLayer() {
        viewModel.onAddLayer(Uri.parse("content://test/image.png"))
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `no Ink utensil is in hand by default, so the Brush does not route through Ink`() {
        withLayer()
        assertNull(viewModel.activeInkUtensil.value)
        viewModel.setActiveTool(Tool.BRUSH)
        assertFalse(viewModel.usesJetpackInk())
    }

    @Test
    fun `the brush catalogue lists every Ink utensil`() {
        assertEquals(
            com.hereliesaz.graffitixr.common.model.InkUtensil.entries.toList(),
            viewModel.inkUtensils,
        )
    }

    @Test
    fun `selecting each Ink utensil routes the Brush through Ink with that family`() {
        withLayer()
        for (utensil in com.hereliesaz.graffitixr.common.model.InkUtensil.entries) {
            viewModel.selectInkUtensil(utensil)
            val state = viewModel.uiState.value
            assertEquals(utensil, viewModel.activeInkUtensil.value)
            assertEquals(Tool.BRUSH, state.activeTool)
            assertEquals(utensil.displayName, state.activeBrushName)
            assertTrue(viewModel.usesJetpackInk())
            // The stamp brush is out of hand, so the stamp pipeline has nothing to paint with.
            assertNull(viewModel.activeBrushForPreview())
        }
    }

    @Test
    fun `an Ink utensil routes while the Brush or its reverse, the Eraser, is in hand`() {
        withLayer()
        viewModel.selectInkUtensil(com.hereliesaz.graffitixr.common.model.InkUtensil.MARKER)
        viewModel.setActiveTool(Tool.ERASER)
        assertTrue(viewModel.usesJetpackInk())
        viewModel.setActiveTool(Tool.SMUDGE)
        assertFalse(viewModel.usesJetpackInk())
        viewModel.setActiveTool(Tool.BRUSH)
        assertTrue(viewModel.usesJetpackInk())
    }

    @Test
    fun `direct display is off only for a Jetpack Ink stroke, not for other tools after an Ink pick`() {
        val direct = com.hereliesaz.graffitixr.nativebridge.GpuStampEngine.DirectSurface
        val before = direct.enabled
        try {
            direct.enabled = true
            withLayer()
            viewModel.setActiveTool(Tool.BRUSH)
            assertTrue(viewModel.directDisplayAllowed())

            viewModel.selectInkUtensil(com.hereliesaz.graffitixr.common.model.InkUtensil.MARKER)
            assertFalse("Ink and the overlay must never draw one stroke", viewModel.directDisplayAllowed())

            // The utensil stays remembered: the Eraser erases through Ink too, Smudge doesn't.
            viewModel.setActiveTool(Tool.ERASER)
            assertFalse(viewModel.directDisplayAllowed())
            viewModel.setActiveTool(Tool.SMUDGE)
            assertTrue(viewModel.directDisplayAllowed())

            viewModel.setActiveTool(Tool.BRUSH)
            assertFalse(viewModel.directDisplayAllowed())

            direct.enabled = false
            viewModel.setActiveTool(Tool.SMUDGE)
            assertFalse("the Settings switch still governs", viewModel.directDisplayAllowed())
        } finally {
            direct.enabled = before
        }
    }

    @Test
    fun `picking a built-in brush after an Ink utensil leaves Ink and restores the stamp brush`() {
        viewModel.selectInkUtensil(com.hereliesaz.graffitixr.common.model.InkUtensil.HIGHLIGHTER)
        val round = com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes.presets.first()
        viewModel.selectBuiltInBrush(round.name)

        assertNull(viewModel.activeInkUtensil.value)
        assertFalse(viewModel.usesJetpackInk())
        assertEquals(round.name, viewModel.uiState.value.activeBrushName)
        assertEquals(round, viewModel.activeBrushForPreview())
    }

    @Test
    fun `returning to the default brush via selectBrushExtension(null) leaves Ink`() {
        viewModel.selectInkUtensil(com.hereliesaz.graffitixr.common.model.InkUtensil.DASHED_LINE)
        viewModel.selectBrushExtension(null)
        assertNull(viewModel.activeInkUtensil.value)
        assertFalse(viewModel.usesJetpackInk())
    }

    @Test
    fun `selectBrushExtension reports when the brush is in hand`() {
        var loaded = false
        viewModel.selectBrushExtension(null) { loaded = true }
        assertTrue(loaded)
    }

    @Test
    fun `the Ink utensil no longer depends on any settings toggle`() {
        // The retired Settings > Jetpack Ink toggle is not read: selection alone routes through Ink.
        withLayer()
        viewModel.selectInkUtensil(com.hereliesaz.graffitixr.common.model.InkUtensil.PEN)
        assertTrue(viewModel.usesJetpackInk())
    }

    @Test
    fun `a finished Ink stroke carries the utensil it started with, not the current selection`() {
        withLayer()
        viewModel.selectInkUtensil(com.hereliesaz.graffitixr.common.model.InkUtensil.PEN)
        // Switched after lift, before Ink's finished callback.
        viewModel.selectInkUtensil(com.hereliesaz.graffitixr.common.model.InkUtensil.HIGHLIGHTER)
        every { opEmitter.isActive } returns true
        val stroke = mockk<androidx.ink.strokes.Stroke>(relaxed = true)
        val layerId = viewModel.uiState.value.activeLayerId!!

        // Ink's input batch is native (no host-JVM library), so drive the commit past its read-out.
        viewModel.commitInkStroke(
            stroke, listOf(Offset(1f, 1f)), listOf(1f),
            com.hereliesaz.graffitixr.common.model.InkUtensil.PEN, IntSize(100, 100),
        ) {}

        val sent = mutableListOf<Op>()
        io.mockk.verify { opEmitter.emit(capture(sent)) }
        val complete = sent.filterIsInstance<Op.StrokeComplete>().single()
        assertEquals("ink.pen", complete.stroke.inkUtensilId)
        assertEquals(
            com.hereliesaz.graffitixr.common.model.InkUtensil.PEN,
            viewModel.inkLedgerStrokes(layerId).single().inkUtensil,
        )
    }

    @Test
    fun `two Ink strokes committed back to back both survive`() {
        io.mockk.mockkConstructor(DrawingEngine::class)
        try {
            // Each commit's output is a fresh bitmap; record which base each one was applied to.
            val bases = mutableListOf<Bitmap>()
            val outputs = mutableListOf<Bitmap>()
            coEvery {
                anyConstructed<DrawingEngine>()
                    .applySingleStroke(any(), any(), any(), any(), any(), any(), any(), any())
            } answers {
                bases += firstArg<Bitmap>()
                mockk<Bitmap>(relaxed = true).also { outputs += it }
            }
            viewModel = newViewModel() // picks up the constructor mock
            withLayer()
            val layerId = viewModel.uiState.value.activeLayerId!!
            val stroke = mockk<androidx.ink.strokes.Stroke>(relaxed = true)
            val pen = com.hereliesaz.graffitixr.common.model.InkUtensil.PEN

            // Both lifted before either commit's background work has run.
            repeat(2) {
                viewModel.commitInkStroke(stroke, listOf(Offset(1f, 1f)), listOf(1f), pen, IntSize(100, 100)) {}
            }
            testDispatcher.scheduler.advanceUntilIdle()

            // The second stroke painted onto the first's result, not the shared pre-stroke bitmap.
            val inkBases = bases.takeLast(2)
            val inkOutputs = outputs.takeLast(2)
            assertEquals(inkOutputs[0], inkBases[1])
            assertEquals(inkOutputs[1], viewModel.uiState.value.layers.first { it.id == layerId }.bitmap)
        } finally {
            io.mockk.unmockkConstructor(DrawingEngine::class)
        }
    }

    @Test
    fun `an Undo right after an Ink stroke cancels its commit so the undone stroke never publishes`() {
        io.mockk.mockkConstructor(DrawingEngine::class)
        try {
            val committedBitmap = mockk<Bitmap>(relaxed = true)
            coEvery {
                anyConstructed<DrawingEngine>()
                    .applySingleStroke(any(), any(), any(), any(), any(), any(), any(), any())
            } returns committedBitmap
            viewModel = newViewModel()
            withLayer()
            val layerId = viewModel.uiState.value.activeLayerId!!
            var released = false
            viewModel.commitInkStroke(
                mockk(relaxed = true), listOf(Offset(1f, 1f)), listOf(1f),
                com.hereliesaz.graffitixr.common.model.InkUtensil.PEN, IntSize(100, 100),
            ) { released = true }

            // Registered like every other commit, so the undo below can cancel it.
            val commitJob = viewModel.rebuildJobForTest(layerId)
            assertNotNull(commitJob)
            viewModel.onUndoClicked()
            testDispatcher.scheduler.advanceUntilIdle()

            assertTrue(commitJob!!.isCancelled)
            val shown = viewModel.uiState.value.layers.first { it.id == layerId }.bitmap
            assertTrue("the undone Ink stroke's bitmap was published", shown !== committedBitmap)
            assertTrue("the Ink overlay must be released even when the commit is cancelled", released)
            assertTrue(viewModel.inkLedgerStrokes(layerId).isEmpty())
        } finally {
            io.mockk.unmockkConstructor(DrawingEngine::class)
        }
    }

    @Test
    fun `an Ink stroke that fails to paint leaves history, the ledger and the layer as they were`() {
        io.mockk.mockkConstructor(DrawingEngine::class)
        try {
            coEvery {
                anyConstructed<DrawingEngine>()
                    .applySingleStroke(any(), any(), any(), any(), any(), any(), any(), any())
            } throws StrokeRenderException("no GPU")
            viewModel = newViewModel()
            withLayer()
            val layerId = viewModel.uiState.value.activeLayerId!!
            val before = viewModel.uiState.value.layers.first { it.id == layerId }.bitmap
            val undoBefore = viewModel.uiState.value.undoCount
            var released = false
            viewModel.commitInkStroke(
                mockk(relaxed = true), listOf(Offset(1f, 1f)), listOf(1f),
                com.hereliesaz.graffitixr.common.model.InkUtensil.PEN, IntSize(100, 100),
            ) { released = true }
            assertEquals(undoBefore + 1, viewModel.uiState.value.undoCount)
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals("the failed stroke must leave the undo stack", undoBefore, viewModel.uiState.value.undoCount)
            assertTrue(viewModel.inkLedgerStrokes(layerId).isEmpty())
            assertTrue(before === viewModel.uiState.value.layers.first { it.id == layerId }.bitmap)
            assertTrue(released)
        } finally {
            io.mockk.unmockkConstructor(DrawingEngine::class)
        }
    }

    @Test
    fun `a peer's reconstructed Ink stroke joins the Ink ledger the Figma SVG export reads`() {
        withLayer()
        val layerId = viewModel.uiState.value.activeLayerId!!
        val ink = com.hereliesaz.graffitixr.feature.editor.ink.InkStrokes
        mockkObject(ink)
        try {
            every { ink.brush(any(), any(), any(), any()) } returns mockk(relaxed = true)
            every { ink.strokeFromPoints(any(), any(), any()) } returns mockk(relaxed = true)
            viewModel.applySpectatorOp(
                Op.StrokeComplete(
                    layerId,
                    com.hereliesaz.graffitixr.common.model.BrushStroke(
                        points = listOf(1f, 1f, 5f, 5f),
                        pressures = listOf(1f, 1f),
                        inkUtensilId = "ink.marker",
                    ),
                ),
            )
            testDispatcher.scheduler.advanceUntilIdle()

            val recorded = viewModel.inkLedgerStrokes(layerId).single()
            assertEquals(com.hereliesaz.graffitixr.common.model.InkUtensil.MARKER, recorded.inkUtensil)
            assertNotNull(recorded.inkStroke)
        } finally {
            unmockkObject(ink)
        }
    }

    @Test
    fun `a peer stroke that falls back to the round brush stays out of the Ink ledger`() {
        withLayer()
        val layerId = viewModel.uiState.value.activeLayerId!!
        viewModel.applySpectatorOp(
            Op.StrokeComplete(
                layerId,
                com.hereliesaz.graffitixr.common.model.BrushStroke(points = listOf(1f, 1f, 5f, 5f)),
            ),
        )
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.inkLedgerStrokes(layerId).isEmpty())
    }

    private fun tiltedLayer(rotationX: Float): String {
        withLayer()
        val size = IntSize(1000, 1600)
        viewModel.dispatchForTest(EditorIntent.SetCanvasSize(size))
        viewModel.dispatchForTest(
            EditorIntent.SetLayers(viewModel.uiState.value.layers.map { it.copy(rotationX = rotationX, scale = 1f) }),
        )
        viewModel.dispatchForTest(EditorIntent.SetViewport(Offset.Zero, 1f, 0f))
        return viewModel.uiState.value.activeLayerId!!
    }

    private val inkPen = com.hereliesaz.graffitixr.common.model.InkUtensil.PEN
    private val inkSize = IntSize(1000, 1600)

    @Test
    fun `an Ink stroke on a tilted layer goes onto the plane facing the view, as the owner's rule says`() {
        every { context.filesDir } returns java.io.File(System.getProperty("java.io.tmpdir"))
        tiltedLayer(40f)
        val world = listOf(Offset(420f, 700f), Offset(460f, 760f), Offset(510f, 820f))
        viewModel.commitInkThroughPlane(
            mockk(relaxed = true), world, listOf(1f, 1f, 1f), inkPen, inkSize, {},
        ) { s, _ -> s }
        val now = viewModel.uiState.value
        val target = now.layers.first { it.id == now.activeLayerId }
        assertEquals(0f, target.rotationX, 0.01f)
        val plane = ActivePlaneMapping.of(now)
        assertEquals(world.map { plane.worldToFlat(it)!! }, viewModel.inkLedgerStrokes(target.id).single().path)
    }

    @Test
    fun `an Ink stroke on an edge-on layer is no longer refused, the plane facing the view takes it`() {
        every { context.filesDir } returns java.io.File(System.getProperty("java.io.tmpdir"))
        tiltedLayer(90f)
        var committed = 0
        viewModel.commitInkThroughPlane(
            mockk(relaxed = true), listOf(Offset(420f, 700f), Offset(460f, 760f)), listOf(1f, 1f), inkPen, inkSize,
            { committed++ },
        ) { s, _ -> s }
        val now = viewModel.uiState.value
        assertEquals(1, viewModel.inkLedgerStrokes(now.activeLayerId!!).size)
    }

    @Test
    fun `an Ink stroke on a flat layer is committed as is`() {
        val layerId = tiltedLayer(0f)
        val world = listOf(Offset(420f, 700f), Offset(460f, 760f))
        viewModel.commitInkThroughPlane(mockk(relaxed = true), world, listOf(1f, 1f), inkPen, inkSize, {}) { s, _ -> s }
        assertEquals(world, viewModel.inkLedgerStrokes(layerId).single().path)
    }

    private fun hullOutline(sweep: FloatArray, place: (Float, Float) -> FloatArray) =
        com.hereliesaz.graffitixr.common.scene.SurfaceProfile(
            listOf(300f to 200f, 700f to 200f, 700f to 600f, 300f to 600f)
                .flatMap { place(it.first, it.second).toList() },
            sweep[0], sweep[1], sweep[2],
        )

    private fun hullLayer(withSide: Boolean = true, withTop: Boolean = true): String {
        withLayer()
        val size = IntSize(1000, 1600)
        viewModel.dispatchForTest(EditorIntent.SetCanvasSize(size))
        val cube = hullOutline(floatArrayOf(0f, 0f, 1f)) { x, y -> floatArrayOf(x, y, 0f) }.copy(
            side = hullOutline(floatArrayOf(1f, 0f, 0f)) { z, y -> floatArrayOf(0f, y, z - 300f) }.takeIf { withSide },
            top = hullOutline(floatArrayOf(0f, 1f, 0f)) { x, z -> floatArrayOf(x, 0f, z - 300f) }.takeIf { withTop },
        )
        val paint = viewModel.uiState.value.layers.single()
        val group = Layer(
            "g", "G", type = com.hereliesaz.graffitixr.common.model.LayerType.GROUP, surface = cube,
        )
        viewModel.dispatchForTest(EditorIntent.SetLayers(listOf(group, paint.copy(parentId = "g"))))
        viewModel.dispatchForTest(EditorIntent.SetViewport(Offset.Zero, 1f, 0f))
        viewModel.setSceneCameraForTest(com.hereliesaz.graffitixr.common.scene.SceneCamera(yaw = 0.7f, pitch = 0.2f))
        return paint.id
    }

    @Test
    fun `an Ink stroke across a crease of a hull lands in each view image as one undo step`() {
        every { context.filesDir } returns java.io.File(System.getProperty("java.io.tmpdir"))
        val paintId = hullLayer()
        // Grid off: strokes keep to the surface they touch, a hull painting per view image as before.
        viewModel.onToggleSurfaceGrid()
        val plane = ActivePlaneMapping.of(viewModel.uiState.value)
        assertTrue(plane.onHull)
        val row = (0..200).map { Offset(300f + it * 3f, 400f) }
        val views = row.map { plane.toViewFlatByFootprint(it, 0f)?.view }
        val at = (1 until views.size).first {
            views[it] != null && views[it - 1] != null && views[it] != views[it - 1]
        }
        val world = listOf(row[at - 1], row[at])
        val undo = viewModel.uiState.value.undoCount
        var committed = 0
        viewModel.commitInkThroughPlane(
            mockk(relaxed = true), world, listOf(1f, 1f), inkPen, inkSize, { committed++ },
            footprint = 0f,
        ) { s, _ -> s }
        val images = viewModel.uiState.value.layers.filter { it.surfaceViewOf == paintId }
        assertEquals(setOf(views[at - 1], views[at]), images.map { it.surfaceView }.toSet())
        assertEquals(
            images.map { it.surfaceView to 1 },
            images.map { it.surfaceView to viewModel.recordedStrokesForTest(it.id).size },
        )
        assertTrue(viewModel.recordedStrokesForTest(paintId).isEmpty())
        // Two image strokes chained into one undo step: a single undo takes both.
        viewModel.onUndoClicked()
        assertEquals(undo, viewModel.uiState.value.undoCount)
    }

    private fun cameraAt(yawDeg: Float, pitchDeg: Float) = com.hereliesaz.graffitixr.common.scene.SceneCamera(
        yaw = Math.toRadians(yawDeg.toDouble()).toFloat(), pitch = Math.toRadians(pitchDeg.toDouble()).toFloat(),
    )

    @Test
    fun `with the grid on a hull follows the rule too, a view not facing the camera sends the stroke away`() {
        every { context.filesDir } returns java.io.File(System.getProperty("java.io.tmpdir"))
        val paintId = hullLayer()
        assertTrue(viewModel.uiState.value.surfaceGridVisible)
        // Even with its side face head-on (front edge-on): the grid-on rule has no hull exception.
        viewModel.setSceneCameraForTest(cameraAt(85f, 0f))
        val before = viewModel.uiState.value.layers.map { it.id }
        assertTrue(viewModel.adoptViewPlaneForStroke())
        val now = viewModel.uiState.value
        val made = now.layers.first { it.id == now.activeLayerId }
        assertNotEquals(paintId, made.id)
        assertNull(made.parentId)
        assertEquals(before.size + 1, now.layers.size)
    }

    @Test
    fun `with the grid off a hull keeps per-view paint at any camera, no new plane`() {
        every { context.filesDir } returns java.io.File(System.getProperty("java.io.tmpdir"))
        hullLayer()
        viewModel.onToggleSurfaceGrid()
        viewModel.setSceneCameraForTest(cameraAt(85f, 0f))
        val before = viewModel.uiState.value.layers.map { it.id }
        assertFalse(viewModel.adoptViewPlaneForStroke())
        assertEquals(before, viewModel.uiState.value.layers.map { it.id })
    }
}

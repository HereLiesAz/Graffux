package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.model.EditorPanel
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure unit tests for [EditorReducer] — no mocks, no Android, no OpenCV. Just state in, state out.
 * This is the payoff of the MVI redesign: the editor's state transitions are verifiable in
 * isolation, which the god-class ViewModel never allowed.
 */
class EditorReducerTest {

    private fun lyr(id: String, name: String = id) = Layer(id = id, name = name)
    private fun state(vararg layers: Layer, active: String? = null) =
        EditorUiState(layers = layers.toList(), activeLayerId = active)

    private fun reduce(s: EditorUiState, i: EditorIntent) = EditorReducer.reduce(s, i)

    @Test
    fun `SetOpacity changes only the active layer`() {
        val s = state(lyr("a"), lyr("b"), active = "a")
        val out = reduce(s, EditorIntent.SetOpacity(0.3f))
        assertEquals(0.3f, out.layers.first { it.id == "a" }.opacity)
        assertEquals(1.0f, out.layers.first { it.id == "b" }.opacity)
    }

    @Test
    fun `property change with no active layer is a no-op`() {
        val s = state(lyr("a"), active = null)
        assertSame(s, reduce(s, EditorIntent.SetBrightness(0.5f)))
    }

    @Test
    fun `AddOffset accumulates onto the existing offset`() {
        val s = state(lyr("a").copy(offset = Offset(10f, 5f)), active = "a")
        val out = reduce(s, EditorIntent.AddOffset(Offset(3f, -2f)))
        assertEquals(Offset(13f, 3f), out.layers.first().offset)
    }

    @Test
    fun `SetRotationX sets the rotation and the active axis`() {
        val s = state(lyr("a"), active = "a")
        val out = reduce(s, EditorIntent.SetRotationX(45f))
        assertEquals(45f, out.layers.first().rotationX)
        assertEquals(RotationAxis.X, out.activeRotationAxis)
    }

    @Test
    fun `CycleRotationAxis advances X to Y to Z to X and shows feedback`() {
        var s = state(lyr("a"), active = "a").copy(activeRotationAxis = RotationAxis.X)
        s = reduce(s, EditorIntent.CycleRotationAxis); assertEquals(RotationAxis.Y, s.activeRotationAxis)
        assertTrue(s.showRotationAxisFeedback)
        s = reduce(s, EditorIntent.CycleRotationAxis); assertEquals(RotationAxis.Z, s.activeRotationAxis)
        s = reduce(s, EditorIntent.CycleRotationAxis); assertEquals(RotationAxis.X, s.activeRotationAxis)
    }

    @Test
    fun `ToggleInvert and ToggleImageLock flip the active layer`() {
        val s = state(lyr("a"), active = "a")
        assertTrue(reduce(s, EditorIntent.ToggleInvert).layers.first().isInverted)
        assertTrue(reduce(s, EditorIntent.ToggleImageLock).layers.first().isImageLocked)
    }

    @Test
    fun `ReorderLayers reorders by id`() {
        val s = state(lyr("a"), lyr("b"), lyr("c"))
        assertEquals(listOf("c", "a", "b"), reduce(s, EditorIntent.ReorderLayers(listOf("c", "a", "b"))).layers.map { it.id })
    }

    @Test
    fun `RenameLayer and ToggleVisibility affect only the target`() {
        val s = state(lyr("a", "Alpha"), lyr("b", "Beta"))
        assertEquals("X", reduce(s, EditorIntent.RenameLayer("a", "X")).layers.first { it.id == "a" }.name)
        assertFalse(reduce(s, EditorIntent.ToggleVisibility("a")).layers.first { it.id == "a" }.isVisible)
    }

    @Test
    fun `ActivateLayer sets the active id and preserves the tool`() {
        val s = state(lyr("a"), lyr("b")).copy(activeTool = Tool.LIQUIFY)
        val out = reduce(s, EditorIntent.ActivateLayer("b"))
        assertEquals("b", out.activeLayerId)
        assertEquals(Tool.LIQUIFY, out.activeTool)
    }

    @Test
    fun `SetActiveTool sets the tool and dismisses the panel`() {
        val s = state(lyr("a")).copy(activePanel = EditorPanel.ADJUST)
        val out = reduce(s, EditorIntent.SetActiveTool(Tool.LIQUIFY))
        assertEquals(Tool.LIQUIFY, out.activeTool)
        assertEquals(EditorPanel.NONE, out.activePanel)
    }

    @Test
    fun `ToggleAdjustPanel toggles between ADJUST and NONE`() {
        val none = state(lyr("a"))
        val opened = reduce(none, EditorIntent.ToggleAdjustPanel)
        assertEquals(EditorPanel.ADJUST, opened.activePanel)
        assertEquals(EditorPanel.NONE, reduce(opened, EditorIntent.ToggleAdjustPanel).activePanel)
    }

    @Test
    fun `AddLayer appends, activates, clears the tool, and resets the panel by default`() {
        val s = state(lyr("a"), active = "a").copy(activeTool = Tool.LIQUIFY, activePanel = EditorPanel.ADJUST)
        val out = reduce(s, EditorIntent.AddLayer(lyr("b")))
        assertEquals(listOf("a", "b"), out.layers.map { it.id })
        assertEquals("b", out.activeLayerId)
        assertEquals(Tool.NONE, out.activeTool)
        assertEquals(EditorPanel.NONE, out.activePanel)
    }

    @Test
    fun `AddLayer with resetActivePanel false leaves the panel open`() {
        val s = state(lyr("a")).copy(activePanel = EditorPanel.ADJUST)
        assertEquals(EditorPanel.ADJUST, reduce(s, EditorIntent.AddLayer(lyr("b"), resetActivePanel = false)).activePanel)
    }

    @Test
    fun `AddLayer with activeToolOverride keeps that tool instead of clearing it`() {
        // Mirrors setActiveTool's empty-project path: picking BRUSH with no layers creates one and
        // must land with BRUSH still active, not reset to NONE like every other AddLayer call.
        val s = state(active = null).copy(activeTool = Tool.NONE)
        val out = reduce(s, EditorIntent.AddLayer(lyr("a"), activeToolOverride = Tool.BRUSH))
        assertEquals(Tool.BRUSH, out.activeTool)
    }

    @Test
    fun `AddLayer of a blank sketch layer keeps a brush or eraser in hand`() {
        val sketch = lyr("b").copy(isSketch = true)
        val brush = state(lyr("a"), active = "a").copy(activeTool = Tool.BRUSH)
        assertEquals(Tool.BRUSH, reduce(brush, EditorIntent.AddLayer(sketch)).activeTool)
        val eraser = brush.copy(activeTool = Tool.ERASER)
        assertEquals(Tool.ERASER, reduce(eraser, EditorIntent.AddLayer(sketch)).activeTool)
        // Other tools, and non-sketch layers, still clear it.
        assertEquals(Tool.NONE, reduce(brush.copy(activeTool = Tool.LIQUIFY), EditorIntent.AddLayer(sketch)).activeTool)
        assertEquals(Tool.NONE, reduce(brush, EditorIntent.AddLayer(lyr("c"))).activeTool)
    }

    @Test
    fun `RemoveLayer reactivates the first remaining layer when the active one is removed`() {
        val s = state(lyr("a"), lyr("b"), active = "a")
        val out = reduce(s, EditorIntent.RemoveLayer("a"))
        assertEquals(listOf("b"), out.layers.map { it.id })
        assertEquals("b", out.activeLayerId)
    }

    @Test
    fun `RemoveLayer keeps the active id when a non-active layer is removed`() {
        val s = state(lyr("a"), lyr("b"), active = "b")
        assertEquals("b", reduce(s, EditorIntent.RemoveLayer("a")).activeLayerId)
    }

    @Test
    fun `RemoveLayer of the only layer clears the active id`() {
        val s = state(lyr("a"), active = "a")
        val out = reduce(s, EditorIntent.RemoveLayer("a"))
        assertTrue(out.layers.isEmpty())
        assertNull(out.activeLayerId)
    }

    @Test
    fun `ReplaceLayers swaps the whole set and activates the given id`() {
        val s = state(lyr("a"), lyr("b"), lyr("c"), active = "b")
        val out = reduce(s, EditorIntent.ReplaceLayers(listOf(lyr("flat")), "flat"))
        assertEquals(listOf("flat"), out.layers.map { it.id })
        assertEquals("flat", out.activeLayerId)
    }

    @Test
    fun `SetLoading toggles the loading flag`() {
        assertTrue(reduce(state(lyr("a")), EditorIntent.SetLoading(true)).isLoading)
        assertFalse(reduce(state(lyr("a")).copy(isLoading = true), EditorIntent.SetLoading(false)).isLoading)
    }

    @Test
    fun `SetBrushSize coerces into range`() {
        assertEquals(200f, reduce(state(lyr("a")), EditorIntent.SetBrushSize(9999f)).brushSize)
        assertEquals(1f, reduce(state(lyr("a")), EditorIntent.SetBrushSize(-5f)).brushSize)
    }

    @Test
    fun `SetBrushFlow coerces into 0_1 and SetActiveBrush sets or clears the name`() {
        assertEquals(1f, reduce(state(lyr("a")), EditorIntent.SetBrushFlow(9f)).brushFlow)
        assertEquals(0f, reduce(state(lyr("a")), EditorIntent.SetBrushFlow(-1f)).brushFlow)
        assertEquals(0.4f, reduce(state(lyr("a")), EditorIntent.SetBrushFlow(0.4f)).brushFlow)
        assertEquals("Inker", reduce(state(lyr("a")), EditorIntent.SetActiveBrush("Inker")).activeBrushName)
        val cleared = reduce(
            state(lyr("a")).copy(activeBrushName = "Inker"),
            EditorIntent.SetActiveBrush(null),
        )
        assertNull(cleared.activeBrushName)
    }

    @Test
    fun `SetActiveColor sets the color`() {
        val s = state(lyr("a")).copy(showColorPicker = true)
        val out = reduce(s, EditorIntent.SetActiveColor(androidx.compose.ui.graphics.Color.Red))
        assertEquals(androidx.compose.ui.graphics.Color.Red, out.activeColor)
        assertTrue(out.showColorPicker)
    }

    @Test
    fun `SetBrushSizeFixedOnScreen mirrors the persisted Settings toggle into UiState`() {
        val s = state(lyr("a")).copy(brushSizeFixedOnScreen = false)
        assertTrue(reduce(s, EditorIntent.SetBrushSizeFixedOnScreen(true)).brushSizeFixedOnScreen)
        assertFalse(
            reduce(s.copy(brushSizeFixedOnScreen = true), EditorIntent.SetBrushSizeFixedOnScreen(false))
                .brushSizeFixedOnScreen,
        )
    }

    @Test
    fun `AppendLayer adds without touching the active layer (spectator path)`() {
        val s = state(lyr("a"), active = "a")
        val out = reduce(s, EditorIntent.AppendLayer(lyr("b")))
        assertEquals(listOf("a", "b"), out.layers.map { it.id })
        assertEquals("a", out.activeLayerId) // unchanged, unlike AddLayer
    }

    @Test
    fun `RemoveLayerById drops the layer and falls back to the next drawable one (spectator path)`() {
        val s = state(lyr("a"), lyr("b"), active = "a")
        val out = reduce(s, EditorIntent.RemoveLayerById("a"))
        assertEquals(listOf("b"), out.layers.map { it.id })
        assertEquals("b", out.activeLayerId)
    }

    @Test
    fun `SetLayerProps copies all props onto the target layer`() {
        val s = state(lyr("a"), lyr("b"))
        val props = com.hereliesaz.graffitixr.common.model.LayerProps(opacity = 0.4f, isVisible = false)
        val out = reduce(s, EditorIntent.SetLayerProps("a", props))
        val a = out.layers.first { it.id == "a" }
        assertEquals(0.4f, a.opacity)
        assertFalse(a.isVisible)
        assertEquals(1.0f, out.layers.first { it.id == "b" }.opacity)
    }

    /**
     * Co-op bug found by a glee audit: `Op.LayerPropsChange` (the wire message
     * `SetLayerProps` applies) used to always carry `alphaLock = false` -- `toLayerProps()`
     * never read the layer's real value -- and had no field for `clipToLayerBelow` at all, so
     * neither toggle could ever reach a collaborator. Both are on `LayerProps` now and this
     * reducer branch must actually apply them.
     */
    @Test
    fun `SetLayerProps copies alphaLock and clipToLayerBelow onto the target layer`() {
        val s = state(lyr("a"))
        val props = com.hereliesaz.graffitixr.common.model.LayerProps(alphaLock = true, clipToLayerBelow = true)
        val out = reduce(s, EditorIntent.SetLayerProps("a", props))
        val a = out.layers.first { it.id == "a" }
        assertTrue(a.alphaLock)
        assertTrue(a.clipToLayerBelow)
    }

    @Test
    fun `SetLayerTransformById sets transform on the target layer`() {
        val s = state(lyr("a"))
        val out = reduce(s, EditorIntent.SetLayerTransformById("a", scale = 2f, offset = Offset(5f, 6f), rx = 10f, ry = 20f, rz = 30f))
        val a = out.layers.first()
        assertEquals(2f, a.scale)
        assertEquals(Offset(5f, 6f), a.offset)
        assertEquals(30f, a.rotationZ)
    }

    @Test
    fun `SetLayers replaces the list and keeps the active id while it survives`() {
        val s = state(lyr("a"), lyr("b"), active = "a")
        val out = reduce(s, EditorIntent.SetLayers(listOf(lyr("a"))))
        assertEquals(listOf("a"), out.layers.map { it.id })
        assertEquals("a", out.activeLayerId)
    }

    @Test
    fun `SetLayers reconciles an active id the new list no longer contains`() {
        val s = state(lyr("a"), lyr("b"), active = "a")
        val out = reduce(s, EditorIntent.SetLayers(listOf(lyr("b"))))
        assertEquals("b", out.activeLayerId)
    }

    @Test
    fun `BeginGesture flags the gesture and dismisses the panel`() {
        val s = state(lyr("a")).copy(activePanel = EditorPanel.ADJUST)
        val out = reduce(s, EditorIntent.BeginGesture)
        assertTrue(out.gestureInProgress)
        assertEquals(EditorPanel.NONE, out.activePanel)
    }

    @Test
    fun `LoadedProject sets id and layers and ClearProject resets them`() {
        val loaded = reduce(state(), EditorIntent.LoadedProject("p1", listOf(lyr("a"))))
        assertEquals("p1", loaded.projectId)
        assertEquals(listOf("a"), loaded.layers.map { it.id })
        val cleared = reduce(loaded, EditorIntent.ClearProject)
        assertNull(cleared.projectId)
        assertTrue(cleared.layers.isEmpty())
    }

    @Test
    fun `ClearProject drops per-project leftovers the next project must not inherit`() {
        val dirty = state(lyr("a")).copy(
            colorStyles = listOf(com.hereliesaz.graffitixr.common.model.ColorStyle(name = "c", argb = 0xFF000000)),
            cloneSource = androidx.compose.ui.geometry.Offset(5f, 6f),
            isAnimationMode = true,
            activeFrameIndex = 3,
            undoCount = 4,
            redoCount = 2,
        )
        val cleared = reduce(dirty, EditorIntent.ClearProject)
        assertTrue(cleared.colorStyles.isEmpty())
        assertNull(cleared.cloneSource)
        assertFalse(cleared.isAnimationMode)
        assertEquals(0, cleared.activeFrameIndex)
        assertEquals(0, cleared.undoCount)
        assertEquals(0, cleared.redoCount)
    }

    @Test
    fun `ClearProject drops the closed project's page colour`() {
        val picked = reduce(state(lyr("a")), EditorIntent.SetCanvasBackground(androidx.compose.ui.graphics.Color.Red))
        assertEquals(androidx.compose.ui.graphics.Color.Red, picked.canvasBackground)
        val cleared = reduce(picked, EditorIntent.ClearProject)
        assertEquals(com.hereliesaz.graffitixr.common.model.DEFAULT_CANVAS_BACKGROUND, cleared.canvasBackground)
    }

    @Test
    fun `LoadedProject activates a layer so reopening a project leaves something selected`() {
        // Regression: LoadedProject used to leave activeLayerId null and lean on the SetLayers that
        // follows it, but the view model only dispatches that when a layer still needs its bitmap
        // read off disk. A vector-only project (pen paths, shapes) has neither bitmap nor uri, so
        // nothing reconciled the id and every layer-scoped control came back inert on reopen.
        val loaded = reduce(state(), EditorIntent.LoadedProject("p1", listOf(lyr("a"), lyr("b"))))
        assertEquals("a", loaded.activeLayerId)
    }

    @Test
    fun `LoadedProject keeps the active layer when the reloaded set still contains it`() {
        val before = state(lyr("a"), lyr("b")).copy(activeLayerId = "b")
        val loaded = reduce(before, EditorIntent.LoadedProject("p1", listOf(lyr("a"), lyr("b"))))
        assertEquals("b", loaded.activeLayerId)
    }

    @Test
    fun `PasteLayerModifications copies aesthetic props and warp from the source`() {
        val source = lyr("src").copy(opacity = 0.2f, warpMesh = listOf(1f, 2f))
        val s = state(lyr("a"))
        val out = reduce(s, EditorIntent.PasteLayerModifications("a", source))
        assertEquals(0.2f, out.layers.first().opacity)
        assertEquals(listOf(1f, 2f), out.layers.first().warpMesh)
    }

    @Test
    fun `SetCanvasSubstrate sets the project surface and normalises unknown ids to smooth`() {
        val s = state()
        assertEquals("smooth", s.canvasSubstrateId)
        val woven = reduce(s, EditorIntent.SetCanvasSubstrate("canvas_weave"))
        assertEquals("canvas_weave", woven.canvasSubstrateId)
        assertEquals("smooth", reduce(woven, EditorIntent.SetCanvasSubstrate("velvet")).canvasSubstrateId)
    }

    // ── Components follow their main through any intent (audit round 2, #3) ───────────────

    private fun componentStack() = state(
        lyr("main").copy(componentId = "C1"),
        lyr("inst").copy(instanceOf = "C1", offset = Offset(300f, 0f)),
        active = "main",
    )

    @Test
    fun `an adjustment on a main reaches its instance`() {
        val out = reduce(componentStack(), EditorIntent.SetBrightness(0.4f))
        val inst = out.layers.first { it.id == "inst" }
        assertEquals(0.4f, inst.brightness)
        assertEquals(Offset(300f, 0f), inst.offset)
    }

    @Test
    fun `an instance override survives an edit to the same field on its main`() {
        val overridden = reduce(componentStack().copy(activeLayerId = "inst"), EditorIntent.SetContrast(2f))
        val out = reduce(overridden.copy(activeLayerId = "main"), EditorIntent.SetContrast(0.5f))
        assertEquals(2f, out.layers.first { it.id == "inst" }.contrast)
        assertEquals(0.5f, out.layers.first { it.id == "main" }.contrast)
    }

    @Test
    fun `a non-reducer write to a main's shapes reaches its instance`() {
        val s = componentStack()
        val shapes = listOf(
            com.hereliesaz.graffitixr.common.model.VectorShape(
                kind = com.hereliesaz.graffitixr.common.model.ShapeKind.RECTANGLE,
                width = 40f,
            ),
        )
        val after = s.copy(layers = s.layers.map { if (it.id == "main") it.copy(shapes = shapes) else it })
        val out = EditorReducer.withInstancesFollowing(s, after)
        assertEquals(shapes, out.layers.first { it.id == "inst" }.shapes)
    }

    @Test
    fun `restoring an undo snapshot keeps an instance override equal to the main's undone value`() {
        // Codex on #669: SetLayers re-ran propagation over an already-complete snapshot.
        val overridden = reduce(componentStack().copy(activeLayerId = "inst"), EditorIntent.SetBrightness(0.4f))
        val snapshot = overridden.layers
        val edited = reduce(overridden.copy(activeLayerId = "main"), EditorIntent.SetBrightness(0.4f))
        val undone = reduce(edited, EditorIntent.SetLayers(snapshot))
        assertEquals(0f, undone.layers.first { it.id == "main" }.brightness)
        assertEquals(0.4f, undone.layers.first { it.id == "inst" }.brightness)
    }

    @Test
    fun `a stack with no components keeps its list identity`() {
        val s = state(lyr("a"), active = "a")
        val out = reduce(s, EditorIntent.SetBrightness(0.2f))
        assertSame(out, EditorReducer.withInstancesFollowing(s, out))
    }

    @Test
    fun `RenderTextLayer with a frame sets each frame field from its own source`() {
        val bmp = io.mockk.mockk<android.graphics.Bitmap>(relaxed = true)
        val params = com.hereliesaz.graffitixr.common.model.TextLayerParams(text = "hi", boxWidthDp = 80f)
        val frame = com.hereliesaz.graffitixr.common.model.LayerFrame(1080, 1920, 111, 222)
        val s = state(lyr("t").copy(frameWidth = 7, frameHeight = 8, originX = 9, originY = 10))
        val out = reduce(s, EditorIntent.RenderTextLayer("t", bmp, params, frame)).layers.single()
        assertEquals(1080, out.frameWidth)
        assertEquals(1920, out.frameHeight)
        assertEquals(111, out.originX)
        assertEquals(222, out.originY)
        assertSame(bmp, out.bitmap)
        assertEquals(params, out.textParams)
    }

    @Test
    fun `RenderTextLayer without a frame keeps the layer's frame`() {
        val bmp = io.mockk.mockk<android.graphics.Bitmap>(relaxed = true)
        val s = state(lyr("t").copy(frameWidth = 7, frameHeight = 8, originX = 9, originY = 10))
        val out = reduce(
            s, EditorIntent.RenderTextLayer("t", bmp, com.hereliesaz.graffitixr.common.model.TextLayerParams()),
        ).layers.single()
        assertEquals(listOf(7, 8, 9, 10), listOf(out.frameWidth, out.frameHeight, out.originX, out.originY))
    }
}

/** A paint layer's per-view images (project format 11) have no life of their own. */
class ViewImageReducerTest {
    private fun image(id: String, of: String) = Layer(
        id = id, name = id, surfaceViewOf = of,
        surfaceView = com.hereliesaz.graffitixr.common.scene.SurfaceView.SIDE,
    )

    @Test
    fun `removing a paint layer removes its view images and never lands on one`() {
        val layers = listOf(image("img", "a"), Layer("a", "A"), Layer("b", "B"), image("imgB", "b"))
        val state = com.hereliesaz.graffitixr.common.model.EditorUiState(layers = layers, activeLayerId = "a")
        val out = EditorReducer.reduce(state, EditorIntent.RemoveLayer("a"))
        assertEquals(listOf("b", "imgB"), out.layers.map { it.id })
        assertEquals("b", out.activeLayerId)
    }

    @Test
    fun `RestoreSession sets tool, size and view, and ClearProject clears them`() {
        val s = EditorUiState(projectId = "p")
        val restored = EditorReducer.reduce(
            s, EditorIntent.RestoreSession(Tool.BRUSH, 120f, 3f, Offset(5f, 6f), 20f),
        )
        assertEquals(Tool.BRUSH, restored.activeTool)
        assertEquals(120f, restored.brushSize)
        assertEquals(3f, restored.viewportZoom)
        assertEquals(Offset(5f, 6f), restored.viewportOffset)
        assertEquals(20f, restored.viewportRotation)
        val cleared = EditorReducer.reduce(restored, EditorIntent.ClearProject)
        assertEquals(Tool.NONE, cleared.activeTool)
        assertEquals(EditorUiState().brushSize, cleared.brushSize)
        assertEquals(1f, cleared.viewportZoom)
        assertEquals(EditorUiState().viewportOffset, cleared.viewportOffset)
        assertEquals(0f, cleared.viewportRotation)
    }
}

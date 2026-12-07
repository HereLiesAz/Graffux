package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.hereliesaz.graffitixr.common.azphalt.BrushSample
import com.hereliesaz.graffitixr.common.guides.DrawingGuide
import com.hereliesaz.graffitixr.common.guides.GuideKind
import com.hereliesaz.graffitixr.common.model.EditorUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The drawing guides' reducer transitions and the stroke hook ([GuideStroke]). */
class DrawingGuidesReducerTest {
    private fun guide(id: String, kind: GuideKind = GuideKind.AXIS_LINE, x: Float = 100f) =
        DrawingGuide(id, kind.key, x = x, y = 0f, angle = 90f)

    private fun reduce(s: EditorUiState, i: EditorIntent) = EditorReducer.reduce(s, i)

    @Test
    fun `adding selects the new guide, a repeat or the cap changes nothing`() {
        val one = reduce(EditorUiState(), EditorIntent.AddDrawingGuide(guide("a")))
        assertEquals(listOf("a"), one.drawingGuides.map { it.id })
        assertEquals("a", one.selectedGuideId)
        val again = reduce(one.copy(selectedGuideId = null), EditorIntent.AddDrawingGuide(guide("a")))
        assertEquals(1, again.drawingGuides.size)
        assertNull(again.selectedGuideId)
    }

    @Test
    fun `updating, hiding and removing act on their guide and removing clears the selection`() {
        var s = reduce(EditorUiState(), EditorIntent.SetDrawingGuides(listOf(guide("a"), guide("b"))))
        s = reduce(s, EditorIntent.SelectDrawingGuide("b"))
        assertEquals("b", s.selectedGuideId)
        s = reduce(s, EditorIntent.UpdateDrawingGuide(guide("b", x = 7f)))
        assertEquals(7f, s.drawingGuides[1].x, 0f)
        s = reduce(s, EditorIntent.ToggleDrawingGuideVisible("a"))
        assertFalse(s.drawingGuides[0].visible)
        s = reduce(s, EditorIntent.RemoveDrawingGuide("b"))
        assertEquals(listOf("a"), s.drawingGuides.map { it.id })
        assertNull(s.selectedGuideId)
    }

    @Test
    fun `selecting a guide that is not there selects nothing, and shutting the panel deselects`() {
        var s = reduce(EditorUiState(), EditorIntent.SetDrawingGuides(listOf(guide("a"))))
        assertNull(reduce(s, EditorIntent.SelectDrawingGuide("zzz")).selectedGuideId)
        s = reduce(reduce(s, EditorIntent.SetGuidePanelOpen(true)), EditorIntent.SelectDrawingGuide("a"))
        assertEquals("a", s.selectedGuideId)
        assertNull(reduce(s, EditorIntent.SetGuidePanelOpen(false)).selectedGuideId)
    }

    @Test
    fun `a loaded project's guides are cleaned`() {
        val s = reduce(EditorUiState(), EditorIntent.SetDrawingGuides(listOf(guide("a", x = Float.NaN), guide("a"))))
        assertEquals(1, s.drawingGuides.size)
        assertEquals(0f, s.drawingGuides[0].x, 0f)
    }

    // ── the stroke hook ──

    private val sample = { x: Float, y: Float -> BrushSample(x = x, y = y) }
    // The default viewport offset is not zero; the guide maths here is easiest read with the view at the origin.
    private val withAxis = EditorUiState(
        drawingGuides = listOf(guide("a", x = 100f)),
        viewportOffset = Offset.Zero,
    )

    @Test
    fun `a stroke starting near an axis guide is pulled onto it`() {
        val g = GuideStroke()
        val first = g.start(withAxis, sample(110f, 5f), captureRadiusPx = 24f)
        assertEquals(100f, first.x, 1e-3f)
        assertEquals(5f, first.y, 1e-3f)
        assertEquals(100f, g.move(sample(90f, 80f)).x, 1e-3f)
    }

    @Test
    fun `the hook leaves the sample alone when snapping is off, no guide shows, or the camera is orbited`() {
        val raw = sample(110f, 5f)
        assertSame(raw, GuideStroke().start(withAxis.copy(guideSnap = false), raw, 24f))
        assertSame(raw, GuideStroke().start(EditorUiState(), raw, 24f))
        val hidden = withAxis.copy(drawingGuides = withAxis.drawingGuides.map { it.copy(visible = false) })
        assertSame(raw, GuideStroke().start(hidden, raw, 24f))
        val orbited = withAxis.copy(sceneCamera = withAxis.sceneCamera.copy(yaw = 30f))
        assertSame(raw, GuideStroke().start(orbited, raw, 24f))
    }

    @Test
    fun `the hook follows the camera, so a zoomed view captures at the guide's screen position`() {
        // World x = 100 under zoom 2 and an offset of 10 is screen x = 210.
        val state = withAxis.copy(viewportZoom = 2f, viewportOffset = Offset(10f, 0f), canvasSize = IntSize(500, 500))
        val out = GuideStroke().start(state, sample(215f, 40f), 24f)
        assertEquals(210f, out.x, 1e-3f)
    }

    @Test
    fun `symmetry is set with its count clamped and a bad centre zeroed`() {
        val on = com.hereliesaz.graffitixr.common.guides.SymmetrySettings(
            mode = com.hereliesaz.graffitixr.common.guides.SymmetryMode.RADIAL,
            radialCount = 99, cx = Float.NaN, cy = 5f,
        )
        val s = reduce(EditorUiState(), EditorIntent.SetSymmetry(on)).symmetry
        assertEquals(com.hereliesaz.graffitixr.common.guides.SymmetrySettings.MAX_RADIAL, s.radialCount)
        assertEquals(0f, s.cx, 0f)
        assertEquals(5f, s.cy, 0f)
        assertTrue(s.on)
    }

    @Test
    fun `symmetry replay records nothing when off and mirrors a stroke across the vertical axis when on`() {
        val replay = SymmetryReplay()
        val a = sample(10f, 20f)
        replay.start(EditorUiState(), a)
        replay.add(sample(30f, 40f))
        assertTrue(replay.copies().isEmpty())
        val st = EditorUiState(
            viewportOffset = Offset.Zero,
            symmetry = com.hereliesaz.graffitixr.common.guides.SymmetrySettings(
                mode = com.hereliesaz.graffitixr.common.guides.SymmetryMode.MIRROR_VERTICAL,
            ),
        )
        replay.start(st, a)
        replay.add(sample(30f, 40f))
        val copies = replay.copies()
        assertEquals(1, copies.size)
        assertEquals(-10f, copies[0][0].x, 1e-3f)
        assertEquals(20f, copies[0][0].y, 1e-3f)
        assertEquals(-30f, copies[0][1].x, 1e-3f)
    }

    @Test
    fun `curve copy session opens and closes`() {
        val open = com.hereliesaz.graffitixr.common.model.CurveCopyState("layer", copied = 2)
        val on = reduce(EditorUiState(), EditorIntent.SetCurveCopy(open))
        assertEquals(open, on.curveCopy)
        assertEquals(null, reduce(on, EditorIntent.SetCurveCopy(null)).curveCopy)
    }

    @Test
    fun `revolve sketch opens and closes`() {
        val s = EditorUiState()
        assertFalse(s.revolveOpen)
        assertTrue(reduce(s, EditorIntent.SetRevolveOpen(true)).revolveOpen)
        val open = reduce(s, EditorIntent.SetRevolveOpen(true))
        assertFalse(reduce(open, EditorIntent.SetRevolveOpen(false)).revolveOpen)
    }

    @Test
    fun `fill gradient is set as an angle in range and cleared with null`() {
        assertEquals(null, EditorUiState().fillGradientAngle)
        assertEquals(90f, reduce(EditorUiState(), EditorIntent.SetFillGradient(90f)).fillGradientAngle)
        assertEquals(10f, reduce(EditorUiState(), EditorIntent.SetFillGradient(370f)).fillGradientAngle)
        val on = EditorUiState(fillGradientAngle = 45f)
        assertEquals(null, reduce(on, EditorIntent.SetFillGradient(null)).fillGradientAngle)
        assertEquals(null, reduce(on, EditorIntent.SetFillGradient(Float.NaN)).fillGradientAngle)
    }
}

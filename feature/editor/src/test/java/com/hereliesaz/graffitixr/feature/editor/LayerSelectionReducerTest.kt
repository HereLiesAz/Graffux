package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.effectiveSelectedLayerIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Multi-select of layers (spec/3d-plane-layers.md, section 3): pure state in, state out. */
class LayerSelectionReducerTest {

    private fun state(active: String? = "a") =
        EditorUiState(layers = listOf("a", "b", "c", "d").map { Layer(id = it, name = it) }, activeLayerId = active)

    private fun reduce(s: EditorUiState, i: EditorIntent) = EditorReducer.reduce(s, i)

    @Test
    fun `a plain activation resets the selection to that one layer`() {
        val s = reduce(reduce(state(), EditorIntent.ToggleLayerSelect("c")), EditorIntent.ActivateLayer("b"))
        assertEquals(setOf("b"), s.selectedLayerIds)
        assertEquals("b", s.activeLayerId)
    }

    @Test
    fun `toggling adds the active layer too, and the touched layer becomes active`() {
        val s = reduce(state(), EditorIntent.ToggleLayerSelect("c"))
        assertEquals(setOf("a", "c"), s.selectedLayerIds)
        assertEquals("c", s.activeLayerId)
        assertTrue(s.activeLayerId in s.selectedLayerIds)
    }

    @Test
    fun `toggling the active member off hands active to another member, never emptying the set`() {
        var s = reduce(state(), EditorIntent.ToggleLayerSelect("c"))
        s = reduce(s, EditorIntent.ToggleLayerSelect("c"))
        assertEquals(setOf("a"), s.selectedLayerIds)
        assertEquals("a", s.activeLayerId)
        s = reduce(s, EditorIntent.ToggleLayerSelect("a"))
        assertEquals(setOf("a"), s.selectedLayerIds)
    }

    @Test
    fun `a range selects both ends and everything between, in stack order, whichever way it runs`() {
        val up = reduce(state(), EditorIntent.SelectLayerRange("b", "d"))
        assertEquals(listOf("b", "c", "d"), up.selectedLayerIds.toList())
        assertEquals("d", up.activeLayerId)
        val down = reduce(state(), EditorIntent.SelectLayerRange("d", "c"))
        assertEquals(setOf("c", "d"), down.selectedLayerIds)
        assertEquals("c", down.activeLayerId)
    }

    @Test
    fun `an unknown id changes nothing`() {
        val s = state()
        assertEquals(s, reduce(s, EditorIntent.ToggleLayerSelect("zzz")))
        assertEquals(s, reduce(s, EditorIntent.SelectLayerRange("a", "zzz")))
    }

    @Test
    fun `clearing keeps only the active layer`() {
        val s = reduce(reduce(state(), EditorIntent.ToggleLayerSelect("c")), EditorIntent.ClearLayerSelection)
        assertEquals(setOf("c"), s.selectedLayerIds)
    }

    @Test
    fun `deleting a selected layer takes it out of the set`() {
        val s = reduce(state(), EditorIntent.SelectLayerRange("a", "c"))
        val out = reduce(s, EditorIntent.RemoveLayerById("b"))
        assertEquals(setOf("a", "c"), out.selectedLayerIds)
        assertTrue(out.activeLayerId in out.selectedLayerIds)
    }

    @Test
    fun `a layer added later collapses the selection onto itself`() {
        val s = reduce(state(), EditorIntent.SelectLayerRange("a", "c"))
        val out = reduce(s, EditorIntent.AddLayer(Layer(id = "n", name = "n")))
        assertEquals(setOf("n"), out.selectedLayerIds)
    }

    @Test
    fun `effective selection falls back to the active layer when the set is empty or stale`() {
        assertEquals(setOf("a"), state().effectiveSelectedLayerIds)
        assertEquals(setOf("a"), state().copy(selectedLayerIds = setOf("b", "x")).effectiveSelectedLayerIds)
        val stale = state().copy(selectedLayerIds = setOf("b", "x"), activeLayerId = "b")
        assertEquals(setOf("b"), stale.effectiveSelectedLayerIds)
    }

    @Test
    fun `SetLayerSelection selects the members and the active one`() {
        val out = reduce(state(), EditorIntent.SetLayerSelection(setOf("b", "c"), "d"))
        assertEquals(setOf("b", "c", "d"), out.selectedLayerIds)
        assertEquals("d", out.activeLayerId)
    }
}

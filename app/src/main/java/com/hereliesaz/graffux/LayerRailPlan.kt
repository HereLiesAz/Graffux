package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.isContainer
import com.hereliesaz.graffitixr.common.model.isSurfaceViewImage
import com.hereliesaz.graffitixr.common.model.Layer

/** The top-level layers host: an `azUnattachedHostItem`. */
internal const val LAYERS_HOST_ID = "grp.layers"

/** A layer's rail item id. For a group this is also the id of the rail host its children sit under. */
internal fun layerRailId(layerId: String): String = "layer.$layerId"

/** One layer row to declare in the rail: [layer] under the rail host [hostId]. */
internal data class LayerRailRow(val layer: Layer, val hostId: String) {
    val isGroup: Boolean get() = layer.isContainer
}

/**
 * The order in which the layers rail declares its rows: depth-first, top-first (the frontmost
 * layer on top), each group immediately followed by its whole subtree.
 *
 * A group layer is an `azRailRelocSubHostItem` (a draggable rail host that is itself a sub-item of
 * its parent's host), and its children are rail sub-items whose `hostId` is that group's id —
 * never a nested rail.
 *
 * The ordering matters because AzNavRail (11.52+) treats a relocatable sub-host plus every item
 * *immediately after it* that descends from it as one block (`RelocItemHandler.blockEnd`): the
 * block is one slot of its parent's reloc cluster and moves as a unit when the group is dragged.
 * Declaring a group's children anywhere else would leave them out of its block, and would split
 * the parent host's run of reloc slots.
 */
internal fun layerRailRows(layers: List<Layer>): List<LayerRailRow> {
    val rows = mutableListOf<LayerRailRow>()
    fun declare(parentId: String?, hostId: String) {
        layers.filter { it.parentId == parentId && !it.isSurfaceViewImage }.reversed().forEach {
            rows += LayerRailRow(it, hostId)
            if (it.isContainer) declare(it.id, layerRailId(it.id))
        }
    }
    declare(null, LAYERS_HOST_ID)
    return rows
}

/** What a tap on a layer tile does while the rail is selecting (spec/3d-plane-layers.md, section 3). */
internal sealed interface RailSelectTap {
    /** Adds the layer to the selection, or takes it out. */
    data class Toggle(val id: String) : RailSelectTap

    /** Selects every layer from [fromId], the first selected, to [toId], inclusive. */
    data class Range(val fromId: String, val toId: String) : RailSelectTap
}

/**
 * A tap on [tappedId] while selecting: a range from [firstSelectedId] when the rail's range switch is [rangeArmed] and
 * there is an anchor other than the tapped layer, else a toggle.
 */
internal fun railSelectTap(tappedId: String, firstSelectedId: String?, rangeArmed: Boolean): RailSelectTap =
    if (rangeArmed && firstSelectedId != null && firstSelectedId != tappedId) {
        RailSelectTap.Range(firstSelectedId, tappedId)
    } else {
        RailSelectTap.Toggle(tappedId)
    }

/**
 * The rail ids lit as selected: while selecting, every selected layer ([layerRailId]d); otherwise only what [secondary]
 * already lights (linked peers). The active layer keeps its own ring.
 */
internal fun railSelectedClassifiers(
    secondary: Set<String>,
    selectedIds: Set<String>,
    selecting: Boolean,
): Set<String> = if (selecting) secondary + selectedIds.map(::layerRailId) else secondary

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.Rail
import com.hereliesaz.graffitixr.common.model.RailAlign
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailEdge
import com.hereliesaz.graffitixr.common.model.RailLayout

/**
 * Ready-made [RailLayout]s, applied through the rail designer's own storage ([SettingsViewModel.setRailLayout]): a
 * preset is only a layout, so it is edited, reset and persisted like one the user built, and no new chrome exists.
 */
internal object RailPresets {
    /** The six controls the one-hand layout puts in reach: the brush size, then the tools that draw and move. */
    val ONE_HAND_CONTROLS: List<String> = listOf(
        RailControls.BRUSH_SIZE,
        RailControls.FILL,
        RailControls.TEXT,
        RailControls.VECTOR,
        RailControls.SELECTION,
        RailControls.TRANSFORM,
    )

    /**
     * The one-hand layout: a single vertical rail on the [RailEdge.HAND] edge (the side of the hand that holds the
     * phone, where the usual tool rail has always stood; the layers rail is on the other side), at its bottom end where
     * the thumb rests, holding [ONE_HAND_CONTROLS]. A bottom row would not do: it spans only what the side rails leave
     * (259dp at 411dp wide, less on a narrower phone), so six controls would scroll. Because the edge is `HAND`, the
     * rail follows the hand setting if it is switched later. Larger touch targets are not part of a layout (the model
     * has no size), so the rail keeps the standard 48dp targets.
     */
    fun oneHand(): RailLayout = RailLayout(
        listOf(
            Rail(
                id = ONE_HAND_RAIL_ID,
                edge = RailEdge.HAND,
                align = RailAlign.END,
                controls = ONE_HAND_CONTROLS,
            ),
        ),
    ).normalized()

    /** The default layout's rail id, kept so the preset replaces that rail instead of adding a second. */
    private const val ONE_HAND_RAIL_ID = "tools"
}

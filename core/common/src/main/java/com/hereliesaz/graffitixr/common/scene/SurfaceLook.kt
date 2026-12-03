package com.hereliesaz.graffitixr.common.scene

/**
 * How a 3D surface looks (spec/3d-space.md, "How the surface looks"): pure colour resolution, in ARGB
 * ints so it needs no UI types.
 */
object SurfaceLook {
    /**
     * The reference grid's colour: the one source for the 2D `InfiniteGrid` and the surface mesh. There
     * is no user setting for it yet.
     */
    const val GRID_ARGB: Int = 0x33808080

    /** The surface mesh colour, or null when the grid overlay is off. */
    fun meshArgb(gridOn: Boolean, gridArgb: Int = GRID_ARGB): Int? = if (gridOn) gridArgb else null
}

@file:Suppress("MagicNumber", "MaxLineLength", "LongParameterList")

package com.hereliesaz.graffitixr.design.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/**
 * A test stand-in for the editor's chrome, in dp on a window [width] x [height] with a status bar of [statusBar]:
 * the pieces the real chrome registers (a top bar, a rail at each side, a floating toolbox, a docked panel), each
 * switchable. The real chrome is exercised in :app's MenuAvoidsRailsUiTest; this one lets the surfaces in
 * :core:design be tested without it.
 */
internal data class ChromeScene(
    val width: Float = 411f,
    val height: Float = 891f,
    val statusBar: Float = 24f,
    val topBar: Boolean = true,
    val startRail: Boolean = true,
    val endRail: Boolean = true,
    val toolbox: Boolean = false,
    val dockedPanel: Boolean = false,
    val mirrored: Boolean = false,
) {
    /** The safe area, below the status bar. */
    val safe get() = DropRect(0f, statusBar, width, height)

    /** Where the top bar ends, from the screen's top: what `LocalTopChromeBottom` is provided as (dp). */
    val topChromeBottom get() = statusBar + BAR_GAP + BAR_HEIGHT

    /** The obstacles in dp. */
    fun obstacles(): List<DropRect> = buildList {
        val top = statusBar + BAR_GAP
        if (topBar) add(DropRect(12f, top, width - 12f, top + BAR_HEIGHT))
        if (startRail) add(DropRect(12f, top + BAR_HEIGHT + 8f, 12f + RAIL, height - 70f))
        if (endRail) add(DropRect(width - 12f - RAIL, top + BAR_HEIGHT + 8f, width - 12f, height - 190f))
        if (toolbox) add(DropRect(width / 2f - 30f, 300f, width / 2f + 30f, 360f))
        if (dockedPanel) add(DropRect(width - 200f, top + BAR_HEIGHT + 4f, width, height))
    }.map { if (mirrored) it.mirror(width) else it }

    fun press(x: Float, y: Float): Offset = Offset(if (mirrored) width - x else x, y)

    companion object {
        const val BAR_GAP = 4f
        const val BAR_HEIGHT = 52f
        const val RAIL = 52f
    }
}

internal fun DropRect.mirror(width: Float) = DropRect(width - right, top, width - left, bottom)

internal fun DropRect.scale(d: Float) = DropRect(left * d, top * d, right * d, bottom * d)

internal fun Rect.toDropRect() = DropRect(left, top, right, bottom)

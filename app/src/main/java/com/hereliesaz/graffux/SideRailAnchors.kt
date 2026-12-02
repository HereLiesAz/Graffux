package com.hereliesaz.graffux

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.onGloballyPositioned
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.screenBounds

/**
 * Where the rails, the controls on them and the top bar's Adjust button are on screen (screen pixels), for the menus
 * that open
 * from one. The menus are placed from these (and clear of every other registered rail), never from a hard-coded side
 * or width. `MainActivity` and `MenuAvoidsRailsUiTest` both wire them through [toolRailAnchor], [layersRailAnchor]
 * and [adjustButtonAnchor], so what the test checks is what ships; `SideRailAnchorsWiringTest` and
 * `AdjustMenuWiringTest` fail if the app stops using them.
 */
@Stable
internal class SideRailAnchors {
    /**
     * The rail holding the brush size (the tool rail), wherever the rail designer put it; null until it has been laid
     * out, and while no rail holds the brush size (it is in the Adjust drop-down). Menus read [anchorOf].
     */
    var tools by mutableStateOf<DropRect?>(null)

    /** The bounds of each control now drawn on a rail, by [com.hereliesaz.graffitixr.common.model.RailControls] id. */
    val controls = mutableStateMapOf<String, DropRect>()

    /**
     * Where a menu that opens from control [id] hangs from: the control itself where it was placed on a rail, else
     * the Adjust button, whose drop-down holds every control no rail does. Null only while neither is laid out.
     */
    fun anchorOf(id: String): DropRect? = controls[id] ?: adjust

    /** The layers rail's bounds; null until it has been laid out. */
    var layers by mutableStateOf<DropRect?>(null)

    /** The top bar's Adjust button's bounds; null until it has been laid out. The Adjust drop-down hangs from it. */
    var adjust by mutableStateOf<DropRect?>(null)
}

/**
 * Reports this rail as the tool rail (the one holding the brush size). The anchor is cleared when the rail leaves
 * composition (the brush size moved elsewhere), so a menu never hangs from a rail that is gone.
 */
internal fun Modifier.toolRailAnchor(anchors: SideRailAnchors): Modifier = composed {
    DisposableEffect(anchors) { onDispose { anchors.tools = null } }
    onGloballyPositioned { anchors.tools = it.screenBounds() }
}

/**
 * Reports this control's bounds as control [id]'s ([SideRailAnchors.anchorOf]), and withdraws them when it leaves
 * composition, so a control moved to the drop-down falls back to the Adjust button at once.
 */
internal fun Modifier.railControlAnchor(anchors: SideRailAnchors, id: String): Modifier = composed {
    DisposableEffect(anchors, id) { onDispose { anchors.controls.remove(id) } }
    onGloballyPositioned { anchors.controls[id] = it.screenBounds() }
}

/** Reports this rail as the layers rail: the anchor of the menus that open from it. */
internal fun Modifier.layersRailAnchor(anchors: SideRailAnchors): Modifier =
    onGloballyPositioned { anchors.layers = it.screenBounds() }

/**
 * Reports this button as the Adjust button: the anchor of the Adjust drop-down ([AdjustMenu]). The anchor is cleared
 * when the button leaves composition, as the chrome registry's entries are, so a menu never hangs from a button
 * that is gone.
 */
internal fun Modifier.adjustButtonAnchor(anchors: SideRailAnchors): Modifier = composed {
    DisposableEffect(anchors) { onDispose { anchors.adjust = null } }
    onGloballyPositioned { anchors.adjust = it.screenBounds() }
}

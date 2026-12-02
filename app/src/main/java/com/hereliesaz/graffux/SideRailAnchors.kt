package com.hereliesaz.graffux

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.onGloballyPositioned
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.screenBounds

/**
 * Where the two side rails and the top bar's Adjust button are on screen (screen pixels), for the menus that open
 * from one. The menus are placed from these (and clear of every other registered rail), never from a hard-coded side
 * or width. `MainActivity` and `MenuAvoidsRailsUiTest` both wire them through [toolRailAnchor], [layersRailAnchor]
 * and [adjustButtonAnchor], so what the test checks is what ships; `SideRailAnchorsWiringTest` and
 * `AdjustMenuWiringTest` fail if the app stops using them.
 */
@Stable
internal class SideRailAnchors {
    /** The tool rail's bounds; null until it has been laid out. */
    var tools by mutableStateOf<DropRect?>(null)

    /** The layers rail's bounds; null until it has been laid out. */
    var layers by mutableStateOf<DropRect?>(null)

    /** The top bar's Adjust button's bounds; null until it has been laid out. The Adjust drop-down hangs from it. */
    var adjust by mutableStateOf<DropRect?>(null)
}

/** Reports this rail as the tool rail: the anchor of the menus that open from it. */
internal fun Modifier.toolRailAnchor(anchors: SideRailAnchors): Modifier =
    onGloballyPositioned { anchors.tools = it.screenBounds() }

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

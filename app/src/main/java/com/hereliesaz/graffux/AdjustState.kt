package com.hereliesaz.graffux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.photo.PhotoAdjustment
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import com.hereliesaz.graffitixr.design.components.DropRect

/**
 * Whether the Adjust drop-down is open and the tab it shows. The tab is kept when it shuts, so the next opening
 * returns to it. `MainActivity` drives every opening and closing through these functions, and `AdjustHostUiTest`
 * drives them as it does.
 */
@Stable
internal class AdjustState(open: Boolean = false, tab: PhotoTab? = null) {
    var open by mutableStateOf(open)
        private set
    var tab by mutableStateOf(tab)

    fun close() {
        open = false
    }

    /** The button: shuts it when it is open, else [makeWay] (the other menus shut) and opens it. */
    fun toggle(makeWay: () -> Unit) {
        if (open) {
            open = false
        } else {
            makeWay()
            open = true
        }
    }

    /**
     * The layer menu's Adjust row: always opens, never toggles (the row was just picked), after [makeWay] shuts the
     * other menus. [tab] is the targeted layer's own tab when that layer is an adjustment layer; null keeps the last
     * tab used. The target layer itself is the active layer, which the menu row selects first.
     */
    fun openForLayer(tab: PhotoTab?, makeWay: () -> Unit) {
        makeWay()
        if (tab != null) this.tab = tab
        open = true
    }

    /** An adjustment layer's tile: open on that layer's tab. */
    fun openOn(tab: PhotoTab) {
        this.tab = tab
        open = true
    }

    companion object {
        val Saver: Saver<AdjustState, Any> = listSaver(
            save = { listOf(it.open, it.tab?.key ?: "") },
            restore = { AdjustState(it[0] as Boolean, PhotoTab.ofKey(it[1] as String)) },
        )
    }
}

@Composable
internal fun rememberAdjustState(): AdjustState = rememberSaveable(saver = AdjustState.Saver) { AdjustState() }

/**
 * The Adjust drop-down as the editor shows it: [AdjustMenu] while [state] is open and the screen is not hidden for
 * capture, shut by picking any tool ([activeTool]) and by any other menu opening ([otherMenuOpen]). [adjustment] finds
 * the active layer's adjustment for a tab's tool.
 */
@Suppress("LongParameterList", "FunctionNaming")
@Composable
internal fun AdjustHost(
    state: AdjustState,
    activeTool: Tool,
    otherMenuOpen: Boolean,
    hideUiForCapture: Boolean,
    anchor: DropRect?,
    adjustment: (PhotoTool) -> PhotoAdjustment?,
    actions: PhotoActions,
    drag: PhotoDrag,
    sheet: PhotoSheetState,
    crop: CropContext?,
    retouch: RetouchContext?,
    modifier: Modifier = Modifier,
    tools: (@Composable () -> Unit)? = null,
) {
    // Any tool picked shuts it: it is a mode of its own.
    LaunchedEffect(activeTool) { if (activeTool != Tool.NONE) state.close() }
    // The other way round: opening any other menu shuts it.
    LaunchedEffect(otherMenuOpen) { if (otherMenuOpen) state.close() }
    if (state.open && !hideUiForCapture) {
        Box(modifier.fillMaxSize()) {
            AdjustMenu(
                anchor = anchor,
                tab = state.tab,
                adjustment = state.tab?.tool?.let(adjustment),
                actions = actions,
                drag = drag,
                state = sheet,
                crop = crop,
                retouch = retouch,
                onSelectTab = { state.tab = it },
                tools = tools,
            )
        }
    }
}

@file:Suppress("MaxLineLength", "LongMethod")

package com.hereliesaz.graffux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.photo.PhotoTool
import com.hereliesaz.graffitixr.design.components.ChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.LocalTopChromeBottom

/**
 * The editor's rail chrome composed as MainActivity composes it, with the production pieces and the real state
 * holders: [ConfiguredRails] from a layout, the top bar, the layers rail, the Adjust drop-down through the production
 * [AdjustHost] and [AdjustRailTools], one [ChromeObstacles] registry and one [SideRailAnchors]. Only the editor's
 * view-model is a recording fake (it needs Hilt and the engine). The tests move [layout], [rightHanded] and [ui]
 * and read what the real rails did.
 */
internal class RailTestHarness(initial: RailLayout = RailLayout.DEFAULT) {
    var layout by mutableStateOf(initial)
    var rightHanded by mutableStateOf(true)
    var ui by mutableStateOf(
        EditorUiState(layers = listOf(Layer("a", "A")), activeLayerId = "a", undoCount = 1),
    )
    var showLayersRail by mutableStateOf(true)
    var panelDocked by mutableStateOf(false)

    val picked = mutableListOf<Tool>()
    val groups = mutableListOf<CarouselCategory>()
    var brushMenus = 0
    var meshMenus = 0
    var resets = 0

    val registry = ChromeObstacles()
    val anchors = SideRailAnchors()
    val adjust = AdjustState()
    private val photoActions = object : PhotoActions {
        override fun gestureStart(tool: PhotoTool) = Unit
        override fun slider(tool: PhotoTool, slider: PhotoSlider, value: Float) = Unit
        override fun gestureEnd() = Unit
        override fun resetSlider(tool: PhotoTool, slider: PhotoSlider) = Unit
        override fun reset(tool: PhotoTool) = Unit
        override fun compare(comparing: Boolean) = Unit
    }
    private val drag = PhotoDrag()
    private val sheet = PhotoSheetState()

    val actions = object : ToolRailActions {
        override fun setActiveTool(tool: Tool) { picked += tool; ui = ui.copy(activeTool = tool) }
        override fun onColorClicked() = Unit
        override fun resetViewport() { resets++; ui = ui.copy(viewportZoom = 1f) }
        override fun onUndoClicked() = Unit
        override fun onRedoClicked() = Unit
        override fun setBrushSize(size: Float) = Unit
        override fun setBrushFeathering(feathering: Float) = Unit
    }

    /** What MainActivity builds, minus the sheet and the menus the rails open (recorded instead). */
    private val callbacks = ToolRailCallbacks(
        onToolOptions = {},
        onToolGroup = { groups += it; adjust.close() },
        onBrushMenu = { brushMenus++ },
        onAdjust = { adjust.toggle {} },
        adjustAnchor = Modifier.adjustButtonAnchor(anchors),
        onMeshMenu = { meshMenus++ },
    )

    @Composable
    fun Content(extra: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) {
        CompositionLocalProvider(
            LocalChromeObstacles provides registry,
            LocalTopChromeBottom provides rememberTopChromeBottom(),
        ) {
            val around = railSurroundings(
                rightHanded = rightHanded,
                layersRailShown = showLayersRail,
                panelDocked = panelDocked,
                gizmoClearance = 0.dp,
            )
            // As MainActivity does: one drawable layout, handed to the rails and to the drop-down alike.
            val shown = visibleRailLayout(layout, around)
            Box(Modifier.fillMaxSize()) {
                AdjustHost(
                    state = adjust, activeTool = ui.activeTool, otherMenuOpen = false, hideUiForCapture = false,
                    anchor = anchors.adjust, adjustment = { null }, actions = photoActions,
                    drag = drag, sheet = sheet, crop = null, retouch = null,
                    tools = { AdjustRailTools(shown, actions, ui, emptySet(), emptySet(), callbacks) },
                )
                ChromeSafeArea {
                    ConfiguredRails(
                        layout = shown,
                        rightHanded = rightHanded,
                        vm = actions,
                        uiState = ui,
                        lit = emptySet(),
                        secondary = emptySet(),
                        callbacks = callbacks,
                        anchors = anchors,
                        around = around,
                    )
                    EditorTopBar(
                        vm = actions, uiState = ui, lit = emptySet(), secondary = emptySet(), callbacks = callbacks,
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                    if (showLayersRail) {
                        val layerCorner = if (rightHanded) Alignment.TopEnd else Alignment.TopStart
                        // As MainActivity does: with a panel docked the layers rail stands beside the tool rail.
                        val toolCorner = if (rightHanded) Alignment.TopStart else Alignment.TopEnd
                        LayersRail(
                            layers = ui.layers, activeLayerId = ui.activeLayerId, secondary = emptySet(),
                            expansion = emptyMap(),
                            callbacks = LayersRailCallbacks({}, {}, { _, _ -> }, { _, _ -> }, {}),
                            historyActions = actions, undoCount = 1, redoCount = 0,
                            modifier = (
                                if (panelDocked) {
                                    Modifier.align(toolCorner)
                                        .padding(horizontal = RailSideInset + RailWidth + RailSideInset)
                                        .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                                } else {
                                    Modifier.align(layerCorner)
                                        .padding(horizontal = RailSideInset)
                                        .padding(top = LayersRailTopInset, bottom = RailWidth + RailEdgeGap * 2)
                                }
                                ).layersRailAnchor(anchors),
                        )
                    }
                }
                extra()
            }
        }
    }
}

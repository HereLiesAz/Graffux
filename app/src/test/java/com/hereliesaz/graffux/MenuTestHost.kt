@file:Suppress("MaxLineLength", "LongMethod", "LongParameterList")

package com.hereliesaz.graffux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm
import com.hereliesaz.graffitixr.common.photo.PhotoTool

/** Recording fakes for the menu's photo page and Layer knobs: the view-model they front needs Hilt and the engine. */
internal class RecordingPhotoActions : PhotoActions {
    val sliders = mutableListOf<Triple<PhotoTool, PhotoSlider, Float>>()
    override fun gestureStart(tool: PhotoTool) = Unit
    override fun slider(tool: PhotoTool, slider: PhotoSlider, value: Float) { sliders += Triple(tool, slider, value) }
    override fun gestureEnd() = Unit
    override fun resetSlider(tool: PhotoTool, slider: PhotoSlider) = Unit
    override fun reset(tool: PhotoTool) = Unit
    override fun compare(comparing: Boolean) = Unit
}

internal class RecordingKnobActions : LayerKnobActions {
    val calls = mutableListOf<String>()
    override fun start() { calls += "start" }
    override fun end() { calls += "end" }
    override fun opacity(value: Float) { calls += "opacity=$value" }
    override fun brightness(value: Float) { calls += "brightness=$value" }
    override fun contrast(value: Float) { calls += "contrast=$value" }
    override fun saturation(value: Float) { calls += "saturation=$value" }
}

/**
 * The one menu composed as MainActivity composes it (the [SheetDropDown] hung from [anchors]`.menu`, a
 * [BottomCarousel] over [carouselMenuSections] with the control rows of [menuControlEntries] and the real
 * [MenuControls], the photo page with [PhotoPanel] and the Layer knobs), with the production pieces and no
 * view-model. `SheetDropDownWiringTest` and `MenuWiringTest` fail if MainActivity stops composing these.
 */
@Suppress("FunctionNaming")
@Composable
internal fun UnifiedMenuStack(
    ui: CarouselUi,
    onUi: (CarouselUi) -> Unit,
    uiState: EditorUiState,
    shownLayout: RailLayout,
    vm: ToolRailActions,
    callbacks: ToolRailCallbacks,
    anchors: SideRailAnchors,
    photoActions: PhotoActions = remember { RecordingPhotoActions() },
    knobActions: LayerKnobActions = remember { RecordingKnobActions() },
    drag: PhotoDrag = remember { PhotoDrag() },
    surfaceId: Any? = null,
) {
    if (!ui.sheetOpen) return
    val photoSheet = remember { PhotoSheetState() }
    Box(Modifier.fillMaxSize()) {
        SheetDropDown(
            open = ui.sheetOpen,
            anchor = anchors.menu,
            onOpenChange = { onUi(ui.copy(sheetOpen = it, showingCarousel = false)) },
            stages = sheetStagesFor({ ui }, onUi, designMode = false, wheelOnRight = true, listMode = true),
            cardDrawn = { !drag.active },
            surfaceKind = ui.menuSurfaceKind(uiState.activeTool),
            surfaceId = surfaceId,
        ) {
            val labels = rememberMenuControlLabels(uiState.brushSize.toInt(), 0)
            val rows = menuControlEntries(visibleRailControls(shownLayout.unassigned, uiState), uiState, labels)
            val groups = CarouselCategory.entries.filter { it.isToolGroup }.associateWith {
                toolGroupCarouselEntries(it, uiState) + rows[it].orEmpty()
            }
            val controls = rememberMenuControls(vm, callbacks)
            val inputs = CarouselInputs(
                activeTool = uiState.activeTool, activeBrushName = null,
                builtInBrushes = BuiltInBrushes.presets, customBrushes = emptyList(), extensionBrushes = emptyList(),
                stabilizerLevel = 0, stabilizerAlgorithm = StabilizerAlgorithm.STREAMLINE,
                smudgeMode = com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine.Mode.DULLING,
                selectionShape = uiState.selectionShape,
                groupEntries = groups.values.flatten(),
            )
            val sections = carouselMenuSections(inputs, groups)
            val tab = selectedTabGroup(sections, ui.tab, ui.category)
            BottomCarousel(
                photo = PhotoPage(drag) { photoTab ->
                    PhotoPanel(
                        tab = photoTab,
                        adjustment = null,
                        actions = photoActions,
                        drag = drag,
                        state = photoSheet,
                        knobs = LayerKnobsContext(
                            LayerKnobs.of(uiState.layers.find { it.id == uiState.activeLayerId }), knobActions,
                        ),
                    )
                },
                ui = ui,
                onUiChange = onUi,
                content = CarouselContent(
                    entries = tab?.entries.orEmpty(),
                    brushColor = Color.Magenta,
                    secondaryColor = Color.White,
                    extensionPreviews = emptyMap(),
                    rowModifier = { entry -> controls.rowModifier(entry, uiState) },
                    onLongClick = { entry -> controls.onLongClick(entry, uiState) },
                ),
                onEntryClick = { entry ->
                    when (val action = entry.action) {
                        is CarouselAction.PickTool ->
                            vm.setActiveTool(if (uiState.activeTool == action.tool) Tool.NONE else action.tool)
                        is CarouselAction.RailControl -> controls.run(entry, uiState)
                        else -> Unit
                    }
                },
                onToggleFavorite = {},
                tabs = sections,
                selectedTab = tab?.key,
                inSheetSets = true,
            )
            controls.Popup()
        }
    }
}

/** The state a test host keeps for the menu: what MainActivity keeps in `carouselUi`. */
internal class MenuHostState {
    var ui by mutableStateOf(CarouselUi(CarouselCategory.BRUSHES, sheetOpen = false, showingCarousel = false))
}

/**
 * The menu's photo page composed as MainActivity composes it ([SheetDropDown], [BottomCarousel] with [PhotoPage] and
 * [PhotoPanel]) on [tab] (null: the set list alone), hung from [anchor]. [onSelectTab] hears a photo set picked.
 */
@Suppress("FunctionNaming")
@Composable
internal fun PhotoMenuStack(
    tab: PhotoTab?,
    onSelectTab: (PhotoTab) -> Unit,
    adjustment: com.hereliesaz.graffitixr.common.photo.PhotoAdjustment?,
    actions: PhotoActions,
    drag: PhotoDrag,
    state: PhotoSheetState,
    anchor: com.hereliesaz.graffitixr.design.components.DropRect?,
    crop: CropContext? = null,
    retouch: RetouchContext? = null,
    knobs: LayerKnobsContext? = null,
) {
    val ui = CarouselUi(CarouselCategory.PHOTO, sheetOpen = true, tab = tab?.key, showingCarousel = tab != null)
    SheetDropDown(
        open = true, anchor = anchor, onOpenChange = {}, cardDrawn = { !drag.active },
        stages = sheetStagesFor({ ui }, {}, designMode = false, wheelOnRight = true, listMode = true),
    ) {
        val inputs = CarouselInputs(
            activeTool = Tool.NONE, activeBrushName = null, builtInBrushes = BuiltInBrushes.presets,
            customBrushes = emptyList(), extensionBrushes = emptyList(), stabilizerLevel = 0,
            stabilizerAlgorithm = StabilizerAlgorithm.STREAMLINE,
            smudgeMode = com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine.Mode.DULLING,
            selectionShape = com.hereliesaz.graffitixr.common.model.SelectionShape.RECTANGLE,
        )
        val sections = carouselMenuSections(inputs, emptyMap())
        BottomCarousel(
            photo = PhotoPage(drag) { shown ->
                PhotoPanel(shown, adjustment, actions, drag, state = state, crop = crop, retouch = retouch, knobs = knobs)
            },
            ui = ui,
            onUiChange = { next -> PhotoTab.ofKey(next.tab)?.let(onSelectTab) },
            content = CarouselContent(
                entries = emptyList(), brushColor = Color.Magenta, secondaryColor = Color.White,
                extensionPreviews = emptyMap(),
            ),
            onEntryClick = {},
            onToggleFavorite = {},
            tabs = sections,
            selectedTab = tab?.key,
            inSheetSets = true,
        )
    }
}

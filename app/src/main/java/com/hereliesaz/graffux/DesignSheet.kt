@file:Suppress("MagicNumber", "FunctionNaming", "LongParameterList", "LongMethod", "MatchingDeclarationName", "MaxLineLength", "TooManyFunctions", "CyclomaticComplexMethod")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.LayerType
import com.hereliesaz.graffitixr.common.model.Rect
import com.hereliesaz.graffitixr.common.model.ShapeKind
import com.hereliesaz.graffitixr.common.model.ShapeToolMode
import com.hereliesaz.graffitixr.common.model.isFrame
import com.hereliesaz.graffitixr.design.theme.RobotoCondensedFamily
import com.hereliesaz.graffitixr.feature.editor.EditorViewModel
import com.hereliesaz.graffitixr.design.components.chromeObstacle

/*
 * The design tools' properties (the mockup's "Design tools" row). The rail's Frame circle puts the
 * Frame tool in hand; the properties of the selected layer then show either in the sheet's drop-down,
 * one tab at a time above the design tab list (phones, and tablets set to "Drop-down"), or all at
 * once in a 320dp side panel (tablets and desktop by default). Both draw the same sections.
 */

/** The design sheet's tabs, in the mockup's order, under the type heading each sits under. */
internal enum class DesignTab(val label: String, val section: String, @androidx.annotation.StringRes val labelRes: Int? = null) {
    /** The first tab is the Shape tool's: its label is a resource (the rail calls the tool "Shape"). */
    FRAME("", "LAYOUT", com.hereliesaz.graffitixr.design.R.string.rail_shape),
    CONSTRAINTS("Constraints", "LAYOUT"),
    FILL("Fill", "STYLE"),
    STROKE("Stroke", "STYLE"),
    TEXT("Text", "STYLE"),
    COMPONENTS("Components", "COMPONENT"),
    EXPORT("Export", "HANDOFF"),
    ;

    val key: String get() = "design.${name.lowercase()}"

    companion object {
        fun ofKey(key: String?): DesignTab? = entries.firstOrNull { it.key == key }
    }
}

/** The tabs this build offers. */
internal val DESIGN_TABS: List<DesignTab> = DesignTab.entries

/** The design tab list's sections, drawn by [CarouselTabList] as it draws the brush packs. */
@Composable
internal fun designTabSections(tabs: List<DesignTab> = DESIGN_TABS): List<CarouselTabSection> =
    tabs.groupBy { it.section }.map { (section, inSection) ->
        CarouselTabSection(section, inSection.map { CarouselTabGroup(it.key, it.labelRes?.let { r -> stringResource(r) } ?: it.label, CarouselCategory.BRUSHES, emptyList()) })
    }

/** The selected layer, as the properties read it. Null fields show a dash and are not editable. */
internal data class DesignTarget(
    val id: String,
    val name: String,
    /** FRAME, VECTOR, TEXT, LAYER or GROUP: the panel header's kind line. */
    val kind: String,
    val box: Rect?,
    val rotation: Float,
    val opacityPercent: Float,
    /** A frame's or a rectangle's corner radius; null for a layer that has none. */
    val radius: Float?,
    val isFrame: Boolean,
    val clipsContent: Boolean,
    val fillArgb: Long?,
    /** Constraints, style links and component links (the constraints, styles and components panels). */
    val links: DesignLinks? = null,
)

/** [layer] as the properties panel shows it, its box measured by [box]. */
internal fun designTargetOf(layer: Layer, box: Rect?): DesignTarget {
    val rect = layer.shapes.firstOrNull { it.kind == ShapeKind.RECTANGLE }
    return DesignTarget(
        id = layer.id,
        name = layer.name,
        kind = when {
            layer.isFrame -> "FRAME"
            layer.textParams != null -> "TEXT"
            layer.shapes.isNotEmpty() -> "VECTOR"
            layer.type == LayerType.GROUP -> "GROUP"
            else -> "LAYER"
        },
        box = box,
        rotation = layer.rotationZ,
        opacityPercent = layer.opacity * 100f,
        radius = when {
            layer.isFrame -> layer.frameRadius
            rect != null -> rect.cornerRadius
            else -> null
        },
        isFrame = layer.isFrame,
        clipsContent = layer.clipsContent,
        fillArgb = layer.frameFillArgb,
    )
}

/** The selected layer of [state] as a [DesignTarget], or null with nothing selected. */
internal fun designTargetIn(state: EditorUiState, box: (String) -> Rect?): DesignTarget? =
    state.layers.firstOrNull { it.id == state.activeLayerId }
        ?.let { designTargetOf(it, box(it.id)).copy(links = designLinksOf(it, state.layers)) }

/** The editor calls the design properties make, as an interface tests can fake. */
internal interface DesignActions {
    fun setBox(x: Float, y: Float, width: Float, height: Float)
    fun setRotation(degrees: Float)
    fun setOpacityPercent(percent: Float)
    fun setRadius(radius: Float)
    fun setClip(clips: Boolean)
    fun setFill(argb: Long?)
    fun fillWithColorInHand()
    fun addFrame()

    /** Picks what the Shape tool draws. */
    fun setShapeMode(mode: ShapeToolMode) {}

    /** Adds the current mode's shape without a drag: the non-gesture route to drawing one. */
    fun addShape() {}
}

internal fun EditorViewModel.designActions(): DesignActions = object : DesignActions {
    override fun setBox(x: Float, y: Float, width: Float, height: Float) = onSetLayerBox(x, y, width, height)
    override fun setRotation(degrees: Float) = onSetLayerRotation(degrees)
    override fun setOpacityPercent(percent: Float) = onSetLayerOpacityPercent(percent)
    override fun setRadius(radius: Float) = onSetCornerRadius(radius)
    override fun setClip(clips: Boolean) = onSetFrameClip(clips)
    override fun setFill(argb: Long?) = onSetFrameFill(argb)
    override fun fillWithColorInHand() = onFillFrameWithActiveColor()
    override fun addFrame() = onAddFrame()
    override fun setShapeMode(mode: ShapeToolMode) = onSetShapeToolMode(mode)
    override fun addShape() = onAddShape()
}

/** The sheet's sizes, the same as the menu's (PhotoSheetStyle). */
private val SheetHeaderHeight = Gx.Hit.Min
private val SheetBodyHeight = 240.dp
private val SheetBodyFade = 28.dp

/**
 * What the sheet holds with the Frame tool in hand: the open tab's controls for the selected
 * layer (a header with its name, then a 240dp body that scrolls) below the design set table.
 * Swiped down to its first stage, only the table.
 */
@Composable
internal fun DesignSheetBody(
    tab: DesignTab?,
    showingControls: Boolean,
    target: DesignTarget?,
    actions: DesignActions,
    onSelectTab: (DesignTab) -> Unit,
    modifier: Modifier = Modifier,
    library: DesignLibrary = DesignLibrary(),
    libraryActions: DesignLibraryActions? = null,
    export: DesignExportContext? = null,
    shapeMode: ShapeToolMode = ShapeToolMode.DEFAULT,
) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // The set picker is a table above the active options, not a wheel below them.
        CarouselTabList(designTabSections(), tab?.key, onSelect = { group -> DesignTab.ofKey(group.key)?.let(onSelectTab) })
        if (showingControls && tab != null) {
            Column(Modifier.widthIn(max = 390.dp).fillMaxWidth().testTag("design.panel.${tab.key}")) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = SheetHeaderHeight).padding(start = StageHeaderStart, end = Gx.Space.s12),
                ) {
                    Text(
                        target?.name ?: "Frames",
                        color = DesignInk.Ink,
                        fontSize = Gx.Type.Body,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = RobotoCondensedFamily,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).testTag("design.title"),
                    )
                    if (target == null) DesignChip("Add frame", on = false, toggle = false, tag = "design.addFrame", onClick = actions::addFrame)
                }
                Spacer(Modifier.height(Gx.Space.s4))
                Box(Modifier.fillMaxWidth().height(SheetBodyHeight).fadeBottom()) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (tab == DesignTab.FRAME) ShapeModeRow(shapeMode, actions, Modifier.padding(horizontal = Gx.Space.s16))
                        if (tab == DesignTab.EXPORT && export != null) {
                            ExportSection(export.targetName, export.hasFrames, export.actions, DesignDensity.SHEET)
                        } else if (target == null) {
                            DesignEmpty()
                        } else {
                            val links = target.links
                            when {
                                tab == DesignTab.FRAME -> {
                                    FrameSection(target, actions, DesignDensity.SHEET)
                                    // The mockup's Properties board: the pins and the shape's
                                    // fill and stroke follow the fields in the Frame tab.
                                    if (links != null && libraryActions != null) {
                                        if (links.constraints != null) ConstraintsSection(links, libraryActions, DesignDensity.SHEET)
                                        if (links.hasShape) PaintSummary(links, library)
                                    }
                                }
                                links == null || libraryActions == null -> Unit
                                tab == DesignTab.CONSTRAINTS -> ConstraintsSection(links, libraryActions, DesignDensity.SHEET)
                                tab == DesignTab.FILL && target.isFrame -> FrameFillRow(target, actions)
                                tab == DesignTab.FILL -> ColorStylesSection(false, links, library, libraryActions, DesignDensity.SHEET)
                                tab == DesignTab.STROKE -> ColorStylesSection(true, links, library, libraryActions, DesignDensity.SHEET)
                                tab == DesignTab.TEXT -> TextStylesSection(links, library, libraryActions, DesignDensity.SHEET)
                                tab == DesignTab.COMPONENTS -> ComponentsSection(links, library, libraryActions, DesignDensity.SHEET)
                                else -> Unit
                            }
                        }
                    }
                }
                Spacer(Modifier.height(Gx.Space.s8))
            }
        }
    }
}

/**
 * What the Shape tool draws: the modes as radio chips (the route to the type menu that needs no
 * long-press), then, in a shape mode, an Add button that drops that shape at the default size with no
 * pointer input. Scrolls sideways when the chips are wider than the row.
 */
@Composable
internal fun ShapeModeRow(mode: ShapeToolMode, actions: DesignActions, modifier: Modifier = Modifier) {
    val group = stringResource(com.hereliesaz.graffitixr.design.R.string.shape_mode_group)
    Row(
        horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .semantics { contentDescription = group }
            .testTag("design.shapeModes"),
    ) {
        ShapeToolMode.OFFERED.forEach { option ->
            DesignChip(
                stringResource(shapeModeName(option)),
                on = option == mode,
                tag = "design.shapeMode.${option.name.lowercase()}",
                role = Role.RadioButton,
                onClick = { actions.setShapeMode(option) },
            )
        }
        if (mode.drawsShape) {
            DesignChip(
                stringResource(com.hereliesaz.graffitixr.design.R.string.shape_add),
                on = false,
                toggle = false,
                tag = "design.addShape",
                onClick = actions::addShape,
            )
        }
    }
}

@Composable
private fun DesignEmpty() {
    Text(
        stringResource(R.string.design_nothing_selected),
        color = DesignInk.Muted,
        fontSize = Gx.Type.Body,
        fontFamily = RobotoCondensedFamily,
        modifier = Modifier.padding(horizontal = Gx.Space.s16, vertical = Gx.Space.s12).testTag("design.empty"),
    )
}

/** The body's last 28dp fade out, as the mockup's mask does. */
private fun Modifier.fadeBottom(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = SheetBodyFade.toPx()
        drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - fade, endY = size.height),
            topLeft = Offset(0f, size.height - fade),
            size = androidx.compose.ui.geometry.Size(size.width, fade),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * The Frame section: position and size, rotation, corner radius and opacity, then a frame's own
 * clip and fill. In the sheet (the mockup's Properties board) the fields run four to a row; in the
 * side panel (its Tablet · properties side panel board) two to a row, under a "Shape" heading.
 */
@Composable
internal fun FrameSection(target: DesignTarget, actions: DesignActions, density: DesignDensity) {
    val box = target.box
    fun setX(v: Float) = box?.let { actions.setBox(v, it.y, it.width, it.height) }
    fun setY(v: Float) = box?.let { actions.setBox(it.x, v, it.width, it.height) }
    fun setW(v: Float) = box?.let { actions.setBox(it.x, it.y, v, it.height) }
    fun setH(v: Float) = box?.let { actions.setBox(it.x, it.y, it.width, v) }
    if (density == DesignDensity.SHEET) {
        Column {
            FieldRow {
                DesignNumberField("X", box?.x, density, "design.x", { setX(it) }, Modifier.weight(1f))
                DesignNumberField("Y", box?.y, density, "design.y", { setY(it) }, Modifier.weight(1f))
                DesignNumberField("W", box?.width, density, "design.w", { setW(it) }, Modifier.weight(1f))
                DesignNumberField("H", box?.height, density, "design.h", { setH(it) }, Modifier.weight(1f))
            }
            FieldRow {
                DesignNumberField("°", target.rotation, density, "design.rotation", actions::setRotation, Modifier.weight(1f))
                DesignNumberField("R", target.radius, density, "design.radius", actions::setRadius, Modifier.weight(1f))
                DesignNumberField("%", target.opacityPercent, density, "design.opacity", actions::setOpacityPercent, Modifier.weight(1f))
                Spacer(Modifier.weight(1f))
            }
            if (target.isFrame) {
                DesignRow("Clip", density) {
                    DesignChoice(listOf(true to "Clip", false to "Show all"), target.clipsContent, "design.clip", actions::setClip)
                }
                DesignRow("Fill", density) { FillControls(target, actions, density) }
            }
        }
    } else {
        DesignPanelSection("design.section.frame") {
            DesignSectionHeader(stringResource(com.hereliesaz.graffitixr.design.R.string.rail_shape))
            PanelGrid(
                listOf(
                    Triple("X", box?.x) { v: Float -> setX(v) },
                    Triple("Y", box?.y) { v: Float -> setY(v) },
                    Triple("W", box?.width) { v: Float -> setW(v) },
                    Triple("H", box?.height) { v: Float -> setH(v) },
                    Triple("°", target.rotation, actions::setRotation),
                    Triple("R", target.radius, actions::setRadius),
                ),
            )
            if (target.isFrame) {
                DesignRow("Clip", density) {
                    DesignChoice(listOf(true to "Clip", false to "Show all"), target.clipsContent, "design.clip", actions::setClip)
                }
            }
        }
        if (target.isFrame) {
            DesignPanelSection("design.section.fill") {
                DesignSectionHeader("Fill", action = "+", actionLabel = "Fill with the colour in hand", onAction = actions::fillWithColorInHand)
                FillControls(target, actions, density)
            }
        }
    }
}

/** A frame's fill in the sheet's Fill tab. */
@Composable
private fun FrameFillRow(target: DesignTarget, actions: DesignActions) {
    DesignRow("Fill", DesignDensity.SHEET) { FillControls(target, actions, DesignDensity.SHEET) }
}

@Composable
private fun FieldRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = Gx.Hit.Min).padding(horizontal = Gx.Space.s16),
        content = content,
    )
}

@Composable
private fun PanelGrid(fields: List<Triple<String, Float?, (Float) -> Unit>>) {
    fields.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8), modifier = Modifier.fillMaxWidth()) {
            pair.forEach { (label, value, onCommit) ->
                val tag = when (label) {
                    "°" -> "design.rotation"
                    "R" -> "design.radius"
                    else -> "design.${label.lowercase()}"
                }
                DesignNumberField(label, value, DesignDensity.PANEL, tag, onCommit, Modifier.weight(1f))
            }
        }
    }
}

/** A frame's fill: its swatch and hex, the colour in hand, or none. */
@Composable
private fun FillControls(target: DesignTarget, actions: DesignActions, density: DesignDensity) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
        DesignSwatch(target.fillArgb, if (density == DesignDensity.SHEET) 28.dp else 20.dp)
        Text(
            target.fillArgb?.let(::designHex) ?: "None",
            color = DesignInk.Ink,
            fontSize = density.fontSize.sp,
            fontFamily = RobotoCondensedFamily,
            modifier = Modifier.widthIn(min = Gx.Hit.Large).testTag("design.fill.value"),
        )
        if (density == DesignDensity.SHEET) {
            DesignChip("Colour", on = false, toggle = false, tag = "design.fill.color", onClick = actions::fillWithColorInHand)
        }
        if (target.fillArgb != null) DesignChip("None", on = false, toggle = false, tag = "design.fill.none", onClick = { actions.setFill(null) })
    }
}

/** Where the properties show on a tablet or desktop (a phone always uses the sheet's drop-down). */
internal enum class PropertiesPlacement(val key: String, val label: String) {
    SIDE_PANEL("side_panel", "Side panel"),
    DROP_DOWN("drop_down", "Drop-down"),
    ;

    companion object {
        /** The key a stored choice had before the sheet became a drop-down. */
        private const val LEGACY_SHEET_KEY = "bottom_sheet"

        fun ofKey(key: String?): PropertiesPlacement? =
            if (key == LEGACY_SHEET_KEY) DROP_DOWN else entries.firstOrNull { it.key == key }

        /**
         * The placement in effect: phones keep the sheet's drop-down whatever is stored; a tablet or
         * desktop (smallest width 600dp and up) takes the stored choice, the side panel by default.
         */
        fun resolve(stored: String?, smallestWidthDp: Int): PropertiesPlacement =
            if (smallestWidthDp < TABLET_MIN_WIDTH_DP) DROP_DOWN else ofKey(stored) ?: SIDE_PANEL

        const val TABLET_MIN_WIDTH_DP = 600
    }
}

/** The side panel's width. */
internal val PropertiesPanelWidth = 320.dp

/**
 * The properties side panel (the mockup's "Tablet · properties side panel" board): the selected
 * layer's kind and name, the Design tab, every section stacked and scrolling, and at its foot the
 * "Show properties in" setting. The logo menu keeps its corner, over the panel's header, which
 * leaves it room ([logoClearance]).
 */
@Composable
internal fun PropertiesPanel(
    target: DesignTarget?,
    actions: DesignActions,
    placement: PropertiesPlacement,
    onPlacement: (PropertiesPlacement) -> Unit,
    modifier: Modifier = Modifier,
    logoClearance: androidx.compose.ui.unit.Dp = Gx.Hit.Large,
    library: DesignLibrary = DesignLibrary(),
    libraryActions: DesignLibraryActions? = null,
    export: DesignExportContext? = null,
    shapeMode: ShapeToolMode = ShapeToolMode.DEFAULT,
) {
    Column(
        modifier
            .width(PropertiesPanelWidth)
            .chromeObstacle()
            .background(DesignInk.Panel)
            .drawStartRule()
            .testTag("design.sidePanel"),
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = Gx.Space.s16, end = logoClearance),
        ) {
            Text(
                target?.kind ?: "DESIGN",
                color = DesignInk.Faint,
                fontSize = Gx.Type.Label,
                letterSpacing = 0.88.sp,
                fontFamily = com.hereliesaz.graffitixr.design.theme.RobotoMonoFamily,
            )
            Text(
                target?.name ?: "Nothing selected",
                color = DesignInk.Ink,
                fontSize = Gx.Type.Title,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = RobotoCondensedFamily,
                maxLines = 1,
                modifier = Modifier.testTag("design.sidePanel.name"),
            )
        }
        Row(Modifier.padding(start = Gx.Space.s16, end = Gx.Space.s16, bottom = Gx.Space.s12), horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
            DesignChip("Design", on = true, tag = "design.sidePanel.tab.design", onClick = {}, height = 36.dp)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            ShapeModeRow(shapeMode, actions, Modifier.padding(horizontal = Gx.Space.s16))
            if (target == null) {
                DesignPanelSection("design.section.empty") {
                    DesignSectionHeader("Frames", action = "+", actionLabel = "Add a frame", onAction = actions::addFrame)
                    Text(
                        stringResource(R.string.design_nothing_selected),
                        color = DesignInk.Muted,
                        fontSize = Gx.Type.Body,
                        fontFamily = RobotoCondensedFamily,
                    )
                }
            } else {
                FrameSection(target, actions, DesignDensity.PANEL)
                val links = target.links
                if (links != null && libraryActions != null) {
                    ConstraintsSection(links, libraryActions, DesignDensity.PANEL)
                    if (links.hasShape) {
                        ColorStylesSection(false, links, library, libraryActions, DesignDensity.PANEL)
                        ColorStylesSection(true, links, library, libraryActions, DesignDensity.PANEL)
                    }
                    if (links.isText) TextStylesSection(links, library, libraryActions, DesignDensity.PANEL)
                    ComponentsSection(links, library, libraryActions, DesignDensity.PANEL)
                }
            }
            if (export != null) ExportSection(export.targetName, export.hasFrames, export.actions, DesignDensity.PANEL)
        }
        PlacementSetting(placement, onPlacement)
    }
}

/** "Show properties in: Side panel / Drop-down", the panel's foot (and a Settings row). */
@Composable
internal fun PlacementSetting(placement: PropertiesPlacement, onPlacement: (PropertiesPlacement) -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Gx.Space.s4),
        modifier = modifier.fillMaxWidth().drawTopRuleFull().padding(start = Gx.Space.s16, end = Gx.Space.s12, top = Gx.Space.s8, bottom = Gx.Space.s8).testTag("design.placement"),
    ) {
        Text(stringResource(R.string.design_show_properties_in), color = DesignInk.Faint, fontSize = Gx.Type.Label, fontFamily = RobotoCondensedFamily, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
        PropertiesPlacement.entries.forEach { p ->
            DesignChip(p.label, on = p == placement, tag = "design.placement.${p.key}", onClick = { onPlacement(p) })
        }
    }
}

private fun Modifier.drawStartRule(): Modifier = drawBehind {
    drawLine(DesignInk.Line, Offset(0f, 0f), Offset(0f, size.height), Gx.Strokes.hair.toPx())
}

private fun Modifier.drawTopRuleFull(): Modifier = drawBehind {
    drawLine(DesignInk.Line, Offset(0f, 0f), Offset(size.width, 0f), Gx.Strokes.hair.toPx())
}

/** What the Export tab exports: the frame's (or document's) name, whether there are frames, and the call. */
internal data class DesignExportContext(val targetName: String, val hasFrames: Boolean, val actions: DesignExportActions)

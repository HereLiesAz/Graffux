@file:Suppress(
    "CyclomaticComplexMethod",
    "FunctionNaming",
    "LongMethod",
    "LongParameterList",
    "MagicNumber",
    "MatchingDeclarationName",
    "MaxLineLength",
    "TooManyFunctions",
)

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.Rail
import com.hereliesaz.graffitixr.common.model.RailAlign
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailEdge
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.design.GraffuxIcons
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxChoiceChip

/** The designer's own controls' test tags, shared with the tests that drive them. */
internal object RailDesignerTags {
    const val PAGE = "rail.designer"
    const val CLOSE = "rail.designer.close"
    const val ADD = "rail.designer.add"
    const val RESET = "rail.designer.reset"
    const val ONE_HAND = "rail.designer.onehand"
    const val RESTORE = "rail.designer.restore"
    const val PREVIEW = "rail.designer.preview"
    fun preview(railId: String) = "rail.designer.preview.$railId"
    fun remove(railId: String) = "rail.designer.rail.$railId.remove"
    fun edge(railId: String, edge: RailEdge) = "rail.designer.rail.$railId.edge.${edge.key}"
    fun align(railId: String, align: RailAlign) = "rail.designer.rail.$railId.align.${align.key}"
    fun earlier(control: String) = "rail.designer.control.$control.earlier"
    fun later(control: String) = "rail.designer.control.$control.later"
    const val LOADING = "rail.designer.loading"
    const val SAVE_FAILED = "rail.designer.save.failed"
    const val TO_MENU = "menu"
    const val LOAD_FAILED = "rail.designer.load.failed"
    fun location(control: String, where: String) = "rail.designer.control.$control.to.$where"
}

@StringRes
internal fun railControlName(id: String): Int = when (id) {
    RailControls.BRUSH_SIZE -> R.string.rail_designer_control_brush_size
    RailControls.FILL -> R.string.rail_designer_control_fill
    RailControls.TEXT -> R.string.rail_designer_control_text
    RailControls.VECTOR -> R.string.rail_designer_control_vector
    RailControls.SELECTION -> R.string.rail_designer_control_selection
    RailControls.TRANSFORM -> R.string.rail_designer_control_transform
    RailControls.RETOUCH -> R.string.rail_retouch
    RailControls.AXIS -> R.string.rail_designer_control_axis
    RailControls.GRID -> R.string.rail_designer_control_grid
    RailControls.VIEW -> R.string.rail_designer_control_view
    RailControls.GUIDES -> R.string.rail_designer_control_guides
    RailControls.SYMMETRY -> R.string.rail_designer_control_symmetry
    RailControls.LOFT -> R.string.rail_designer_control_loft
    RailControls.RENDER -> R.string.rail_designer_control_render
    RailControls.DOF -> R.string.rail_designer_control_dof
    RailControls.FOCAL -> R.string.rail_designer_control_focal
    RailControls.GRADIENT -> R.string.rail_designer_control_gradient
    RailControls.CURVE_COPY -> R.string.rail_designer_control_curve_copy
    else -> error("no name for control $id")
}

@StringRes
private fun railControlNote(id: String): Int? = when (id) {
    RailControls.AXIS -> R.string.rail_designer_note_axis
    RailControls.GRID -> R.string.rail_designer_note_grid
    RailControls.VIEW -> R.string.rail_designer_note_view
    RailControls.GUIDES -> R.string.rail_designer_note_guides
    RailControls.SYMMETRY -> R.string.rail_designer_note_symmetry
    RailControls.LOFT -> R.string.rail_designer_note_loft
    RailControls.RENDER -> R.string.rail_designer_note_render
    RailControls.DOF -> R.string.rail_designer_note_dof
    RailControls.FOCAL -> R.string.rail_designer_note_focal
    RailControls.GRADIENT -> R.string.rail_designer_note_gradient
    RailControls.CURVE_COPY -> R.string.rail_designer_note_curve_copy
    RailControls.BRUSH_SIZE -> R.string.rail_designer_note_brush_size
    else -> null
}

@StringRes
private fun edgeName(edge: RailEdge): Int = when (edge) {
    RailEdge.HAND -> R.string.rail_designer_edge_hand
    RailEdge.LEFT -> R.string.rail_designer_edge_left
    RailEdge.RIGHT -> R.string.rail_designer_edge_right
    RailEdge.TOP -> R.string.rail_designer_edge_top
    RailEdge.BOTTOM -> R.string.rail_designer_edge_bottom
}

@StringRes
private fun alignName(align: RailAlign, vertical: Boolean): Int = when (align) {
    RailAlign.START ->
        if (vertical) {
            R.string.rail_designer_position_first_vertical
        } else {
            R.string.rail_designer_position_first_horizontal
        }
    RailAlign.CENTER -> R.string.rail_designer_position_middle
    RailAlign.END ->
        if (vertical) R.string.rail_designer_position_last_vertical else R.string.rail_designer_position_last_horizontal
}

/**
 * The rail designer page (spec/rail-designer.md): add and remove rails (up to [RailLayout.MAX_RAILS]), choose each
 * rail's edge and place along it, say where every control lives (a rail or the menu), put the controls
 * of a rail in order, and reset to the default layout. Every action is a button or a chip, each at least 48dp: there
 * is no drag-only interaction. [onChange] gets the next layout for every edit (the host stores it); the real rails
 * update behind this page but are hidden by it until it closes, so the preview, drawn from the same layout, is what
 * shows the change meanwhile. [onReset] forgets the stored layout. While [ready] is false (the store has not
 * answered) every control is disabled and a line says why, or, when [loadFailed] (it could not be read after retries),
 * says that instead; [saveFailed] shows a line that the last change could not
 * be stored and was taken back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RailDesigner(
    layout: RailLayout,
    rightHanded: Boolean,
    onChange: (RailLayout) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    ready: Boolean = true,
    saveFailed: Boolean = false,
    loadFailed: Boolean = false,
) {
    OwnedBackHandler(BackOwner.RAIL_DESIGNER, onBack = onClose)
    // The layout the One-hand preset replaced, until it is restored or the designer closes.
    // Held from the first press, so a second press after edits cannot overwrite the original; saved across rotation.
    var previousLayout by rememberSaveable(
        stateSaver = androidx.compose.runtime.saveable.Saver<RailLayout?, String>(
            save = { it?.encode() ?: "" },
            restore = { if (it.isEmpty()) null else RailLayout.decode(it) },
        ),
    ) { mutableStateOf<RailLayout?>(null) }
    val title = stringResource(R.string.rail_designer_title)
    Surface(
        modifier = modifier.semantics { paneTitle = title }.testTag(RailDesignerTags.PAGE),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(Gx.Space.s24),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = onClose, modifier = Modifier.size(Gx.Hit.Min).testTag(RailDesignerTags.CLOSE)) {
                    Icon(
                        painterResource(GraffuxIcons.Close),
                        contentDescription = stringResource(R.string.rail_designer_close),
                    )
                }
            }
            Text(
                stringResource(R.string.rail_designer_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Gx.Space.s4, bottom = Gx.Space.s16),
            )
            if (!ready && loadFailed) {
                StatusLine(R.string.rail_designer_load_failed, RailDesignerTags.LOAD_FAILED, error = true)
            } else if (!ready) {
                StatusLine(R.string.rail_designer_loading, RailDesignerTags.LOADING, error = false)
            }
            if (saveFailed) {
                StatusLine(R.string.rail_designer_save_failed, RailDesignerTags.SAVE_FAILED, error = true)
            }
            RailDesignerPreview(layout, rightHanded, Modifier.align(Alignment.CenterHorizontally))

            SectionHeader(stringResource(R.string.rail_designer_rails_header), top = Gx.Space.s24)
            if (layout.rails.isEmpty()) {
                Text(
                    stringResource(R.string.rail_designer_no_rails),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = Gx.Space.s8),
                )
            }
            layout.rails.forEachIndexed { index, rail ->
                RailCard(rail, number = index + 1, layout = layout, onChange = onChange, enabled = ready)
            }
            val full = layout.rails.size >= RailLayout.MAX_RAILS
            GraffuxButton(
                text = stringResource(R.string.rail_designer_add_rail),
                onClick = { onChange(layout.addRail()) },
                enabled = ready && !full,
                modifier = Modifier.padding(top = Gx.Space.s12).heightIn(min = Gx.Hit.Min).testTag(RailDesignerTags.ADD),
            )
            if (full) {
                Text(
                    stringResource(R.string.rail_designer_add_rail_full, RailLayout.MAX_RAILS),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Gx.Space.s4),
                )
            }

            GraffuxButton(
                text = stringResource(R.string.rail_designer_one_hand),
                onClick = {
                    // Kept so the preset can be taken back: it replaces the whole layout, custom or not.
                    if (previousLayout == null && layout != RailPresets.oneHand()) previousLayout = layout
                    onChange(RailPresets.oneHand())
                },
                enabled = ready,
                modifier = Modifier
                    .padding(top = Gx.Space.s12)
                    .heightIn(min = Gx.Hit.Min)
                    .testTag(RailDesignerTags.ONE_HAND),
            )
            previousLayout?.let { previous ->
                GraffuxButton(
                    text = stringResource(R.string.rail_designer_restore_previous),
                    onClick = {
                        onChange(previous)
                        previousLayout = null
                    },
                    enabled = ready,
                    modifier = Modifier
                        .padding(top = Gx.Space.s8)
                        .heightIn(min = Gx.Hit.Min)
                        .testTag(RailDesignerTags.RESTORE),
                )
            }
            Text(
                stringResource(R.string.rail_designer_one_hand_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Gx.Space.s4),
            )

            SectionHeader(stringResource(R.string.rail_designer_controls_header), top = Gx.Space.s24)
            for (control in RailControls.ALL) {
                ControlLocation(control, layout, onChange, enabled = ready)
                HorizontalDivider()
            }

            Spacer(Modifier.height(Gx.Space.s16))
            GraffuxButton(
                text = stringResource(R.string.rail_designer_reset),
                onClick = {
                    // Reset is the default, not the previous layout: no Restore row may undo it silently.
                    previousLayout = null
                    onReset()
                },
                enabled = ready,
                modifier = Modifier.heightIn(min = Gx.Hit.Min).testTag(RailDesignerTags.RESET),
            )
            Text(
                stringResource(R.string.rail_designer_reset_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Gx.Space.s4),
            )
        }
    }
}

/**
 * One rail's card: its name, Remove, edge, place along the edge, and its controls in order with their arrows. Taking a
 * control off the rail is the "Menu" choice in the Controls list below, not a third button on every row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RailCard(rail: Rail, number: Int, layout: RailLayout, onChange: (RailLayout) -> Unit, enabled: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = Gx.Space.s12)
            .clip(Gx.Corner.Panel)
            .border(Gx.Strokes.hair, MaterialTheme.colorScheme.outlineVariant, Gx.Corner.Panel)
            .padding(Gx.Space.s12),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.rail_designer_rail_name, number),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            val removeLabel = stringResource(R.string.rail_designer_remove_rail, number)
            IconButton(
                onClick = { onChange(layout.removeRail(rail.id)) },
                enabled = enabled,
                modifier = Modifier.size(Gx.Hit.Min).testTag(RailDesignerTags.remove(rail.id)),
            ) {
                Icon(painterResource(GraffuxIcons.LayerDelete), contentDescription = removeLabel)
            }
        }
        Text(
            stringResource(R.string.rail_designer_edge),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
            for (edge in RailEdge.entries) {
                GraffuxChoiceChip(
                    selected = rail.edge == edge,
                    onClick = { onChange(layout.withEdge(rail.id, edge)) },
                    enabled = enabled,
                    label = stringResource(edgeName(edge)),
                    modifier = Modifier.heightIn(min = Gx.Hit.Min).testTag(RailDesignerTags.edge(rail.id, edge)),
                )
            }
        }
        Text(
            stringResource(R.string.rail_designer_position),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Gx.Space.s8),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
            for (align in RailAlign.entries) {
                GraffuxChoiceChip(
                    selected = rail.align == align,
                    onClick = { onChange(layout.withAlign(rail.id, align)) },
                    enabled = enabled,
                    label = stringResource(alignName(align, rail.edge.vertical)),
                    modifier = Modifier.heightIn(min = Gx.Hit.Min).testTag(RailDesignerTags.align(rail.id, align)),
                )
            }
        }
        if (rail.controls.isEmpty()) {
            Text(
                stringResource(R.string.rail_designer_rail_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Gx.Space.s8),
            )
        }
        rail.controls.forEachIndexed { index, control ->
            val name = stringResource(railControlName(control))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                GlyphButton(
                    glyph = "▲",
                    description = stringResource(R.string.rail_designer_move_earlier, name, number),
                    enabled = enabled && index > 0,
                    tag = RailDesignerTags.earlier(control),
                ) { onChange(layout.nudge(control, -1)) }
                GlyphButton(
                    glyph = "▼",
                    description = stringResource(R.string.rail_designer_move_later, name, number),
                    enabled = enabled && index < rail.controls.lastIndex,
                    tag = RailDesignerTags.later(control),
                ) { onChange(layout.nudge(control, 1)) }
            }
        }
    }
}

/** A short status line, announced when it appears ([error]: in the error colour). */
@Composable
private fun StatusLine(@StringRes text: Int, tag: String, error: Boolean) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = Gx.Space.s12)
            .semantics { liveRegion = LiveRegionMode.Polite }.testTag(tag),
    )
}

/** A 48dp button drawn as a glyph, read out as [description]. */
@Composable
private fun GlyphButton(glyph: String, description: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(Gx.Hit.Min)
            .alpha(if (enabled) 1f else 0.3f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(tag),
    ) {
        Text(glyph, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clearAndSetSemantics {})
    }
}

private fun locationDescription(control: String, place: String) = "$control, $place"

/** One control's row: its name and, as choices, where it lives: the menu or one of the rails. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlLocation(control: String, layout: RailLayout, onChange: (RailLayout) -> Unit, enabled: Boolean) {
    val name = stringResource(railControlName(control))
    val current = layout.railOf(control)
    Column(Modifier.fillMaxWidth().padding(vertical = Gx.Space.s8)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        railControlNote(control)?.let {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
            val menu = stringResource(R.string.rail_designer_location_menu)
            GraffuxChoiceChip(
                selected = current == null,
                onClick = { onChange(layout.unplace(control)) },
                enabled = enabled,
                label = menu,
                // Each choice names its control too: read alone, "Rail 2" would not say what it is a place for.
                modifier = Modifier
                    .heightIn(min = Gx.Hit.Min)
                    .semantics { contentDescription = locationDescription(name, menu) }
                    .testTag(RailDesignerTags.location(control, RailDesignerTags.TO_MENU)),
            )
            layout.rails.forEachIndexed { index, rail ->
                val place = stringResource(R.string.rail_designer_rail_name, index + 1)
                GraffuxChoiceChip(
                    selected = current?.id == rail.id,
                    onClick = { onChange(layout.place(control, rail.id)) },
                    enabled = enabled,
                    label = place,
                    modifier = Modifier
                        .heightIn(min = Gx.Hit.Min)
                        .semantics { contentDescription = locationDescription(name, place) }
                        .testTag(RailDesignerTags.location(control, rail.id)),
                )
            }
        }
    }
}

/**
 * A small drawing of the screen with the layout's rails on it, from the same slot and place rules the real rails
 * use ([railsBySlot], [verticalAlignment], [horizontalAlignment]): the top bar and the layers rail in grey for
 * context, each rail a pill with a dot per control. Announced as one summary, since the pills are not controls.
 */
@Composable
internal fun RailDesignerPreview(layout: RailLayout, rightHanded: Boolean, modifier: Modifier = Modifier) {
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val bySlot = railsBySlot(layout, rightHanded, ltr)
    val summary = stringResource(R.string.rail_designer_preview_description, layout.rails.size, RailLayout.MAX_RAILS)
    val muted = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        modifier
            .size(width = 150.dp, height = 260.dp)
            .clip(Gx.Corner.Panel)
            .border(Gx.Space.s2, MaterialTheme.colorScheme.outline, Gx.Corner.Panel)
            .semantics { contentDescription = summary }
            .testTag(RailDesignerTags.PREVIEW),
    ) {
        // Context, not controls: the top bar and the layers rail on the side away from the tool rail.
        Box(
            Modifier.align(Alignment.TopStart).padding(Gx.Space.s8).size(width = 80.dp, height = Gx.Space.s12)
                .clip(CircleShape).background(muted).clearAndSetSemantics {},
        )
        Box(
            Modifier.align(if (rightHanded) Alignment.CenterEnd else Alignment.CenterStart).padding(Gx.Space.s8)
                .size(width = Gx.Space.s12, height = 110.dp).clip(CircleShape).background(muted)
                .clearAndSetSemantics {},
        )
        for ((slot, byAlign) in bySlot) {
            val vertical = slot == RailSlot.START || slot == RailSlot.END
            val atStart = slot == RailSlot.START
            val top = slot == RailSlot.TOP
            Box(
                Modifier.matchParentSize().padding(horizontal = Gx.Space.s8, vertical = 30.dp)
                    .clearAndSetSemantics {},
            ) {
                for ((align, rails) in byAlign) {
                    val at = if (vertical) verticalAlignment(align, atStart) else horizontalAlignment(align, top)
                    val group: @Composable () -> Unit = {
                        for (rail in rails) PreviewPill(rail, vertical, ink)
                    }
                    if (vertical) {
                        Column(Modifier.align(at), verticalArrangement = Arrangement.spacedBy(Gx.Space.s4)) { group() }
                    } else {
                        Row(Modifier.align(at), horizontalArrangement = Arrangement.spacedBy(Gx.Space.s4)) { group() }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewPill(rail: Rail, vertical: Boolean, ink: androidx.compose.ui.graphics.Color) {
    val shape = Gx.Corner.Control
    val dots: @Composable () -> Unit = {
        repeat(rail.controls.size.coerceAtLeast(1)) {
            Box(
                Modifier.size(6.dp).clip(CircleShape)
                    .background(if (rail.controls.isEmpty()) ink.copy(alpha = 0.25f) else ink),
            )
        }
    }
    val base = Modifier.border(1.5.dp, ink, shape).padding(Gx.Space.s4).widthIn(min = Gx.Space.s16)
        .testTag(RailDesignerTags.preview(rail.id))
    if (vertical) {
        Column(
            base,
            verticalArrangement = Arrangement.spacedBy(Gx.Space.s4),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { dots() }
    } else {
        Row(
            base,
            horizontalArrangement = Arrangement.spacedBy(Gx.Space.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) { dots() }
    }
}

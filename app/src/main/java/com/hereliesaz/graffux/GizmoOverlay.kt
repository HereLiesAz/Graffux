package com.hereliesaz.graffux

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.hereliesaz.graffitixr.common.model.PoseHud
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.design.components.ScrubField
import com.hereliesaz.graffitixr.design.components.chromeObstacle
import com.hereliesaz.graffitixr.design.theme.Gx

/**
 * What the panel's controls call: the two chips, and the ScrubFields' setters. Each setter is a view-model entry that
 * is one undo entry ([EditorViewModel.onMoveReadoutSet], `onTransformReadoutSet`, `onScaleReadoutSet`).
 */
internal data class GizmoPanelActions(
    val onWorldFrame: (Boolean) -> Unit,
    val onEachInPlace: (Boolean) -> Unit,
    /** Move: put the pivot at this scene-pixel position along the axis. */
    val onMoveSet: (RotationAxis, Float) -> Unit,
    /** Transform: turn until the body angle about the axis reads these degrees. */
    val onTurnSet: (RotationAxis, Float) -> Unit,
    /** Transform: set the uniform scale to this factor (1 = 100%). */
    val onScaleSet: (Float) -> Unit,
)

/**
 * The chips, and the readouts (live line, edge-on notice, ScrubFields) above the corner triangle
 * (spec/3d-plane-layers.md, section 4).
 */
@Composable
internal fun GizmoPanelUi(
    panel: GizmoPanel,
    actions: GizmoPanelActions,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.End,
) {
    Column(modifier, horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(Gx.Space.s4)) {
        GizmoReadoutLine(gizmoReadout(panel))
        GizmoReadoutFields(panel, actions)
        Row(Modifier.chromeObstacle(), horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
            GizmoChip(
                label = stringResource(R.string.gizmo_chip_world),
                on = panel.worldFrame,
                onChange = actions.onWorldFrame,
                tag = "rotationGizmo.chip.world",
            )
            if (panel.offersEachInPlace) {
                GizmoChip(
                    label = stringResource(R.string.gizmo_chip_each),
                    on = panel.eachInPlace,
                    onChange = actions.onEachInPlace,
                    tag = "rotationGizmo.chip.each",
                )
            }
        }
    }
}

/** A switch drawn as a chip: a [Gx.Hit] tall touch target, ringed (`Gx.Mark.Selection`) while on. */
@Composable
private fun GizmoChip(label: String, on: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minHeight = Gx.Hit.Min, minWidth = Gx.Hit.Min)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .testTag(tag),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = ink,
            modifier = Modifier
                .background(RailFill, Gx.Corner.Control)
                .border(
                    if (on) Gx.Mark.Selection.width else Gx.Strokes.hair,
                    if (on) ink else RailBorder,
                    Gx.Corner.Control,
                )
                .padding(horizontal = Gx.Space.s12, vertical = Gx.Space.s8),
        )
    }
}

/** The live drag's running total and the edge-on notice, in words. The three values are [GizmoReadoutFields]. */
@Composable
private fun GizmoReadoutLine(readout: GizmoReadout) {
    val text = when (readout) {
        is GizmoReadout.Slide ->
            stringResource(R.string.gizmo_readout_slide, readout.axis.name, readout.pixels)
        is GizmoReadout.Turn -> stringResource(R.string.gizmo_readout_turn, readout.axis.name, readout.degrees)
        is GizmoReadout.Scale -> stringResource(R.string.gizmo_readout_scale, readout.percent)
        is GizmoReadout.EdgeOn -> stringResource(R.string.gizmo_edge_on, readout.axis.name)
        GizmoReadout.None, is GizmoReadout.IdleMove, is GizmoReadout.IdleTurn -> return
    }
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .background(RailFill, Gx.Corner.Control)
            .padding(horizontal = Gx.Space.s8, vertical = Gx.Space.s4)
            .testTag("rotationGizmo.readout")
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** The widest a Move position can read, in scene pixels either way. */
private const val MOVE_RANGE = 100_000f

/** The widest a turn can read, in degrees either way (the body angle is a half turn each way). */
private const val TURN_RANGE = 180f

/** The scale readout's range, in percent. */
private const val SCALE_MIN_PERCENT = 1f
private const val SCALE_MAX_PERCENT = 1_000f

/** A percent over this is one whole (1 = 100%). */
private const val PERCENT_PER_UNIT = 100f

/**
 * The selection's values as ScrubFields (spec/3d-plane-layers.md, "Readouts are ScrubFields"): X, Y, Z under Move
 * (scene pixels; an edge-on axis has no field, its notice is the line above), X, Y, Z in degrees and the scale in
 * percent under Transform. Drag a number to change it, tap it to type one; each change is one undo entry through
 * [GizmoPanelActions]. They follow the selection live, a drag of the triangle included.
 */
@Composable
private fun GizmoReadoutFields(panel: GizmoPanel, actions: GizmoPanelActions) {
    val moves = panel.tool == Tool.MOVE
    if (panel.idle.size != RotationAxis.entries.size || (!moves && panel.tool != Tool.TRANSFORM)) return
    Row(
        Modifier.chromeObstacle().background(RailFill, Gx.Corner.Control).padding(Gx.Space.s4),
        horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (axis in RotationAxis.entries) {
            if (moves && axis in panel.edgeOn) continue
            val name = axis.name
            val label = stringResource(if (moves) R.string.gizmo_scrub_move else R.string.gizmo_scrub_turn, name)
            val caption = if (moves) R.string.gizmo_scrub_caption_move else R.string.gizmo_scrub_caption_turn
            Text(
                stringResource(caption, name),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ScrubField(
                value = panel.idle[axis.ordinal].toFloat(),
                onValueChange = { if (moves) actions.onMoveSet(axis, it) else actions.onTurnSet(axis, it) },
                label = label,
                valueRange = if (moves) -MOVE_RANGE..MOVE_RANGE else -TURN_RANGE..TURN_RANGE,
                modifier = Modifier.testTag("rotationGizmo.scrub.$name"),
            )
        }
        val percent = panel.scalePercent
        if (!moves && percent != null) {
            Text(
                stringResource(R.string.gizmo_scrub_caption_scale),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ScrubField(
                value = percent.toFloat(),
                onValueChange = { actions.onScaleSet(it / PERCENT_PER_UNIT) },
                label = stringResource(R.string.gizmo_scrub_scale),
                valueRange = SCALE_MIN_PERCENT..SCALE_MAX_PERCENT,
                modifier = Modifier.testTag("rotationGizmo.scrub.scale"),
            )
        }
    }
}

/**
 * Move's projected axis: while a side is dragged, a short line in that axis's colour and pattern ([Gx.Axis]) from the
 * selection's pivot along where the axis points on the canvas, so the user sees where it will go. [hud]'s line is in
 * canvas pixels, so it is drawn through the canvas [camera].
 */
@Composable
internal fun MoveAxisLine(hud: PoseHud?, camera: CanvasCamera, modifier: Modifier = Modifier) {
    val line = hud?.axisLine
    val axis = hud?.axis
    if (line == null || axis == null || line.size < AXIS_LINE_VALUES) return
    val density = LocalDensity.current.density
    val color = axis.railColor()
    val pattern = axis.axisStroke()
    InCamera(camera.zoom, camera.offset, camera.rotation, modifier.testTag("rotationGizmo.axisLine")) {
        Canvas(Modifier.matchParentSize()) {
            // The camera scales everything drawn in it: divide the width and dashes back to screen size.
            val unit = 1f / camera.zoom
            val width = pattern.width.toPx() * unit
            val dashes = pattern.intervals(density, unit)
            drawLine(
                color,
                Offset(line[0], line[1]),
                Offset(line[2], line.last()),
                strokeWidth = width,
                cap = if (dashes == null) StrokeCap.Round else StrokeCap.Butt,
                pathEffect = dashes?.let { PathEffect.dashPathEffect(it) },
            )
        }
    }
}

private const val AXIS_LINE_VALUES = 4

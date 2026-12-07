// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/BrushStudioWindow.kt
@file:Suppress(
    "ComplexCondition",
    "CyclomaticComplexMethod",
    "LongMethod",
    "LongParameterList",
    "MagicNumber",
    "MaxLineLength",
    "TooManyFunctions",
) // Brush Studio's composables plus the preview's helpers.
package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.design.R as DesignR
import androidx.compose.ui.res.stringResource
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape
import com.hereliesaz.graffitixr.common.azphalt.AzphaltBrush
import com.hereliesaz.graffitixr.common.azphalt.BrushColorSource
import com.hereliesaz.graffitixr.common.azphalt.BrushParameter
import com.hereliesaz.graffitixr.common.azphalt.BrushSampleBuilder
import com.hereliesaz.graffitixr.common.azphalt.BrushSensor
import com.hereliesaz.graffitixr.common.azphalt.BrushSensorBinding
import com.hereliesaz.graffitixr.common.azphalt.BrushStamps
import com.hereliesaz.graffitixr.common.azphalt.GrainBehavior
import com.hereliesaz.graffitixr.common.azphalt.GrainBlendMode
import com.hereliesaz.graffitixr.common.azphalt.MaskedBrushBlendMode
import com.hereliesaz.graffitixr.common.azphalt.MaskedBrushConfig
import com.hereliesaz.graffitixr.design.components.ConfirmDialog
import com.hereliesaz.graffitixr.design.components.SurfaceKind
import com.hereliesaz.graffitixr.design.components.ToolSurface
import com.hereliesaz.graffitixr.design.theme.Gx
import kotlin.math.roundToInt
import kotlin.math.sin

/** Krita-grade brush primitives behind a deliberately phone-first, progressively disclosed surface. */
@Composable
fun BrushStudioWindow(
    draft: AzphaltBrush,
    brushColor: Color,
    secondaryColor: Color = Color.Black,
    isSaved: Boolean,
    onEdit: ((AzphaltBrush) -> AzphaltBrush) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    stampShape: Bitmap? = null,
    stampGrain: Bitmap? = null,
) {
    var confirmingDelete by remember { mutableStateOf(false) }
    var showDynamics by remember { mutableStateOf(false) }
    var showColorSource by remember { mutableStateOf(false) }
    var showTexture by remember { mutableStateOf(false) }
    var showMaskedTip by remember { mutableStateOf(false) }
    var showTaper by remember { mutableStateOf(false) }
    var showBlot by remember { mutableStateOf(false) }
    var showAirbrush by remember { mutableStateOf(false) }
    var showImpasto by remember { mutableStateOf(false) }

    // A glee audit found FloatingWindow's drag-almost-offscreen auto-dismiss (and, before this fix,
    // the header's own dismiss control) had no save-guard here, asymmetric with Delete's
    // ConfirmDialog just below: a brush's edits -- new or on top of an already-saved one -- could
    // vanish by dragging the window's edge past the screen border, with no prompt at all. `onEdit`
    // is shadowed below (every call site in this file keeps calling `onEdit { ... }` unmodified) so
    // marking dirty needs no changes anywhere else.
    var hasUnsavedEdits by remember { mutableStateOf(false) }
    var confirmingDiscard by remember { mutableStateOf(false) }
    val onDraftEdited = onEdit
    val onEdit: ((AzphaltBrush) -> AzphaltBrush) -> Unit = { edit ->
        hasUnsavedEdits = true
        onDraftEdited(edit)
    }
    val onDraftSaved = onSave
    val onSave: () -> Unit = { hasUnsavedEdits = false; onDraftSaved() }
    val guardedDismiss: () -> Unit = {
        if (hasUnsavedEdits) confirmingDiscard = true else onDismiss()
    }

    if (confirmingDelete) {
        ConfirmDialog(
            title = stringResource(R.string.studio_delete_brush),
            message = stringResource(R.string.studio_delete_message, draft.name),
            confirmLabel = stringResource(DesignR.string.delete),
            onConfirm = { confirmingDelete = false; onDelete(); onDismiss() },
            onDismiss = { confirmingDelete = false },
        )
    }
    if (confirmingDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.studio_discard_changes),
            message = stringResource(R.string.studio_discard_message, draft.name),
            confirmLabel = stringResource(R.string.studio_discard),
            onConfirm = { confirmingDiscard = false; onDismiss() },
            onDismiss = { confirmingDiscard = false },
        )
    }

    ToolSurface(
        kind = SurfaceKind.EDITOR,
        title = stringResource(R.string.studio_brush_studio),
        onDismiss = guardedDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Gx.Space.s8),
        ) {
            OutlinedTextField(
                value = draft.name,
                onValueChange = { name -> onEdit { it.copy(name = name) } },
                label = { Text(stringResource(R.string.studio_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            BrushPreview(draft, brushColor, secondaryColor, stampShape = stampShape, stampGrain = stampGrain)

            ParamSlider(
                stringResource(R.string.studio_spacing),
                draft.spacing,
                0.01f..4f,
                asFraction = true,
            ) { v -> onEdit { it.copy(spacing = v) } }
            ParamSlider(
                stringResource(R.string.studio_tip_ratio),
                draft.tipRatio,
                0.05f..1f,
                asFraction = true,
            ) { v -> onEdit { it.copy(tipRatio = v) } }
            GraffuxButton(
                text = if (draft.isotropicSpacing) stringResource(R.string.studio_spacing_diameter)
                    else stringResource(R.string.studio_spacing_ratio_aware),
                onClick = { onEdit { it.copy(isotropicSpacing = !it.isotropicSpacing) } },
                shape = GraffuxButtonShape.RECTANGLE,
            )
            ParamSlider(
                stringResource(R.string.studio_opacity),
                draft.opacity,
                0f..1f,
            ) { v -> onEdit { it.copy(opacity = v) } }
            ParamSlider(
                stringResource(R.string.studio_hardness),
                draft.hardness,
                0f..1f,
            ) { v -> onEdit { it.copy(hardness = v) } }
            ParamSlider(
                stringResource(R.string.studio_size_jitter),
                draft.sizeJitter,
                0f..1f,
            ) { v -> onEdit { it.copy(sizeJitter = v) } }
            ParamSlider(
                stringResource(R.string.studio_opacity_jitter),
                draft.opacityJitter,
                0f..1f,
            ) { v -> onEdit { it.copy(opacityJitter = v) } }
            ParamSlider(
                stringResource(R.string.studio_scatter),
                draft.scatter,
                0f..2f,
                asFraction = true,
            ) { v -> onEdit { it.copy(scatter = v) } }
            ParamSlider(
                stringResource(R.string.studio_longitudinal_scatter),
                draft.scatterLongitudinal,
                0f..2f,
                asFraction = true,
            ) { v ->
                onEdit { it.copy(scatterLongitudinal = v) }
            }
            ParamSlider(
                stringResource(R.string.studio_spin_per_px),
                draft.rotationPerPx,
                -10f..10f,
                unit = "°",
            ) { v -> onEdit { it.copy(rotationPerPx = v) } }

            GraffuxButton(
                text = stringResource(R.string.studio_dynamics),
                onClick = { showDynamics = !showDynamics },
                shape = GraffuxButtonShape.RECTANGLE,
            )
            if (showDynamics) {
                Text(
                    stringResource(R.string.studio_input_mappings, draft.dynamics.size),
                    style = MaterialTheme.typography.bodySmall,
                )
                DynamicsMappingControl(
                    label = stringResource(R.string.studio_size_from_pressure),
                    brush = draft,
                    defaultBinding = BrushSensorBinding(BrushSensor.PRESSURE, BrushParameter.SIZE, outputMin = 0.2f, outputMax = 1f),
                    outputRange = 0f..2f,
                    outputUnit = "×",
                    onEdit = onEdit,
                )
                DynamicsMappingControl(
                    label = stringResource(R.string.studio_opacity_from_pressure),
                    brush = draft,
                    defaultBinding = BrushSensorBinding(BrushSensor.PRESSURE, BrushParameter.OPACITY, outputMin = 0.1f, outputMax = 1f),
                    outputRange = 0f..1f,
                    onEdit = onEdit,
                )
                DynamicsMappingControl(
                    label = stringResource(R.string.studio_size_from_speed),
                    brush = draft,
                    defaultBinding = BrushSensorBinding(BrushSensor.SPEED, BrushParameter.SIZE, inputMin = 0f, inputMax = 2f, outputMin = 1f, outputMax = 0.45f),
                    inputRange = 0f..4f,
                    inputUnit = " px/ms",
                    outputRange = 0f..2f,
                    outputUnit = "×",
                    onEdit = onEdit,
                )
                DynamicsMappingControl(
                    label = stringResource(R.string.studio_spacing_from_speed),
                    brush = draft,
                    defaultBinding = BrushSensorBinding(BrushSensor.SPEED, BrushParameter.SPACING, inputMin = 0f, inputMax = 2f, outputMin = 0.65f, outputMax = 1.8f),
                    inputRange = 0f..4f,
                    inputUnit = " px/ms",
                    outputRange = 0.1f..3f,
                    outputUnit = "×",
                    onEdit = onEdit,
                )
                DynamicsMappingControl(
                    label = stringResource(R.string.studio_rotation_from_tilt),
                    brush = draft,
                    defaultBinding = BrushSensorBinding(BrushSensor.TILT, BrushParameter.ROTATION, inputMin = 0f, inputMax = HALF_PI_F, outputMin = 0f, outputMax = 180f),
                    inputRange = 0f..HALF_PI_F,
                    inputUnit = stringResource(R.string.studio_unit_rad),
                    outputRange = -360f..360f,
                    outputUnit = "°",
                    onEdit = onEdit,
                )
            }

            GraffuxButton(
                text = stringResource(R.string.studio_colour_source),
                onClick = { showColorSource = !showColorSource },
                shape = GraffuxButtonShape.RECTANGLE,
            )
            if (showColorSource) {
                EnumButtons(
                    stringResource(R.string.studio_source),
                    BrushColorSource.entries,
                    draft.colorSource,
                    ::colourSourceLabel,
                ) { value ->
                    onEdit { it.copy(colorSource = value) }
                }
                if (draft.colorSource == BrushColorSource.GRADIENT) {
                    ParamSlider(
                        stringResource(R.string.studio_mix),
                        draft.colorMix,
                        0f..1f,
                    ) { value -> onEdit { it.copy(colorMix = value) } }
                    DynamicsMappingControl(
                        label = stringResource(R.string.studio_mix_from_pressure),
                        brush = draft,
                        defaultBinding = BrushSensorBinding(BrushSensor.PRESSURE, BrushParameter.MIX, outputMin = 0f, outputMax = 1f),
                        outputRange = 0f..1f,
                        onEdit = onEdit,
                    )
                }
            }

            GraffuxButton(
                text = stringResource(R.string.studio_texture),
                onClick = { showTexture = !showTexture },
                shape = GraffuxButtonShape.RECTANGLE,
            )
            if (showTexture) {
                // The canvas surface is per project (Document size → Surface); this is how much this
                // brush feels it. 0 keeps the brush exactly as it painted before surfaces existed.
                ParamSlider(stringResource(R.string.studio_tooth), draft.substrateResponse, 0f..1f) { v ->
                    onEdit { it.copy(substrateResponse = v) }
                }
                if (draft.grainPath != null) {
                    ParamSlider(
                        stringResource(R.string.studio_strength),
                        draft.grainStrength,
                        0f..1f,
                    ) { v -> onEdit { it.copy(grainStrength = v) } }
                    ParamSlider(
                        stringResource(R.string.studio_scale),
                        draft.grainScale,
                        0.1f..16f,
                        asFraction = true,
                    ) { v -> onEdit { it.copy(grainScale = v) } }
                    EnumButtons(
                        stringResource(R.string.studio_movement),
                        GrainBehavior.entries,
                        draft.grainBehavior,
                        ::grainMovementLabel,
                    ) { value -> onEdit { it.copy(grainBehavior = value) } }
                    EnumButtons(
                        stringResource(R.string.studio_mode),
                        GrainBlendMode.entries,
                        draft.grainBlendMode,
                        ::grainBlendLabel,
                    ) { value -> onEdit { it.copy(grainBlendMode = value) } }
                    GraffuxButton(
                        text = stringResource(
                            if (draft.grainRandomOffsetPerStroke) {
                                R.string.studio_random_phase_per_stroke
                            } else {
                                R.string.studio_random_phase_per_stroke_2
                            },
                        ),
                        onClick = { onEdit { it.copy(grainRandomOffsetPerStroke = !it.grainRandomOffsetPerStroke) } },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                }
            }

            GraffuxButton(
                text = stringResource(R.string.studio_second_tip),
                onClick = { showMaskedTip = !showMaskedTip },
                shape = GraffuxButtonShape.RECTANGLE,
            )
            if (showMaskedTip) {
                val mask = draft.maskedBrush
                if (mask == null) {
                    GraffuxButton(
                        text = stringResource(R.string.studio_add_second_tip),
                        onClick = { onEdit { it.copy(maskedBrush = MaskedBrushConfig()) } },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                } else {
                    ParamSlider(
                        stringResource(R.string.studio_mask_size),
                        mask.sizeRatio,
                        0.1f..8f,
                        asFraction = true,
                    ) { v -> onEdit { it.copy(maskedBrush = mask.copy(sizeRatio = v)) } }
                    ParamSlider(
                        stringResource(R.string.studio_mask_ratio),
                        mask.tipRatio,
                        0.05f..1f,
                        asFraction = true,
                    ) { v -> onEdit { it.copy(maskedBrush = mask.copy(tipRatio = v)) } }
                    ParamSlider(
                        stringResource(R.string.studio_mask_hardness),
                        mask.hardness,
                        0f..1f,
                    ) { v -> onEdit { it.copy(maskedBrush = mask.copy(hardness = v)) } }
                    ParamSlider(
                        stringResource(R.string.studio_mask_opacity),
                        mask.opacity,
                        0f..1f,
                    ) { v -> onEdit { it.copy(maskedBrush = mask.copy(opacity = v)) } }
                    ParamSlider(
                        stringResource(R.string.studio_mask_flow),
                        mask.flow,
                        0f..1f,
                    ) { v -> onEdit { it.copy(maskedBrush = mask.copy(flow = v)) } }
                    ParamSlider(
                        stringResource(R.string.studio_mask_scatter),
                        mask.scatter,
                        0f..2f,
                        asFraction = true,
                    ) { v -> onEdit { it.copy(maskedBrush = mask.copy(scatter = v)) } }
                    ParamSlider(
                        stringResource(R.string.studio_mask_longitudinal_scatter),
                        mask.scatterLongitudinal,
                        0f..2f,
                        asFraction = true,
                    ) { v ->
                        onEdit { it.copy(maskedBrush = mask.copy(scatterLongitudinal = v)) }
                    }
                    ParamSlider(
                        stringResource(R.string.studio_mask_spin_per_px),
                        mask.rotationPerPx,
                        -10f..10f,
                        unit = "°",
                    ) { v ->
                        onEdit { it.copy(maskedBrush = mask.copy(rotationPerPx = v)) }
                    }
                    EnumButtons(
                        stringResource(R.string.studio_combine),
                        MaskedBrushBlendMode.entries,
                        mask.blendMode,
                        ::maskBlendLabel,
                    ) { value -> onEdit { it.copy(maskedBrush = mask.copy(blendMode = value)) } }
                    GraffuxButton(
                        text = if (mask.invert) stringResource(R.string.studio_invert_mask)
                            else stringResource(R.string.studio_invert_mask_2),
                        onClick = { onEdit { it.copy(maskedBrush = mask.copy(invert = !mask.invert)) } },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                    GraffuxButton(
                        text = stringResource(R.string.studio_remove_second_tip),
                        onClick = { onEdit { it.copy(maskedBrush = null) } },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                }
            }

            GraffuxButton(
                text = if (showTaper) stringResource(R.string.studio_taper) else stringResource(R.string.studio_taper),
                onClick = { showTaper = !showTaper },
                shape = GraffuxButtonShape.RECTANGLE,
            )
            if (showTaper) {
                val taper = draft.taper
                ParamSlider(
                    stringResource(R.string.studio_start_length),
                    taper.startLengthPx,
                    0f..600f,
                    unit = "px",
                ) { v ->
                    onEdit { it.copy(taper = taper.copy(startLengthPx = v)) }
                }
                ParamSlider(
                    stringResource(R.string.studio_min_size),
                    taper.minSize,
                    0f..1f,
                ) { v -> onEdit { it.copy(taper = taper.copy(minSize = v)) } }
                ParamSlider(
                    stringResource(R.string.studio_min_opacity),
                    taper.minOpacity,
                    0f..1f,
                ) { v -> onEdit { it.copy(taper = taper.copy(minOpacity = v)) } }
            }

            GraffuxButton(
                text = if (showBlot) stringResource(R.string.studio_blot) else stringResource(R.string.studio_blot),
                onClick = { showBlot = !showBlot },
                shape = GraffuxButtonShape.RECTANGLE,
            )
            if (showBlot) {
                val blot = draft.blot
                ParamSlider(stringResource(R.string.studio_length), blot.lengthPx, 0f..600f, unit = "px") { v ->
                    onEdit { it.copy(blot = blot.copy(lengthPx = v)) }
                }
                ParamSlider(stringResource(R.string.studio_size_spike), blot.sizeMultiplier, 1f..5f) { v ->
                    onEdit { it.copy(blot = blot.copy(sizeMultiplier = v)) }
                }
                ParamSlider(stringResource(R.string.studio_opacity_spike), blot.opacityMultiplier, 1f..5f) { v ->
                    onEdit { it.copy(blot = blot.copy(opacityMultiplier = v)) }
                }
                ParamSlider(stringResource(R.string.studio_extra_stamps), blot.extraStamps.toFloat(), 0f..8f) { v ->
                    onEdit { it.copy(blot = blot.copy(extraStamps = v.toInt())) }
                }
                ParamSlider(
                    stringResource(R.string.studio_angle_jitter),
                    blot.angleJitterDeg,
                    0f..180f,
                    unit = "°",
                ) { v ->
                    onEdit { it.copy(blot = blot.copy(angleJitterDeg = v)) }
                }
                ParamSlider(stringResource(R.string.studio_position_jitter), blot.positionJitter, 0f..1f) { v ->
                    onEdit { it.copy(blot = blot.copy(positionJitter = v)) }
                }
                ParamSlider(stringResource(R.string.studio_dwell_growth), blot.dwellGrowthMultiplier, 1f..5f) { v ->
                    onEdit { it.copy(blot = blot.copy(dwellGrowthMultiplier = v)) }
                }
                ParamSlider(stringResource(R.string.studio_dwell_ramp), blot.dwellRampMs, 0f..2000f, unit = "ms") { v ->
                    onEdit { it.copy(blot = blot.copy(dwellRampMs = v)) }
                }
                ParamSlider(stringResource(R.string.studio_tap_sharpness), blot.sharpnessMultiplier, 1f..5f) { v ->
                    onEdit { it.copy(blot = blot.copy(sharpnessMultiplier = v)) }
                }
            }

            // "Hold to Build Up", not "Airbrush": these two fields drive any brush that should keep
            // depositing while the pointer holds still -- an airbrush spray, but just as much an
            // ink or watercolour pooling under a stationary tip. Naming this section after one
            // preset buried the setting from every other brush that could use it; Blot's own Dwell
            // growth above reuses this same "Held-still radius" for exactly that reason.
            GraffuxButton(
                text = stringResource(R.string.studio_hold_to_build_up),
                onClick = { showAirbrush = !showAirbrush },
                shape = GraffuxButtonShape.RECTANGLE,
            )
            if (showAirbrush) {
                ParamSlider(
                    stringResource(R.string.studio_rate),
                    draft.airbrushDabsPerSecond,
                    0f..60f,
                    unit = "/s",
                ) { v ->
                    onEdit { it.copy(airbrushDabsPerSecond = v) }
                }
                ParamSlider(
                    stringResource(R.string.studio_held_still_radius),
                    draft.airbrushStillnessRadiusPx,
                    0f..40f,
                    unit = "px",
                ) { v ->
                    onEdit { it.copy(airbrushStillnessRadiusPx = v) }
                }
            }

            GraffuxButton(
                text = stringResource(R.string.studio_impasto),
                onClick = { showImpasto = !showImpasto },
                shape = GraffuxButtonShape.RECTANGLE,
            )
            if (showImpasto) {
                ParamSlider(
                    stringResource(R.string.studio_thickness),
                    draft.impastoThicknessRate,
                    0f..1f,
                    asFraction = true,
                ) { v ->
                    onEdit { it.copy(impastoThicknessRate = v) }
                }
            }

            GraffuxButton(
                text = stringResource(R.string.studio_save_brush),
                onClick = onSave,
                shape = GraffuxButtonShape.RECTANGLE,
            )
            if (isSaved) {
                GraffuxButton(
                    text = stringResource(R.string.studio_delete_brush_2),
                    onClick = { confirmingDelete = true },
                    shape = GraffuxButtonShape.RECTANGLE,
                )
            }
        }
    }
}

@Composable
private fun <T> EnumButtons(
    label: String,
    values: List<T>,
    selected: T,
    @StringRes labelOf: (T) -> Int,
    onSelected: (T) -> Unit,
) {
    Text(label, style = MaterialTheme.typography.bodySmall)
    values.forEach { value ->
        val name = stringResource(labelOf(value))
        GraffuxButton(
            text = if (value == selected) stringResource(R.string.studio_choice_selected, name) else name,
            onClick = { onSelected(value) },
            shape = GraffuxButtonShape.RECTANGLE,
        )
    }
}

/** Plain-language names for the engine's enum values, so no identifier (`CANVAS_LOCKED`) reaches the screen. */
@StringRes
private fun colourSourceLabel(v: BrushColorSource): Int = when (v) {
    BrushColorSource.PLAIN -> R.string.studio_source_plain
    BrushColorSource.GRADIENT -> R.string.studio_source_gradient
    BrushColorSource.UNIFORM_RANDOM -> R.string.studio_source_random
}

@StringRes
private fun grainMovementLabel(v: GrainBehavior): Int = when (v) {
    GrainBehavior.MOVING -> R.string.studio_movement_moving
    GrainBehavior.CANVAS_LOCKED -> R.string.studio_movement_canvas
}

@StringRes
private fun grainBlendLabel(v: GrainBlendMode): Int = when (v) {
    GrainBlendMode.MULTIPLY -> R.string.studio_blend_multiply
    GrainBlendMode.SUBTRACT -> R.string.studio_blend_subtract
    GrainBlendMode.DARKEN -> R.string.studio_blend_darken
    GrainBlendMode.OVERLAY -> R.string.studio_blend_overlay
}

@StringRes
private fun maskBlendLabel(v: MaskedBrushBlendMode): Int = when (v) {
    MaskedBrushBlendMode.MULTIPLY -> R.string.studio_blend_multiply
    MaskedBrushBlendMode.SUBTRACT -> R.string.studio_blend_subtract
}

@Composable
private fun DynamicsMappingControl(
    label: String,
    brush: AzphaltBrush,
    defaultBinding: BrushSensorBinding,
    inputRange: ClosedFloatingPointRange<Float> = defaultBinding.inputMin..defaultBinding.inputMax,
    inputUnit: String? = null,
    outputRange: ClosedFloatingPointRange<Float>,
    outputUnit: String? = null,
    onEdit: ((AzphaltBrush) -> AzphaltBrush) -> Unit,
) {
    val binding = brush.route(defaultBinding.sensor, defaultBinding.parameter)
    GraffuxButton(
        text = if (binding != null) stringResource(R.string.studio_choice_on, label) else label,
        onClick = {
            onEdit { current ->
                if (binding == null) current.upsertRoute(defaultBinding)
                else current.removeRoute(defaultBinding.sensor, defaultBinding.parameter)
            }
        },
        shape = GraffuxButtonShape.RECTANGLE,
    )
    if (binding != null) {
        // Keep the slider envelope stable for the lifetime of this control. Imported bindings may
        // sit outside the preset range; recomputing from every edited value would make the range
        // shrink behind the thumb and prevent restoring/tuning farther outward values.
        val initialInputRange = remember(defaultBinding.sensor, defaultBinding.parameter) {
            minOf(inputRange.start, binding.inputMin, binding.inputMax)..
                maxOf(inputRange.endInclusive, binding.inputMin, binding.inputMax)
        }
        val initialOutputRange = remember(defaultBinding.sensor, defaultBinding.parameter) {
            minOf(outputRange.start, binding.outputMin, binding.outputMax)..
                maxOf(outputRange.endInclusive, binding.outputMin, binding.outputMax)
        }
        val descendingInput = binding.inputMin > binding.inputMax
        ParamSlider(
            stringResource(R.string.studio_input_min),
            binding.inputMin,
            initialInputRange,
            unit = inputUnit,
        ) { value ->
            val adjusted = if (descendingInput) {
                value.coerceAtLeast(binding.inputMax + 0.001f)
            } else {
                value.coerceAtMost(binding.inputMax - 0.001f)
            }
            onEdit { it.upsertRoute(binding.copy(inputMin = adjusted)) }
        }
        ParamSlider(
            stringResource(R.string.studio_input_max),
            binding.inputMax,
            initialInputRange,
            unit = inputUnit,
        ) { value ->
            val adjusted = if (descendingInput) {
                value.coerceAtMost(binding.inputMin - 0.001f)
            } else {
                value.coerceAtLeast(binding.inputMin + 0.001f)
            }
            onEdit { it.upsertRoute(binding.copy(inputMax = adjusted)) }
        }
        ParamSlider(
            stringResource(R.string.studio_output_min),
            binding.outputMin,
            initialOutputRange,
            unit = outputUnit,
        ) { value ->
            onEdit { it.upsertRoute(binding.copy(outputMin = value)) }
        }
        ParamSlider(
            stringResource(R.string.studio_output_max),
            binding.outputMax,
            initialOutputRange,
            unit = outputUnit,
        ) { value ->
            onEdit { it.upsertRoute(binding.copy(outputMax = value)) }
        }
        GraffuxButton(
            text = if (binding.invert) stringResource(R.string.studio_invert_response)
                else stringResource(R.string.studio_invert_response_2),
            onClick = { onEdit { it.upsertRoute(binding.copy(invert = !binding.invert)) } },
            shape = GraffuxButtonShape.RECTANGLE,
        )
    }
}

private fun AzphaltBrush.route(sensor: BrushSensor, parameter: BrushParameter): BrushSensorBinding? =
    dynamics.firstOrNull { it.sensor == sensor && it.parameter == parameter }

private fun AzphaltBrush.removeRoute(sensor: BrushSensor, parameter: BrushParameter): AzphaltBrush =
    copy(dynamics = dynamics.filterNot { it.sensor == sensor && it.parameter == parameter })

private fun AzphaltBrush.upsertRoute(binding: BrushSensorBinding): AzphaltBrush {
    val index = dynamics.indexOfFirst { it.sensor == binding.sensor && it.parameter == binding.parameter }
    if (index < 0) return copy(dynamics = dynamics + binding)
    val updated = dynamics.toMutableList()
    updated[index] = binding
    return copy(dynamics = updated)
}

@Composable
private fun ParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    asFraction: Boolean = false,
    unit: String? = null,
    onChange: (Float) -> Unit,
) {
    val shown = when {
        unit != null -> {
            val number = if (kotlin.math.abs(value) < 10f) {
                ((value * 100).roundToInt() / 100f).toString()
            } else {
                value.roundToInt().toString()
            }
            "$number$unit"
        }
        asFraction -> "${(value * 100).roundToInt() / 100f}×"
        else -> "${(value * 100).roundToInt()}%"
    }
    Text("$label  $shown", style = MaterialTheme.typography.bodySmall)
    Slider(value = value, onValueChange = onChange, valueRange = range)
}

/**
 * A glee audit found this preview didn't reflect Hardness (flat-alpha ovals, no falloff) or Taper
 * unless Dynamics was also configured (see the dynamicDabs() comment below) -- both fixed here.
 *
 * Textured brushes use the existing stamp renderer; callers supply decoded runtime assets.
 * The composable does not perform file IO.
 */
@Suppress("FunctionNaming", "LongMethod", "LongParameterList")
@Composable
fun BrushPreview(
    brush: AzphaltBrush,
    color: Color,
    secondaryColor: Color,
    height: androidx.compose.ui.unit.Dp = 72.dp,
    // Flow is a per-session paint setting (EditorUiState.brushFlow), not stored on AzphaltBrush
    // itself, so it isn't reflected by `brush` alone -- callers previewing a live Flow slider
    // (the bottom carousel) pass the current value here; everyone else keeps the default, which
    // matches flow's own default of fully-opaque (StampBrushRenderer.paintDabs' `baseFlow`).
    flow: Float = 1f,
    // The dab diameter this preview strokes with is normally derived from the strip's own
    // height (canvasHeight / 3f) purely so the S-curve reads at a sensible scale regardless of
    // brush size -- accurate for Brush Studio/My Brushes, where no single "current size" exists
    // yet. A caller previewing a live Size slider (the bottom carousel) passes the real value here
    // instead, so the preview shows the brush at the size it's actually about to paint at.
    sizeOverridePx: Float? = null,
    // Decoded runtime assets for the brush's shape, grain and secondary tip.
    stampShape: Bitmap? = null,
    stampGrain: Bitmap? = null,
    stampMaskShape: Bitmap? = null,
) {
    // Textured previews use the existing stamp renderer, including grain-only brushes.
    // drawWithCache: the 48 samples, the dynamics pass and one gradient Brush per dab are built
    // once per size and inputs, not on every draw pass (two previews redraw together in the
    // carousel). A new input recomposes with a new cache block, which rebuilds them.
    Spacer(
        modifier = Modifier.fillMaxWidth().height(height).drawWithCache {
            if ((stampShape != null || stampGrain != null || stampMaskShape != null) && size.width >= 4f && size.height >= 5f) {
                val scale = minOf(1f, 512f / size.width, 128f / size.height)
                val w = (size.width * scale).roundToInt().coerceAtLeast(4)
                val h = (size.height * scale).roundToInt().coerceAtLeast(5)
                val diameter = ((sizeOverridePx?.times(scale)) ?: h / 3f).coerceIn(4f, h * 0.9f)
                val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                StampBrushRenderer.paintDynamicStroke(android.graphics.Canvas(image), previewSamples(w.toFloat(), h.toFloat(), diameter),
                    brush, color.toArgb(), diameter, flow, PREVIEW_SEED, stampShape, stampGrain, stampMaskShape, secondaryColor.toArgb())
                val preview = image.asImageBitmap()
                onDrawBehind { drawImage(preview, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
            } else {
                val stamps = previewStamps(brush, color, secondaryColor, flow, sizeOverridePx, size)
                onDrawBehind {
                    stamps.forEach { stamp -> drawOval(brush = stamp.gradient,
                        topLeft = Offset(stamp.x - stamp.width / 2f, stamp.y - stamp.height / 2f),
                        size = Size(stamp.width, stamp.height)) }
                }
            }
        },
    )
}

/** One preview dab, resolved: where, how big, its tint and its generated-oval gradient. */
@Suppress("LongParameterList")
private class PreviewStamp(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val angleDeg: Float,
    val core: Color,
    val gradient: Brush,
)

/** The preview stroke's dabs for a canvas of [canvasSize] (see [BrushPreview]). */
@Suppress("LongParameterList")
private fun previewStamps(
    brush: AzphaltBrush,
    color: Color,
    secondaryColor: Color,
    flow: Float,
    sizeOverridePx: Float?,
    canvasSize: Size,
): List<PreviewStamp> {
    val canvasWidth = canvasSize.width
    val canvasHeight = canvasSize.height
    // Too small to hold the smallest dab (a card squeezed by large fonts): draw nothing rather
    // than hand coerceIn an empty range, which throws.
    if (canvasWidth <= 0f || canvasHeight * 0.9f < 4f) return emptyList()
    val diameter = (sizeOverridePx ?: (canvasHeight / 3f)).coerceIn(4f, canvasHeight * 0.9f)
    // Always route through dynamicDabs(), which itself falls back to the plain dabs() path
    // when nothing dynamic is configured (see its own doc comment) -- picking between the two
    // here by brush.dynamics.isEmpty() alone missed brush.taper and brush.maskedBrush's own
    // dynamics, both of which dynamicDabs() also gates on. A taper-only brush (no sensor
    // dynamics) hit the dabs() branch and never saw its taper reflected in this preview.
    val samples = previewSamples(canvasWidth, canvasHeight, diameter)
    val dabs = BrushStamps.dynamicDabs(samples, diameter, brush, seed = PREVIEW_SEED)
    // Same falloff StampBrushRenderer's own "historical generated-round path" applies for the
    // real render (identical stop layout: solid core out to `hardness`, then fades to
    // transparent at the edge) -- a flat-alpha oval made Hardness invisible here.
    val hardness = brush.hardness.coerceIn(0f, 0.999f)
    // Mirrors StampBrushRenderer.paintDabs' own `baseFlow` clamp/multiply -- see [BrushPreview]'s
    // flow doc comment for why this isn't folded into `brush` itself.
    val baseFlow = flow.coerceIn(0f, 1f)
    return dabs.map { dab ->
        val width = dab.radius * 2f
        val sourced = when (brush.colorSource) {
            BrushColorSource.PLAIN -> color
            BrushColorSource.GRADIENT -> mixPreviewColor(color, secondaryColor, dab.colorMix)
            BrushColorSource.UNIFORM_RANDOM -> mixPreviewColor(color, secondaryColor, dab.sourceRandom)
        }
        val core = sourced.copy(alpha = sourced.alpha * dab.alpha * baseFlow)
        PreviewStamp(
            x = dab.x,
            y = dab.y,
            width = width,
            height = width * dab.tipRatio,
            angleDeg = dab.angleDeg,
            core = core,
            gradient = Brush.radialGradient(
                colorStops = arrayOf(0f to core, hardness to core, 1f to core.copy(alpha = 0f)),
                center = Offset(dab.x, dab.y),
                radius = dab.radius.coerceAtLeast(0.5f),
            ),
        )
    }
}

/** Shared pressure/tilt sample path for generated and textured previews. */
private fun previewSamples(canvasWidth: Float, canvasHeight: Float, diameter: Float): List<com.hereliesaz.graffitixr.common.azphalt.BrushSample> {
    val builder = BrushSampleBuilder()
    return buildList {
        for (i in 0 until SAMPLES) {
            val t = i / (SAMPLES - 1f)
            add(
                builder.add(
                    x = diameter + t * (canvasWidth - diameter * 2f),
                    y = canvasHeight / 2f + sin(t * 2f * PI_F) * canvasHeight / 5f,
                    uptimeMillis = i * 8L,
                    pressure = 0.15f + 0.85f * t,
                    tiltRadians = HALF_PI_F * t,
                    orientationRadians = -PI_F + 2f * PI_F * t,
                )
            )
        }
    }
}

private fun mixPreviewColor(a: Color, b: Color, amount: Float): Color {
    val t = amount.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * t,
        green = a.green + (b.green - a.green) * t,
        blue = a.blue + (b.blue - a.blue) * t,
        alpha = a.alpha + (b.alpha - a.alpha) * t,
    )
}

private const val PREVIEW_SEED = 12345L
private const val SAMPLES = 48
private const val PI_F = 3.1415927f
private const val HALF_PI_F = PI_F / 2f

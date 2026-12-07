@file:Suppress("MaxLineLength")

package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape
import com.hereliesaz.graffitixr.common.azphalt.ParamValue
import com.hereliesaz.graffitixr.common.azphalt.UiControl
import com.hereliesaz.graffitixr.common.azphalt.UiSchema
import com.hereliesaz.graffitixr.design.components.FullWidthButtonHeight

/**
 * Renders one code contribution's own control panel (spec `docs/specs/ui-schema.md`) natively —
 * this is the host's whole job under that spec: no HTML/DOM, no extension-supplied layout, just
 * these eight sanctioned control types laid out as ordinary Compose. [params] holds each control's
 * CURRENT value by [UiControl.key] (seeded from its own `default` before the user touches
 * anything); [onParamChanged] is called on every drag/toggle/selection, purely to update that local
 * state — nothing re-runs the contribution's sandboxed code until [onRun] fires, which is either
 * the schema's own declared `button` control (spec: "the apply/commit path for expensive
 * operations") or, when a schema declares none, the synthesized one this panel adds at the bottom.
 * A slider/toggle/etc. re-running a real WASM/JS execution on every drag frame — with no
 * incremental preview path in this app's sandbox model — is exactly the kind of continuous-vs-
 * committed distinction the Transform tool's own Apply step exists for; this is the same call.
 */
@Composable
fun ExtensionParamsPanel(
    contributionName: String,
    schema: UiSchema,
    params: Map<String, ParamValue>,
    onParamChanged: (key: String, value: ParamValue) -> Unit,
    onRun: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    // The overlay host is wrap-content; this viewport must bound its own height.
    val controlsMaxHeight = LocalConfiguration.current.screenHeightDp.dp * PANEL_MAX_HEIGHT_FRACTION
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "‹",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.clickable { onBack() }.padding(end = Gx.Space.s8),
                )
                Text(
                    contributionName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                "Close",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { onClose() }.padding(Gx.Space.s8),
            )
        }

        Column(
            modifier = Modifier
                .heightIn(max = controlsMaxHeight)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Gx.Space.s4),
        ) {
            ControlList(schema.controls, params, onParamChanged, onRun)
        }

        // A schema with no button control of its own still needs a way to actually invoke the
        // contribution — this is that fallback, not a duplicate of one already declared.
        if (schema.controls.none { it.hasButton() }) {
            Spacer(Modifier.height(Gx.Space.s8))
            GraffuxButton(
                text = "Run",
                onClick = onRun,
                shape = GraffuxButtonShape.RECTANGLE,
                modifier = Modifier.fillMaxWidth().heightIn(min = FullWidthButtonHeight),
            )
        }
    }
}

private fun UiControl.hasButton(): Boolean = type == "button" || controls.any { it.hasButton() }

@Composable
private fun ControlList(
    controls: List<UiControl>,
    params: Map<String, ParamValue>,
    onParamChanged: (String, ParamValue) -> Unit,
    onRun: () -> Unit,
) {
    controls.forEach { control ->
        ControlRow(control, params, onParamChanged, onRun)
    }
}

@Composable
private fun ControlRow(
    control: UiControl,
    params: Map<String, ParamValue>,
    onParamChanged: (String, ParamValue) -> Unit,
    onRun: () -> Unit,
) {
    when (control.type) {
        "slider" -> {
            val current = (params[control.key] as? ParamValue.Num)?.value
                ?: control.default?.let { 0.0 } ?: 0.0
            val (min, max) = sliderBounds(control.min, control.max)
            val step = control.step?.toFloat()?.takeIf { it > 0f }
            val steps = step?.let { ((max - min) / it).toInt() - 1 }?.coerceAtLeast(0) ?: 0
            Column(Modifier.padding(vertical = Gx.Space.s4)) {
                Text(
                    "${control.label}  ${formatParam(current)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Slider(
                    value = current.toFloat().coerceIn(min, max),
                    onValueChange = { onParamChanged(control.key, ParamValue.Num(snapTo(it, min, step).toDouble())) },
                    valueRange = min..max,
                    steps = steps,
                )
            }
        }

        "number" -> {
            val current = (params[control.key] as? ParamValue.Num)?.value ?: 0.0
            // The typed text is state of its own: "1." and "-" are not yet numbers, so the param
            // can't carry them. It follows the param only once the param stops matching it.
            var typed by remember(control.key) { mutableStateOf(formatParam(current)) }
            val text = reconcileNumberText(typed, current)
            OutlinedTextField(
                value = text,
                onValueChange = { new ->
                    typed = new
                    new.toDoubleOrNull()?.let { onParamChanged(control.key, ParamValue.Num(it)) }
                },
                label = { Text(control.label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().padding(vertical = Gx.Space.s4),
            )
        }

        "toggle" -> {
            val current = (params[control.key] as? ParamValue.Bool)?.value ?: false
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onParamChanged(control.key, ParamValue.Bool(!current)) }
                    .padding(vertical = Gx.Space.s8),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    control.label,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    if (current) "On" else "Off",
                    color = if (current) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        "select" -> {
            val current = (params[control.key] as? ParamValue.Str)?.value
            Column(Modifier.padding(vertical = Gx.Space.s4)) {
                Text(
                    control.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(Gx.Space.s4))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
                    control.options.forEach { option ->
                        val selected = option.value == current
                        Box(
                            Modifier
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                    },
                                    Gx.Corner.Panel,
                                )
                                .clickable { onParamChanged(control.key, ParamValue.Str(option.value)) }
                                .padding(horizontal = Gx.Space.s8, vertical = Gx.Space.s8),
                        ) {
                            Text(
                                option.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        }

        "color" -> {
            // A full colour-wheel picker is real scope beyond this MVP pass (Graffux already has
            // one, SketchToolsDialog's ColorPickerDialog, but wiring a second host into this panel
            // is its own change) — a hex field, matching the schema's own RGBA/hex-string value
            // shape, is enough for a control that reports a string either way.
            val current = (params[control.key] as? ParamValue.Str)?.value ?: "#000000"
            OutlinedTextField(
                value = current,
                onValueChange = { onParamChanged(control.key, ParamValue.Str(it)) },
                label = { Text(control.label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = Gx.Space.s4),
            )
        }

        "text" -> {
            val current = (params[control.key] as? ParamValue.Str)?.value ?: ""
            OutlinedTextField(
                value = current,
                onValueChange = { onParamChanged(control.key, ParamValue.Str(it)) },
                label = { Text(control.label) },
                placeholder = control.placeholder?.let { { Text(it) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = Gx.Space.s4),
            )
        }

        "button" -> {
            GraffuxButton(
                text = control.label.ifBlank { "Run" },
                onClick = onRun,
                shape = GraffuxButtonShape.RECTANGLE,
                modifier = Modifier.fillMaxWidth().heightIn(min = FullWidthButtonHeight).padding(vertical = Gx.Space.s4),
            )
        }

        "group" -> {
            Column(Modifier.padding(top = Gx.Space.s8)) {
                if (control.label.isNotBlank()) {
                    Text(
                        control.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(Gx.Space.s4))
                }
                ControlList(control.controls, params, onParamChanged, onRun)
            }
        }

        // An unrecognised control type (a later schema version's) — see UiSchema's own doc
        // comment for why this parses at all rather than failing the whole panel. Nothing to
        // render for it; the rest of the panel still works.
        else -> {}
    }
}

/**
 * The slider's `min..max`, safe to hand to `coerceIn`/`valueRange` whatever a third-party schema
 * declares: a missing bound defaults to 0 / 1, a non-finite one likewise, and an inverted pair
 * (`min > max`, which would throw in `coerceIn`) is swapped.
 */
internal fun sliderBounds(min: Double?, max: Double?): Pair<Float, Float> {
    val lo = (min ?: 0.0).takeIf { it.isFinite() } ?: 0.0
    val hi = (max ?: 1.0).takeIf { it.isFinite() } ?: 1.0
    return if (lo <= hi) lo.toFloat() to hi.toFloat() else hi.toFloat() to lo.toFloat()
}

/**
 * What a number field shows: the [typed] text while it still means [current] (or isn't a number
 * yet, like "-" or ""), otherwise [current] as formatted, so an outside change to the param still
 * lands in the field.
 */
internal fun reconcileNumberText(typed: String, current: Double): String {
    val parsed = typed.toDoubleOrNull() ?: return typed
    return if (parsed == current) typed else formatParam(current)
}

private fun snapTo(value: Float, min: Float, step: Float?): Float {
    if (step == null || step <= 0f) return value
    val steps = ((value - min) / step).let { Math.round(it) }
    return min + steps * step
}

private fun formatParam(value: Double): String =
    if (value == Math.floor(value) && !value.isInfinite()) value.toInt().toString()
    else "%.2f".format(value)

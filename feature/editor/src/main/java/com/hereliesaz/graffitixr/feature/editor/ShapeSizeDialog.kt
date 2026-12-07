// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/ShapeSizeDialog.kt
@file:Suppress("MaxLineLength")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.hereliesaz.graffitixr.design.components.SurfaceKind
import com.hereliesaz.graffitixr.design.components.ToolSurface
import com.hereliesaz.graffitixr.design.theme.Gx

/**
 * Sets the width × height (px) of the active vector layer's shapes — the numeric alternative to
 * dragging resize handles (which needs a device). Fields are seeded from the layer's first shape;
 * [isLine] hides the height field, since a line's height is ignored (its width is its length). No
 * Apply button: typing only updates the local fields, and [onConfirm] fires once — with whatever
 * last parsed, falling back to the seeded value for a field left empty or mid-edit — when the
 * window closes. Closing the dialog (however it closes) *is* applying it, except that fields left
 * as seeded confirm nothing ([shapeSizeToConfirm]).
 */
@Composable
fun ShapeSizeDialog(
    currentWidth: Float,
    currentHeight: Float,
    isLine: Boolean,
    onConfirm: (width: Float, height: Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var widthText by remember { mutableStateOf(currentWidth.toInt().toString()) }
    var heightText by remember { mutableStateOf(currentHeight.toInt().toString()) }

    fun confirmAndDismiss() {
        shapeSizeToConfirm(widthText, heightText, isLine, currentWidth, currentHeight)?.let { (w, h) -> onConfirm(w, h) }
        onDismiss()
    }

    ToolSurface(
        kind = SurfaceKind.VALUE,
        title = if (isLine) "Line length" else "Shape size",
        onDismiss = ::confirmAndDismiss,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8),
            ) {
                OutlinedTextField(
                    value = widthText,
                    onValueChange = { widthText = it.filter(Char::isDigit).take(4) },
                    label = { Text(if (isLine) "Length" else "Width") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                if (!isLine) {
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it.filter(Char::isDigit).take(4) },
                        label = { Text("Height") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * What closing [ShapeSizeDialog] confirms, or null when nothing changed. The fields are seeded with
 * the truncated size (`150.7` shows as "150"), so untouched fields must confirm nothing rather than
 * write the truncated value back; a field left empty or mid-edit falls back to its current value.
 */
internal fun shapeSizeToConfirm(
    widthText: String,
    heightText: String,
    isLine: Boolean,
    currentWidth: Float,
    currentHeight: Float,
): Pair<Float, Float>? {
    val widthTouched = widthText != currentWidth.toInt().toString()
    val heightTouched = !isLine && heightText != currentHeight.toInt().toString()
    if (!widthTouched && !heightTouched) return null
    // An untouched dimension keeps its exact seed (the field shows it truncated).
    val w = if (widthTouched) widthText.toFloatOrNull() ?: currentWidth else currentWidth
    val h = if (heightTouched) heightText.toFloatOrNull() ?: currentHeight else currentHeight
    return w to h
}

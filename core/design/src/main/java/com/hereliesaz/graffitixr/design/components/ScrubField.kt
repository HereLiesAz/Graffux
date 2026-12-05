package com.hereliesaz.graffitixr.design.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import compose.conveyance.foundation.ConveyScrubAxis
import compose.conveyance.foundation.ConveyScrubColors
import compose.conveyance.foundation.ConveyScrubField
import compose.conveyance.foundation.ConveyScrubShape
import compose.conveyance.foundation.ConveyScrubSize
import com.hereliesaz.graffitixr.design.theme.Gx

/**
 * The one numeric control (spec/text-entry-audit.md, "ScrubField component"): a number you drag to change, and tap to
 * type (the sanctioned exception to "no text entry"). It is Convey's [ConveyScrubField] ([compose.conveyance]) in
 * Graffux's colours and type, nothing more: drag, the dot, tap-to-type, keys and accessibility are the library's,
 * unchanged. Motion and tone come from the ambient `LocalConveyGrammar` and `LocalConveyStyle`.
 *
 * The number is set in the label type, held in a [ConveyScrubShape.Rounded] field of ink on the rail's black. [label]
 * is the accessible name (required: a field names what it sets). The value is clamped into [valueRange] and snapped to
 * [step]; one dp of drag moves it [valuePerDp]. [onValueChangeFinished] is called when a drag ends or typed text is
 * accepted.
 */
@Composable
fun ScrubField(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    step: Float = 1f,
    valuePerDp: Float = 1f,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    ConveyScrubField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        axis = ConveyScrubAxis.Horizontal,
        size = ConveyScrubSize.Type(MaterialTheme.typography.labelLarge.fontSize, Gx.Space.s8),
        shape = ConveyScrubShape.Rounded,
        colors = ConveyScrubColors(
            text = scheme.onSurface,
            fill = Color.Black,
            outline = scheme.onSurface,
            showOutline = true,
        ),
        valueRange = valueRange,
        step = step,
        valuePerDp = valuePerDp,
        onValueChangeFinished = onValueChangeFinished,
    )
}

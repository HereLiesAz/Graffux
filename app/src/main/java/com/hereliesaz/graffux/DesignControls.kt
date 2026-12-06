@file:Suppress("MagicNumber", "FunctionNaming", "LongParameterList", "MatchingDeclarationName", "MaxLineLength")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.graffitixr.design.theme.RobotoCondensedFamily
import com.hereliesaz.graffitixr.design.theme.RobotoMonoFamily
import kotlin.math.roundToInt

/*
 * The controls the design tools are built from, measured off the mockup's "Design tools" boards:
 * pill chips, the numeric fields, and the label + controls rows. Each comes in the two densities
 * the mockup draws: the phone's sheet (14sp rows, 44dp tall, 96dp label column) and the
 * tablet's 320dp side panel (13sp, 72dp label column, 32dp fields).
 */

/** The design tools' colours. */
internal object DesignInk {
    val Ink = com.hereliesaz.graffitixr.design.theme.Ink
    val Muted = com.hereliesaz.graffitixr.design.theme.AshLight
    val Faint = com.hereliesaz.graffitixr.design.theme.Ash
    val Line = com.hereliesaz.graffitixr.design.theme.Graphite700
    val Swatch = com.hereliesaz.graffitixr.design.theme.Graphite600
    val Canvas = com.hereliesaz.graffitixr.design.theme.Ground
    val Field = com.hereliesaz.graffitixr.design.theme.Graphite900
    val Panel = com.hereliesaz.graffitixr.design.theme.Graphite900
}

/** Which of the two layouts a control is drawn for. */
internal enum class DesignDensity(val rowLabelWidth: Dp, val fontSize: Int, val rowHeight: Dp) {
    SHEET(96.dp, 14, Gx.Hit.Min),
    PANEL(72.dp, 13, 40.dp),
}

/** A pill chip (the mockup's 32dp buttons): ink-filled when [on], outlined otherwise. */
@Composable
internal fun DesignChip(
    label: String,
    on: Boolean,
    tag: String,
    height: Dp = 32.dp,
    /** False for a one-shot action (Export): drawn [on] for emphasis, never announced as "selected". */
    toggle: Boolean = true,
    /** [Role.RadioButton] for a chip that is one of a set (the Shape tool's modes). */
    role: Role = Role.Button,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            // A 48dp touch target around the mockup's 32dp chip.
            .minimumInteractiveComponentSize()
            .height(height)
            .clip(Gx.Corner.Control)
            .then(
                if (on) Modifier.background(DesignInk.Ink) else Modifier.border(Gx.Strokes.hair, DesignInk.Line, Gx.Corner.Control),
            )
            .clickable(role = role, onClick = onClick)
            .then(if (toggle) Modifier.semantics { selected = on } else Modifier)
            .padding(horizontal = if (height > 32.dp) Gx.Space.s16 else Gx.Space.s8)
            .testTag(tag),
    ) {
        Text(
            label,
            color = if (on) DesignInk.Canvas else DesignInk.Ink,
            fontSize = Gx.Type.Body,
            fontWeight = FontWeight.SemiBold,
            fontFamily = RobotoCondensedFamily,
            maxLines = 1,
        )
    }
}

/** A row of chips, one of which is [selected]. */
@Composable
internal fun <T> DesignChoice(
    options: List<Pair<T, String>>,
    selected: T?,
    tagPrefix: String,
    onPick: (T) -> Unit,
) {
    // Scrolls sideways when the chips are wider than the row (Pin X / Pin Y on a phone).
    Row(
        horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        options.forEach { (value, label) ->
            DesignChip(label, on = value == selected, tag = "$tagPrefix.${label.lowercase()}", onClick = { onPick(value) })
        }
    }
}

/** A label and its controls on one line. */
@Composable
internal fun DesignRow(label: String, density: DesignDensity, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(density.rowHeight)
            .padding(horizontal = if (density == DesignDensity.SHEET) Gx.Space.s16 else 0.dp),
    ) {
        Text(
            label,
            color = if (density == DesignDensity.SHEET) DesignInk.Ink else DesignInk.Muted,
            fontSize = density.fontSize.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = RobotoCondensedFamily,
            maxLines = 1,
            modifier = Modifier.width(density.rowLabelWidth),
        )
        content()
    }
}

/** A section's heading in the side panel, with an optional action at its end ("+", "Remove"). */
@Composable
internal fun DesignSectionHeader(title: String, action: String? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = Gx.Space.s24)) {
        Text(
            title,
            color = DesignInk.Ink,
            fontSize = Gx.Type.Body,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = RobotoCondensedFamily,
            modifier = Modifier.weight(1f),
        )
        if (action != null && onAction != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .clickable(role = Role.Button, onClick = onAction)
                    .semantics { contentDescription = actionLabel ?: action }
                    .padding(horizontal = Gx.Space.s8)
                    .testTag("design.section.${title.lowercase()}.action"),
            ) {
                Text(action, color = DesignInk.Muted, fontSize = if (action.length == 1) Gx.Type.Title else Gx.Type.Body, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** One side-panel section: a rule above, 12 x 16 padding, its rows 8dp apart. */
@Composable
internal fun DesignPanelSection(tag: String, content: @Composable () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Gx.Space.s8),
        modifier = Modifier
            .fillMaxWidth()
            .drawTopRule()
            .padding(horizontal = Gx.Space.s16, vertical = Gx.Space.s12)
            .testTag(tag),
    ) { content() }
}

private fun Modifier.drawTopRule(): Modifier = drawBehind {
    drawLine(DesignInk.Line, Offset(0f, 0f), Offset(size.width, 0f), Gx.Strokes.hair.toPx())
}

/** How a number reads in a field: whole numbers bare, others to one place. */
internal fun designNumber(value: Float): String {
    val rounded = (value * 10f).roundToInt() / 10f
    return if (rounded == rounded.roundToInt().toFloat()) rounded.roundToInt().toString() else rounded.toString()
}

/** An entry as a number: a comma reads as a point; NaN and infinities (which parse, and then throw in [designNumber]) are not numbers. */
internal fun parseDesignNumber(entry: String): Float? =
    entry.trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }

/**
 * A numeric field: [label] then the value in mono. Typing does nothing until Done or the field
 * loses focus, then [onCommit] gets the parsed number (an entry that does not parse is dropped and
 * the field shows the value again).
 */
@Composable
internal fun DesignNumberField(
    label: String,
    value: Float?,
    density: DesignDensity,
    tag: String,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = value != null,
) {
    val shown = value?.let(::designNumber) ?: "–"
    var text by remember(shown) { mutableStateOf(shown) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(shown) { if (!focused) text = shown }
    // Done then the focus leaving would otherwise commit the same entry twice (two undo steps).
    var committed by remember(shown) { mutableStateOf<String?>(null) }
    fun commit() {
        val entry = text.trim()
        if (entry == committed) return
        val parsed = parseDesignNumber(entry)
        if (parsed != null && parsed != value) {
            committed = entry
            onCommit(parsed)
        } else {
            text = shown
        }
    }
    val field: @Composable (Modifier) -> Unit = { m ->
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(
                color = DesignInk.Ink,
                fontFamily = RobotoMonoFamily,
                fontSize = if (density == DesignDensity.SHEET) Gx.Type.Body else Gx.Type.Label,
            ),
            cursorBrush = SolidColor(DesignInk.Ink),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit(); focus.clearFocus() }),
            modifier = m
                .onFocusChanged { state ->
                    if (focused && !state.isFocused) commit()
                    focused = state.isFocused
                }
                .semantics { contentDescription = label }
                .testTag(tag),
        )
    }
    if (density == DesignDensity.SHEET) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8),
            modifier = modifier
                .heightIn(min = 40.dp)
                .border(Gx.Strokes.hair, DesignInk.Line, Gx.Corner.Panel)
                .padding(horizontal = Gx.Space.s8),
        ) {
            Text(label, color = DesignInk.Faint, fontSize = Gx.Type.Label, fontFamily = RobotoCondensedFamily)
            field(Modifier.weight(1f))
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8), modifier = modifier) {
            Text(label, color = DesignInk.Faint, fontSize = Gx.Type.Label, fontFamily = RobotoMonoFamily, modifier = Modifier.width(18.dp))
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 32.dp)
                    .background(DesignInk.Field, Gx.Corner.Control)
                    .border(Gx.Strokes.hair, DesignInk.Line, Gx.Corner.Control)
                    .padding(horizontal = Gx.Space.s8),
            ) { field(Modifier.fillMaxWidth()) }
        }
    }
}

/** A colour swatch, [size] square with the mockup's thin outline. */
@Composable
internal fun DesignSwatch(argb: Long?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .background(argb?.let { Color(it.toInt()) } ?: Color.Transparent, Gx.Corner.Control)
            .border(Gx.Strokes.hair, DesignInk.Swatch, Gx.Corner.Control),
    )
}

/** `#RRGGBB` (with the alpha first when it is not opaque). */
internal fun designHex(argb: Long): String {
    val v = argb and 0xFFFFFFFFL
    val alpha = (v ushr 24).toInt()
    return if (alpha == 0xFF) "#%06X".format(v and 0xFFFFFF) else "#%08X".format(v)
}

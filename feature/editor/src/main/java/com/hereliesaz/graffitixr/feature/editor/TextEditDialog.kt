// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/TextEditDialog.kt
package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.ui.res.stringResource
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape
import com.hereliesaz.graffitixr.design.components.AppBottomSheet
import com.hereliesaz.graffitixr.design.theme.Gx
import kotlin.math.roundToInt

/** Swatch palette offered for text colour. */
private val TEXT_COLORS = listOf(
    Color.White, Color.Black, Color.Red, Color(0xFFFF9800),
    Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta,
)

/**
 * Edits a text layer's content, font, size, kerning, colour, and bold/italic/outline/drop-shadow
 * style. Every change applies live — the callbacks re-rasterize the layer through the view model.
 * Seeded from the layer's current params.
 */
@Composable
fun TextEditDialog(
    initialText: String,
    initialFontName: String,
    initialSizeDp: Float,
    initialKerningEm: Float,
    initialColorArgb: Int,
    initialBold: Boolean,
    initialItalic: Boolean,
    initialHasOutline: Boolean,
    initialHasDropShadow: Boolean,
    onTextChange: (String) -> Unit,
    onFontChange: (String) -> Unit,
    onSizeChange: (Float) -> Unit,
    // Brackets one drag of the size/kerning sliders (undo + persist) — see
    // EditorViewModel.onLayerEditStart/onLayerEditEnd. Without these, resizing text here reverted
    // on relaunch and couldn't be undone, unlike every other control in this dialog (each of which
    // is a single tap, not a drag, so it can push history and save inline).
    onSizeStart: () -> Unit,
    onSizeCommit: () -> Unit,
    onKerningChange: (Float) -> Unit,
    onKerningStart: () -> Unit,
    onKerningCommit: () -> Unit,
    onColorChange: (Int) -> Unit,
    onStyleChange: (bold: Boolean, italic: Boolean, hasOutline: Boolean, hasDropShadow: Boolean) -> Unit,
    onAlign: (AlignMode) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    var fontName by remember { mutableStateOf(initialFontName) }
    var size by remember { mutableFloatStateOf(initialSizeDp.coerceIn(8f, 300f)) }
    var kerning by remember { mutableFloatStateOf(initialKerningEm.coerceIn(-0.2f, 1f)) }
    var colorArgb by remember { mutableIntStateOf(initialColorArgb) }
    var bold by remember { mutableStateOf(initialBold) }
    var italic by remember { mutableStateOf(initialItalic) }
    var hasOutline by remember { mutableStateOf(initialHasOutline) }
    var hasDropShadow by remember { mutableStateOf(initialHasDropShadow) }
    // True from the first onValueChange of a drag until onValueChangeFinished — see
    // LayerOptionsDialog's identical isDraggingOpacity for why a stock Slider needs this.
    var isDraggingSize by remember { mutableStateOf(false) }
    var isDraggingKerning by remember { mutableStateOf(false) }

    // A bottom sheet on phone and tablet alike, for now: editing in place on the canvas, with a
    // formatting bar over the keyboard, needs the text layer's on-screen bounds and an IME-driven
    // canvas edit mode that do not exist yet. A sheet leaves the upper canvas (and the text) visible.
    AppBottomSheet(title = stringResource(R.string.text_text), onDismiss = onDismiss, largeTargets = true) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Gx.Space.s8),
        ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; onTextChange(it) },
                    placeholder = { Text(stringResource(R.string.text_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                // Any Google Fonts family name — GoogleFontCache resolves it through the Downloadable
                // Fonts provider, so this is a free-text field rather than a fixed picker list.
                OutlinedTextField(
                    value = fontName,
                    onValueChange = { fontName = it; onFontChange(it) },
                    label = { Text(stringResource(R.string.text_font)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(stringResource(R.string.text_size, size.roundToInt()))
                Slider(
                    value = size,
                    onValueChange = {
                        if (!isDraggingSize) { isDraggingSize = true; onSizeStart() }
                        size = it
                        onSizeChange(it)
                    },
                    onValueChangeFinished = { isDraggingSize = false; onSizeCommit() },
                    valueRange = 8f..300f,
                )

                Text(stringResource(R.string.text_tracking, "%.2f".format(kerning)))
                Slider(
                    value = kerning,
                    onValueChange = {
                        if (!isDraggingKerning) { isDraggingKerning = true; onKerningStart() }
                        kerning = it
                        onKerningChange(it)
                    },
                    onValueChangeFinished = { isDraggingKerning = false; onKerningCommit() },
                    valueRange = -0.2f..1f,
                )

                // Colour swatches.
                Row(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
                    TEXT_COLORS.forEach { swatch ->
                        val argb = swatch.toArgb()
                        val selected = argb == colorArgb
                        Box(
                            modifier = Modifier
                                .size(Gx.Space.s24)
                                .background(swatch, CircleShape)
                                .border(
                                    width = if (selected) 3.dp else Gx.Strokes.hair,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                    shape = CircleShape,
                                )
                                .clickable { colorArgb = argb; onColorChange(argb) },
                        )
                    }
                }

                // Bold / italic / outline / drop-shadow toggles.
                Row(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
                    GraffuxButton(
                        text = if (bold) stringResource(R.string.text_bold) else stringResource(R.string.text_bold_2),
                        onClick = { bold = !bold; onStyleChange(bold, italic, hasOutline, hasDropShadow) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                    GraffuxButton(
                        text = if (italic) stringResource(R.string.text_italic)
                            else stringResource(R.string.text_italic_2),
                        onClick = { italic = !italic; onStyleChange(bold, italic, hasOutline, hasDropShadow) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
                    GraffuxButton(
                        text = if (hasOutline) stringResource(R.string.text_outline)
                            else stringResource(R.string.text_outline_2),
                        onClick = { hasOutline = !hasOutline; onStyleChange(bold, italic, hasOutline, hasDropShadow) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                    GraffuxButton(
                        text = if (hasDropShadow) stringResource(R.string.text_shadow)
                            else stringResource(R.string.text_shadow_2),
                        onClick = { hasDropShadow = !hasDropShadow; onStyleChange(bold, italic, hasOutline, hasDropShadow) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                }

                // Layer alignment on the artboard.
                Row(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
                    GraffuxButton(
                        text = stringResource(R.string.text_left),
                        onClick = { onAlign(AlignMode.LEFT) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                    GraffuxButton(
                        text = stringResource(R.string.text_center),
                        onClick = { onAlign(AlignMode.H_CENTER) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                    GraffuxButton(
                        text = stringResource(R.string.text_right),
                        onClick = { onAlign(AlignMode.RIGHT) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
                    GraffuxButton(
                        text = stringResource(R.string.text_top),
                        onClick = { onAlign(AlignMode.TOP) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                    GraffuxButton(
                        text = stringResource(R.string.text_middle),
                        onClick = { onAlign(AlignMode.V_CENTER) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                    GraffuxButton(
                        text = stringResource(R.string.text_bottom),
                        onClick = { onAlign(AlignMode.BOTTOM) },
                        shape = GraffuxButtonShape.RECTANGLE,
                    )
                }

                GraffuxButton(
                    text = stringResource(R.string.text_done),
                    onClick = onDismiss,
                    shape = GraffuxButtonShape.RECTANGLE,
                )
        }
    }
}

// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/BackgroundColorDialog.kt
package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.design.theme.Gx
import com.hereliesaz.graffitixr.design.theme.CheckerDark
import com.hereliesaz.graffitixr.design.theme.CheckerLight
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.SurfaceKind
import com.hereliesaz.graffitixr.design.components.ToolSurface

/** Canvas-background swatch palette: neutrals plus a few tints. */
private val BACKGROUND_COLORS = listOf(
    Color.Black,
    Color(0xFF1E1E1E),
    Color(0xFF808080),
    Color(0xFFD0D0D0),
    Color.White,
    Color(0xFFFDF6E3), // warm paper
    Color(0xFF0D1B2A), // navy
    Color(0xFF12261E), // forest
    Color(0xFF2A1A2E), // plum
    Color.Transparent, // see-through page (rendered as a checkerboard swatch)
)

/**
 * Picks the background colour: what an export is filled with, and what a 3D surface fills with. [current] is
 * ringed; tapping a swatch applies it via [onSelect]. Swatch-only for now — a full colour wheel can
 * come later.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackgroundColorDialog(
    current: Color,
    onSelect: (Color) -> Unit,
    onDismiss: () -> Unit,
) {
    ToolSurface(kind = SurfaceKind.PICKER, title = "Background", onDismiss = onDismiss) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8),
            verticalArrangement = Arrangement.spacedBy(Gx.Space.s8),
        ) {
            BACKGROUND_COLORS.forEach { swatch ->
                val selected = swatch == current
                val isTransparent = swatch.alpha == 0f
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .then(
                            // Transparent → paint a checkerboard so the swatch reads as "see-through".
                            if (isTransparent) Modifier.drawBehind {
                                drawRect(CheckerLight)
                                val c = 9f
                                var yy = 0
                                while (yy * c < size.height) {
                                    var xx = 0
                                    while (xx * c < size.width) {
                                        if ((xx + yy) % 2 == 0) drawRect(
                                            CheckerDark,
                                            topLeft = Offset(xx * c, yy * c),
                                            size = Size(c, c),
                                        )
                                        xx++
                                    }
                                    yy++
                                }
                            } else Modifier.background(swatch, Gx.Corner.Control)
                        )
                        .border(
                            width = if (selected) 3.dp else Gx.Strokes.hair,
                            color = if (selected) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                            shape = Gx.Corner.Control,
                        )
                        .clickable { onSelect(swatch) },
                )
            }
        }
    }
}

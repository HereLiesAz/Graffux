// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/VectorStrokeDialog.kt
@file:Suppress("EmptyElseBlock", "MaxLineLength")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.hereliesaz.graffitixr.design.components.SurfaceKind
import com.hereliesaz.graffitixr.design.components.ToolSurface
import kotlin.math.roundToInt

/**
 * Sets the outline (stroke) width for every shape on the active vector layer. 0 = no outline
 * (fill only). Seeded from [currentWidth]. No Apply button: dragging the slider only updates the
 * local preview, and [onApply] fires once with the final value when the window closes — closing
 * the dialog (however it closes) *is* applying it, rather than a separate step on top of it. A
 * close with the value left at its seed applies nothing (the seed is clamped, so writing it back
 * would change a width the user never touched).
 */
@Composable
fun VectorStrokeDialog(
    currentWidth: Float,
    onApply: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val seed = currentWidth.coerceIn(0f, 100f)
    var width by remember { mutableFloatStateOf(seed) }

    // Applies only a value the user moved: dismissing untouched must not write the clamped seed back.
    ToolSurface(kind = SurfaceKind.VALUE, title = "Stroke width", onDismiss = { if (width != seed) onApply(width); onDismiss() }) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(if (width < 0.5f) "No outline" else "${width.roundToInt()} px")
            Slider(
                value = width,
                onValueChange = { width = it },
                valueRange = 0f..100f,
            )
        }
    }
}

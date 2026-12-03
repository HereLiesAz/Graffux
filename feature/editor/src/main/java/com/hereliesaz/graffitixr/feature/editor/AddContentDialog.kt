// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/AddContentDialog.kt
package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.hereliesaz.graffitixr.design.components.FullWidthButtonHeight
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape
import com.hereliesaz.graffitixr.design.components.SurfaceKind
import com.hereliesaz.graffitixr.design.components.ToolSurface
import com.hereliesaz.graffitixr.design.theme.Gx

/**
 * Window listing everything that can be added as a new layer — text and the basic shapes.
 * Replaces the flat "Add" rail sub-item list (was 7 always-visible rail buttons); the rail now
 * has a single "Add" item that opens this instead.
 */
@Composable
fun AddContentDialog(
    onAddText: () -> Unit,
    onAddRectangle: () -> Unit,
    onAddEllipse: () -> Unit,
    onAddLine: () -> Unit,
    onAddTriangle: () -> Unit,
    onAddPentagon: () -> Unit,
    onAddHexagon: () -> Unit,
    onDismiss: () -> Unit,
) {
    val choices = listOf(
        "Text" to onAddText,
        "Rectangle" to onAddRectangle,
        "Ellipse" to onAddEllipse,
        "Line" to onAddLine,
        "Triangle" to onAddTriangle,
        "Pentagon" to onAddPentagon,
        "Hexagon" to onAddHexagon,
    )
    ToolSurface(kind = SurfaceKind.FORM, title = "Add", onDismiss = onDismiss) {
        // Plain Column of Rows, not LazyVerticalGrid: this window's content already sits inside
        // ToolSurface's own scrollable Column, and a lazy grid nested there is built on
        // SubcomposeLayout -- AzWindow's sizing asks its content for an intrinsic measurement,
        // which Compose refuses to do across a SubcomposeLayout boundary, crashing the instant
        // this window opened. Seven fixed choices have nothing to virtualize anyway.
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Gx.Space.s8),
        ) {
            choices.chunked(3).forEach { row ->
                // Equal heights: a label that wraps makes its button taller, and its neighbours stretch to match.
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8),
                ) {
                    row.forEach { (label, onSelect) ->
                        GraffuxButton(
                            text = label,
                            onClick = { onSelect(); onDismiss() },
                            shape = GraffuxButtonShape.RECTANGLE,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = FullWidthButtonHeight),
                        )
                    }
                    repeat(3 - row.size) { Box(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

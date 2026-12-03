package com.hereliesaz.graffitixr.design.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import com.hereliesaz.graffitixr.design.theme.Gx

/**
 * A leading bar in the ink colour on a selected row. A tint alone (primary at low alpha over a grey
 * surface) is the same grey as the unselected row, so selection has to carry a shape too.
 */
fun Modifier.selectedBar(selected: Boolean): Modifier =
    if (!selected) this else composed {
        val ink = MaterialTheme.colorScheme.primary
        drawBehind { drawRect(ink, size = Size(Gx.Space.s4.toPx(), size.height)) }
    }

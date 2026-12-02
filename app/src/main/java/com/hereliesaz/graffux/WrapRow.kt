package com.hereliesaz.graffux

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A row that wraps onto further lines when its children do not fit the width: the controls under a slider
 * column that is narrower than the old sheet (the Adjust drop-down). It keeps what the plain `Row` it replaced did:
 * each child is centred vertically on its line, and a content shorter than the incoming minimum height (the
 * `heightIn(min = 44.dp)` of those rows) is centred in it by the layout system, as a `Row`'s is. Lines are
 * [verticalSpacing] apart.
 */
@Suppress("FunctionNaming")
@Composable
internal fun WrapRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalSpacing: Dp = WrapRowLineSpacing,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gap = horizontalArrangement.spacing.roundToPx().coerceAtLeast(0)
        val lineGap = verticalSpacing.roundToPx().coerceAtLeast(0)
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val lines = mutableListOf<MutableList<Placeable>>()
        var line = mutableListOf<Placeable>()
        var used = 0
        for (m in measurables) {
            val p = m.measure(loose)
            val next = if (line.isEmpty()) p.width else used + gap + p.width
            val overflows = constraints.hasBoundedWidth && next > constraints.maxWidth
            if (line.isNotEmpty() && overflows) {
                lines += line
                line = mutableListOf()
                used = 0
            }
            used = if (line.isEmpty()) p.width else used + gap + p.width
            line += p
        }
        if (line.isNotEmpty()) lines += line
        val heights = lines.map { l -> l.maxOf { it.height } }
        val spacing = lineGap * (lines.size - 1).coerceAtLeast(0)
        val widest = lines.maxOfOrNull { l -> l.sumOf { it.width } + gap * (l.size - 1) } ?: 0
        val width = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            widest.coerceAtLeast(constraints.minWidth)
        }
        val tall = heights.sum() + spacing
        val height = if (constraints.hasBoundedHeight) tall.coerceAtMost(constraints.maxHeight) else tall
        layout(width, height) {
            var y = 0
            lines.forEachIndexed { i, l ->
                var x = 0
                l.forEach { p ->
                    p.placeRelative(x, y + (heights[i] - p.height) / 2)
                    x += p.width + gap
                }
                y += heights[i] + lineGap
            }
        }
    }
}

/** The space between wrapped lines, the same as the 6dp the rows keep between their children. */
internal val WrapRowLineSpacing = 6.dp

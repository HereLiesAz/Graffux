@file:Suppress("MagicNumber", "MaxLineLength", "LongParameterList", "CyclomaticComplexMethod", "MatchingDeclarationName", "FunctionNaming", "LongMethod", "TooManyFunctions")

package com.hereliesaz.graffux

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.screenBounds

/** One row of a [FloatingToolbox]: a labelled action. */
internal data class ToolboxAction(val text: String, val lit: Boolean = false, val onClick: () -> Unit)

/** What a [FloatingToolbox] shows: its header button, and the rows it opens to. */
internal data class ToolboxSpec(
    val id: String,
    val title: String,
    val icon: Int,
    val lit: Boolean,
    val actions: List<ToolboxAction>,
)

/**
 * A workspace's toolbox (Animation, 3D, Reference, Figma, Extensions), switched on from View…: a
 * one-button pill that opens to its actions beside it. Drag the pill anywhere; it starts at
 * [initialOffset] (pixels from the top-left of the space it is placed in).
 */
@Suppress("FunctionNaming")
@Composable
internal fun FloatingToolbox(
    spec: ToolboxSpec,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    initialOffset: IntOffset,
    modifier: Modifier = Modifier,
) {
    var offset by rememberSaveable(spec.id, stateSaver = IntOffsetSaver) { mutableStateOf(initialOffset) }
    var pill by remember { mutableStateOf<DropRect?>(null) }
    Box(modifier) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .offset { offset }
                .onGloballyPositioned { pill = it.screenBounds() }
                .pointerInput(spec.id) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        offset = IntOffset(offset.x + drag.x.roundToInt(), offset.y + drag.y.roundToInt())
                    }
                },
        ) {
            RailPill(Modifier.testTag("toolbox.${spec.id}.pill")) {
                RailButton(
                    label = spec.title,
                    light = RailLight(active = spec.lit),
                    testTag = "toolbox.${spec.id}",
                    onClick = { onExpandedChange(!expanded) },
                ) { RailGlyph(spec.icon, active = spec.lit) }
            }
        }
        // The actions open beside the pill wherever it has been dragged, and clear of every other rail.
        if (expanded) {
            AnchoredMenuPanel(
                anchor = pill,
                rows = spec.actions.map { MenuRow.Page(if (it.lit) "${it.text} ✓" else it.text, it.onClick) },
                // Light-dismiss: a press anywhere else folds it; the pill (its anchor) is the trigger.
                onDismiss = { onExpandedChange(false) },
                title = spec.title,
                maxHeight = 360.dp,
            )
        }
    }
}

private val IntOffsetSaver = androidx.compose.runtime.saveable.Saver<IntOffset, List<Int>>(
    save = { listOf(it.x, it.y) },
    restore = { IntOffset(it[0], it[1]) },
)

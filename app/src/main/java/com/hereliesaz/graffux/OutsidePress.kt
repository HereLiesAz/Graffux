package com.hereliesaz.graffux

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.hereliesaz.graffitixr.design.components.DropRect

/** Whether [point] (screen pixels) is inside this rect. */
internal fun DropRect.containsPoint(point: Offset): Boolean =
    point.x >= left && point.x < right && point.y >= top && point.y < bottom

/**
 * Calls [onOutside] on the first pointer-down while [isOpen] that lands outside every rect of [inside] (screen
 * pixels; null ones are not laid out and count for nothing). It watches the Initial pass and consumes nothing, so the
 * press is seen before any control and still reaches its target: tapping another control closes the menu and
 * activates that control in the same touch. Put it on the outermost container of the screen.
 */
internal fun Modifier.closeOnOutsidePress(
    isOpen: () -> Boolean,
    inside: () -> List<DropRect?>,
    onOutside: () -> Unit,
): Modifier = composed {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val open by rememberUpdatedState(isOpen)
    val rects by rememberUpdatedState(inside)
    val close by rememberUpdatedState(onOutside)
    onGloballyPositioned { coords = it }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                val at = down?.let { d -> coords?.takeIf { it.isAttached }?.localToScreen(d.position) }
                if (open() && at != null && rects().none { it?.containsPoint(at) == true }) close()
            }
        }
    }
}

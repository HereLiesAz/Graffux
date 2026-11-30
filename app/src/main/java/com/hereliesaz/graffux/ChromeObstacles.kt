package com.hereliesaz.graffux

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * The registry of what the editor's chrome occupies, and the host that puts a drop-down clear of it.
 * Every rail / pill / docked panel reports its window bounds here ([chromeObstacle]); a drop-down
 * ([AnchoredDropDown]) asks for them live when it measures, so rotation, insets, handedness, a docked
 * panel and the number of rails all change the answer without anyone knowing about them.
 * Contract: spec/chrome-layout.md, "Drop-down placement".
 */

/** The live set of chrome rectangles, in window pixels; snapshot state, so readers re-measure on change. */
internal class ChromeObstacles {
    private val entries = mutableStateMapOf<Any, DropRect>()

    /** The safe area the chrome is drawn in (screen pixels): what a drop-down stays inside, even from a popup. */
    var safeArea: DropRect? by mutableStateOf(null)

    internal fun update(key: Any, bounds: DropRect) {
        if (entries[key] != bounds) entries[key] = bounds
    }

    internal fun remove(key: Any) {
        entries.remove(key)
    }

    /** Every registered rectangle; reading it in a layout or composition subscribes to changes. */
    internal fun snapshot(): List<DropRect> = entries.values.toList()
}

/** Provided by [ChromeSafeArea]; null with no chrome (a standalone preview): nothing to avoid. */
internal val LocalChromeObstacles = staticCompositionLocalOf<ChromeObstacles?> { null }

/**
 * This element's bounds in screen pixels. Screen space, not window space, so a popup (its own window)
 * and the main window agree on where things are.
 */
internal fun LayoutCoordinates.screenBounds(): DropRect {
    val at = positionOnScreen()
    return DropRect(at.x, at.y, at.x + size.width, at.y + size.height)
}

/**
 * Reports this element's window bounds to [LocalChromeObstacles] while it is composed, and withdraws
 * them when it leaves. Apply it to the drawn pill or panel (after any outer padding), not to a larger parent.
 */
internal fun Modifier.chromeObstacle(): Modifier = composed {
    val registry = LocalChromeObstacles.current
    val key = remember { Any() }
    DisposableEffect(registry, key) { onDispose { registry?.remove(key) } }
    if (registry == null) {
        Modifier
    } else {
        Modifier.onGloballyPositioned { registry.update(key, it.screenBounds()) }
    }
}

/** The smallest a menu may usefully be squeezed before another spot is preferred: about three rows. */
private val MinDropDownWidth = 200.dp
private val MinDropDownHeight = 144.dp

/**
 * Hosts one drop-down [content] over the whole parent (it only claims the area it is laid over; touches
 * elsewhere pass through) and places it with [placeDropDown] relative to [anchor] (window pixels), clear of
 * every registered chrome obstacle. The content is measured at its natural size, placed, then constrained to
 * the rectangle it was given, so a menu that had to shrink scrolls inside it (its own scroll container).
 * [preferredSide] null means beside the anchor, away from the nearest screen edge ([besideSide]).
 * Nothing is composed until [anchor] and the host's own position are known (one frame).
 */
@Suppress("FunctionNaming", "LongMethod")
@Composable
internal fun AnchoredDropDown(
    anchor: DropRect?,
    modifier: Modifier = Modifier,
    preferredSide: DropSide? = DropSide.BELOW,
    /** The width to ask for when the content fills what it is given (a menu's rows); null: its intrinsic width. */
    fillWidth: androidx.compose.ui.unit.Dp? = null,
    content: @Composable () -> Unit,
) {
    val obstacles = LocalChromeObstacles.current
    val density = LocalDensity.current
    var origin by remember { mutableStateOf<Offset?>(null) }
    val gap = with(density) { RailEdgeGap.toPx() }
    val minSize = with(density) { DropSize(MinDropDownWidth.toPx(), MinDropDownHeight.toPx()) }
    Layout(
        content = { if (anchor != null && origin != null) content() },
        modifier = modifier.fillMaxSize().onGloballyPositioned { origin = it.positionOnScreen() },
    ) { measurables, constraints ->
        val o = origin
        val menu = measurables.firstOrNull()
        val bounded = constraints.hasBoundedWidth && constraints.hasBoundedHeight
        val known = if (anchor != null && bounded) o else null
        if (menu == null || anchor == null || known == null) {
            val p = menu?.measure(constraints.copy(minWidth = 0, minHeight = 0))
            return@Layout layout(constraints.minWidth, constraints.minHeight) {
                p?.place(0, 0)
            }
        }
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val naturalW = (fillWidth?.roundToPx() ?: menu.maxIntrinsicWidth(h)).coerceIn(0, w)
        val naturalH = menu.minIntrinsicHeight(naturalW).coerceIn(0, h)
        val own = DropRect(known.x, known.y, known.x + w, known.y + h)
        // Inside the safe area, not just inside this layer: a popup spans the whole window, status bar included.
        val container = obstacles?.safeArea?.intersect(own) ?: own
        val placed = placeDropDown(
            anchor = anchor,
            menuSize = DropSize(naturalW.toFloat(), naturalH.toFloat()),
            container = container,
            obstacles = obstacles?.snapshot().orEmpty(),
            gap = gap,
            preferredSide = preferredSide ?: besideSide(anchor, container),
            minSize = minSize,
        )
        val maxW = floor(placed.rect.width).toInt().coerceIn(0, w)
        val maxH = floor(placed.rect.height).toInt().coerceIn(0, h)
        val p = menu.measure(Constraints(maxWidth = maxW, maxHeight = maxH))
        layout(w, h) {
            p.place((placed.rect.left - known.x).roundToInt(), (placed.rect.top - known.y).roundToInt())
        }
    }
}

/** A [MenuPanel] opened as a drop-down from [anchor]; see [AnchoredDropDown]. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun AnchoredMenuPanel(
    anchor: DropRect?,
    rows: List<MenuRow>,
    onDismiss: () -> Unit,
    title: String? = null,
    preferredSide: DropSide? = null,
    maxHeight: androidx.compose.ui.unit.Dp = 520.dp,
) {
    AnchoredDropDown(anchor, preferredSide = preferredSide, fillWidth = MenuPanelMaxWidth) {
        MenuPanel(rows = rows, onDismiss = onDismiss, title = title, maxHeight = maxHeight)
    }
}

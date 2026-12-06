package com.hereliesaz.graffitixr.design.components

import com.hereliesaz.graffitixr.design.theme.Gx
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
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * The registry of what the editor's chrome occupies, and the hosts that put a surface clear of it.
 * Every rail / pill / docked panel reports its screen bounds here ([chromeObstacle]); a drop-down
 * ([AnchoredDropDown]) or a surface that takes a band of the screen ([ChromeRunLayer]) asks for them live
 * when it measures, so rotation, insets, handedness, a docked panel and the number of rails all change the
 * answer without anyone knowing about them.
 * Contract: spec/chrome-layout.md, "Drop-down placement".
 */

/** The live set of chrome rectangles, in screen pixels; snapshot state, so readers re-measure on change. */
class ChromeObstacles {
    private val entries = mutableStateMapOf<Any, DropRect>()

    /** The safe area the chrome is drawn in (screen pixels): what a drop-down stays inside, even from a popup. */
    var safeArea: DropRect? by mutableStateOf(null)

    /** Records (or moves) the rectangle registered under [key]. */
    fun update(key: Any, bounds: DropRect) {
        if (entries[key] != bounds) entries[key] = bounds
    }

    /** Withdraws the rectangle registered under [key]. */
    fun remove(key: Any) {
        entries.remove(key)
    }

    /** Every registered rectangle; reading it in a layout or composition subscribes to changes. */
    fun snapshot(): List<DropRect> = entries.values.toList()
}

/** Provided once near the root (and by `ChromeSafeArea` if nobody did); null with no chrome: nothing to avoid. */
val LocalChromeObstacles = staticCompositionLocalOf<ChromeObstacles?> { null }

/** The space kept between a drop-down and whatever it avoids. */
val DropDownGap = Gx.Space.s8

/**
 * This element's bounds in screen pixels. Screen space, not window space, so a popup (its own window)
 * and the main window agree on where things are.
 */
fun LayoutCoordinates.screenBounds(): DropRect {
    val at = positionOnScreen()
    return DropRect(at.x, at.y, at.x + size.width, at.y + size.height)
}

/**
 * Reports this element's screen bounds to [LocalChromeObstacles] while it is composed, and withdraws
 * them when it leaves. Apply it to the drawn pill or panel (after any outer padding), not to a larger parent.
 */
fun Modifier.chromeObstacle(): Modifier = composed {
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
 * elsewhere pass through) and places it with [placeDropDown] relative to [anchor] (screen pixels), clear of
 * every registered chrome obstacle and [gap] away from each. The content is measured at its natural size, placed,
 * then constrained to the rectangle it was given, so a menu that had to shrink scrolls inside it (its own scroll
 * container). [preferredSide] null means beside the anchor, away from the nearest screen edge ([besideSide]).
 * Nothing is composed until [anchor] (or [fallbackAnchor], used when [anchor] is null) and the host's own position
 * are known (one frame). [fallbackAnchor] maps the area the drop-down may use to where to anchor when there is
 * no control to anchor to. The natural size is the content's intrinsic height at [fillWidth] (its intrinsic width
 * when that is null); content that cannot answer an intrinsic question (anything that composes during layout)
 * is taken to want all the room there is, so it is still placed clear of the chrome. With [minWidth] the content is
 * placed as if it were that narrow (so a spot beside a rail is not passed over for the sake of a few dp of
 * width) and is then given whatever room the chrome leaves beside that spot, up to its natural width. [edgeInset]
 * keeps the drop-down that far inside the safe area on every side.
 */
@Suppress("FunctionNaming", "LongMethod", "LongParameterList", "CyclomaticComplexMethod")
@Composable
fun AnchoredDropDown(
    anchor: DropRect?,
    modifier: Modifier = Modifier,
    preferredSide: DropSide? = DropSide.BELOW,
    /** The width to ask for when the content fills what it is given (a menu's rows); null: its intrinsic width. */
    fillWidth: Dp? = null,
    gap: Dp = DropDownGap,
    fallbackAnchor: ((container: DropRect) -> DropRect)? = null,
    minWidth: Dp? = null,
    edgeInset: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val obstacles = LocalChromeObstacles.current
    val density = LocalDensity.current
    var origin by remember { mutableStateOf<Offset?>(null) }
    val gapPx = with(density) { gap.toPx() }
    val insetPx = with(density) { edgeInset.toPx() }
    val minSize = with(density) { DropSize(MinDropDownWidth.toPx(), MinDropDownHeight.toPx()) }
    val anchored = anchor != null || fallbackAnchor != null
    Layout(
        content = { if (anchored && origin != null) content() },
        modifier = modifier.fillMaxSize().onGloballyPositioned { origin = it.positionOnScreen() },
    ) { measurables, constraints ->
        val o = origin
        val menu = measurables.firstOrNull()
        val bounded = constraints.hasBoundedWidth && constraints.hasBoundedHeight
        val known = if (anchored && bounded) o else null
        if (menu == null || known == null) {
            val p = menu?.measure(constraints.copy(minWidth = 0, minHeight = 0))
            return@Layout layout(constraints.minWidth, constraints.minHeight) {
                p?.place(0, 0)
            }
        }
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val own = DropRect(known.x, known.y, known.x + w, known.y + h)
        // Inside the safe area, not just inside this layer: a popup spans the whole window, status bar included.
        val usable = obstacles?.safeArea?.intersect(own) ?: own
        val container = if (insetPx > 0f) usable.inflate(-insetPx).takeUnless { it.isEmpty } ?: usable else usable
        val at = anchor ?: fallbackAnchor?.invoke(container) ?: own
        val naturalW = (fillWidth?.roundToPx() ?: menu.intrinsicOr(w) { maxIntrinsicWidth(h) }).coerceIn(0, w)
        val naturalH = menu.intrinsicOr(h) { minIntrinsicHeight(naturalW) }.coerceIn(0, h)
        val placeW = minOf(naturalW, minWidth?.roundToPx() ?: naturalW)
        val everything = obstacles?.snapshot().orEmpty()
        val placed = placeDropDown(
            anchor = at,
            menuSize = DropSize(placeW.toFloat(), naturalH.toFloat()),
            container = container,
            obstacles = everything,
            gap = gapPx,
            preferredSide = preferredSide ?: besideSide(at, container),
            minSize = minSize,
        )
        var rect = placed.rect
        val side = placed.side
        if (side != null && naturalW > placeW && rect.width >= placeW - 1f) {
            val room = widenWithin(rect, container, everything + at, gapPx)
            val grown = minOf(naturalW.toFloat(), room.width)
            if (grown > rect.width) {
                val x = clampSafe(idealLeft(side, at, grown, container, gapPx), room.left, room.right - grown)
                rect = DropRect(x, rect.top, x + grown, rect.bottom)
            }
        }
        val maxW = floor(rect.width).toInt().coerceIn(0, w)
        val maxH = floor(rect.height).toInt().coerceIn(0, h)
        val p = menu.measure(Constraints(maxWidth = maxW, maxHeight = maxH))
        layout(w, h) {
            p.place((rect.left - known.x).roundToInt(), (rect.top - known.y).roundToInt())
        }
    }
}

/**
 * What [ask] answers about this content's intrinsic size, or [fallback] when the content cannot answer (a layout
 * that composes during measurement throws on an intrinsic question): such content is taken to want all the room.
 */
private inline fun Measurable.intrinsicOr(fallback: Int, ask: Measurable.() -> Int): Int =
    try {
        ask()
    } catch (@Suppress("SwallowedException") e: IllegalStateException) {
        fallback
    }

/** Which part of the vertical space a [ChromeRunLayer]'s content takes. */
enum class RunVertical {
    /** From just below the top bar, as tall as the content. */
    TOP,

    /** Centred, as tall as the content. */
    CENTER,

    /** Up from the bottom edge, as tall as the content. */
    BOTTOM,

    /** From just below the top bar to the bottom edge. */
    FULL,
}

/** Where [ChromeRunLayer]'s content sits across the stretch of width the chrome leaves free. */
enum class RunDock {
    /** Across the whole stretch (up to the maximum width, then centred in it). */
    FILL,

    /** Centred in the stretch. */
    CENTER,

    /** At whichever end of the stretch is nearer a screen edge (the end edge when equally near). */
    NEAR_EDGE,
}

/**
 * Hosts [content] over the whole parent, in the widest stretch of the safe area that no registered chrome
 * obstacle covers across the band the content occupies, so a sheet from the bottom edge, a modal card or a panel
 * down one side lands between the rails (and any docked panel or floating toolbox) wherever they are, however many
 * there are, and never under the top bar ([LocalTopChromeBottom]). Its natural height (intrinsic, at the widest
 * it may be; a [RunVertical] other than FULL) fixes the band it occupies; it is then measured once, given the
 * stretch's width (at most [maxWidth]) and no more height than that band, so a sheet that had to narrow scrolls
 * inside it.
 * Nothing is composed until the host's own position is known (one frame) when a registry is provided; with none
 * (a standalone preview) the content is laid out across the whole parent. Only the horizontal safe area
 * and the top bar bound it: the content owns any other inset (navigation bar, keyboard) itself.
 * Last resort: when obstacles cover the whole band ([clearRun] finds no width), the content takes the whole safe
 * area over them rather than not showing at all.
 */
@Suppress("FunctionNaming", "LongMethod", "CyclomaticComplexMethod")
@Composable
fun ChromeRunLayer(
    modifier: Modifier = Modifier,
    vertical: RunVertical,
    dock: RunDock,
    maxWidth: Dp = Dp.Unspecified,
    content: @Composable () -> Unit,
) {
    val obstacles = LocalChromeObstacles.current
    val density = LocalDensity.current
    val topChrome = LocalTopChromeBottom.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var origin by remember { mutableStateOf<Offset?>(null) }
    // Where the window's top sits on the screen: nonzero in split-screen / freeform, where the top-bar clearance
    // (measured from the window's top) and this layer's screen position are in different spaces.
    var windowTop by remember { mutableStateOf(0f) }
    val gapPx = with(density) { DropDownGap.toPx() }
    val topPx = with(density) { if (topChrome > 0.dp) (topChrome + BelowTopChromeGap).toPx() else 0f }
    val maxWidthPx = with(density) { if (maxWidth == Dp.Unspecified) Float.MAX_VALUE else maxWidth.toPx() }
    Layout(
        content = { if (obstacles == null || origin != null) content() },
        modifier = modifier.fillMaxSize().onGloballyPositioned {
            val onScreen = it.positionOnScreen()
            windowTop = onScreen.y - it.positionInWindow().y
            origin = onScreen
        },
    ) { measurables, constraints ->
        val child = measurables.firstOrNull()
        val at = if (obstacles == null) Offset.Zero else origin
        val bounded = constraints.hasBoundedWidth && constraints.hasBoundedHeight
        if (child == null || at == null || !bounded) {
            val p = child?.measure(constraints.copy(minWidth = 0, minHeight = 0))
            return@Layout layout(constraints.minWidth, constraints.minHeight) { p?.place(0, 0) }
        }
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val own = DropRect(at.x, at.y, at.x + w, at.y + h)
        val container = obstacles?.safeArea?.intersect(own) ?: own
        val top = maxOf(own.top, (if (obstacles == null) 0f else windowTop) + topPx).coerceAtMost(own.bottom)
        val availH = floor(own.bottom - top).toInt().coerceAtLeast(0)
        val everything = obstacles?.snapshot().orEmpty()
        val full = vertical == RunVertical.FULL
        fun bandTop(height: Int) = when (vertical) {
            RunVertical.TOP, RunVertical.FULL -> top
            RunVertical.BOTTOM -> own.bottom - height
            RunVertical.CENTER -> maxOf(top, (own.top + own.bottom - height) / 2f)
        }
        fun runFor(height: Int): DropRect {
            val t = bandTop(height)
            val b = if (full) own.bottom else t + height
            return clearRun(container, everything, gapPx, t, b, near = container.centerX)
                ?: DropRect(container.left, t, container.right, b)
        }
        // The height the content wants at the width it is given, which depends on the stretch it is given, which
        // depends on the height: settle it in a couple of rounds; a content that came out taller scrolls in its band.
        fun heightAt(width: Float) = child.intrinsicOr(availH) { minIntrinsicHeight(minOf(width, maxWidthPx).toInt()) }
            .coerceIn(0, availH)
        var naturalH = if (full) 0 else heightAt(container.width)
        var run = runFor(naturalH)
        if (!full) {
            repeat(2) {
                val again = heightAt(run.width)
                if (again > naturalH) {
                    naturalH = again
                    run = runFor(naturalH)
                }
            }
        }
        val bandTop = bandTop(naturalH)
        val maxH = if (full) availH else naturalH
        val p = child.measure(Constraints(maxWidth = floor(minOf(run.width, maxWidthPx)).toInt(), maxHeight = maxH))
        // Placed by the width the content took, which is less than the stretch it was offered when it wraps.
        val width = p.width.toFloat()
        val left = when (dock) {
            RunDock.FILL -> run.left + (run.width - width) / 2f
            RunDock.CENTER -> run.centerX - width / 2f
            RunDock.NEAR_EDGE -> {
                val toStart = run.left - container.left
                val toEnd = container.right - run.right
                val atEnd = if (toStart == toEnd) !rtl else toEnd < toStart
                if (atEnd) run.right - width else run.left
            }
        }
        val y = when (vertical) {
            RunVertical.BOTTOM -> own.bottom - p.height
            RunVertical.CENTER -> bandTop + (naturalH - p.height) / 2f
            RunVertical.TOP, RunVertical.FULL -> bandTop
        }
        layout(w, h) { p.place((left - at.x).roundToInt(), (y - at.y).roundToInt()) }
    }
}

/** A [DropRect] for a single press at [point] (screen pixels): where a popover opened by touch hangs from. */
fun pressAnchor(point: Offset): DropRect = DropRect(point.x, point.y, point.x, point.y)

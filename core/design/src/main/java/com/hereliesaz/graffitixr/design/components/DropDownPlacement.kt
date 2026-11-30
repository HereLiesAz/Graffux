@file:Suppress("TooManyFunctions")

package com.hereliesaz.graffitixr.design.components

/*
 * Where a drop-down menu goes. Pure Kotlin on purpose (no Compose types), so the rules below are
 * plain JVM-testable; see "Drop-down placement" in spec/chrome-layout.md for the contract.
 *
 * All values share one coordinate space (the caller picks it; the editor uses screen pixels) and one
 * unit (pixels). Nothing here knows about rails, handedness or how many there are: whatever is on screen
 * is just an obstacle rectangle.
 */

/** An axis-aligned rectangle: [left, right) x [top, bottom). */
data class DropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val isEmpty: Boolean get() = width <= 0f || height <= 0f

    fun inflate(by: Float) = DropRect(left - by, top - by, right + by, bottom + by)

    /** True when the two share interior area; rectangles that only touch along an edge do not overlap. */
    fun overlaps(o: DropRect): Boolean = left < o.right && o.left < right && top < o.bottom && o.top < bottom

    fun intersect(o: DropRect): DropRect? {
        val r = DropRect(maxOf(left, o.left), maxOf(top, o.top), minOf(right, o.right), minOf(bottom, o.bottom))
        return if (r.isEmpty) null else r
    }
}

data class DropSize(val width: Float, val height: Float)

/** Which side of the anchor a menu opens on. */
enum class DropSide { BELOW, ABOVE, START, END }

/**
 * The answer: the menu's [rect]; [side] it landed on (null only for the fallback); whether it was [reduced]
 * below its natural size (the menu then scrolls inside [rect]); and whether it is [clear] of every
 * obstacle. [clear] is false only when obstacles leave no free room at all.
 */
data class DropDownPlacement(
    val rect: DropRect,
    val side: DropSide?,
    val reduced: Boolean,
    val clear: Boolean,
)

/**
 * The side of [anchor] a menu "beside" it opens on: toward the middle of [container] from whichever half
 * the anchor is in, so a rail at the left edge opens its menu to its right and a rail at the right edge to its left.
 */
fun besideSide(anchor: DropRect, container: DropRect): DropSide =
    if (anchor.centerX < container.centerX) DropSide.END else DropSide.START

/** Retained-area buckets: sizes within one bucket count as equally large when ranking candidates. */
private const val RETAINED_BUCKETS = 10
private const val EPS = 0.5f

private data class Candidate(
    val rect: DropRect,
    val side: DropSide,
    val tier: Int,
    val sideRank: Int,
    val retained: Int,
    val displacement: Float,
)

/**
 * Places a menu of natural [menuSize] beside [anchor], inside [container], clear of every [obstacles]
 * rectangle (each kept [gap] away) and of the anchor itself.
 *
 * The menu is looked for on each of the four sides of the anchor ([preferredSide] first). On a side it may
 * slide anywhere that is free; it is aligned to the anchor's edge (end edge for an anchor in the container's
 * right half, start edge otherwise) when that spot is free, and otherwise moves the least distance. Candidates
 * rank by, in order: (1) fits at natural size, (2) fits at reduced size not below [minSize], (3) anything,
 * largest first; within the first two, the preferred side, then the opposite side, then the others win, then
 * the larger area, then the smaller move. A reduced menu is expected to scroll inside its rect.
 * If obstacles leave no free room at all the menu is clamped inside [container] at the preferred side and
 * [DropDownPlacement.clear] is false. Deterministic: equal inputs give equal outputs.
 */
@Suppress("LongParameterList")
fun placeDropDown(
    anchor: DropRect,
    menuSize: DropSize,
    container: DropRect,
    obstacles: List<DropRect>,
    gap: Float,
    preferredSide: DropSide = DropSide.BELOW,
    minSize: DropSize = DropSize(0f, 0f),
): DropDownPlacement {
    val size = DropSize(menuSize.width.coerceAtMost(container.width), menuSize.height.coerceAtMost(container.height))
    val blocked = obstacles.map { it.inflate(gap) }.filter { it.overlaps(container) }
    val frame = Frame(anchor, size, minSize, container, gap, preferredSide)
    val best = DropSide.values().flatMap { side -> candidatesOn(side, frame, blocked) }.minWithOrNull(CANDIDATE_ORDER)
    if (best != null) {
        return DropDownPlacement(best.rect, best.side, best.tier != 0, clear = true)
    }
    val ideal = idealOrigin(preferredSide, anchor, size, container, gap)
    val x = clampSafe(ideal.first, container.left, container.right - size.width)
    val y = clampSafe(ideal.second, container.top, container.bottom - size.height)
    return DropDownPlacement(
        DropRect(x, y, x + size.width, y + size.height), null,
        reduced = size != menuSize, clear = false,
    )
}

private val CANDIDATE_ORDER = Comparator<Candidate> { a, b ->
    if (a.tier != b.tier) return@Comparator a.tier.compareTo(b.tier)
    // Anything that does not even reach the minimum: take the biggest room before caring where it is.
    if (a.tier == 2 && a.retained != b.retained) return@Comparator b.retained.compareTo(a.retained)
    if (a.sideRank != b.sideRank) return@Comparator a.sideRank.compareTo(b.sideRank)
    if (a.retained != b.retained) return@Comparator b.retained.compareTo(a.retained)
    if (a.displacement != b.displacement) return@Comparator a.displacement.compareTo(b.displacement)
    if (a.rect.top != b.rect.top) return@Comparator a.rect.top.compareTo(b.rect.top)
    if (a.rect.left != b.rect.left) return@Comparator a.rect.left.compareTo(b.rect.left)
    a.side.compareTo(b.side)
}

/** What every candidate on every side is measured against. */
private class Frame(
    val anchor: DropRect,
    val size: DropSize,
    val minSize: DropSize,
    val container: DropRect,
    val gap: Float,
    val preferred: DropSide,
)

private fun candidatesOn(side: DropSide, frame: Frame, blocked: List<DropRect>): List<Candidate> {
    val anchor = frame.anchor
    val container = frame.container
    val half = when (side) {
        // Bounded by the container too: an anchor outside it (a press in the status bar) must not let the half
        // spill out.
        DropSide.BELOW -> container.copy(top = maxOf(container.top, anchor.bottom + frame.gap))
        DropSide.ABOVE -> container.copy(bottom = minOf(container.bottom, anchor.top - frame.gap))
        DropSide.END -> container.copy(left = maxOf(container.left, anchor.right + frame.gap))
        DropSide.START -> container.copy(right = minOf(container.right, anchor.left - frame.gap))
    }
    if (half.isEmpty) return emptyList()
    val rank = when (side) {
        frame.preferred -> 0
        opposite(frame.preferred) -> 1
        else -> 2
    }
    return freeRects(half, blocked).mapNotNull { free -> candidateIn(free, side, rank, frame) }
}

private fun candidateIn(free: DropRect, side: DropSide, rank: Int, frame: Frame): Candidate? {
    val size = frame.size
    val fit = DropSize(minOf(size.width, free.width), minOf(size.height, free.height))
    if (fit.width <= 0f || fit.height <= 0f) return null
    val ideal = idealOrigin(side, frame.anchor, fit, frame.container, frame.gap)
    val x = clampSafe(ideal.first, free.left, free.right - fit.width)
    val y = clampSafe(ideal.second, free.top, free.bottom - fit.height)
    val full = fit.width >= size.width - EPS && fit.height >= size.height - EPS
    val usable = fit.width >= minOf(frame.minSize.width, size.width) - EPS &&
        fit.height >= minOf(frame.minSize.height, size.height) - EPS
    val whole = size.width * size.height
    val area = if (whole > 0f) (fit.width * fit.height) / whole else 1f
    return Candidate(
        rect = DropRect(x, y, x + fit.width, y + fit.height),
        side = side,
        tier = if (full) 0 else if (usable) 1 else 2,
        sideRank = rank,
        retained = (area * RETAINED_BUCKETS).toInt(),
        displacement = kotlin.math.abs(x - ideal.first) + kotlin.math.abs(y - ideal.second),
    )
}

/**
 * [value] kept within [lo]..[hi]; when rounding leaves [hi] a hair below [lo] (fractional pixel geometry:
 * a rect that exactly fills its room) the range is taken as [lo] alone. Unlike coerceIn, never throws.
 */
internal fun clampSafe(value: Float, lo: Float, hi: Float): Float = value.coerceIn(lo, maxOf(lo, hi))

private fun opposite(side: DropSide) = when (side) {
    DropSide.BELOW -> DropSide.ABOVE
    DropSide.ABOVE -> DropSide.BELOW
    DropSide.START -> DropSide.END
    DropSide.END -> DropSide.START
}

/** Where a menu of [size] would sit on [side] of [anchor] if nothing were in the way (left, top). */
private fun idealOrigin(
    side: DropSide,
    anchor: DropRect,
    size: DropSize,
    container: DropRect,
    gap: Float,
): Pair<Float, Float> {
    val alignedX = if (anchor.centerX >= container.centerX) anchor.right - size.width else anchor.left
    val alignedY = if (anchor.centerY >= container.centerY) anchor.bottom - size.height else anchor.top
    return when (side) {
        DropSide.BELOW -> alignedX to anchor.bottom + gap
        DropSide.ABOVE -> alignedX to anchor.top - gap - size.height
        DropSide.END -> anchor.right + gap to alignedY
        DropSide.START -> anchor.left - gap - size.width to alignedY
    }
}

/**
 * Every rectangle inside [region] that no [blocked] rectangle overlaps, bounded on the left and right by
 * the region's or an obstacle's vertical edge and above and below by the nearest obstacle (or the region):
 * a superset of the maximal empty rectangles, which is all the ranking needs.
 */
private fun freeRects(region: DropRect, blocked: List<DropRect>): List<DropRect> {
    val near = blocked.filter { it.overlaps(region) }
    val xs = (listOf(region.left, region.right) + near.flatMap { listOf(it.left, it.right) })
        .filter { it >= region.left && it <= region.right }
        .distinct()
        .sorted()
    val out = ArrayList<DropRect>()
    for (i in xs.indices) {
        for (j in i + 1 until xs.size) out += freeBetween(xs[i], xs[j], near, region)
    }
    return out
}

/** The free vertical runs of [region] across the column [xl, xr]: what lies between the obstacles overlapping it. */
private fun freeBetween(xl: Float, xr: Float, near: List<DropRect>, region: DropRect): List<DropRect> {
    val spans = near.filter { it.left < xr && it.right > xl }
        .map { maxOf(it.top, region.top) to minOf(it.bottom, region.bottom) }
        .sortedBy { it.first }
    val out = ArrayList<DropRect>()
    var cursor = region.top
    for ((top, bottom) in spans) {
        if (top > cursor) out += DropRect(xl, cursor, xr, top)
        cursor = maxOf(cursor, bottom)
    }
    if (cursor < region.bottom) out += DropRect(xl, cursor, xr, region.bottom)
    return out.filter { !it.isEmpty }
}

/**
 * The widest horizontal stretch of [container] that no obstacle covers anywhere in the vertical band
 * [top]..[bottom] (each obstacle kept [gap] away), as a rectangle spanning the band; null when the obstacles
 * leave no width at all. For surfaces that take the full height of a band (a sheet from the bottom edge, a
 * panel down one side) rather than a spot beside an anchor: it lands between whatever is on either side,
 * however many there are and wherever they sit. Among equally wide stretches the one whose middle is nearest
 * [near] wins, then the leftmost. Obstacles outside the band do not matter, so something above a sheet does not
 * narrow it. Deterministic: obstacle order does not matter.
 */
@Suppress("LongParameterList")
fun clearRun(
    container: DropRect,
    obstacles: List<DropRect>,
    gap: Float,
    top: Float,
    bottom: Float,
    near: Float = container.centerX,
): DropRect? {
    val band = DropRect(container.left, maxOf(top, container.top), container.right, minOf(bottom, container.bottom))
    if (band.isEmpty) return null
    val covered = obstacles.map { it.inflate(gap) }.filter { it.overlaps(band) }
        .map { maxOf(it.left, band.left) to minOf(it.right, band.right) }
        .sortedBy { it.first }
    val free = ArrayList<DropRect>()
    var cursor = band.left
    for ((left, right) in covered) {
        if (left > cursor) free += DropRect(cursor, band.top, left, band.bottom)
        cursor = maxOf(cursor, right)
    }
    if (cursor < band.right) free += DropRect(cursor, band.top, band.right, band.bottom)
    return free.filter { !it.isEmpty }.minWithOrNull(
        compareBy<DropRect>({ -it.width }, { kotlin.math.abs(it.centerX - near) }, { it.left }),
    )
}

/**
 * [rect] widened to the left and right, over its own vertical extent, until an obstacle (kept [gap] away) or an edge
 * of [container] stops it: the room a surface placed at [rect]'s narrowest has to grow into. Nothing already
 * overlapping [rect] narrows it.
 */
fun widenWithin(rect: DropRect, container: DropRect, obstacles: List<DropRect>, gap: Float): DropRect {
    var left = container.left
    var right = container.right
    for (o in obstacles) {
        val b = o.inflate(gap)
        if (b.top > rect.bottom || b.bottom < rect.top) continue
        // Beside the rect, give or take the half pixel its own placement is allowed to be off by.
        if (b.right <= rect.left + EPS) left = maxOf(left, b.right)
        if (b.left >= rect.right - EPS) right = minOf(right, b.left)
    }
    return DropRect(minOf(left, rect.left), rect.top, maxOf(right, rect.right), rect.bottom)
}

/** Where a menu [width] wide would start on [side] of [anchor] if nothing were in the way (its left edge). */
internal fun idealLeft(side: DropSide, anchor: DropRect, width: Float, container: DropRect, gap: Float): Float =
    idealOrigin(side, anchor, DropSize(width, 0f), container, gap).first

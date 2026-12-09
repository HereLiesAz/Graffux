package com.hereliesaz.graffitixr.feature.editor

/**
 * How a bitmap grew: [oldWidth] x [oldHeight] pixels now sit at ([dx], [dy]) inside a [newWidth] x [newHeight]
 * bitmap (`dx = frame.originX - target.left`, `dy = frame.originY - target.top`, both >= 0). Everything
 * outside the old rectangle is the new margin.
 */
internal class GrowthShift(
    val oldWidth: Int,
    val oldHeight: Int,
    val newWidth: Int,
    val newHeight: Int,
    val dx: Int,
    val dy: Int,
) {
    init {
        require(oldWidth > 0 && oldHeight > 0) { "old size must be positive" }
        require(dx >= 0 && dy >= 0 && dx + oldWidth <= newWidth && dy + oldHeight <= newHeight) {
            "the old rectangle must sit inside the new bitmap"
        }
    }
}

/**
 * Resizing a layer's per-pixel material (height, wetness, Impasto raw colour and tile media) when its bitmap grows,
 * so growth stays possible for layers that carry it. Pure and JVM-testable: the margin is zero / transparent / dry
 * and every old pixel moves to its shifted place. Allocation failures return null so the caller can abort before
 * publishing anything.
 */
internal object MaterialGrowth {

    /** [old] (row-major, `oldWidth * oldHeight`) copied into a zeroed `newWidth * newHeight` array at the shift. */
    fun shiftFloats(old: FloatArray, shift: GrowthShift): FloatArray {
        require(old.size == shift.oldWidth * shift.oldHeight) { "array does not match the old size" }
        val out = FloatArray(shift.newWidth * shift.newHeight)
        for (y in 0 until shift.oldHeight) {
            System.arraycopy(old, y * shift.oldWidth, out, (y + shift.dy) * shift.newWidth + shift.dx, shift.oldWidth)
        }
        return out
    }

    /** The [IntArray] twin of [shiftFloats]; the margin is 0 (transparent ARGB). */
    fun shiftInts(old: IntArray, shift: GrowthShift): IntArray {
        require(old.size == shift.oldWidth * shift.oldHeight) { "array does not match the old size" }
        val out = IntArray(shift.newWidth * shift.newHeight)
        for (y in 0 until shift.oldHeight) {
            System.arraycopy(old, y * shift.oldWidth, out, (y + shift.dy) * shift.newWidth + shift.dx, shift.oldWidth)
        }
        return out
    }

    /** [state] regrown: the same wetness, shifted, with dry margin, and the same clock. */
    fun wetness(state: WetnessReplayState, shift: GrowthShift): WetnessReplayState =
        WetnessReplayState.fromSnapshot(
            width = shift.newWidth,
            height = shift.newHeight,
            wetness = shiftFloats(state.snapshot(), shift),
            lastUptimeMillis = state.lastUptimeMillis,
            tileSize = state.field.tileSize,
        )

    /** [state] regrown: raw colour shifted (transparent margin) and tile media remapped, see [remapTiles]. */
    fun impasto(state: ImpastoMaterialReplayState, shift: GrowthShift): ImpastoMaterialReplayState =
        ImpastoMaterialReplayState.fromRaw(
            width = shift.newWidth,
            height = shift.newHeight,
            rawColor = shiftInts(state.rawColor, shift),
            tileSize = state.tileSize,
            tileMedia = remapTiles(state.tileSnapshots(), state.tileSize, shift),
        )

    /**
     * The per-tile media in the grown grid. When the shift is a whole number of tiles each tile just moves. Otherwise a
     * new tile takes the heaviest old tile that overlaps where its pixels came from (ties: the lowest tile id), so
     * paint is never left without its medium; new tiles over pure margin get none.
     */
    fun remapTiles(
        tiles: List<ImpastoMaterialReplayState.TileMediumSnapshot>,
        tileSize: Int,
        shift: GrowthShift,
    ): List<ImpastoMaterialReplayState.TileMediumSnapshot> = when {
        tiles.isEmpty() -> emptyList()
        shift.dx % tileSize == 0 && shift.dy % tileSize == 0 -> {
            val tx = shift.dx / tileSize
            val ty = shift.dy / tileSize
            tiles.map { it.copy(tx = it.tx + tx, ty = it.ty + ty) }
        }
        else -> resample(OldTiles(tiles, tileSize, shift))
    }

    /** The old grid's tiles by id, with what is needed to look one up from new-bitmap pixels. */
    private class OldTiles(
        tiles: List<ImpastoMaterialReplayState.TileMediumSnapshot>,
        val tileSize: Int,
        val shift: GrowthShift,
    ) {
        val columns = (shift.oldWidth + tileSize - 1) / tileSize
        val byId = tiles.associateBy { it.ty * columns + it.tx }
    }

    private fun resample(old: OldTiles): List<ImpastoMaterialReplayState.TileMediumSnapshot> {
        val size = old.tileSize
        val newColumns = (old.shift.newWidth + size - 1) / size
        val newRows = (old.shift.newHeight + size - 1) / size
        val out = ArrayList<ImpastoMaterialReplayState.TileMediumSnapshot>()
        for (ny in 0 until newRows) {
            for (nx in 0 until newColumns) {
                heaviestSource(old, nx, ny)?.let { out.add(it.copy(tx = nx, ty = ny)) }
            }
        }
        return out
    }

    private fun heaviestSource(old: OldTiles, nx: Int, ny: Int): ImpastoMaterialReplayState.TileMediumSnapshot? {
        val size = old.tileSize
        val shift = old.shift
        // The new tile's pixels, taken back into the old bitmap's pixels and clipped to it.
        val sx0 = maxOf(0, nx * size - shift.dx)
        val sx1 = minOf(shift.oldWidth, (nx + 1) * size - shift.dx)
        val sy0 = maxOf(0, ny * size - shift.dy)
        val sy1 = minOf(shift.oldHeight, (ny + 1) * size - shift.dy)
        if (sx0 >= sx1 || sy0 >= sy1) return null
        // Row-major over the old tiles it touches, so on equal weight the lowest tile id wins.
        return (sy0 / size..(sy1 - 1) / size)
            .flatMap { ty -> (sx0 / size..(sx1 - 1) / size).mapNotNull { tx -> old.byId[ty * old.columns + tx] } }
            .fold(null as ImpastoMaterialReplayState.TileMediumSnapshot?) { best, c ->
                if (best == null || c.weight > best.weight) c else best
            }
    }

    /**
     * Every stored array of [state] regrown by [shift]. A part whose size does not match the old bitmap is stale (the
     * store self-heals those to empty) and is dropped rather than carried. Null if any allocation fails: nothing is
     * half-built for the caller to publish.
     */
    fun resize(state: LayerStore.MaterialState, shift: GrowthShift): LayerStore.MaterialState? = try {
        val oldSize = shift.oldWidth * shift.oldHeight
        fun fitsWetness(s: WetnessReplayState?) =
            s?.takeIf { it.field.width == shift.oldWidth && it.field.height == shift.oldHeight }
        fun fitsImpasto(s: ImpastoMaterialReplayState?) =
            s?.takeIf { it.width == shift.oldWidth && it.height == shift.oldHeight }
        LayerStore.MaterialState(
            heightBase = state.heightBase?.takeIf { it.size == oldSize }?.let { shiftFloats(it, shift) },
            wetnessBase = fitsWetness(state.wetnessBase)?.let { wetness(it, shift) },
            liveWetness = fitsWetness(state.liveWetness)?.let { wetness(it, shift) },
            impastoBase = fitsImpasto(state.impastoBase)?.let { impasto(it, shift) },
            liveImpasto = fitsImpasto(state.liveImpasto)?.let { impasto(it, shift) },
        )
    } catch (@Suppress("SwallowedException") oom: OutOfMemoryError) {
        null
    }
}

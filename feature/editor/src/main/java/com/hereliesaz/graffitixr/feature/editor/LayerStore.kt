package com.hereliesaz.graffitixr.feature.editor

import android.graphics.Bitmap
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-layer bitmap/stroke caches for the editor, extracted from EditorViewModel so the cache
 * bookkeeping has one named, thread-safe home instead of ~30 scattered raw-map accesses.
 *
 * - [baseBitmaps] holds each layer's unedited base bitmap (strokes are replayed onto a copy of it).
 * - [layerStrokes] holds the ordered brush strokes applied to each layer.
 *
 * ConcurrentHashMap because these are read/written from the project-collect coroutine, stroke
 * handlers, and the main thread (the previous plain maps threw ConcurrentModificationException).
 * The map only protects its own structure, though — each per-layer stroke list is additionally
 * guarded by synchronizing on the list itself, and [strokes] hands out snapshot copies, never
 * the live list (background compositing iterates while strokes land on other threads).
 * The compositing of base + strokes into a display bitmap stays in the ViewModel — it needs the
 * UiState, native engines, and persistence — this class only owns the caches.
 */
internal class LayerStore {
    private val baseBitmaps = ConcurrentHashMap<String, Bitmap>()
    private val layerStrokes = ConcurrentHashMap<String, MutableList<StrokeCommand>>()

    /**
     * Layers whose oldest strokes were folded into the base this session: they did carry strokes. Kept through
     * [initStrokes] (filters, LUTs, curves, merge and paste call it, and the baked paint stays in the pixels); dropped
     * only when the layer's caches go ([remove], [clear], [retainOnly]).
     */
    private val bakedStrokes: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val heightBases = ConcurrentHashMap<String, FloatArray>()
    private val wetnessBases = ConcurrentHashMap<String, WetnessReplayState>()
    private val liveWetness = ConcurrentHashMap<String, WetnessReplayState>()
    private val impastoMaterialBases = ConcurrentHashMap<String, ImpastoMaterialReplayState>()
    private val liveImpastoMaterial = ConcurrentHashMap<String, ImpastoMaterialReplayState>()

    /**
     * Told when a layer's content is being replaced or rewound outside a stroke commit (layer id,
     * or null for every layer), so the GPU's resident copy of it is invalidated -- see
     * [GpuLayerResidency]. Fired by [initStrokes] (import, filters, LUTs, curves, merge, paste,
     * co-op replacement: every content reset pairs with it), [removeLastStroke] (undo), [remove]
     * and [clear]. Deliberately not by [putBase]: baking old strokes into the base leaves the
     * layer's pixels unchanged and happens after most commits once history is full.
     */
    @Volatile var contentChanged: ((layerId: String?) -> Unit)? = null

    /** Stores [bitmap] as the base for [layerId]. Callers pass a defensive copy if needed. */
    fun putBase(layerId: String, bitmap: Bitmap) {
        baseBitmaps[layerId] = bitmap
        val wetBase = wetnessBases[layerId]
        if (wetBase != null &&
            (wetBase.field.width != bitmap.width || wetBase.field.height != bitmap.height)
        ) {
            wetnessBases.remove(layerId)
            liveWetness.remove(layerId)
        }
        val materialBase = impastoMaterialBases[layerId]
        if (materialBase != null &&
            (materialBase.width != bitmap.width || materialBase.height != bitmap.height)
        ) {
            impastoMaterialBases.remove(layerId)
            liveImpastoMaterial.remove(layerId)
        }
    }

    /** The stored height, wetness and Impasto material objects of one layer, uncopied (they are never mutated). */
    class MaterialState(
        val heightBase: FloatArray?,
        val wetnessBase: WetnessReplayState?,
        val liveWetness: WetnessReplayState?,
        val impastoBase: ImpastoMaterialReplayState?,
        val liveImpasto: ImpastoMaterialReplayState?,
    )

    /** What [layerId] holds now, for [MaterialGrowth.resize]. The objects are shared: read them, never edit them. */
    fun materialState(layerId: String): MaterialState = MaterialState(
        heightBases[layerId], wetnessBases[layerId], liveWetness[layerId],
        impastoMaterialBases[layerId], liveImpastoMaterial[layerId],
    )

    /**
     * Installs a grown [base] together with its regrown [material] ([MaterialGrowth.resize]): the material is
     * written first and the base last, and nothing goes through [putBase], which would drop material whose size no
     * longer matches. A part [material] lacks is removed, so no array of the old size survives next to the new base.
     */
    fun putGrownBase(layerId: String, base: Bitmap, material: MaterialState) {
        fun <T : Any> swap(map: ConcurrentHashMap<String, T>, value: T?) {
            if (value != null) map[layerId] = value else map.remove(layerId)
        }
        swap(heightBases, material.heightBase)
        swap(wetnessBases, material.wetnessBase)
        swap(liveWetness, material.liveWetness)
        swap(impastoMaterialBases, material.impastoBase)
        swap(liveImpastoMaterial, material.liveImpasto)
        baseBitmaps[layerId] = base
    }

    /**
     * The pristine paint-thickness base for [layerId] (roadmap item 12) — the height map baked
     * strokes have already contributed, before replaying whatever's left in [strokes]. Lazily
     * allocated at [size] (`width * height`) zeros on first request rather than at every one of
     * the many layer-creation call sites [putBase] has, since most layers never use Impasto at
     * all; self-heals by reallocating if a stale cached array's size no longer matches (e.g. a
     * layer id somehow reused at a different size).
     */
    fun heightBase(layerId: String, size: Int): FloatArray {
        val existing = heightBases[layerId]
        if (existing != null && existing.size == size) return existing
        val fresh = FloatArray(size)
        heightBases[layerId] = fresh
        return fresh
    }

    /** Replaces [layerId]'s height base — the caller bakes stale strokes' height contribution
     *  into it the same way [takeOldestStrokes] bakes their pixels into the bitmap base. */
    fun putHeightBase(layerId: String, heightMap: FloatArray) {
        heightBases[layerId] = heightMap
    }

    /** Defensive persistence snapshot without allocating a dry height channel. */
    fun heightBaseCopyOrNull(layerId: String): FloatArray? = heightBases[layerId]?.copyOf()

    /**
     * Returns a defensive working copy of the baked Phase-4 wetness base for [layerId].
     * A dimension mismatch self-heals to a dry field, just like [heightBase].
     */
    fun wetnessBaseCopy(layerId: String, width: Int, height: Int): WetnessReplayState {
        val existing = wetnessBases[layerId]
        if (existing != null && existing.field.width == width && existing.field.height == height) {
            return existing.copyForWork()
        }
        val fresh = WetnessReplayState.empty(width, height)
        wetnessBases[layerId] = fresh
        liveWetness.remove(layerId)
        return fresh.copyForWork()
    }

    fun hasWetnessBase(layerId: String): Boolean = wetnessBases.containsKey(layerId)

    /** True once this layer has allocated canonical Phase-4 wetness in either baked or live form. */
    fun hasWetnessState(layerId: String): Boolean =
        wetnessBases.containsKey(layerId) || liveWetness.containsKey(layerId)

    /** Replaces the baked wetness base with a defensive snapshot. */
    fun putWetnessBase(layerId: String, state: WetnessReplayState) {
        wetnessBases[layerId] = state.copyForWork()
    }

    /**
     * Returns a defensive copy of the current live wetness state. On first access after load/rebuild
     * it starts from the baked base rather than an unrelated empty field.
     */
    fun liveWetnessCopy(layerId: String, width: Int, height: Int): WetnessReplayState {
        val existing = liveWetness[layerId]
        if (existing != null && existing.field.width == width && existing.field.height == height) {
            return existing.copyForWork()
        }
        val fresh = wetnessBaseCopy(layerId, width, height)
        liveWetness[layerId] = fresh.copyForWork()
        return fresh
    }

    /** Publishes the current post-stroke/rebuild wetness state. */
    fun putLiveWetness(layerId: String, state: WetnessReplayState) {
        liveWetness[layerId] = state.copyForWork()
    }

    /**
     * Defensive persistence snapshot of the newest canonical wetness state, preferring live state
     * over the baked base. Returns null for a layer that has never allocated wetness.
     */
    fun wetnessStateCopyOrNull(layerId: String): WetnessReplayState? =
        (liveWetness[layerId] ?: wetnessBases[layerId])?.copyForWork()

    /** Clears only the derived/live wetness cache; the baked base remains authoritative. */
    fun clearLiveWetness(layerId: String) {
        liveWetness.remove(layerId)
    }

    /** Removes baked + live wetness when restoration fails closed or a layer returns to dry. */
    fun clearWetnessState(layerId: String) {
        wetnessBases.remove(layerId)
        liveWetness.remove(layerId)
    }

    /** Removes only the canonical height channel for [layerId]. */
    fun clearHeightBase(layerId: String) {
        heightBases.remove(layerId)
    }

    /**
     * Returns a defensive Impasto-v2 base state. A first v2 stroke seeds canonical unlit pigment
     * from [rawSeed]; color-only layers never allocate this state.
     */
    fun impastoMaterialBaseCopy(
        layerId: String,
        width: Int,
        height: Int,
        rawSeed: IntArray,
    ): ImpastoMaterialReplayState {
        val existing = impastoMaterialBases[layerId]
        if (existing != null && existing.width == width && existing.height == height) {
            return existing.copyForWork()
        }
        val fresh = ImpastoMaterialReplayState.fromRaw(width, height, rawSeed)
        impastoMaterialBases[layerId] = fresh.copyForWork()
        liveImpastoMaterial.remove(layerId)
        return fresh
    }

    fun hasImpastoMaterialState(layerId: String): Boolean =
        impastoMaterialBases.containsKey(layerId) || liveImpastoMaterial.containsKey(layerId)

    fun putImpastoMaterialBase(layerId: String, state: ImpastoMaterialReplayState) {
        impastoMaterialBases[layerId] = state.copyForWork()
    }

    fun liveImpastoMaterialCopy(
        layerId: String,
        width: Int,
        height: Int,
        rawSeed: IntArray,
    ): ImpastoMaterialReplayState {
        val existing = liveImpastoMaterial[layerId]
        if (existing != null && existing.width == width && existing.height == height) {
            return existing.copyForWork()
        }
        val fresh = impastoMaterialBaseCopy(layerId, width, height, rawSeed)
        liveImpastoMaterial[layerId] = fresh.copyForWork()
        return fresh
    }

    fun putLiveImpastoMaterial(layerId: String, state: ImpastoMaterialReplayState) {
        liveImpastoMaterial[layerId] = state.copyForWork()
    }

    fun impastoMaterialStateCopyOrNull(layerId: String): ImpastoMaterialReplayState? =
        (liveImpastoMaterial[layerId] ?: impastoMaterialBases[layerId])?.copyForWork()

    /**
     * The material a layer save writes to its sidecar, each field copied exactly once.
     *
     * Built from the stored states in place: they are never mutated (every `put*` copies in, every getter hands out
     * a working copy, and a write replaces the object), so a persistence snapshot needs no working copy of them
     * first. Going through [wetnessStateCopyOrNull] / [impastoMaterialStateCopyOrNull] and then snapshotting the copy
     * copied the wetness field and the raw colour twice each, on every stroke's save. [liveHeight] is the layer's
     * height map from the UI state when it has one of the right size; it is copied, then, because strokes edit it in
     * place. Null when the layer has no material at all.
     */
    fun captureMaterial(
        layerId: String,
        width: Int,
        height: Int,
        liveHeight: FloatArray?,
    ): MaterialStateCodec.Snapshot? {
        val layerHeight = liveHeight?.takeIf { it.size == width * height }?.copyOf()
            ?: heightBases[layerId]?.takeIf { it.size == width * height }?.copyOf()
        val wetState = (liveWetness[layerId] ?: wetnessBases[layerId])?.takeIf {
            it.field.width == width && it.field.height == height
        }
        val impasto = (liveImpastoMaterial[layerId] ?: impastoMaterialBases[layerId])?.takeIf {
            it.width == width && it.height == height
        }
        if (layerHeight == null && wetState == null && impasto == null) return null
        return MaterialStateCodec.Snapshot(
            width = width,
            height = height,
            heightMap = layerHeight,
            wetness = wetState?.snapshot(),
            // Android uptime is session-local; MaterialStateCodec v2 intentionally resets it.
            lastWetnessUptimeMillis = null,
            tileSize = wetState?.field?.tileSize
                ?: impasto?.tileSize
                ?: com.hereliesaz.graffitixr.common.azphalt.PersistentWetnessField.DEFAULT_TILE_SIZE,
            rawColor = impasto?.rawColor?.copyOf(),
            mediumTiles = impasto?.tileSnapshots() ?: emptyList(),
        )
    }

    /**
     * The stored height, wetness and Impasto material objects for [layerId]. Every write replaces
     * the object, so equal identities mean unchanged state (a live stroke's checkpoint test).
     */
    fun materialIdentity(layerId: String): List<Any?> = listOf(
        heightBases[layerId], wetnessBases[layerId], liveWetness[layerId],
        impastoMaterialBases[layerId], liveImpastoMaterial[layerId],
    )

    fun clearLiveImpastoMaterial(layerId: String) {
        liveImpastoMaterial.remove(layerId)
    }

    /** Drops every canonical derived-material cache for a failed/absent sidecar restore. */
    fun clearCanonicalMaterial(layerId: String) {
        heightBases.remove(layerId)
        wetnessBases.remove(layerId)
        liveWetness.remove(layerId)
        impastoMaterialBases.remove(layerId)
        liveImpastoMaterial.remove(layerId)
    }

    // NOTE (merge of #410 into main, Phase 5 hardening): main independently added a fix (commit
    // fc275af, "clear baked material when layer contents reset") that made this method call
    // clearCanonicalMaterial(layerId) instead — i.e. also drop baked height/wetness/material, not
    // just the derived live state — on the theory that content-replacement callers (import a new
    // bitmap, apply a LUT/curves adjustment) leave stale baked material describing the old pixels.
    // That directly contradicts this branch's own `initStrokes clears derived live wetness but
    // preserves baked wetness` test in LayerStoreWetnessTest.kt, which main kept verbatim and
    // unmodified even after the fix — so on main's own tree that older test contradicts the new
    // behavior (it would fail against main's current LayerStore). Given that inconsistency, this
    // merge keeps this branch's (#410's) original, deliberately-tested "preserve baked bases"
    // semantics rather than porting main's uncertain change. If layer-content-replacement call
    // sites (importSingleBitmap, applyInstalledLut, onCurvesApplied, etc.) do need their baked
    // material cleared, that should be a separate, deliberate call to clearCanonicalMaterial at
    // those specific sites, not a blanket change to initStrokes's contract.
    /** Resets [layerId]'s stroke list to empty and makes live material state re-derive from bases. */
    fun initStrokes(layerId: String) {
        // Clear in place under the list's own lock: replacing the list would orphan one a racing
        // addStroke already fetched, losing that stroke from replay.
        val existing = layerStrokes.computeIfAbsent(layerId) { mutableListOf() }
        synchronized(existing) { existing.clear() }
        liveWetness.remove(layerId)
        liveImpastoMaterial.remove(layerId)
        contentChanged?.invoke(layerId)
    }

    fun base(layerId: String): Bitmap? = baseBitmaps[layerId]

    /**
     * The strokes for [layerId] in application order (empty if the layer is unknown).
     *
     * Returns a snapshot copy: the live list keeps mutating on other threads (stroke handlers on
     * main, spectator-op replay) while DrawingEngine.composite iterates the result on
     * Dispatchers.Default — handing out the live list threw ConcurrentModificationException.
     * Stroke lists are small path metadata, so the copy is negligible next to compositing.
     */
    fun strokes(layerId: String): List<StrokeCommand> {
        val list = layerStrokes[layerId] ?: return emptyList()
        return synchronized(list) { list.toList() }
    }

    /** Appends [command] to [layerId]'s strokes, creating the list if absent. */
    fun addStroke(layerId: String, command: StrokeCommand) {
        // computeIfAbsent, not getOrPut: getOrPut on a ConcurrentHashMap is check-then-act, so two
        // racing first-strokes could each install their own list and one stroke would vanish.
        val list = layerStrokes.computeIfAbsent(layerId) { mutableListOf() }
        synchronized(list) { list.add(command) }
    }

    /**
     * Removes the most recent stroke for [layerId]. Returns false if the layer has no stroke list
     * at all (preserving the caller's early-return on an unknown layer); true otherwise, even when
     * the list was already empty.
     */
    fun removeLastStroke(layerId: String): Boolean {
        val list = layerStrokes[layerId] ?: return false
        synchronized(list) {
            if (list.isNotEmpty()) list.removeAt(list.lastIndex)
        }
        contentChanged?.invoke(layerId)
        return true
    }

    /**
     * Removes [command] (by identity) from [layerId]'s strokes, wherever it sits: a stroke whose
     * commit failed never reached the layer, so a later replay must not paint it either.
     */
    fun removeStroke(layerId: String, command: StrokeCommand) {
        val list = layerStrokes[layerId] ?: return
        val removed = synchronized(list) {
            val idx = list.indexOfLast { it === command }
            if (idx >= 0) list.removeAt(idx)
            idx >= 0
        }
        if (removed) contentChanged?.invoke(layerId)
    }

    /** How many strokes are queued for replay on [layerId]. */
    fun strokeCount(layerId: String): Int {
        val list = layerStrokes[layerId] ?: return 0
        return synchronized(list) { list.size }
    }

    /**
     * Removes and returns the oldest [count] strokes for [layerId] — the caller bakes them into the
     * base bitmap so they never need replaying again.
     *
     * Every layer replays its *entire* stroke list to rebuild, so an unbounded list makes each undo
     * cost O(strokes) full-bitmap composites and holds every recorded path (and stamp bitmap)
     * forever. Strokes older than the undo depth can never be reached again, so folding them into
     * the base is pure profit: identical pixels, bounded work, bounded memory.
     *
     * Returns an empty list if there is nothing to bake, so the caller can skip the work entirely.
     */
    fun takeOldestStrokes(layerId: String, count: Int): List<StrokeCommand> {
        if (count <= 0) return emptyList()
        val list = layerStrokes[layerId] ?: return emptyList()
        return synchronized(list) {
            val take = minOf(count, list.size)
            if (take <= 0) return@synchronized emptyList()
            val taken = ArrayList<StrokeCommand>(take)
            repeat(take) { taken.add(list.removeAt(0)) }
            bakedStrokes.add(layerId)
            taken
        }
    }

    /** Whether strokes of [layerId] were baked into its base this session (they can no longer be counted or undone). */
    fun hasBakedStrokes(layerId: String): Boolean = layerId in bakedStrokes

    /** Drops all caches for [layerId]. */
    fun remove(layerId: String) {
        baseBitmaps.remove(layerId)
        layerStrokes.remove(layerId)
        bakedStrokes.remove(layerId)
        heightBases.remove(layerId)
        wetnessBases.remove(layerId)
        liveWetness.remove(layerId)
        impastoMaterialBases.remove(layerId)
        liveImpastoMaterial.remove(layerId)
        contentChanged?.invoke(layerId)
    }

    /** Clears all cached bitmaps, strokes, height bases, and wetness state (e.g. on project unload). */
    fun clear() {
        baseBitmaps.clear()
        layerStrokes.clear()
        bakedStrokes.clear()
        heightBases.clear()
        wetnessBases.clear()
        liveWetness.clear()
        impastoMaterialBases.clear()
        liveImpastoMaterial.clear()
        contentChanged?.invoke(null)
    }

    /** Evicts cached entries for layer IDs that are no longer active or referenced in history. */
    fun retainOnly(liveIds: Set<String>) {
        baseBitmaps.keys.retainAll(liveIds)
        layerStrokes.keys.retainAll(liveIds)
        bakedStrokes.retainAll(liveIds)
        heightBases.keys.retainAll(liveIds)
        wetnessBases.keys.retainAll(liveIds)
        liveWetness.keys.retainAll(liveIds)
        impastoMaterialBases.keys.retainAll(liveIds)
        liveImpastoMaterial.keys.retainAll(liveIds)
    }
}

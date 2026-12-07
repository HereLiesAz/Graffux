// FILE: core/nativebridge/src/main/java/com/hereliesaz/graffitixr/nativebridge/GpuStampEngine.kt
@file:Suppress("CyclomaticComplexMethod", "LongMethod", "LongParameterList", "MagicNumber", "ReturnCount")

package com.hereliesaz.graffitixr.nativebridge

import android.graphics.Bitmap
import android.view.Surface
import com.hereliesaz.graffitixr.common.azphalt.wgpu.MultipassBudget
import com.hereliesaz.graffitixr.common.azphalt.wgpu.MultipassSettings
import com.hereliesaz.graffitixr.common.util.NativeLibLoader
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Kotlin bridge to the persistent GPU dab compositor: the wgpu engine (core/wgpu-engine, the Rust
 * engine shared with the desktop app, behind WgpuStampEngine.cpp). It is the only GPU backend; the
 * Vulkan and OpenGL ES 3.1 compute engines it replaced were retired (ARCHITECTURE.md, "GPU
 * backends"). When it cannot start -- no libgraffux_wgpu.so, no adapter, no Vulkan -- [init]
 * returns false and every caller draws the stroke on the CPU instead.
 */
class GpuStampEngine(private val collectTelemetry: Boolean = false) {
    init { NativeLibLoader.loadAll() }

    private data class PoolKey(val width: Int, val height: Int)
    private data class CachedHandle(val key: PoolKey, val handle: Long)

    @Suppress("TooManyFunctions") // The process-wide engine registry and tuning entry points.
    companion object {
        private const val MAX_POOLED_HANDLES = 2
        private val poolLock = Any()
        private val pooledHandles = ArrayDeque<CachedHandle>()
        private val nativeCreationCount = AtomicInteger(0)

        /** SharedPreferences file for the GPU engine's Settings (multipass, direct display). */
        const val PREFS = "gpu_engine"

        /** The GPU engine's name in feel reports and stroke data (the only backend: wgpu). */
        const val BACKEND_LABEL = "wgpu"

        /**
         * Content ids for the images [stampMaskedDabs] uploads, by array identity (a WeakHashMap
         * on ByteArray keys compares identity: arrays do not override equals). The native engine
         * skips hashing and uploading an image whose id it already holds, so a stroke's tip mask
         * and grain cost their hash once per stroke instead of once per batch. Ids are never
         * reused; an entry goes when its array is collected.
         */
        internal fun maskedContentId(bytes: ByteArray?): Long = MaskedContentIds.of(bytes)

        /**
         * The open document's engine (wgpu): one native handle that lives across strokes, so the
         * layers it holds stay on the GPU instead of travelling with whichever pooled handle a
         * stroke happened to get. One stroke uses it at a time: [initDocument] takes the lease,
         * that instance's [destroy] gives it back. Replaced when the layer size or the engine
         * tuning changes; closed by [closeDocument].
         */
        private val documentLease = java.util.concurrent.Semaphore(1)
        private const val DOCUMENT_LEASE_WAIT_MS = 2_000L
        private const val DOCUMENT_TRIM_WAIT_MS = 10_000L
        /**
         * Most wgpu native handles (document, pooled and checked-out) alive at once. Each holds
         * full-layer GPU textures and staging; while the document engine's lease was held, every
         * stroke that gave up waiting created one more, without bound, until the heap ran out.
         * Past the cap a new engine is refused and the stroke fails cleanly instead.
         */
        private const val MAX_LIVE_HANDLES = 5

        /** Who holds the document lease and since when, for the "busy" warning. Diagnostics only. */
        @Volatile private var documentHolder: String? = null
        @Volatile private var documentHeldSinceMs = 0L
        private const val TAG = "GpuStampEngine"
        private val documentLock = Any()
        private var documentHandle = 0L
        private var documentKey: PoolKey? = null
        private var documentEpoch = -1

        private const val RECT_INTS = 4

        /** Round dabs paint over the layer (setStampMode). */
        const val STAMP_OVER = 0

        /** Round dabs erase the layer: the eraser (setStampMode). */
        const val STAMP_ERASE = 1

        /** Round dabs paint only where the layer has alpha: alpha lock (setStampMode). */
        const val STAMP_ATOP = 2

        /** Round dabs darken the layer: Burn (setStampMode). */
        const val STAMP_DARKEN = 3

        /** Round dabs lighten the layer: Dodge (setStampMode). */
        const val STAMP_LIGHTEN = 4

        private const val AFFINE_FLOATS = 6

        /**
         * Every live wgpu native handle (checked out by an engine or pooled). Touched only on
         * [GpuRenderThread], so resident-layer refreshes and invalidations can reach whichever
         * handle holds a layer without racing that handle's own work.
         */
        internal val liveWgpuHandles = LinkedHashSet<Long>()

        /** Instance used only to reach the instance-bound JNI entry points from the companion. */
        private var jniHelper: GpuStampEngine? = null

        private fun helper(): GpuStampEngine =
            jniHelper ?: GpuStampEngine().also { jniHelper = it }

        /**
         * Multipass rendering for wgpu engines (Settings -> "Multipass drying (experimental)", off by
         * default). Set at startup and whenever Settings change; applied when an engine is set up
         * for a stroke, so a change takes effect on the next stroke. Off is the plain path exactly.
         */
        @Volatile
        @JvmStatic
        var multipass: MultipassSettings = MultipassSettings()

        /** wgpu handles running multipass now. Render thread only. */
        private val multipassHandles = LinkedHashSet<Long>()

        /** [multipass] under the current [multipassBudget]: what the engines actually get. */
        internal val effectiveMultipass: MultipassSettings get() = multipass.withBudget(multipassBudget)

        /**
         * The device's multipass budget (GpuTuningController collects its GpuBudget flow into this;
         * null until the first one arrives). A new budget (tier landed, thermal change) applies to
         * live multipass engines at once (queued on the render thread; a draft-scale change takes
         * effect at the next stroke start) and to every engine set up later.
         */
        @Volatile
        @JvmStatic
        var multipassBudget: MultipassBudget? = null
            set(value) {
                field = value
                GpuRenderThread.post {
                    if (multipassHandles.isEmpty()) return@post
                    val params = effectiveMultipass.toFloatArray()
                    val jni = helper()
                    multipassHandles.filter { it in liveWgpuHandles }.forEach { jni.nativeSetMultipass(it, params) }
                }
            }

        /** SharedPreferences keys (in [PREFS]) for [multipass]. */
        const val KEY_MULTIPASS = "multipass"
        const val KEY_MULTIPASS_TRANSITION_MS = "multipass_transition_ms"

        private val refineTicker = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "graffux-gpu-refine-tick").also { it.isDaemon = true }
        }

        /** Idle-time refinement of multipass work, always on [GpuRenderThread]. */
        private val refiner = MultipassRefiner(
            post = GpuRenderThread::post,
            schedule = { delayMs, task -> refineTicker.schedule(task, delayMs, TimeUnit.MILLISECONDS) },
        ) { handle ->
            if (handle in liveWgpuHandles) {
                helper().nativeRefine(handle, 0f).also {
                    // Direct display: the refinement ease reaches the screen with no readback
                    // (and while the pen rests, when no new batch would present it).
                    directDisplay.represent(handle)
                }
            } else {
                0
            }
        }

        /** wgpu direct display: which handle presents on the overlay window. Render thread only. */
        private val directDisplay = WgpuDirectDisplay(object : WgpuDirectDisplay.Natives<Surface> {
            override fun attach(handle: Long, surface: Surface, width: Int, height: Int) =
                helper().nativeDirectAttach(handle, surface, width, height)

            override fun detach(handle: Long) = helper().nativeDirectDetach(handle)
            override fun begin(handle: Long) = helper().nativeDirectBeginStroke(handle)
            override fun present(handle: Long, matrix: FloatArray?, newBatch: Boolean) =
                helper().nativeDirectPresent(handle, matrix, newBatch)

            override fun end(handle: Long) = helper().nativeDirectEndStroke(handle)
        })

        /**
         * Destroys every pooled handle and, with [closeDocument], the document engine too (document
         * closed, or calibration needs the GPU) -- waiting for its lease, so a stroke in flight
         * finishes first; the next stroke reopens it.
         */
        @JvmStatic
        fun trimPool(closeDocument: Boolean = false) {
            // Detached under its lease: whoever holds it finishes its stroke on the old handle first.
            val document = if (!closeDocument) {
                0L
            } else {
                // Bounded like initDocument: a lease holder that never destroy()s must not hang
                // calibration or a memory-pressure trim forever. On timeout the document stays open.
                if (documentLease.tryAcquire(DOCUMENT_TRIM_WAIT_MS, TimeUnit.MILLISECONDS)) {
                    try {
                        synchronized(documentLock) {
                            documentHandle.also {
                                documentHandle = 0L
                                documentKey = null
                            }
                        }
                    } finally {
                        documentLease.release()
                    }
                } else {
                    android.util.Log.w(TAG, "trimPool: document lease still held after ${DOCUMENT_TRIM_WAIT_MS}ms")
                    0L
                }
            }
            val cached = synchronized(poolLock) {
                buildList {
                    while (pooledHandles.isNotEmpty()) add(pooledHandles.removeFirst())
                    if (document != 0L) add(CachedHandle(PoolKey(0, 0), document))
                }
            }
            if (cached.isEmpty()) return
            val destroyer = helper()
            GpuRenderThread.post {
                cached.forEach {
                    liveWgpuHandles.remove(it.handle)
                    multipassHandles.remove(it.handle)
                    directDisplay.handleDestroyed(it.handle)
                    destroyer.nativeDestroy(it.handle)
                }
            }
        }

        /**
         * The stroke [stroke] started is committed, and [committed] (the CPU's authoritative
         * result) is now layer [ResidentStroke.layerKey] at [generation]. Queued behind the
         * stroke's own GPU work; re-uploads only the rows the stroke painted plus [changed]
         * ({x, y, w, h}: where [committed] differs from the layer the stroke started from), then
         * retags the resident copy so the next stroke on this layer binds it without an upload. A
         * no-op when the handle is gone or the copy was rebound or invalidated meanwhile -- the next
         * stroke then misses and uploads, which is always correct. [committed] must not be mutated
         * afterwards without invalidating the layer. A null [changed] means [committed] is exactly
         * the stroke's GPU result: the resident copy is retagged with no upload at all.
         */
        @JvmStatic
        fun refreshResident(stroke: ResidentStroke, generation: Long, committed: Bitmap, changed: IntArray?) {
            require(changed == null || changed.size >= RECT_INTS) { "changed must be {x, y, w, h}" }
            GpuRenderThread.post {
                if (stroke.handle !in liveWgpuHandles) return@post
                if (changed == null) {
                    // The committed layer is exactly the stroke's GPU result: retag, no upload. If the
                    // layer was rebound or evicted meanwhile nothing changes; the next stroke uploads.
                    helper().nativeCommitLayer(stroke.handle, stroke.layerKey, stroke.session, generation)
                } else {
                    helper().nativeRefreshLayer(
                        stroke.handle, longArrayOf(stroke.layerKey, stroke.session, generation), committed, changed,
                    )
                }
            }
        }

        /** The CPU layer [layerKey] changed outside a GPU stroke: drop it from every engine (queued). */
        @JvmStatic
        fun invalidateResident(layerKey: Long) {
            GpuRenderThread.post {
                if (liveWgpuHandles.isEmpty()) return@post
                val jni = helper()
                liveWgpuHandles.forEach { jni.nativeInvalidateLayer(it, layerKey) }
            }
        }

        /** Every layer changed (document switch, memory pressure): drop all resident layers (queued). */
        @JvmStatic
        fun invalidateAllResident() {
            GpuRenderThread.post {
                if (liveWgpuHandles.isEmpty()) return@post
                val jni = helper()
                liveWgpuHandles.forEach { jni.nativeInvalidateAllLayers(it) }
            }
        }

        internal fun nativeCreationCountForTesting(): Int = nativeCreationCount.get()

        // ---- Per-device tuning and telemetry (feature/editor gpu/ package) -------------------

        /**
         * Receives every timed pass: [PassKind] ordinal, nanoseconds, and whether the number came
         * from GPU timestamps (true) or CPU wall time around the native call (false). Null = off.
         */
        @Volatile var passTimingSink: PassTimingSink? = null

        /** `key=value` lines from the most recently initialized engine (see StampEngine.h gpuInfo). */
        @Volatile var lastGpuInfo: String? = null
            private set

        /** Resident-layer budget new and live wgpu engines use; <= 0 keeps the engine default. */
        @Volatile var residentBudgetBytes: Long = 0L
            private set

        /**
         * Process-wide tuning for engines created from now on: stamp workgroup edge (8 or 16, the
         * WGSL override constant) and GPU timestamp queries.
         */
        /**
         * Bumped by [applyTuning]. An engine held checked out across strokes (the editor's
         * pre-warmed stroke) compares this to drop itself when its native tuning went stale.
         */
        @Volatile var tuningEpoch: Int = 0
            private set

        /** The document handle shares the lost driver: [documentHandleFor] replaces it. */
        @Volatile private var documentLost = false


        /**
         * Where compiled GPU pipelines persist across engines and runs (core/wgpu-engine pcache.rs;
         * Vulkan only), for engines created after the call; null turns it off. Loads the native
         * libraries, so call it off the main thread.
         */
        @JvmStatic
        fun setPipelineCacheDir(dir: java.io.File?) {
            runCatching { helper().nativeSetPipelineCacheDir(dir?.absolutePath) }
        }

        /**
         * Why the most recent engine creation failed (adapters seen, limits, device error, wgpu's own
         * log lines, or the library load failure); empty if the native call itself fails.
         */
        @JvmStatic
        fun lastInitReport(): String = runCatching { helper().nativeLastInitReport() }.getOrNull().orEmpty()

        @Volatile private var lastRecordedInitFailure: String? = null

        /** One breadcrumb per distinct failure (every stroke retries init; the ring is only 30). */
        private fun recordInitFailure() {
            val report = GpuInitReport.compact(lastInitReport())
            if (report == lastRecordedInitFailure) return
            lastRecordedInitFailure = report
            runCatching { com.hereliesaz.graffitixr.common.crash.Breadcrumbs.record("GPU engine init failed: $report") }
        }

        @JvmStatic
        fun applyTuning(stampTile: Int, timestamps: Boolean) {
            runCatching { helper().nativeSetStampTuning(stampTile, timestamps) }
            tuningEpoch++
            // Pooled handles captured the old workgroup/timestamp policy at native initialization.
            // Remove them synchronously from the pool so the next stroke cannot reuse stale tuning.
            trimPool()
        }

        /** Changes the wgpu resident budget on every live engine (queued) and for new ones. */
        @JvmStatic
        fun setResidentBudget(bytes: Long) {
            residentBudgetBytes = bytes
            if (bytes <= 0L) return
            GpuRenderThread.post {
                if (liveWgpuHandles.isEmpty()) return@post
                val jni = helper()
                liveWgpuHandles.forEach { jni.nativeSetResidentBudget(it, bytes) }
            }
        }

        private fun takePooled(key: PoolKey): Long = synchronized(poolLock) {
            // Most recently returned first -- it holds the layers painted most recently.
            val iterator = pooledHandles.descendingIterator()
            while (iterator.hasNext()) {
                val cached = iterator.next()
                if (cached.key == key) {
                    iterator.remove()
                    return@synchronized cached.handle
                }
            }
            0L
        }

        private fun putPooled(cached: CachedHandle): Long = synchronized(poolLock) {
            val evicted = if (pooledHandles.size >= MAX_POOLED_HANDLES) pooledHandles.removeFirst().handle else 0L
            pooledHandles.addLast(cached)
            evicted
        }
    }

    /**
     * The overlay window for wgpu direct display (core/wgpu-engine direct.rs; design doc §3): the
     * wgpu engine presents the live stroke into the overlay SurfaceView's own surface through a
     * swapchain, straight from its GPU buffers. See [beginDirectDisplay] / [presentDirect].
     */
    object DirectSurface {
        /** SharedPreferences key (in [PREFS]) for the Settings "Direct display" switch. */
        const val ENABLED_KEY = "direct_display"

        /** Whether new strokes use direct display. Set from Settings at startup and on change. */
        @Volatile
        @JvmStatic
        var enabled: Boolean = false

        /** Whether an overlay window is available to wgpu direct display (any thread). */
        @Volatile
        @JvmStatic
        var available: Boolean = false
            private set

        /**
         * The overlay SurfaceView's surface appeared or changed ([surface] non-null, [width]x[height]
         * pixels) or is going away (null). A change is queued (latest wins) and never blocks; going away waits at
         * most [SurfaceApplier.DESTROY_WAIT_MS] for the render thread (see [SurfaceApplier]).
         */
        @JvmStatic
        fun set(surface: Surface?, width: Int, height: Int) {
            available = surface != null && width > 0 && height > 0
            if (surface == null) {
                if (!surfaceApplier.destroyed()) {
                    android.util.Log.w(TAG, "surfaceDestroyed: render thread busy; the swapchain is released late")
                }
            } else {
                surfaceApplier.changed(surface, width, height)
            }
        }

        private val surfaceApplier = SurfaceApplier<Surface>(
            post = { GpuRenderThread.post(it) },
            apply = { surface, width, height -> directDisplay.setSurface(surface, width, height) },
        )

        /** Clears the wgpu direct-display surface (the committed stroke is on screen). Queued. */
        @JvmStatic
        fun endStroke() {
            GpuRenderThread.post { directDisplay.end() }
        }
    }

    // Every public call that touches the native engine, and destroy(), is @Synchronized on this
    // instance. A live stroke's background batch runs stamp/readback calls outside the editor's own
    // stampLiveLock, and stroke teardown (a fast lift, or the next stroke starting) destroys or
    // pools the engine from another thread. Unsynchronized, destroy() freed the mapped staging
    // memory mid-readback: SIGSEGV in GpuStampEngine::readback's memcpy at a page boundary
    // (issues #434, #438). Now destroy() waits for the in-flight call, and any call after it sees a
    // zero handle and returns false, which the batch already treats as "fall back to the CPU".
    @Volatile private var nativeHandle: Long = 0L
    private val teardown = MainSafeRunner()
    /** This instance holds the document engine's lease ([initDocument]); destroy() returns it. */
    private var documentLeased = false
    private var poolKey: PoolKey? = null
    private var healthy = true
    private var substrateHeightUploaded = false
    /** Identity of the tile last uploaded by [ensureSubstrateHeight]; meaningful only while
     *  [substrateHeightUploaded] (init/destroy clear that flag, so a stale key forces a re-upload). */
    private var substrateHeightKey: String? = null
    private var paintHeightUploaded = false

    val isInitialized: Boolean get() = nativeHandle != 0L

    /** The native handle, for the GPU helper classes in this module; 0 when not initialized. */
    internal val handleForDocument: Long get() = nativeHandle

    /**
     * Creates (or reuses a pooled) wgpu engine for a [width]x[height] layer. False = no usable GPU
     * here (no wgpu library, no adapter, no Vulkan) or a failed setup. There is no CPU renderer to fall
     * back to: the caller's stroke fails (StrokeRenderException).
     */
    @Synchronized
    fun init(width: Int, height: Int): Boolean {
        destroyLocked()
        substrateHeightUploaded = false
        paintHeightUploaded = false
        if (width <= 0 || height <= 0) return false
        val key = PoolKey(width, height)
        return reusePooled(key) || createNative(key)
    }

    /**
     * Attaches this instance to the document engine for a [width]x[height] layer, waiting for any
     * other holder to finish (blocking: call off the main thread). Unlike [init] the layer is not
     * cleared and the engine's resident layers persist; [destroy] gives the engine back rather than
     * pooling it. False = no usable GPU here.
     */
    @Synchronized
    fun initDocument(width: Int, height: Int): Boolean {
        destroyLocked()
        substrateHeightUploaded = false
        paintHeightUploaded = false
        // A holder that never gave the lease back must not hang every later stroke: past the bound
        // the stroke paints on an ordinary pooled engine (still the GPU), and says so.
        val leased = width > 0 && height > 0 &&
            documentLease.tryAcquire(DOCUMENT_LEASE_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!leased) {
            if (width > 0 && height > 0) {
                val heldMs = if (documentHeldSinceMs == 0L) -1L else System.currentTimeMillis() - documentHeldSinceMs
                android.util.Log.w(
                    TAG,
                    "document engine busy for ${DOCUMENT_LEASE_WAIT_MS}ms (held ${heldMs}ms by $documentHolder); " +
                        "using a pooled engine",
                )
            }
            return width > 0 && height > 0 && init(width, height)
        }
        val handle = try {
            documentHandleFor(PoolKey(width, height))
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            documentLease.release()
            throw e
        }
        if (handle == 0L) {
            documentLease.release()
        } else {
            nativeHandle = handle
            poolKey = null
            healthy = true
            documentLeased = true
            documentHolder = Thread.currentThread().name
            documentHeldSinceMs = System.currentTimeMillis()
            // Multipass settings can change between strokes; a pooled handle re-applies them on reuse.
            onGpu { applyMultipass(handle) }
        }
        return handle != 0L
    }

    /** The document handle for [key], (re)created when absent, resized or under stale tuning. */
    private fun documentHandleFor(key: PoolKey): Long = synchronized(documentLock) {
        val stale = documentHandle != 0L && (documentKey != key || documentEpoch != tuningEpoch || documentLost)
        documentLost = false
        if (stale) {
            destroyHandle(documentHandle)
            documentHandle = 0L
        }
        if (documentHandle == 0L) {
            nativeCreationCount.incrementAndGet()
            val created = onGpu {
                val handle = nativeInit(key.width, key.height)
                if (handle != 0L) {
                    liveWgpuHandles.add(handle)
                    applyMultipass(handle)
                    // GPU undo (GpuUndoSnapshots.keep) needs every bind on the document engine to keep
                    // its pre-stroke shadow; pooled stroke handles never snapshot, so only this one.
                    // False (an older library) leaves keep() returning null: undo re-uploads instead.
                    nativeUndoOpen(handle)
                }
                handle
            }
            if (created != 0L) onCreated(created)
            documentHandle = created
            documentKey = key
            documentEpoch = tuningEpoch
        }
        documentHandle
    }

    /** Takes a pooled handle for [key] and clears it for a new stroke; false = none usable. */
    private fun reusePooled(key: PoolKey): Boolean {
        val cached = takePooled(key)
        if (cached == 0L) return false
        nativeHandle = cached
        poolKey = key
        healthy = true
        val cleared = onGpu { nativeClear(cached).also { if (it) applyMultipass(cached) } }
        if (!cleared) {
            destroyHandle(cached)
            nativeHandle = 0L
            poolKey = null
            healthy = false
        }
        return cleared
    }

    private fun createNative(key: PoolKey): Boolean {
        val (width, height) = key
        nativeCreationCount.incrementAndGet()
        val created = onGpu {
            if (liveWgpuHandles.size >= MAX_LIVE_HANDLES) {
                android.util.Log.w(TAG, "refusing a ${width}x$height engine: ${liveWgpuHandles.size} already alive")
                return@onGpu 0L
            }
            val handle = nativeInit(width, height)
            if (handle != 0L) {
                liveWgpuHandles.add(handle)
                applyMultipass(handle)
            }
            handle
        }
        if (created != 0L) onCreated(created) else recordInitFailure()
        nativeHandle = created
        poolKey = if (created != 0L) key else null
        healthy = created != 0L
        return created != 0L
    }

    @Synchronized
    fun upload(bitmap: Bitmap): Boolean {
        if (!isInitialized) return false
        require(bitmap.config == Bitmap.Config.ARGB_8888) { "GpuStampEngine.upload requires ARGB_8888, got ${bitmap.config}" }
        return onGpu { nativeUpload(nativeHandle, bitmap) }.also { if (!it) healthy = false }
    }

    /** Upload a static R8 canvas-height tile. Call once before substrate-enabled stamping. */
    @Synchronized
    fun uploadSubstrateHeight(heightR8: ByteArray, width: Int, height: Int): Boolean {
        if (!isInitialized || width <= 0 || height <= 0) return false
        require(heightR8.size >= width.toLong() * height) {
            "heightR8 too small: need ${width.toLong() * height}, got ${heightR8.size}"
        }
        val ok = onGpu { nativeUploadSubstrateHeight(nativeHandle, heightR8, width, height) }
        substrateHeightUploaded = ok
        substrateHeightKey = null
        if (!ok) healthy = false
        return ok
    }

    /**
     * [uploadSubstrateHeight] unless the tile identified by [key] is already this engine's substrate
     * since its last [init]/[initDocument]. [heightR8] is only invoked when an upload is needed, so a
     * caller can hand over a lazily copied tile. Returns whether the tile is resident.
     */
    @Synchronized
    fun ensureSubstrateHeight(key: String, width: Int, height: Int, heightR8: () -> ByteArray): Boolean {
        if (substrateHeightUploaded && substrateHeightKey == key) return true
        val ok = uploadSubstrateHeight(heightR8(), width, height)
        substrateHeightKey = if (ok) key else null
        return ok
    }

    /**
     * Uploads the existing normalized per-pixel paint height used by [ImpastoEngine].
     * This is a GPU mirror of the caller-owned FloatArray, not a second height model. The native
     * engine requires full canvas dimensions so shader texel coordinates remain identical to the
     * CPU heightMap[y * width + x] contract.
     */
    @Synchronized
    fun uploadPaintHeight(heightMap: FloatArray, width: Int, height: Int): Boolean {
        if (!isInitialized || width <= 0 || height <= 0) return false
        require(heightMap.size >= width.toLong() * height) {
            "heightMap too small: need ${width.toLong() * height}, got ${heightMap.size}"
        }
        val ok = onGpu { nativeUploadPaintHeight(nativeHandle, heightMap, width, height) }
        paintHeightUploaded = ok
        if (!ok) healthy = false
        return ok
    }

    /**
     * Impasto v1 on the GPU: sets the engine's height to [heights] (one value per layer pixel,
     * ImpastoEngine's height map). False when the library has no impasto support or on failure
     * (there is no CPU path: the impasto stage then fails).
     */
    @Synchronized
    fun uploadImpastoHeight(heights: FloatArray): Boolean {
        if (!isInitialized) return false
        return onGpu { nativeUploadImpastoHeight(nativeHandle, heights) }
    }

    /** Reads the engine's impasto height into [out] (one value per layer pixel). */
    @Synchronized
    fun readImpastoHeight(out: FloatArray): Boolean {
        if (!isInitialized) return false
        return onGpu { nativeReadImpastoHeight(nativeHandle, out) }
    }

    /**
     * ImpastoEngine.depositStroke on the GPU: [dabs] are (x, y, radius, strength) quadruples, with
     * strength = alpha.coerceIn(0, 1) * flowMultiplier.coerceAtLeast(0).
     */
    @Synchronized
    fun depositImpastoHeight(dabs: FloatArray, hardness: Float, thickness: Float): Boolean {
        if (!isInitialized) return false
        return onGpu { nativeDepositImpastoHeight(nativeHandle, dabs, hardness, thickness) }
    }

    /** ImpastoRegionShader.shade, in place on the layer over the given rectangle. */
    @Synchronized
    @Suppress("LongParameterList")
    fun shadeImpastoRelief(
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        lightAzimuthDeg: Float,
        lightElevationDeg: Float,
        strength: Float,
    ): Boolean {
        if (!isInitialized) return false
        return onGpu {
            nativeShadeImpastoRelief(nativeHandle, x, y, w, h, lightAzimuthDeg, lightElevationDeg, strength)
        }
    }

    /**
     * Starts a new stroke on the layer as it is: stroke-max state restarts from these pixels, as
     * after [upload], without replacing them. False when the library lacks it (re-upload instead).
     *
     * A false return does NOT mark the engine unhealthy (deliberately): it is also the answer of a library without
     * this entry, and treating that as a failure would discard a good engine at every stroke. A genuinely failed
     * engine fails the stroke's next stamp or readback, which does mark it.
     */
    @Synchronized
    fun beginStroke(): Boolean {
        if (!isInitialized) return false
        return onGpu { nativeBeginStroke(nativeHandle) }
    }

    /**
     * How round dabs composite from here on: [STAMP_OVER] (default), [STAMP_ERASE] (the eraser) or
     * [STAMP_ATOP] (alpha lock). False when the library lacks it.
     */
    @Synchronized
    fun setStampMode(mode: Int): Boolean {
        if (!isInitialized) return false
        return onGpu { nativeSetStampMode(nativeHandle, mode) }
    }

    /** Historical stroke-level paint entry point. */
    @Synchronized
    fun stampDabs(dabs: List<BrushDab>, colorArgb: Int, hardness: Float): Boolean {
        if (!isInitialized || dabs.isEmpty()) return false
        val flat = FloatArray(dabs.size * 5)
        for (i in dabs.indices) {
            val d = dabs[i]
            val base = i * 5
            flat[base] = d.x; flat[base + 1] = d.y; flat[base + 2] = d.radius
            flat[base + 3] = d.alpha; flat[base + 4] = d.angleDeg
        }
        return timed(PassKind.STAMP) { onGpu { nativeStampDabs(nativeHandle, flat, colorArgb, hardness) } }
            .also { if (!it) healthy = false }
    }

    /**
     * Widened Krita-style entry point: every dab owns its resolved colour, flow and hardness.
     *
     * [buildUp] (default false) mirrors [com.hereliesaz.graffitixr.common.azphalt.AzphaltBrush.
     * buildUp] / the former CPU renderer's compositing choice: false takes each pixel's
     * single strongest dab in this call rather than compounding every overlap (matching
     * paintRoundDabsMaxCombined, so a dragged soft round brush doesn't read as hardened on the GPU
     * live-paint path either); true composites sequentially in submission order instead.
     *
     * [strokeMax] (ignored when [buildUp]) extends that max-combine across every call since the
     * last [upload]/[clear] instead of just this one, so a live stroke fed in per-frame batches
     * renders exactly like the single max-combined commit call. Without it each frame boundary
     * compounds and a soft round hardens into dots. Costs width*height*8 bytes of GPU memory,
     * allocated on first use; returns false (caller falls back to CPU) if that can't be had.
     */
    @Synchronized
    fun stampResolvedDabs(
        dabs: List<ResolvedBrushDab>,
        buildUp: Boolean = false,
        substrate: SubstrateStampParams? = null,
        strokeMax: Boolean = false,
    ): Boolean {
        if (!isInitialized || dabs.isEmpty()) return false
        if (substrate != null && !substrateHeightUploaded) return false
        val flat = DabPacking.packResolved(dabs)
        val cfg = substrate?.sanitized()
        return timed(PassKind.STAMP) { onGpu {
            nativeStampResolvedDabs(
                nativeHandle, flat, buildUp, cfg != null, cfg != null && paintHeightUploaded,
                cfg?.baseHeight ?: 0f, cfg?.heightScale ?: 0f, cfg?.textureScale ?: 1f,
                cfg?.textureOffsetX ?: 0f, cfg?.textureOffsetY ?: 0f, strokeMax,
            )
        } }.also { if (!it) healthy = false }
    }

    /**
     * shaders/stamp_masked.comp counterpart to [stampResolvedDabs]: each dab samples [maskAlpha8]
     * (an R8 alpha-only tip texture, [maskWidth]x[maskHeight], white=full coverage) in its own
     * rotated/scaled local space instead of using the round coverage falloff -- the GPU-side
     * counterpart to the former CPU masked-tip path (docs/Krita Brush Engine Adoption.md
     * item 15). The mask texture is only re-uploaded natively when its dimensions or content differ
     * from the previous call, so repeated calls with the same tip within one stroke are cheap.
     * Each image array is named by identity ([maskedContentId]), so it must not be modified after it
     * is first passed here: hand a changed image over as a new array.
     *
     * [grainAlpha8] (item 15's texture/grain follow-up) is an optional second single-channel tile
     * -- pre-baked exactly like [com.hereliesaz.graffitixr.feature.editor.BrushTipMaskCache]'s own
     * grain-tile cache, so this only ever multiplies coverage down, matching
     * the former CPU grain math. `null` (the default) disables grain for this
     * call. [grainCanvasLocked]/[grainScale]/[grainPhaseX]/[grainPhaseY] mirror
     * `GrainBehavior.CANVAS_LOCKED` vs `MOVING`, `AzphaltBrush.grainScale`, and the caller's
     * already-resolved per-stroke phase (`grainOffsetX`/`Y` plus any `grainRandomOffsetPerStroke`
     * draw), same as the former CPU path resolved them once per stroke.
     *
     * [secondaryDabs] (item 15's masked/dual-brush follow-up) is an optional second tip composited
     * onto each primary dab -- the dual-brush secondary tip, applied
     * DST_IN/DST_OUT secondary-tip compositing. When non-empty it must be exactly `dabs.size()`
     * long (same index, parallel arrays -- a per-STROKE feature, matching how
     * `AzphaltBrush.maskedBrush` attaches a `MaskDab` to every dab or none). [secondaryMaskAlpha8]/
     * [secondaryMaskWidth]/[secondaryMaskHeight] are the secondary tip's own R8 mask texture, same
     * convention as [maskAlpha8]. An empty [secondaryDabs] (the default) disables dual-brush
     * compositing entirely.
     */
    @Synchronized
    fun stampMaskedDabs(
        dabs: List<MaskedBrushDab>,
        hardness: Float,
        maskAlpha8: ByteArray,
        maskWidth: Int,
        maskHeight: Int,
        grainAlpha8: ByteArray? = null,
        grainWidth: Int = 0,
        grainHeight: Int = 0,
        grainCanvasLocked: Boolean = false,
        grainScale: Float = 1f,
        grainPhaseX: Float = 0f,
        grainPhaseY: Float = 0f,
        secondaryDabs: List<SecondaryBrushDab> = emptyList(),
        secondaryMaskAlpha8: ByteArray? = null,
        secondaryMaskWidth: Int = 0,
        secondaryMaskHeight: Int = 0,
        substrate: SubstrateStampParams? = null,
        pattern: StampPattern? = null,
    ): Boolean {
        if (!isInitialized || dabs.isEmpty()) return false
        if (substrate != null && !substrateHeightUploaded) return false
        require(maskWidth > 0 && maskHeight > 0) { "maskWidth/maskHeight must be positive" }
        require(maskAlpha8.size >= maskWidth.toLong() * maskHeight) {
            "maskAlpha8 too small: need ${maskWidth.toLong() * maskHeight}, got ${maskAlpha8.size}"
        }
        if (grainAlpha8 != null) {
            require(grainWidth > 0 && grainHeight > 0) { "grainWidth/grainHeight must be positive when grainAlpha8 is supplied" }
            require(grainAlpha8.size >= grainWidth.toLong() * grainHeight) {
                "grainAlpha8 too small: need ${grainWidth.toLong() * grainHeight}, got ${grainAlpha8.size}"
            }
        }
        if (secondaryDabs.isNotEmpty()) {
            require(secondaryDabs.size == dabs.size) {
                "secondaryDabs must be exactly dabs.size() long: got ${secondaryDabs.size}, expected ${dabs.size}"
            }
            require(secondaryMaskAlpha8 != null && secondaryMaskWidth > 0 && secondaryMaskHeight > 0) {
                "secondaryMaskAlpha8/secondaryMaskWidth/secondaryMaskHeight must be supplied when secondaryDabs is non-empty"
            }
            val secondaryNeeded = secondaryMaskWidth.toLong() * secondaryMaskHeight
            require(secondaryMaskAlpha8.size >= secondaryNeeded) {
                "secondaryMaskAlpha8 too small: need $secondaryNeeded, got ${secondaryMaskAlpha8.size}"
            }
        }
        val flat = DabPacking.packMasked(dabs)
        val secondaryFlat = if (secondaryDabs.isNotEmpty()) {
            FloatArray(secondaryDabs.size * 8).also { out ->
                for (i in secondaryDabs.indices) {
                    val sd = secondaryDabs[i]
                    val base = i * 8
                    out[base] = sd.x
                    out[base + 1] = sd.y
                    out[base + 2] = sd.radius
                    out[base + 3] = sd.tipRatio
                    out[base + 4] = sd.alpha
                    out[base + 5] = sd.angleDeg
                    out[base + 6] = sd.flowMultiplier
                    out[base + 7] = if (sd.keepInside) 1f else 0f
                }
            }
        } else null
        val cfg = substrate?.sanitized()
        val maskId = maskedContentId(maskAlpha8)
        val grainId = maskedContentId(grainAlpha8)
        // An empty secondaryDabs disables dual-brush: its mask must not be forwarded either (the JNI
        // treats a mask without dabs as an inconsistent request and fails the whole call).
        val secondaryMask = secondaryMaskAlpha8.takeIf { secondaryFlat != null }
        val secondaryMaskW = if (secondaryMask != null) secondaryMaskWidth else 0
        val secondaryMaskH = if (secondaryMask != null) secondaryMaskHeight else 0
        val secondaryId = maskedContentId(secondaryMask)
        return timed(PassKind.STAMP) { onGpu {
            nativeSetMaskedContentIds(nativeHandle, maskId, grainId, secondaryId)
            // The tile applies to this call only; a null pattern clears any left from a failed one.
            nativeSetStampPattern(
                nativeHandle, pattern?.rgba, pattern?.width ?: 0, pattern?.height ?: 0,
                pattern?.scale ?: 1f, pattern?.phaseX ?: 0f, pattern?.phaseY ?: 0f,
                pattern?.canvasLocked ?: false, pattern?.tint ?: 0f,
            )
            nativeStampMaskedDabs(
            nativeHandle, flat, hardness, maskAlpha8, maskWidth, maskHeight,
            grainAlpha8, grainWidth, grainHeight, grainCanvasLocked, grainScale, grainPhaseX, grainPhaseY,
            secondaryFlat, secondaryMask, secondaryMaskW, secondaryMaskH,
            cfg != null, cfg != null && paintHeightUploaded,
            cfg?.baseHeight ?: 0f, cfg?.heightScale ?: 0f, cfg?.textureScale ?: 1f,
            cfg?.textureOffsetX ?: 0f, cfg?.textureOffsetY ?: 0f,
            )
        } }.also { if (!it) healthy = false }
    }

    /**
     * Persistent Color Smudge pass. The image must already be seeded with [upload].
     *
     * Reservoir pickup remains part of this same Color Smudge operation. [baseColorRate],
     * [chargeDecayRate], and [pickupRate] let native code evolve the same finite brush load and
     * carried colour as the CPU reference while [ColorSmudgeDab.colorRateMultiplier] preserves
     * sensor authority per resolved dab.
     *
     * [sampleSource] (item 11's Sample Merged follow-up) is an optional composite of the other
     * visible layers, ARGB ints in the same layout [android.graphics.Bitmap.getPixels] produces --
     * the GPU counterpart to the Sample Merged option of Color Smudge. When supplied
     * (with matching positive [sampleSourceWidth]/[sampleSourceHeight]), every dab in this call
     * reads pickup from it instead of the active layer, matching the CPU reference's `readSource`
     * vs `pixels` split exactly. It is converted to RGBA byte order here -- R,G,B,A per pixel, the
     * same native layout [upload]/`nativeReadback` already use for the layer image itself (see
     * `GraffitiJNI.cpp`'s `nativeReadback` doc comment) -- so the GPU texture this seeds is byte-
     * identical to what [upload] would produce for the same pixels. `null` (the default) disables
     * it for this call.
     */
    @Synchronized
    fun colorSmudge(
        dabs: List<ColorSmudgeDab>,
        mode: Int,
        radiusPx: Float,
        feathering: Float,
        smearAlpha: Boolean,
        paintColorArgb: Int,
        dilution: Float = 0f,
        baseColorRate: Float = 0f,
        chargeDecayRate: Float = 0f,
        pickupRate: Float = 0f,
        sampleSource: IntArray? = null,
        sampleSourceWidth: Int = 0,
        sampleSourceHeight: Int = 0,
    ): Boolean {
        // A supplied but unusable Sample Merged source fails the stroke rather than smudging the layer.
        val sourceOk = sampleSource == null || sampleSourceFits(sampleSource, sampleSourceWidth, sampleSourceHeight)
        if (!isInitialized || dabs.size < 2 || !sourceOk) return false
        val flat = FloatArray(dabs.size * 8)
        for (i in dabs.indices) {
            val d = dabs[i]
            val base = i * 8
            flat[base] = d.x
            flat[base + 1] = d.y
            flat[base + 2] = d.smudgeRate
            flat[base + 3] = d.colorRate
            flat[base + 4] = d.opacity
            flat[base + 5] = d.smudgeRadius
            flat[base + 6] = d.colorRateMultiplier
            flat[base + 7] = d.distanceDeltaPx
        }
        // A supplied but unusable Sample Merged source fails the stroke instead of silently
        // smudging from the active layer (which would paint the wrong colours and report success).
        val sampleSourceRgba8 = if (sampleSource != null) {
            require(sampleSourceWidth.toLong() * sampleSourceHeight * 4 <= Int.MAX_VALUE) {
                "sample source ${sampleSourceWidth}x$sampleSourceHeight is too large to copy"
            }
            val pixelCount = sampleSourceWidth * sampleSourceHeight
            val bytes = ByteArray(pixelCount * 4)
            for (i in 0 until pixelCount) {
                val argb = sampleSource[i]
                val base = i * 4
                bytes[base] = ((argb shr 16) and 0xFF).toByte()
                bytes[base + 1] = ((argb shr 8) and 0xFF).toByte()
                bytes[base + 2] = (argb and 0xFF).toByte()
                bytes[base + 3] = ((argb shr 24) and 0xFF).toByte()
            }
            bytes
        } else null
        val ok = timed(PassKind.SMUDGE) { onGpu {
            nativeColorSmudge(
            nativeHandle, flat, mode, radiusPx, feathering, smearAlpha, paintColorArgb, dilution,
            baseColorRate, chargeDecayRate, pickupRate,
            sampleSourceRgba8, sampleSourceWidth, sampleSourceHeight,
            )
        } }
        if (!ok) healthy = false
        return ok
    }

    private fun sampleSourceFits(source: IntArray, width: Int, height: Int): Boolean =
        width > 0 && height > 0 && source.size >= width.toLong() * height

    /** Benchmark result chosen on this GPU after the first Smudge call. */
    @Synchronized
    fun colorSmudgeBenchmarkInfo(): ColorSmudgeBenchmarkInfo? {
        if (!isInitialized) return null
        val values = onGpu { nativeColorSmudgeBenchmarkInfo(nativeHandle) } ?: return null
        if (values.size < 5 || values[2] == 0L) return null
        return ColorSmudgeBenchmarkInfo(
            vendorId = values[0].toInt(),
            deviceId = values[1].toInt(),
            selectedTileSize = values[2].toInt(),
            nanos8 = values[3],
            nanos16 = values[4],
        )
    }

    @Synchronized
    fun readback(bitmap: Bitmap): Boolean {
        if (!isInitialized) return false
        require(bitmap.config == Bitmap.Config.ARGB_8888) { "GpuStampEngine.readback requires ARGB_8888, got ${bitmap.config}" }
        val ok = timed(PassKind.READBACK) { readbackWgpuRect(bitmap) }
        if (!ok) healthy = false
        return ok
    }

    /**
     * wgpu: only the rectangle dirtied since the last readback crosses from the GPU, and only that
     * rectangle of [bitmap] is written; the engine reports which one.
     */
    private fun readbackWgpuRect(bitmap: Bitmap): Boolean {
        val rect = IntArray(RECT_INTS)
        val handle = nativeHandle
        val ok = onGpu { nativeReadbackRect(handle, bitmap, rect) }
        if (ok && rect[2] > 0 && rect[3] > 0) {
            lastReadbackRect = rect
            readbackPixels += rect[2].toLong() * rect[3]
        }
        // Multipass: the frame is out; refine in what is left of it (queued behind this call).
        if (ok && multipassEnabled) refiner.frameDone(handle)
        return ok
    }

    // ---- wgpu direct display (core/wgpu-engine direct.rs; design doc §3) ----------------------

    /**
     * Direct-display capability bits of this engine (GFX_WGPU_DIRECT_* in graffux_wgpu.h: 1 window
     * support, 2 adapter can present, 4 attached, 8 stroke showing, 16 real swapchain); 0 when not
     * initialized, or the library predates direct display.
     */
    @Synchronized
    fun directCapabilities(): Int =
        if (!isInitialized) 0 else onGpu { nativeDirectCapabilities(nativeHandle) }

    /**
     * Stroke start with wgpu direct display, after the layer is seeded (upload / resident bind):
     * attaches this engine to the overlay window ([DirectSurface.set]), snapshots the layer as the
     * stroke's base and clears the surface. True = present batches with [presentDirect] and skip
     * readback while it keeps succeeding; false = unsupported here, use readback as before.
     */
    @Synchronized
    fun beginDirectDisplay(): Boolean {
        if (!isInitialized || !DirectSurface.available) return false
        val handle = nativeHandle
        return onGpu { directDisplay.begin(handle) }
    }

    /**
     * Presents the stroke so far on the overlay window, straight from the GPU (no readback).
     * [overlayToLayer] maps an overlay pixel to layer pixels: `(m[0]*x + m[1]*y + m[2],
     * m[3]*x + m[4]*y + m[5])`. With multipass on, pending drafts render first and refinement
     * continues after the frame. False = direct display is off for the rest of this stroke; catch up with [readback].
     */
    @Synchronized
    fun presentDirect(overlayToLayer: FloatArray): Boolean {
        if (!isInitialized) return false
        require(overlayToLayer.size >= AFFINE_FLOATS) { "overlayToLayer must hold 6 floats" }
        val handle = nativeHandle
        val ok = timed(PassKind.COMPOSITE) { onGpu { directDisplay.present(handle, overlayToLayer) } }
        if (ok && multipassEnabled) refiner.frameDone(handle)
        return ok
    }

    /** Whether this engine's handle runs multipass (set at init from [multipass]). */
    @Volatile private var multipassEnabled = false

    /** Render thread only. Off also lands anything a pooled handle still had queued. */
    private fun applyMultipass(handle: Long) {
        val settings = effectiveMultipass
        multipassEnabled = nativeSetMultipass(handle, settings.toFloatArray()) && settings.enabled
        if (multipassEnabled) multipassHandles.add(handle) else multipassHandles.remove(handle)
    }

    /**
     * Lands this engine's queued multipass work in its GPU layer and finishes the display's eases
     * (blocks behind it on the render thread). Nothing in the app needs this today: on Android the
     * CPU commit is the committed layer, and the stroke-end refresh drops queued refinement
     * instead of waiting for it. Kept for callers that read the GPU layer itself.
     */
    @Synchronized
    fun flushMultipass(): Boolean =
        !isInitialized || onGpu { nativeFlushMultipass(nativeHandle) }

    /**
     * Multipass diagnostics (see MultipassStats.fromArray), null when unsupported. Test/feel-report
     * use; blocks behind queued GPU work.
     */
    @Synchronized
    fun multipassStats(): DoubleArray? =
        if (!isInitialized) null else onGpu { nativeMultipassStats(nativeHandle) }

    /** The rectangle ({x, y, w, h}) the last non-empty [readback] copied; null otherwise. */
    @Volatile var lastReadbackRect: IntArray? = null
        private set

    /** Pixels read back from the GPU by this engine instance since [init] (diagnostics). */
    @Volatile var readbackPixels: Long = 0L
        private set

    /** Whether this engine keeps layers resident across strokes (a current wgpu library). */
    @Synchronized
    fun supportsResidentLayers(): Boolean =
        isInitialized && onGpu { nativeSupportsResidentLayers(nativeHandle) }

    /**
     * Starts a stroke on layer [layerKey] at content [generation] instead of [upload]: binds the
     * copy this engine already holds when it is resident at exactly that generation (no upload, no
     * whole-layer readback), otherwise uploads [seed] as that layer. [seed] must be the layer's
     * pixels at [generation] and is also the caller's readback target, which is why nothing starts
     * out dirty. Null when unsupported (old library) or on failure: use [upload].
     */
    @Synchronized
    fun beginResidentStroke(seed: Bitmap, layerKey: Long, generation: Long): ResidentStroke? {
        if (!isInitialized) return null
        require(seed.config == Bitmap.Config.ARGB_8888) { "beginResidentStroke requires ARGB_8888, got ${seed.config}" }
        val handle = nativeHandle
        return onGpu {
            if (!nativeSupportsResidentLayers(handle)) return@onGpu null
            val bound = nativeBindLayer(handle, layerKey, generation)
            val session = if (bound != 0L) bound else nativeUploadLayer(handle, layerKey, generation, seed)
            if (session == 0L) null else ResidentStroke(handle, layerKey, generation, session, hit = bound != 0L)
        }
    }

    /**
     * Releases this engine (returns the document lease, or pools / frees the handle). Never blocks the main thread:
     * a main-thread call is handed to a teardown thread, because this takes the engine's monitor, which a stroke
     * worker holds for the whole of a readback wait. The state change then lands a moment later; every other call
     * on this instance already treats a zero handle as "fall back", and the next stroke's [initDocument] waits for
     * the lease this gives back.
     */
    fun destroy() {
        if (teardown.run { destroyLocked() }) {
            android.util.Log.d(TAG, "destroy() handed off the main thread")
        }
    }

    @Synchronized
    private fun destroyLocked() {
        val handle = nativeHandle
        substrateHeightUploaded = false
        paintHeightUploaded = false
        if (handle == 0L) return
        drainGpuTimings(handle)
        // Every stroke's end asks (queued, behind its work) whether the device survived it; a lost
        // one discards every engine, this one included, wherever it is about to go.
        GpuRenderThread.post {
            if (handle in liveWgpuHandles && runCatching { nativeDeviceLost(handle) }.getOrDefault(false)) {
                onDeviceLost()
            }
        }
        if (documentLeased) {
            // The document engine outlives its strokes: give the lease back, keep the handle --
            // unless a call on it failed, in which case the next lease starts on a fresh one.
            documentLeased = false
            nativeHandle = 0L
            if (!healthy) {
                synchronized(documentLock) {
                    if (documentHandle == handle) {
                        destroyHandle(handle)
                        documentHandle = 0L
                        documentKey = null
                    }
                }
            }
            healthy = true
            lastReadbackRect = null
            readbackPixels = 0L
            multipassEnabled = false
            documentHolder = null
            documentHeldSinceMs = 0L
            documentLease.release()
            return
        }
        val key = poolKey
        nativeHandle = 0L
        poolKey = null
        val mayPool = healthy && key != null
        healthy = true
        substrateHeightUploaded = false
        lastReadbackRect = null
        readbackPixels = 0L
        multipassEnabled = false
        // Pooling is bookkeeping: it happens when this runs, which is LATE on the main-thread path (after the
        // teardown thread got the monitor). A pooled (non-document) engine's next stroke can therefore miss the handle
        // and build a cold native engine; that is accepted rather than make stroke starts wait on a teardown that
        // may be queued behind a slow readback (the document engine, the normal path, is unaffected: its handle
        // persists and its lease is the existing bounded wait). Every call on a handle runs on GpuRenderThread in
        // order, so the next user's clear() lands after the last batches.
        if (!mayPool) {
            destroyHandle(handle)
        } else {
            val evicted = putPooled(CachedHandle(key!!, handle))
            if (evicted != 0L) destroyHandle(evicted)
        }
    }

    /** A new native engine: record its GPU description and give it the current resident budget. */
    private fun onCreated(handle: Long) = onGpu {
        runCatching { nativeGpuInfo(handle) }.getOrNull()?.let { lastGpuInfo = it }
        if (residentBudgetBytes > 0L) nativeSetResidentBudget(handle, residentBudgetBytes)
    }

    /** GPU-timestamped passes since the last drain, as {kind, nanos} pairs; null without support. */
    @Synchronized
    fun takePassTimings(): LongArray? {
        if (!isInitialized) return null
        return onGpu { nativeTakePassTimings(nativeHandle) }
    }

    /** This engine's `key=value` GPU description (see [lastGpuInfo]); null when not initialized. */
    @Synchronized
    fun gpuInfo(): String? {
        if (!isInitialized) return null
        return onGpu { nativeGpuInfo(nativeHandle) }
    }

    /** Hands GPU timestamps to [passTimingSink] at stroke end; the drain is queued, not awaited. */
    private fun drainGpuTimings(handle: Long) {
        if (!collectTelemetry) return
        val sink = passTimingSink ?: return
        val drain = {
            runCatching { nativeTakePassTimings(handle) }.getOrNull()?.let { pairs ->
                var i = 0
                while (i + 1 < pairs.size) {
                    sink.onPass(pairs[i].toInt(), pairs[i + 1], true)
                    i += 2
                }
            }
        }
        GpuRenderThread.post { drain() }
    }

    /** CPU wall time around a native call, reported as not-GPU (telemetry labels it "cpu"). */
    private inline fun <T> timed(kind: PassKind, block: () -> T): T {
        val sink = passTimingSink.takeIf { collectTelemetry } ?: return block()
        val start = System.nanoTime()
        val result = block()
        sink.onPass(kind.ordinal, System.nanoTime() - start, false)
        return result
    }

    /** Render thread: a handle reported its device lost. */
    private fun onDeviceLost() {
        android.util.Log.w(TAG, "GPU device lost; discarding every engine")
        documentLost = true
        val pooled = synchronized(poolLock) {
            buildList { while (pooledHandles.isNotEmpty()) add(pooledHandles.removeFirst().handle) }
        }
        pooled.forEach {
            liveWgpuHandles.remove(it)
            multipassHandles.remove(it)
            directDisplay.handleDestroyed(it)
            nativeDestroy(it)
        }
        GpuDeviceLoss.report()
    }

    /** Destroys [handle] later, on the render thread, leaving the live-handle registry. */
    private fun destroyHandle(handle: Long) {
        // Queued behind the handle's in-flight work instead of waiting for it: destroy() runs on the
        // main thread at stroke teardown and must not stall on a slow GPU.
        GpuRenderThread.post {
            liveWgpuHandles.remove(handle)
            multipassHandles.remove(handle)
            directDisplay.handleDestroyed(handle)
            nativeDestroy(handle)
        }
    }

    /**
     * Runs [block] on [GpuRenderThread], where every wgpu native call runs. With a
     * [passTimingSink], also reports how long the call queued for the render thread
     * ([PassKind.RENDER_THREAD_WAIT]): stamp/composite wall times include that wait, and this
     * separates "the GPU call was slow" from "it waited behind other render-thread work".
     */
    private inline fun <T> onGpu(crossinline block: () -> T): T {
        val sink = passTimingSink.takeIf { collectTelemetry } ?: return GpuRenderThread.call { block() }
        val enqueued = System.nanoTime()
        return GpuRenderThread.call {
            sink.onPass(PassKind.RENDER_THREAD_WAIT.ordinal, System.nanoTime() - enqueued, false)
            block()
        }
    }

    private external fun nativeInit(width: Int, height: Int): Long
    private external fun nativeClear(handle: Long): Boolean
    private external fun nativeUpload(handle: Long, inBitmap: Bitmap): Boolean
    private external fun nativeUploadSubstrateHeight(handle: Long, heightR8: ByteArray, width: Int, height: Int): Boolean
    private external fun nativeUploadPaintHeight(handle: Long, heightMap: FloatArray, width: Int, height: Int): Boolean
    private external fun nativeUploadImpastoHeight(handle: Long, heights: FloatArray): Boolean
    private external fun nativeReadImpastoHeight(handle: Long, out: FloatArray): Boolean
    private external fun nativeDepositImpastoHeight(
        handle: Long, dabs: FloatArray, hardness: Float, thickness: Float,
    ): Boolean
    @Suppress("LongParameterList")
    private external fun nativeShadeImpastoRelief(
        handle: Long, x: Int, y: Int, w: Int, h: Int, azimuthDeg: Float, elevationDeg: Float, strength: Float,
    ): Boolean
    private external fun nativeBeginStroke(handle: Long): Boolean
    private external fun nativeSetStampMode(handle: Long, mode: Int): Boolean
    private external fun nativeStampDabs(handle: Long, dabData: FloatArray, colorArgb: Int, hardness: Float): Boolean
    private external fun nativeStampResolvedDabs(
        handle: Long, dabData: FloatArray, buildUp: Boolean, hasSubstrate: Boolean, hasPaintHeight: Boolean,
        substrateBaseHeight: Float, substrateHeightScale: Float, substrateTextureScale: Float,
        substrateOffsetX: Float, substrateOffsetY: Float, strokeMax: Boolean,
    ): Boolean
    private external fun nativeSetMaskedContentIds(handle: Long, mask: Long, grain: Long, secondary: Long)
    private external fun nativeSetStampPattern(
        handle: Long, rgba: ByteArray?, width: Int, height: Int, scale: Float,
        phaseX: Float, phaseY: Float, canvasLocked: Boolean, tint: Float,
    ): Boolean
    private external fun nativeStampMaskedDabs(
        handle: Long,
        dabData: FloatArray,
        hardness: Float,
        maskAlpha8: ByteArray,
        maskWidth: Int,
        maskHeight: Int,
        grainAlpha8: ByteArray?,
        grainWidth: Int,
        grainHeight: Int,
        grainCanvasLocked: Boolean,
        grainScale: Float,
        grainPhaseX: Float,
        grainPhaseY: Float,
        secondaryDabData: FloatArray?,
        secondaryMaskAlpha8: ByteArray?,
        secondaryMaskWidth: Int,
        secondaryMaskHeight: Int,
        hasSubstrate: Boolean, hasPaintHeight: Boolean,
        substrateBaseHeight: Float,
        substrateHeightScale: Float,
        substrateTextureScale: Float,
        substrateOffsetX: Float,
        substrateOffsetY: Float,
    ): Boolean
    private external fun nativeColorSmudge(
        handle: Long,
        dabData: FloatArray,
        mode: Int,
        radiusPx: Float,
        feathering: Float,
        smearAlpha: Boolean,
        paintColorArgb: Int,
        dilution: Float,
        baseColorRate: Float,
        chargeDecayRate: Float,
        pickupRate: Float,
        sampleSourceRgba8: ByteArray?,
        sampleSourceWidth: Int,
        sampleSourceHeight: Int,
    ): Boolean
    private external fun nativeColorSmudgeBenchmarkInfo(handle: Long): LongArray?
    private external fun nativeReadbackRect(handle: Long, outBitmap: Bitmap, rect: IntArray): Boolean
    private external fun nativeSupportsResidentLayers(handle: Long): Boolean
    private external fun nativeBindLayer(handle: Long, key: Long, generation: Long): Long
    private external fun nativeUploadLayer(handle: Long, key: Long, generation: Long, inBitmap: Bitmap): Long
    /** [ids] = {key, session, generation}; [rect] = {x, y, w, h}. */
    private external fun nativeRefreshLayer(handle: Long, ids: LongArray, bitmap: Bitmap, rect: IntArray): Boolean
    private external fun nativeCommitLayer(handle: Long, key: Long, session: Long, generation: Long): Boolean
    private external fun nativeUndoOpen(handle: Long): Boolean
    private external fun nativeInvalidateLayer(handle: Long, key: Long): Boolean
    private external fun nativeInvalidateAllLayers(handle: Long)
    private external fun nativeDestroy(handle: Long)
    private external fun nativeSetMultipass(handle: Long, params: FloatArray): Boolean
    private external fun nativeRefine(handle: Long, budgetMs: Float): Int
    private external fun nativeFlushMultipass(handle: Long): Boolean
    private external fun nativeMultipassStats(handle: Long): DoubleArray?
    private external fun nativeSetResidentBudget(handle: Long, bytes: Long)
    private external fun nativeDeviceLost(handle: Long): Boolean
    private external fun nativeSetStampTuning(stampTile: Int, timestamps: Boolean)
    private external fun nativeSetPipelineCacheDir(dir: String?)
    private external fun nativeLastInitReport(): String?
    private external fun nativeGpuInfo(handle: Long): String?
    private external fun nativeTakePassTimings(handle: Long): LongArray?
    private external fun nativeDirectCapabilities(handle: Long): Int
    private external fun nativeDirectAttach(handle: Long, surface: Surface, width: Int, height: Int): Boolean
    private external fun nativeDirectDetach(handle: Long)
    private external fun nativeDirectBeginStroke(handle: Long): Boolean
    private external fun nativeDirectPresent(handle: Long, matrix: FloatArray?, newBatch: Boolean): Boolean
    private external fun nativeDirectEndStroke(handle: Long): Boolean
}

/** Pass kinds; ordinals match StampEngine.h `PassKind` and wgpu's timing.rs. */
enum class PassKind(val label: String) {
    STAMP("stamp"),
    READBACK("readback"),
    COMPOSITE("composite"),
    SMUDGE("smudge"),

    /** Reserved for the multipass draft/clarity scheduler. */
    MULTIPASS("multipass"),

    /**
     * Kotlin-only, never emitted natively: how long a call queued for [GpuRenderThread] before it
     * ran. CPU wall time, already inside the pass it waited for.
     */
    RENDER_THREAD_WAIT("render-thread wait"),
}

/** See [GpuStampEngine.passTimingSink]. [kind] = [PassKind] ordinal. */
fun interface PassTimingSink {
    fun onPass(kind: Int, nanos: Long, gpu: Boolean)
}

/**
 * A stroke started on a resident layer ([GpuStampEngine.beginResidentStroke]): which native engine
 * holds the layer, and the bind session its commit refresh must match. [hit] = no upload was needed.
 */
class ResidentStroke internal constructor(
    internal val handle: Long,
    val layerKey: Long,
    val generation: Long,
    val session: Long,
    val hit: Boolean,
)

data class BrushDab(val x: Float, val y: Float, val radius: Float, val alpha: Float, val angleDeg: Float)

data class ColorSmudgeDab(
    val x: Float,
    val y: Float,
    val smudgeRate: Float,
    val colorRate: Float,
    val opacity: Float,
    val smudgeRadius: Float,
    val colorRateMultiplier: Float = 1f,
    val distanceDeltaPx: Float = 0f,
)

data class ColorSmudgeBenchmarkInfo(
    val vendorId: Int,
    val deviceId: Int,
    val selectedTileSize: Int,
    val nanos8: Long,
    val nanos16: Long,
)

/**
 * The texture-fill brush's tile ([GpuStampEngine.stampMaskedDabs] `pattern`): straight (not
 * premultiplied) RGBA8, `width * height * 4` bytes. Each covered pixel takes the tile's colour
 * instead of the stroke colour and its alpha is the tip coverage times the tile's alpha, so the
 * tile shows only inside the stroke's silhouette (bark, foliage, roof tiles).
 *
 * @property scale canvas pixels per tile texel.
 * @property phaseX tile offset in texels (likewise [phaseY]).
 * @property canvasLocked true: the tile is fixed to the layer and runs on unbroken across dabs;
 *   false: it is fixed to, and turns with, each dab (one leaf per dab).
 * @property tint 0 = the tile's own colours, 1 = the tile multiplied by the stroke colour.
 */
class StampPattern(
    val rgba: ByteArray,
    val width: Int,
    val height: Int,
    val scale: Float = 1f,
    val phaseX: Float = 0f,
    val phaseY: Float = 0f,
    val canvasLocked: Boolean = true,
    val tint: Float = 0f,
) {
    init {
        require(width > 0 && height > 0) { "width/height must be positive" }
        val need = width.toLong() * height.toLong() * 4L
        require(rgba.size.toLong() >= need) { "rgba too small: need $need, got ${rgba.size}" }
    }
}

data class SubstrateStampParams(
    val baseHeight: Float = 0f,
    val heightScale: Float = 1f,
    val textureScale: Float = 1f,
    val textureOffsetX: Float = 0f,
    val textureOffsetY: Float = 0f,
) {
    fun sanitized(): SubstrateStampParams = copy(
        baseHeight = baseHeight.coerceIn(0f, 1f),
        heightScale = heightScale.coerceIn(0f, 1f),
        textureScale = textureScale.coerceAtLeast(0.05f),
    )
}

data class ResolvedBrushDab(
    val x: Float,
    val y: Float,
    val radius: Float,
    val alpha: Float,
    val angleDeg: Float,
    val colorArgb: Int,
    val flow: Float,
    /** This dab's own resolved edge falloff (0 = soft, 1 = hard) -- see AzphaltBrush.hardness and
     *  a HARDNESS BrushSensorBinding. Always sent per-dab (unlike the historical [stampDabs]
     *  entry point) so a pressure/tilt-driven hardness dynamic renders identically on the GPU
     *  path as the (deleted) CPU path did. */
    val hardness: Float = 1f,
    val contactDepth: Float = 1f,
    val reservoirLoad: Float = 1f,
    val depositionRate: Float = 1f,
    val substrateResponse: Float = 0f,
)

/** [ResolvedBrushDab] plus [tipRatio] (height/width of the tip -- see AzphaltBrush.tipRatio), for [GpuStampEngine.stampMaskedDabs]. */
data class MaskedBrushDab(
    val x: Float,
    val y: Float,
    val radius: Float,
    val alpha: Float,
    val angleDeg: Float,
    val colorArgb: Int,
    val flow: Float,
    val tipRatio: Float,
    val contactDepth: Float = 1f,
    val reservoirLoad: Float = 1f,
    val depositionRate: Float = 1f,
    val substrateResponse: Float = 0f,
)

/**
 * Item 15's masked/dual-brush follow-up: the secondary tip [GpuStampEngine.stampMaskedDabs]
 * composites onto a primary [MaskedBrushDab] at the same list index -- mirrors
 * `com.hereliesaz.graffitixr.common.azphalt.MaskDab`, the CPU-side equivalent, except
 * [keepInside] is pre-resolved from `MaskedBrushBlendMode` + `invert` into a single flag rather
 * than shipping the enum across the JNI boundary (`true` = `DST_IN`/keep-inside, `false` =
 * `DST_OUT`/cut -- see the dual-brush cut (`keepInside`) in the shader for the exact
 * resolution rule this must match).
 */
data class SecondaryBrushDab(
    val x: Float,
    val y: Float,
    val radius: Float,
    val tipRatio: Float,
    val alpha: Float,
    val angleDeg: Float,
    val flowMultiplier: Float,
    val keepInside: Boolean,
)

/** [GpuStampEngine.maskedContentId]'s table: ids by array identity, never reused. */
private object MaskedContentIds {
    private val ids = java.util.WeakHashMap<ByteArray, Long>()
    private var next = 1L

    @Synchronized
    fun of(bytes: ByteArray?): Long = if (bytes == null) 0L else ids.getOrPut(bytes) { next++ }
}

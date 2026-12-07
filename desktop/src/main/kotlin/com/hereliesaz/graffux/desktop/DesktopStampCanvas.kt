package com.hereliesaz.graffux.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.hereliesaz.graffitixr.common.azphalt.AzphaltBrush
import com.hereliesaz.graffitixr.common.azphalt.BrushColorSource
import com.hereliesaz.graffitixr.common.azphalt.BrushSample
import com.hereliesaz.graffitixr.common.azphalt.BrushSampleBuilder
import com.hereliesaz.graffitixr.common.azphalt.BrushStamps
import com.hereliesaz.graffitixr.common.azphalt.Dab
import com.hereliesaz.graffitixr.common.azphalt.wgpu.MultipassSettings
import java.awt.image.BufferedImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * A real (not a mockup) stamp-brush drawing surface for the desktop app: pointer/pen input ->
 * [BrushSample]s -> [BrushStamps.dynamicDabs] (the SAME shared entry point the Android app's
 * stroke pipeline uses -- arc-length placement, taper, first-touch blot, sensor-bound dynamics,
 * jitter, everything the brush preset declares, not a hand-rolled desktop-only pressure curve) ->
 * the wgpu GPU stamp engine ([GpuStrokeRenderer], the engine Android offers as "wgpu") when an
 * adapter exists, otherwise [compositeTileParallel] (the shared max-combine falloff compositor,
 * spread across CPU cores) -> a [BufferedImage] canvas.
 *
 * Every pointer callback ([detectStampGestures]'s `onStart`/`onMove`/`onEnd`) is a suspend function
 * invoked directly from the single gesture-handling coroutine, and each one's own render is awaited
 * before the next pointer event is even read. This is deliberate, not incidental: an earlier version
 * fired a separate `scope.launch` per move with no join before baking the stroke on release, which
 * silently dropped the tail of every stroke (the bake ran before the last frame's render had even
 * started). Keeping it sequential trades a small amount of input-to-paint latency on a very dense
 * drag for actually painting what was drawn -- correctness over responsiveness for this first pass.
 *
 * What this still does NOT attempt (see DESKTOP.md): shaped/masked brush tips (a null tip renders
 * a generated round mask, same as [com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes]' own
 * presets do without an installed extension), grain, layers, or project persistence -- a first,
 * honestly-scoped vertical slice proving the shared engine and a pen-aware, multi-core-parallel
 * desktop renderer actually work end to end against the SAME dab-generation code Android runs, not
 * a full port of feature:editor's surrounding UI/state. [CanvasState] does give it real Undo,
 * though -- a whole-canvas snapshot stack, not tile-diffed the way Android's history eventually
 * might be, but genuinely functional.
 */
@Composable
fun DesktopStampCanvas(
    state: CanvasState,
    brush: AzphaltBrush,
    brushRadiusPx: Float,
    colorArgb: Int,
    flow: Float = 1f,
    modifier: Modifier = Modifier,
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var displayBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var hoverPosition by remember { mutableStateOf<Offset?>(null) }
    val gpu = remember { GpuStrokeRenderer() }
    DisposableEffect(gpu) { onDispose { gpu.close() } }
    // Multipass drying (experimental, LocalMultipassSettings): read by the renderer at each
    // stroke start; the ticker keeps a settling stroke refining and on screen.
    val multipass = LocalMultipassSettings.current
    SideEffect { gpu.multipass = multipass }
    MultipassTicker(gpu) { displayBitmap = it }

    // The ONE place that ever creates or resizes `state.committed`'s backing bitmap, covering
    // three cases uniformly: the very first layout pass (`committed == null`), a live window
    // resize, and -- caught by adversarial review, not something this file's own testing had
    // exercised -- Undo/Redo restoring a snapshot taken before the window was last resized.
    // `replaceWithoutHistory` used to be called only from `onSizeChanged`, so an undo/redo that
    // crossed a resize left `committed` permanently smaller (or larger) than `canvasSize` with
    // nothing to ever notice or fix it: `compositeTileParallel` composites and clips against
    // `base.width`/`base.height` (the stale, wrong-sized `committed`), silently discarding paint
    // outside that stale rectangle even though the visible window was the new, correct size.
    // Keying this effect on both `state.committed` and `canvasSize` means ANY path that changes
    // either one re-checks the other and re-syncs before ever touching `displayBitmap`.
    LaunchedEffect(state.committed, canvasSize) {
        val committed = state.committed
        val sizeKnown = canvasSize.width > 0 && canvasSize.height > 0
        if (sizeKnown && (committed == null || committed.width != canvasSize.width || committed.height != canvasSize.height)) {
            val fresh = BufferedImage(canvasSize.width, canvasSize.height, BufferedImage.TYPE_INT_ARGB)
            if (committed != null) {
                fresh.createGraphics().apply {
                    drawImage(committed, 0, 0, null)
                    dispose()
                }
            }
            // Deliberately NOT an undo-able edit -- see CanvasState.replaceWithoutHistory -- this
            // re-triggers the effect above with matching dimensions, which then falls through to
            // updating `displayBitmap` below.
            state.replaceWithoutHistory(fresh)
        } else {
            displayBitmap = committed?.toComposeImageBitmap()
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { size -> canvasSize = size }
            .pointerInput(brush, brushRadiusPx, colorArgb, flow) {
                val sampleBuilder = BrushSampleBuilder()
                val samples = ArrayList<BrushSample>()
                var strokeBase: BufferedImage? = null
                var strokeSeed = 0L
                var lastRenderedFrame: BufferedImage? = null

                var gpuStroke: Boolean? = null
                // The committed image the stroke started from: the GPU keeps the canvas resident
                // between strokes and binds it again when this is the image it last committed.
                var strokeContentKey: Any? = null

                suspend fun renderStroke(base: BufferedImage) {
                    val dabs = BrushStamps.dynamicDabs(samples, brushRadiusPx * 2f, brush, strokeSeed)
                    // GPU first (wgpu, see GpuStrokeRenderer), off the UI thread: every JNI call
                    // blocks until the GPU is done. Null = no usable GPU, keep the CPU path.
                    val gpuPixels = withContext(Dispatchers.Default) {
                        val started = gpuStroke ?: gpu.beginStroke(
                            base.getRGB(0, 0, base.width, base.height, null, 0, base.width),
                            base.width,
                            base.height,
                            strokeContentKey,
                        ).also { gpuStroke = it }
                        if (started) {
                            gpu.renderStroke(dabs, colorArgb, colorArgb, BrushColorSource.PLAIN, flow)
                                .also { if (it == null) gpuStroke = false }
                        } else {
                            null
                        }
                    }
                    val pixels = gpuPixels ?: run {
                        val tiles = compositeTileParallel(
                            dabs = dabs,
                            canvasWidth = base.width,
                            canvasHeight = base.height,
                            colorArgb = colorArgb,
                            secondaryColorArgb = colorArgb,
                            colorSource = BrushColorSource.PLAIN,
                            flow = flow,
                        )
                        val cpu = IntArray(base.width * base.height)
                        base.getRGB(0, 0, base.width, base.height, cpu, 0, base.width)
                        for (tile in tiles) blitSrcOver(cpu, base.width, base.height, tile)
                        cpu
                    }
                    val frame = BufferedImage(base.width, base.height, BufferedImage.TYPE_INT_ARGB)
                    frame.setRGB(0, 0, base.width, base.height, pixels, 0, base.width)
                    lastRenderedFrame = frame
                    displayBitmap = frame.toComposeImageBitmap()
                }

                try {
                    detectStampGestures(
                        onStart = { position, pressure ->
                            val base = state.committed
                            if (base != null) {
                                state.beginStroke()
                                strokeBase = BufferedImage(base.width, base.height, BufferedImage.TYPE_INT_ARGB).apply {
                                    createGraphics().apply { drawImage(base, 0, 0, null); dispose() }
                                }
                                samples.clear()
                                gpuStroke = null
                                strokeContentKey = base
                                strokeSeed = Random.nextLong()
                                samples.add(
                                    sampleBuilder.add(
                                        x = position.x,
                                        y = position.y,
                                        uptimeMillis = System.nanoTime() / 1_000_000L,
                                        pressure = pressure,
                                    ),
                                )
                                renderStroke(strokeBase!!)
                            }
                        },
                        onMove = { position, pressure ->
                            val base = strokeBase
                            if (base != null) {
                                samples.add(
                                    sampleBuilder.add(
                                        x = position.x,
                                        y = position.y,
                                        uptimeMillis = System.nanoTime() / 1_000_000L,
                                        pressure = pressure,
                                    ),
                                )
                                renderStroke(base)
                            }
                        },
                        onEnd = {
                            // Multipass: land the stroke's queued refinement and render the committed
                            // frame exactly as the plain path would (off the UI thread; see
                            // GpuStrokeRenderer.finishStroke). The draft stays on screen meanwhile.
                            val base = strokeBase
                            if (gpuStroke == true && base != null && gpu.multipassStroke) {
                                val dabs = BrushStamps.dynamicDabs(samples, brushRadiusPx * 2f, brush, strokeSeed)
                                finishMultipassStroke(gpu, base, dabs, colorArgb, flow)?.let { frame ->
                                    lastRenderedFrame = frame
                                    displayBitmap = frame.toComposeImageBitmap()
                                }
                            }
                            // The last `onMove`'s renderStroke call has already been awaited by the time
                            // this runs (see the class doc comment), so `lastRenderedFrame` is exactly
                            // what's on screen -- bake it in as the next stroke's starting point.
                            lastRenderedFrame?.let { frame ->
                                state.commitStroke(frame)
                                // Keeps the GPU's resident canvas equal to `frame` for the next stroke
                                // (or forgets it when this stroke did not end on a GPU frame).
                                withContext(Dispatchers.Default) { gpu.commitStroke(frame) }
                            }
                            strokeContentKey = null
                            strokeBase = null
                            lastRenderedFrame = null
                            samples.clear()
                            state.endStroke()
                        },
                    )
                } finally {
                    // Cancelled mid-stroke (brush or colour changed, window closed): never leave the
                    // history frozen.
                    state.endStroke()
                }
            }
            // A separate, passive pointerInput: mouse hover has no equivalent on Android's
            // touch/stylus input, so this is a real desktop-only addition (see DESKTOP.md), not a
            // port. It only observes -- it never consumes an event -- so it coexists with the
            // stroke-drawing pointerInput above rather than stealing input from it.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        hoverPosition = when (event.type) {
                            PointerEventType.Exit -> null
                            else -> event.changes.firstOrNull()?.position
                        }
                    }
                }
            },
    ) {
        displayBitmap?.let { bmp ->
            Image(bitmap = bmp, contentDescription = "Canvas", modifier = Modifier.fillMaxSize())
        }
        hoverPosition?.let { position ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = Color.Black.copy(alpha = 0.6f),
                    radius = brushRadiusPx,
                    center = position,
                    style = Stroke(width = 1.5f),
                )
            }
        }
    }
}

/** Idle refinement cadence while a multipass stroke settles (about one 60 Hz frame). */
private const val MULTIPASS_TICK_MS = 16L

/** Multipass drying settings for [DesktopStampCanvas] (off unless provided). */
val LocalMultipassSettings = compositionLocalOf { MultipassSettings() }

/**
 * While a multipass stroke is still settling (the pointer resting), keeps refining and shows each
 * changed frame. Stroke frames and this tick are serialized inside the renderer.
 */
@Suppress("FunctionNaming") // Composable naming.
@Composable
private fun MultipassTicker(gpu: GpuStrokeRenderer, onFrame: (ImageBitmap) -> Unit) {
    LaunchedEffect(gpu) {
        while (true) {
            delay(MULTIPASS_TICK_MS)
            if (!gpu.refining) continue
            val image = withContext(Dispatchers.Default) { gpu.tickImage() }
            // A stroke that ended meanwhile has committed its final frame; don't cover it.
            if (image != null && gpu.multipassStroke) onFrame(image.toComposeImageBitmap())
        }
    }
}

/** One idle refinement step as an image, or null when nothing changed. */
private fun GpuStrokeRenderer.tickImage(): BufferedImage? {
    // One lock hold for size and pixels (see GpuStrokeRenderer.tickFrame): reading `canvasSize`
    // and calling `tick()` separately let a resize land between them.
    val tick = tickFrame() ?: return null
    return BufferedImage(tick.width, tick.height, BufferedImage.TYPE_INT_ARGB).apply {
        setRGB(0, 0, tick.width, tick.height, tick.pixels, 0, tick.width)
    }
}

/**
 * Lands a multipass stroke and renders its committed frame exactly as the plain path would, off the
 * UI thread (the draft stays on screen meanwhile). Null = the GPU path failed; keep the last frame.
 */
private suspend fun finishMultipassStroke(
    gpu: GpuStrokeRenderer,
    base: BufferedImage,
    dabs: List<Dab>,
    colorArgb: Int,
    flow: Float,
): BufferedImage? {
    val pixels = withContext(Dispatchers.Default) {
        gpu.finishStroke(dabs, colorArgb, colorArgb, BrushColorSource.PLAIN, flow)?.copyOf()
    } ?: return null
    return BufferedImage(base.width, base.height, BufferedImage.TYPE_INT_ARGB).apply {
        setRGB(0, 0, base.width, base.height, pixels, 0, base.width)
    }
}

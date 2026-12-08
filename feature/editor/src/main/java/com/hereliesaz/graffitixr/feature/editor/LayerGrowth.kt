package com.hereliesaz.graffitixr.feature.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.hereliesaz.graffitixr.common.model.LayerFrame
import com.hereliesaz.graffitixr.common.util.SafeBitmap
import com.hereliesaz.graffitixr.feature.editor.util.ImageProcessor
import kotlin.math.ceil
import kotlin.math.floor

/** Pixels a layer grows by at a time, so a pan of a few pixels doesn't reallocate it. */
internal const val LAYER_GROWTH_STEP = 256

/** Room kept past the visible edge, for the dabs of a stroke that starts there. */
private const val LAYER_GROWTH_PAD = 64

/** The largest grown bitmap, in pixels (ARGB_8888: 4 bytes each). A device limit, not a canvas size. */
private const val LAYER_GROWTH_MAX_PIXELS = 24L * 1024 * 1024

/** The longest side a grown bitmap may have: what a GPU texture is safely allowed. */
private const val LAYER_GROWTH_MAX_SIDE = 8192

/** The smallest window a squeezed growth still opens around the stroke's start, per side. */
private const val LAYER_GROWTH_MIN_WINDOW = 1024

/**
 * Growing a raster layer past its frame (see LayerFrame). Frame coordinates throughout: frame
 * pixel (0, 0) is the frame's corner, and a bitmap at origin (ox, oy) covers
 * `[ox, ox + width) x [oy, oy + height)`.
 */
internal object LayerGrowth {

    /**
     * The canvas area visible on screen, in [frame] pixels: the screen's corners taken back through
     * the workspace camera ([CanvasHitTest.screenToWorld]) and the layer's own transform.
     */
    @Suppress("LongParameterList")
    fun visibleFrameRect(
        frame: LayerFrame,
        canvasSize: IntSize,
        layerScale: Float,
        layerOffset: Offset,
        layerRotationZ: Float,
        viewportOffset: Offset,
        viewportZoom: Float,
        viewportRotation: Float,
    ): IntRect {
        val w = canvasSize.width.toFloat()
        val h = canvasSize.height.toFloat()
        val world = listOf(Offset(0f, 0f), Offset(w, 0f), Offset(w, h), Offset(0f, h)).map {
            CanvasHitTest.screenToWorld(it, viewportOffset, viewportZoom, viewportRotation)
        }
        val inFrame = ImageProcessor.mapScreenToBitmap(
            world, canvasSize.width, canvasSize.height, LayerFrame(frame.width, frame.height),
            layerScale, layerOffset, layerRotationZ,
        )
        return IntRect(
            floor(inFrame.minOf { it.x }).toInt(), floor(inFrame.minOf { it.y }).toInt(),
            ceil(inFrame.maxOf { it.x }).toInt(), ceil(inFrame.maxOf { it.y }).toInt(),
        )
    }

    /** [screen] (canvas pixels) in [frame] pixels: the same walk back through the camera and the layer's transform. */
    @Suppress("LongParameterList")
    fun frameAnchor(
        screen: Offset,
        frame: LayerFrame,
        canvasSize: IntSize,
        layerScale: Float,
        layerOffset: Offset,
        layerRotationZ: Float,
        viewportOffset: Offset,
        viewportZoom: Float,
        viewportRotation: Float,
    ): IntOffset {
        val world = CanvasHitTest.screenToWorld(screen, viewportOffset, viewportZoom, viewportRotation)
        val p = ImageProcessor.mapScreenToBitmap(
            listOf(world), canvasSize.width, canvasSize.height, LayerFrame(frame.width, frame.height),
            layerScale, layerOffset, layerRotationZ,
        ).first()
        return IntOffset(floor(p.x).toInt(), floor(p.y).toInt())
    }

    /**
     * Where a [bitmapWidth] x [bitmapHeight] bitmap in [frame] should sit to also cover [visible]
     * (frame pixels): its current rectangle, grown on any side in [LAYER_GROWTH_STEP] steps. There is
     * no canvas to stay inside: the only limit is the device's ([LAYER_GROWTH_MAX_SIDE],
     * [LAYER_GROWTH_MAX_PIXELS]). When the visible area is too large for it (zoomed far out), the
     * window squeezes towards [anchor] (the stroke's start, in frame pixels; the view's centre when
     * null) until it fits, so painting still lands where the stroke starts instead of nowhere.
     * Null when it already covers what it can, or nothing more fits.
     */
    fun coverage(
        frame: LayerFrame,
        bitmapWidth: Int,
        bitmapHeight: Int,
        visible: IntRect,
        anchor: IntOffset? = null,
    ): IntRect? {
        val current = IntRect(frame.originX, frame.originY, frame.originX + bitmapWidth, frame.originY + bitmapHeight)
        if (!fits(current)) return null
        val padded = IntRect(
            visible.left - LAYER_GROWTH_PAD, visible.top - LAYER_GROWTH_PAD,
            visible.right + LAYER_GROWTH_PAD, visible.bottom + LAYER_GROWTH_PAD,
        )
        if (covers(current, padded) || padded.width <= 0 || padded.height <= 0) return null
        val at = (anchor ?: IntOffset(padded.center.x, padded.center.y)).let {
            IntOffset(it.x.coerceIn(padded.left, padded.right), it.y.coerceIn(padded.top, padded.bottom))
        }
        var wanted = padded
        while (true) {
            val target = union(current, snapOut(wanted))
            if (fits(target)) return target.takeIf { it != current }
            // Halve the window about the anchor; once it is as small as it gets, nothing more fits.
            if (wanted.width <= LAYER_GROWTH_MIN_WINDOW && wanted.height <= LAYER_GROWTH_MIN_WINDOW) return null
            wanted = IntRect(
                at.x - (at.x - wanted.left) / 2, at.y - (at.y - wanted.top) / 2,
                at.x + (wanted.right - at.x) / 2, at.y + (wanted.bottom - at.y) / 2,
            )
        }
    }

    private fun fits(r: IntRect): Boolean =
        r.width in 1..LAYER_GROWTH_MAX_SIDE && r.height in 1..LAYER_GROWTH_MAX_SIDE &&
            r.width.toLong() * r.height <= LAYER_GROWTH_MAX_PIXELS

    private fun covers(outer: IntRect, inner: IntRect): Boolean =
        outer.left <= inner.left && outer.top <= inner.top && outer.right >= inner.right && outer.bottom >= inner.bottom

    private fun union(a: IntRect, b: IntRect): IntRect =
        IntRect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))

    private fun snapOut(r: IntRect): IntRect =
        IntRect(snapDown(r.left), snapDown(r.top), snapUp(r.right), snapUp(r.bottom))

    /**
     * Preallocate a blank layer's stroke padding before its first touch. The same growth caps
     * apply, but an empty layer needs only one allocation: no existing pixels to copy.
     */
    fun initialBlankCoverage(width: Int, height: Int): IntRect? =
        coverage(LayerFrame(width, height), width, height, IntRect(0, 0, width, height))

    /** [bitmap] (in [frame]) copied into a transparent bitmap covering [target]; null on OOM. */
    fun grow(bitmap: Bitmap, frame: LayerFrame, target: IntRect): Bitmap? =
        SafeBitmap.create(target.width, target.height)?.also { grown ->
            Canvas(grown).drawBitmap(
                bitmap, (frame.originX - target.left).toFloat(), (frame.originY - target.top).toFloat(), null,
            )
        }

    private fun snapDown(v: Int): Int = Math.floorDiv(v, LAYER_GROWTH_STEP) * LAYER_GROWTH_STEP

    private fun snapUp(v: Int): Int = -Math.floorDiv(-v, LAYER_GROWTH_STEP) * LAYER_GROWTH_STEP
}

/**
 * The rectangle of a bitmap's non-transparent pixels: what a layer actually holds, as opposed to
 * how far its bitmap has grown. Cached per bitmap and its generation id, which changes whenever its
 * pixels do; null for a bitmap with nothing on it.
 */
internal object ContentBounds {
    private val cache = java.util.WeakHashMap<Bitmap, Pair<Int, IntRect?>>()

    @Synchronized
    fun of(bitmap: Bitmap): IntRect? {
        if (bitmap.isRecycled) return null
        val generation = bitmap.generationId
        val cached = cache[bitmap]?.takeIf { it.first == generation }
        return if (cached != null) {
            cached.second
        } else {
            scan(bitmap).also { cache[bitmap] = generation to it }
        }
    }

    private fun scan(bitmap: Bitmap): IntRect? {
        val w = bitmap.width
        val row = IntArray(w)
        var left = w
        var right = -1
        var top = -1
        var bottom = -1
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            val first = row.indexOfFirst { it ushr ALPHA_SHIFT != 0 }
            if (first < 0) continue
            val last = row.indexOfLast { it ushr ALPHA_SHIFT != 0 }
            if (top < 0) top = y
            bottom = y
            left = minOf(left, first)
            right = maxOf(right, last)
        }
        return if (top < 0) null else IntRect(left, top, right + 1, bottom + 1)
    }

    private const val ALPHA_SHIFT = 24
}

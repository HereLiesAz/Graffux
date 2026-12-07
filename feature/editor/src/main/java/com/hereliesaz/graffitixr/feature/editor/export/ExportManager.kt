// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/export/ExportManager.kt
@file:Suppress("LongParameterList")

package com.hereliesaz.graffitixr.feature.editor.export

import com.hereliesaz.graffitixr.common.model.frame
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.BlendMode as NativeBlendMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.LayerNode
import com.hereliesaz.graffitixr.common.model.LayerType
import com.hereliesaz.graffitixr.common.model.isContainer
import com.hereliesaz.graffitixr.common.model.PathEditing
import com.hereliesaz.graffitixr.common.model.ShapeKind
import com.hereliesaz.graffitixr.common.model.VectorShape
import com.hereliesaz.graffitixr.common.model.ExportRect
import com.hereliesaz.graffitixr.common.model.ExportRegion
import com.hereliesaz.graffitixr.common.model.ExportRegions
import com.hereliesaz.graffitixr.common.model.ExportSources
import com.hereliesaz.graffitixr.common.model.buildLayerTree
import com.hereliesaz.graffitixr.feature.editor.createColorMatrix
import com.hereliesaz.graffitixr.feature.editor.threed.DepthCompositor
import com.hereliesaz.graffitixr.feature.editor.threed.OffscreenDepthRender
import com.hereliesaz.graffitixr.feature.editor.DocumentCropRender
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Handles compositing and exporting of project layers.
 */
@Suppress("TooManyFunctions")
class ExportManager @Inject constructor() {
    /**
     * The 3D view's depth of field (spec/3d-depth-of-field.md), so an export matches the canvas. Set by
     * `EditorViewModel.setSceneDof`; the default is off, which exports exactly as before.
     */
    @Volatile
    var sceneDof: com.hereliesaz.graffitixr.common.scene.DofSettings =
        com.hereliesaz.graffitixr.common.scene.DofSettings()

    /**
     * The 3D view's render pass (spec/3d-render-pass.md), so an export matches the canvas. Set by
     * `EditorViewModel.setSceneRender`; the default is off, which exports exactly as before.
     */
    @Volatile
    var sceneRender: com.hereliesaz.graffitixr.common.scene.RenderSettings =
        com.hereliesaz.graffitixr.common.scene.RenderSettings()


    /**
     * Renders a photo adjustment layer over what is beneath it: (the composite below, the layer)
     * to the adjusted image times its mask. Set by the editor (`AdjustmentLayerRenderer.renderNow`,
     * GPU where there is one); null draws the layer's last live render instead, which is the same
     * image whenever it is current.
     */
    @Volatile var adjustmentRenderer: ((Bitmap, Layer) -> Bitmap?)? = null

    /**
     * Renders the 3D space's GPU depth pass off screen (spec/3d-space.md, "Export"); null where GLES
     * cannot start, and [SceneExport] then draws the members farthest-first instead.
     */
    @Volatile var depthRenderer: (DepthCompositor.Scene, Int, Int) -> Bitmap? = OffscreenDepthRender::render

    @Suppress("LongParameterList")
    fun compositeLayers(
        layers: List<Layer>,
        screenWidth: Int,
        screenHeight: Int,
        backgroundBitmap: Bitmap? = null,
        backgroundColor: Int = android.graphics.Color.TRANSPARENT,
        // False draws adjustment layers from their live renders rather than rendering them anew:
        // what the live renderer itself wants when compositing the layers under one.
        renderAdjustments: Boolean = true,
        // The 3D camera: layers placed in 3D (or any, under a moved camera) render as seen from it.
        // Null, or a flat document, is the 2D composite exactly as before.
        camera: com.hereliesaz.graffitixr.common.scene.SceneCamera? = null,
        // The part of the world to render, its pixel (0, 0) at the region's top-left, so content outside the
        // display-sized world is kept (the workspace is infinite). Null renders the world itself, as before.
        origin: RasterRegion? = null,
    ): Bitmap {
        val bitmapW = origin?.width ?: screenWidth
        val bitmapH = origin?.height ?: screenHeight
        val result = Bitmap.createBitmap(bitmapW, bitmapH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        if (backgroundColor != android.graphics.Color.TRANSPARENT) {
            canvas.drawColor(backgroundColor)
        }
        origin?.let { canvas.translate(-it.left.toFloat(), -it.top.toFloat()) }

        backgroundBitmap?.let { bg ->
            val bgAspect = bg.width.toFloat() / bg.height.toFloat()
            val screenAspect = screenWidth.toFloat() / screenHeight.toFloat()

            var renderWidth = screenWidth.toFloat()
            var renderHeight = screenHeight.toFloat()

            if (bgAspect > screenAspect) {
                renderWidth = renderHeight * bgAspect
            } else {
                renderHeight = renderWidth / bgAspect
            }

            val matrix = Matrix()
            matrix.postScale(renderWidth / bg.width, renderHeight / bg.height)
            matrix.postTranslate((screenWidth - renderWidth) / 2f, (screenHeight - renderHeight) / 2f)

            canvas.drawBitmap(bg, matrix, null)
        }

        // buildLayerTree so a LayerType.GROUP composites as one unit (its own opacity/blend applied
        // to the whole child stack, matching the live Compose LayerStackNode) rather than each child
        // painting individually at full strength straight onto the export — the flat forEach this
        // replaced didn't know groups existed at all.
        // 3D model and 3D strokes layers have no pixels of their own: only the scene renderer draws
        // them, so a caller without a camera still gets them, from the default camera.
        val sceneCamera = camera ?: com.hereliesaz.graffitixr.common.scene.SceneCamera()
            .takeIf { layers.any { it.model != null || it.spatial != null } }
        if (sceneCamera != null && SceneExport.needed(layers, sceneCamera)) {
            val target = result.takeIf { renderAdjustments }
            SceneExport(this).draw(canvas, layers, screenWidth, screenHeight, sceneCamera, target)
        } else {
            drawNodes(canvas, buildLayerTree(layers), screenWidth, screenHeight, result.takeIf { renderAdjustments })
        }
        return result
    }

    /** An adjustment layer drawn from what [target] holds so far; false when it drew nothing. */
    internal fun drawAdjustment(canvas: Canvas, layer: Layer, target: Bitmap): Boolean {
        val adjusted = adjustmentRenderer?.invoke(target, layer) ?: return false
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
            blendMode = layer.blendMode.toNativeBlendMode()
        }
        drawInDevicePixels(canvas, adjusted, target, paint)
        adjusted.recycle()
        return true
    }

    /** The layer's colour adjustment, opacity and blend (clip-to-below wins), as drawNode applies them. */
    internal fun layerPaint(layer: Layer, opacity: Float = layer.opacity): Paint {
        val cm = createColorMatrix(
            saturation = layer.saturation,
            contrast = layer.contrast,
            brightness = layer.brightness,
            colorBalanceR = layer.colorBalanceR,
            colorBalanceG = layer.colorBalanceG,
            colorBalanceB = layer.colorBalanceB,
            isInverted = layer.isInverted,
        )
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (opacity * 255).toInt().coerceIn(0, 255)
            colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(cm.values))
            xfermode = if (layer.clipToLayerBelow) PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) else null
            if (!layer.clipToLayerBelow) blendMode = layer.blendMode.toNativeBlendMode()
        }
    }

    /** A group's opacity and blend. */
    internal fun groupPaint(layer: Layer): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
        blendMode = layer.blendMode.toNativeBlendMode()
    }

    internal fun frameBox(canvas: Canvas, layer: Layer, w: Int, h: Int) = drawFrameBox(canvas, layer, w, h)

    /**
     * [nodes] (one parent's children, or a run of them) composited into a [w] x [h] canvas exactly
     * as [compositeLayers] composites them: over [backgroundColor] and, for a frame's children,
     * inside [container]'s box. What the vector export embeds where vectors can't express a layer.
     *
     * The layers are laid out in the [w] x [h] canvas, but only [region] of it is rendered — the
     * bitmap is [region]-sized, its pixel (0, 0) at the region's top-left — so content outside the
     * canvas (a frame bigger than it) is kept rather than cut off. Null renders the canvas itself.
     */
    @Suppress("LongParameterList")
    fun compositeNodes(
        nodes: List<LayerNode>,
        w: Int,
        h: Int,
        backgroundColor: Int = android.graphics.Color.TRANSPARENT,
        container: Layer? = null,
        region: RasterRegion? = null,
    ): Bitmap {
        val result = Bitmap.createBitmap(region?.width ?: w, region?.height ?: h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        if (backgroundColor != android.graphics.Color.TRANSPARENT) canvas.drawColor(backgroundColor)
        region?.let { canvas.translate(-it.left.toFloat(), -it.top.toFloat()) }
        container?.let { drawFrameBox(canvas, it, w, h) }
        drawNodes(canvas, nodes, w, h, result)
        return result
    }

    internal fun drawNodes(canvas: Canvas, nodes: List<LayerNode>, w: Int, h: Int, target: Bitmap?) {
        for (node in nodes) drawNode(canvas, node, w, h, target)
    }

    @Suppress("ReturnCount")
    private fun drawNode(canvas: Canvas, node: LayerNode, w: Int, h: Int, target: Bitmap?) {
        val layer = node.layer
        if (!layer.isVisible) return
        if (layer.adjustment != null && target != null) {
            // Rendered from what this canvas holds so far: the layers beneath it in its parent.
            val adjusted = adjustmentRenderer?.invoke(target, layer)
            if (adjusted != null) {
                val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
                    blendMode = layer.blendMode.toNativeBlendMode()
                }
                drawInDevicePixels(canvas, adjusted, target, paint)
                adjusted.recycle()
                return
            }
        }
        if (layer.isContainer) {
            val groupBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val groupCanvas = Canvas(groupBmp)
            // A frame's own box: its fill behind the children, and its clip around them, centred
            // on the canvas centre exactly as LayerStackNode draws it.
            drawFrameBox(groupCanvas, layer, w, h)
            drawNodes(groupCanvas, node.children, w, h, groupBmp.takeIf { target != null })
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
                blendMode = layer.blendMode.toNativeBlendMode()
            }
            // A GROUP is a full-canvas container in LayerStackNode. Its children are rendered into
            // that container first, then the group's own translation/scale/Z rotation is applied
            // around the canvas centre. Mirror that order here so buffered animation previews and
            // exports do not make transformed group frames jump back to the origin.
            val groupMatrix = Matrix().apply {
                postTranslate(-w / 2f, -h / 2f)
                postScale(layer.scale, layer.scale)
                postRotate(layer.rotationZ)
                postTranslate(w / 2f + layer.offset.x, h / 2f + layer.offset.y)
            }
            canvas.drawBitmap(groupBmp, groupMatrix, paint)
            groupBmp.recycle()
            return
        }
        if (layer.shapes.isNotEmpty()) {
            drawVectorLayer(canvas, layer, w, h, clipToBelow = layer.clipToLayerBelow)
            return
        }
        val b = layer.bitmap ?: return
        val cm = createColorMatrix(
            saturation = layer.saturation,
            contrast = layer.contrast,
            brightness = layer.brightness,
            colorBalanceR = layer.colorBalanceR,
            colorBalanceG = layer.colorBalanceG,
            colorBalanceB = layer.colorBalanceB,
            isInverted = layer.isInverted
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
            colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(cm.values))
            // Clip-to-below masks against whatever's already painted beneath it in this same canvas
            // — Procreate's Clipping Mask. This takes priority over the layer's own blend mode rather
            // than combining both, since doing both correctly needs its own two-pass offscreen
            // composite; a clipped layer with a custom blend is the rare case, and clip-wins is the
            // honest v1 rather than silently dropping the clip instead.
            //
            // SRC_ATOP, NOT SRC_IN. SRC_IN keeps the destination only where the source covers it, so
            // it wiped the layer below everywhere the clipped layer was transparent — the inverse of
            // a clipping mask, which shows the upper layer only inside the lower one's alpha and
            // leaves the lower one untouched everywhere else.
            xfermode = if (layer.clipToLayerBelow) PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) else null
            if (!layer.clipToLayerBelow) blendMode = layer.blendMode.toNativeBlendMode()
        }
        val matrix = getLayerScreenMatrix(layer, w, h)
        canvas.drawBitmap(b, matrix, paint)
    }

    /**
     * Composites the [layers] and returns just the **artboard** at the document's exact pixel size
     * ([docW]×[docH]) — what "Export" should produce, rather than the whole screen. Layers are
     * composited in their [canvasW]×[canvasH] world space (where their offsets/scales live), then the
     * centred artboard rect is cropped out and scaled to the document dimensions. Camera-independent
     * (pan/zoom/rotation are view-only and never enter the composite).
     */
    @Suppress("LongParameterList", "ReturnCount")
    fun compositeToDocument(
        layers: List<Layer>,
        canvasW: Int,
        canvasH: Int,
        docW: Int,
        docH: Int,
        backgroundBitmap: Bitmap? = null,
        backgroundColor: Int = android.graphics.Color.TRANSPARENT,
        // The Crop tab's crop and geometry; null or identity exports the artboard as it is.
        crop: com.hereliesaz.graffitixr.common.photo.DocumentCrop? = null,
        // The 3D camera (see compositeLayers); null renders flat.
        camera: com.hereliesaz.graffitixr.common.scene.SceneCamera? = null,
        // The export region (see ExportRegion). Null, or the fitted rectangle of an explicit size, is the
        // centred artboard exactly as before; any other region is cut out of the world wherever it lies.
        region: ExportRect? = null,
    ): Bitmap {
        if (region != null && !region.fitsWorld) {
            return compositeRegion(layers, canvasW, canvasH, region, backgroundColor, crop, camera)
        }
        val full = compositeLayers(layers, canvasW, canvasH, backgroundBitmap, backgroundColor, camera = camera)
        val cropToApply = crop?.takeIf { !it.isIdentity && docW > 0 && docH > 0 }
        if (cropToApply != null) {
            val art = artboard(region, canvasW, canvasH, docW, docH)
            val out = DocumentCropRender.render(full, cropToApply, art, docW, docH)
            full.recycle()
            return out
        }
        if (docW <= 0 || docH <= 0) return full
        val rect = region ?: explicitRect(canvasW, canvasH, docW, docH)
        val left = rect.left.roundToInt().coerceIn(0, (full.width - 1).coerceAtLeast(0))
        val top = rect.top.roundToInt().coerceIn(0, (full.height - 1).coerceAtLeast(0))
        val cw = rect.width.roundToInt().coerceIn(1, full.width - left)
        val ch = rect.height.roundToInt().coerceIn(1, full.height - top)
        val cropped = Bitmap.createBitmap(full, left, top, cw, ch)
        // createBitmap(source, ...) can return `source` itself when the requested subset covers it
        // exactly, so only recycle `full` when a distinct bitmap was actually allocated for the crop
        // — otherwise this would recycle the very bitmap we're about to return/use. Every
        // export/print call previously leaked this full-canvas-resolution intermediate.
        if (cropped !== full) full.recycle()
        return if (cropped.width == docW && cropped.height == docH) {
            cropped
        } else {
            val scaled = Bitmap.createScaledBitmap(cropped, docW, docH, true)
            if (scaled !== cropped) cropped.recycle()
            scaled
        }
    }

    /** The resolved rectangle of a [docW] x [docH] document centred and fitted in a [canvasW] x [canvasH] world. */
    private fun explicitRect(canvasW: Int, canvasH: Int, docW: Int, docH: Int): ExportRect =
        ExportRegions.resolve(ExportRegion.Explicit(docW, docH), ExportSources(canvasW, canvasH))

    /** The rectangle the crop's fractions are of: [region], or the centred artboard of a [docW] x [docH] document. */
    private fun artboard(
        region: ExportRect?,
        canvasW: Int,
        canvasH: Int,
        docW: Int,
        docH: Int,
    ): android.graphics.RectF {
        val r = region ?: explicitRect(canvasW, canvasH, docW, docH)
        return android.graphics.RectF(r.left, r.top, r.left + r.width, r.top + r.height)
    }

    /** [region] rendered at its own place in the world, then scaled to its output size (or cropped by [crop]). */
    private fun compositeRegion(
        layers: List<Layer>,
        worldW: Int,
        worldH: Int,
        region: ExportRect,
        backgroundColor: Int,
        crop: com.hereliesaz.graffitixr.common.photo.DocumentCrop?,
        camera: com.hereliesaz.graffitixr.common.scene.SceneCamera?,
    ): Bitmap {
        val raster = RasterRegion.covering(
            region.left, region.top, region.left + region.width, region.top + region.height,
        )
        val full = compositeLayers(
            layers, worldW, worldH, backgroundColor = backgroundColor, camera = camera, origin = raster,
        )
        val cropToApply = crop?.takeIf { !it.isIdentity }
        val out = if (cropToApply != null) {
            // The crop's fractions are of the region's own rectangle inside the raster (which is padded
            // out to whole pixels), and the output is at the region's resolution - the same size the
            // uncropped branch below scales to - not the raster's.
            val r = ExportSizing.regionInRaster(region, raster.left, raster.top)
            DocumentCropRender.render(
                full, cropToApply, android.graphics.RectF(r[0], r[1], r[2], r[3]),
                region.outWidth, region.outHeight,
            )
        } else if (full.width != region.outWidth || full.height != region.outHeight) {
            Bitmap.createScaledBitmap(full, region.outWidth, region.outHeight, true)
        } else {
            full
        }
        if (out !== full) full.recycle()
        return out
    }

    /**
     * Composites [linkedLayers] into the local coordinate space of the [anchor] layer.
     * The resulting bitmap is capped to a maximum dimension of [maxDim] to prevent OOM — pass
     * `null` for pixel-exact output at the anchor's own native resolution, needed by callers (like
     * [compositeOtherLayersForSampling]) that must line up 1:1 with the anchor's own pixel array
     * rather than a UI-facing downscaled preview.
     */
    fun compositeToLayerSpace(
        anchor: Layer,
        linkedLayers: List<Layer>,
        screenWidth: Int,
        screenHeight: Int,
        maxDim: Int? = 2048,
    ): Bitmap {
        val anchorBitmap = anchor.bitmap ?: return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

        val (targetWidth, targetHeight) = ExportSizing.capped(anchorBitmap.width, anchorBitmap.height, maxDim)

        val result = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        val anchorMatrix = getLayerScreenMatrix(anchor, screenWidth, screenHeight)
        val anchorMatrixInv = Matrix()
        if (!anchorMatrix.invert(anchorMatrixInv)) {
            return result
        }

        // Scale factor from original anchor pixels to capped target pixels
        val canvasScale = targetWidth.toFloat() / anchorBitmap.width.toFloat()

        linkedLayers.filter { it.isVisible }.forEach { layer ->
            layer.bitmap?.let { b ->
                val cm = createColorMatrix(
                    saturation = layer.saturation,
                    contrast = layer.contrast,
                    brightness = layer.brightness,
                    colorBalanceR = layer.colorBalanceR,
                    colorBalanceG = layer.colorBalanceG,
                    colorBalanceB = layer.colorBalanceB,
                    isInverted = layer.isInverted
                )
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
                    blendMode = layer.blendMode.toNativeBlendMode()
                    colorFilter = android.graphics.ColorMatrixColorFilter(
                        android.graphics.ColorMatrix(cm.values)
                    )
                }

                val layerMatrix = getLayerScreenMatrix(layer, screenWidth, screenHeight)
                // layer pixels → screen → anchor-local, in that order. `postConcat(n)` makes the
                // receiver `n × this`, i.e. n is applied AFTER — so the receiver has to be the
                // layer's own matrix and the argument the anchor's inverse. It was written the other
                // way round, which composed `layerMatrix × anchorInv`: the anchor's inverse applied
                // first, to coordinates that were still in the layer's own pixel space. Every linked
                // layer landed somewhere unrelated to the anchor it was supposed to be composited
                // into, off by the anchor's whole scale/rotation/offset.
                val relativeMatrix = Matrix(layerMatrix)
                relativeMatrix.postConcat(anchorMatrixInv)

                // Adjust for capped canvas size
                relativeMatrix.postScale(canvasScale, canvasScale)

                canvas.drawBitmap(b, relativeMatrix, paint)
            }
        }
        return result
    }

    /**
     * Composites [otherLayers] into the pixel space of a layer with [anchorBitmap]'s own
     * dimensions and [anchorScale]/[anchorOffset]/[anchorRotationZ] transform — item 11's "Sample
     * Merged" primitive. This is [compositeToLayerSpace] at native resolution (`maxDim = null`),
     * via a throwaway [Layer] built from the anchor's transform snapshot rather than a full mutable
     * layer, since callers (Color Smudge replay) only have that snapshot, not the live layer object.
     * The result is always exactly `anchorBitmap.width × anchorBitmap.height`, matching what
     * the GPU smudge's Sample Merged source requires pixel-for-pixel.
     */
    fun compositeOtherLayersForSampling(
        anchorBitmap: Bitmap,
        anchorScale: Float,
        anchorOffset: Offset,
        anchorRotationZ: Float,
        otherLayers: List<Layer>,
        screenWidth: Int,
        screenHeight: Int,
    ): Bitmap {
        val anchor = Layer(
            id = "__sample_merged_anchor__",
            name = "",
            bitmap = anchorBitmap,
            scale = anchorScale,
            offset = anchorOffset,
            rotationZ = anchorRotationZ,
        )
        return compositeToLayerSpace(anchor, otherLayers, screenWidth, screenHeight, maxDim = null)
    }

    /**
     * Draws a vector [layer]'s shapes into [canvas], mirroring the on-screen render: shapes are drawn
     * centered in the (screenWidth × screenHeight) surface, transformed by the layer's
     * scale / rotationZ / offset. Opacity, blend mode, and the colour adjustments (brightness /
     * contrast / saturation / colour balance / invert) are applied through the save-layer paint, so
     * a vector layer exports with exactly the parity a raster layer gets — a pen layer set to
     * Multiply no longer flattens back to SrcOver.
     */
    private fun drawVectorLayer(canvas: Canvas, layer: Layer, screenWidth: Int, screenHeight: Int, clipToBelow: Boolean = false) {
        val cx = screenWidth / 2f
        val cy = screenHeight / 2f
        val matrix = Matrix().apply {
            postScale(layer.scale, layer.scale, cx, cy)
            postRotate(layer.rotationZ, cx, cy)
            postTranslate(layer.offset.x, layer.offset.y)
        }
        val cm = createColorMatrix(
            saturation = layer.saturation,
            contrast = layer.contrast,
            brightness = layer.brightness,
            colorBalanceR = layer.colorBalanceR,
            colorBalanceG = layer.colorBalanceG,
            colorBalanceB = layer.colorBalanceB,
            isInverted = layer.isInverted
        )
        val layerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
            colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(cm.values))
            // See drawNode's identical raster-layer comment: clip wins over a custom blend mode, and
            // SRC_ATOP is what a clipping mask actually is.
            xfermode = if (clipToBelow) PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) else null
            if (!clipToBelow) blendMode = layer.blendMode.toNativeBlendMode()
        }
        val saveCount = canvas.saveLayer(null, layerPaint)
        canvas.concat(matrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        layer.shapes.forEach { drawShape(canvas, it, cx, cy, paint) }
        canvas.restoreToCount(saveCount)
    }

    private fun drawShape(canvas: Canvas, shape: VectorShape, cx: Float, cy: Float, paint: Paint) {
        val w = shape.width
        val h = shape.height
        val rect = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        when (shape.kind) {
            ShapeKind.RECTANGLE -> {
                if (shape.hasFill) {
                    paint.style = Paint.Style.FILL; paint.color = shape.fillArgb.toInt()
                    canvas.drawRoundRect(rect, shape.cornerRadius, shape.cornerRadius, paint)
                }
                if (shape.hasStroke) {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = shape.strokeWidth; paint.color = shape.strokeArgb.toInt()
                    canvas.drawRoundRect(rect, shape.cornerRadius, shape.cornerRadius, paint)
                }
            }
            ShapeKind.ELLIPSE -> {
                if (shape.hasFill) {
                    paint.style = Paint.Style.FILL; paint.color = shape.fillArgb.toInt()
                    canvas.drawOval(rect, paint)
                }
                if (shape.hasStroke) {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = shape.strokeWidth; paint.color = shape.strokeArgb.toInt()
                    canvas.drawOval(rect, paint)
                }
            }
            ShapeKind.LINE -> {
                if (shape.hasStroke) {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = shape.strokeWidth; paint.color = shape.strokeArgb.toInt()
                    canvas.drawLine(cx - w / 2f, cy, cx + w / 2f, cy, paint)
                }
            }
            ShapeKind.POLYGON -> {
                val n = shape.sides.coerceAtLeast(3)
                val rx = w / 2f
                val ry = h / 2f
                val path = android.graphics.Path().apply {
                    for (i in 0 until n) {
                        val a = -Math.PI / 2 + i * 2 * Math.PI / n
                        val px = cx + rx * Math.cos(a).toFloat()
                        val py = cy + ry * Math.sin(a).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                if (shape.hasFill) {
                    paint.style = Paint.Style.FILL; paint.color = shape.fillArgb.toInt()
                    canvas.drawPath(path, paint)
                }
                if (shape.hasStroke) {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = shape.strokeWidth; paint.color = shape.strokeArgb.toInt()
                    canvas.drawPath(path, paint)
                }
            }
            ShapeKind.PATH -> {
                val pts = shape.points
                if (pts.size >= 4) {
                    // Curves through each node's bezier handles where present, straight segments
                    // where not — the same figure EditorScreen's pathFigure draws on the canvas.
                    val path = android.graphics.Path().apply {
                        if (shape.hasCurves) {
                            val nodes = PathEditing.nodes(shape)
                            moveTo(cx + nodes[0].x, cy + nodes[0].y)
                            for (s in 0 until PathEditing.segmentCount(nodes.size, shape.closed)) {
                                val a = nodes[s]
                                val b = nodes[(s + 1) % nodes.size]
                                if (a.isCorner && b.isCorner) {
                                    lineTo(cx + b.x, cy + b.y)
                                } else {
                                    cubicTo(
                                        cx + a.x + a.outDx, cy + a.y + a.outDy,
                                        cx + b.x + b.inDx, cy + b.y + b.inDy,
                                        cx + b.x, cy + b.y,
                                    )
                                }
                            }
                        } else {
                            moveTo(cx + pts[0], cy + pts[1])
                            var i = 2
                            while (i + 1 < pts.size) { lineTo(cx + pts[i], cy + pts[i + 1]); i += 2 }
                        }
                        if (shape.closed) close()
                    }
                    if (shape.hasFill) {
                        paint.style = Paint.Style.FILL; paint.color = shape.fillArgb.toInt()
                        canvas.drawPath(path, paint)
                    }
                    if (shape.hasStroke) {
                        paint.style = Paint.Style.STROKE; paint.strokeWidth = shape.strokeWidth; paint.color = shape.strokeArgb.toInt()
                        canvas.drawPath(path, paint)
                    }
                }
            }
        }
    }

    private fun getLayerScreenMatrix(layer: Layer, screenWidth: Int, screenHeight: Int): Matrix {
        val b = layer.bitmap ?: return Matrix()
        val matrix = Matrix()
        // The layer's frame fits the screen; the bitmap sits at its origin in the frame (LayerFrame).
        val f = layer.frame(b.width, b.height)
        matrix.postTranslate(f.originX.toFloat(), f.originY.toFloat())

        // Calculate ContentScale.Fit logic so the exported image matches the UI layout bounds
        val imageAspect = f.width.toFloat() / f.height.toFloat()
        val screenAspect = screenWidth.toFloat() / screenHeight.toFloat()

        var renderWidth = screenWidth.toFloat()
        var renderHeight = screenHeight.toFloat()

        if (imageAspect > screenAspect) {
            renderHeight = renderWidth / imageAspect
        } else {
            renderWidth = renderHeight * imageAspect
        }

        // 1. Initial Scale to screen constraints
        matrix.postScale(renderWidth / f.width, renderHeight / f.height)

        // 2. Center Pivot
        matrix.postTranslate(-renderWidth / 2f, -renderHeight / 2f)

        // 3. User Transforms (Scale, Rotate, Offset)
        matrix.postScale(layer.scale, layer.scale)
        // Z only, deliberately — a KNOWN divergence from the screen. The canvas draws a layer placed
        // in 3D (depth, X/Y tilt) and everything under a moved camera through the scene projection
        // (spec/3d-space.md); this flat image export still renders every layer flat. The 3D scene
        // goes out as glTF (File > Export 3D scene) instead.
        matrix.postRotate(layer.rotationZ)

        // 4. Move to center of screen + apply pan
        matrix.postTranslate(screenWidth / 2f + layer.offset.x, screenHeight / 2f + layer.offset.y)

        return matrix
    }

    private fun BlendMode.toNativeBlendMode(): NativeBlendMode {
        return when (this) {
            BlendMode.Clear -> NativeBlendMode.CLEAR
            BlendMode.Src -> NativeBlendMode.SRC
            BlendMode.Dst -> NativeBlendMode.DST
            BlendMode.SrcOver -> NativeBlendMode.SRC_OVER
            BlendMode.DstOver -> NativeBlendMode.DST_OVER
            BlendMode.SrcIn -> NativeBlendMode.SRC_IN
            BlendMode.DstIn -> NativeBlendMode.DST_IN
            BlendMode.SrcOut -> NativeBlendMode.SRC_OUT
            BlendMode.DstOut -> NativeBlendMode.DST_OUT
            BlendMode.SrcAtop -> NativeBlendMode.SRC_ATOP
            BlendMode.DstAtop -> NativeBlendMode.DST_ATOP
            BlendMode.Xor -> NativeBlendMode.XOR
            BlendMode.Plus -> NativeBlendMode.PLUS
            BlendMode.Modulate -> NativeBlendMode.MODULATE
            BlendMode.Screen -> NativeBlendMode.SCREEN
            BlendMode.Overlay -> NativeBlendMode.OVERLAY
            BlendMode.Darken -> NativeBlendMode.DARKEN
            BlendMode.Lighten -> NativeBlendMode.LIGHTEN
            BlendMode.ColorDodge -> NativeBlendMode.COLOR_DODGE
            BlendMode.ColorBurn -> NativeBlendMode.COLOR_BURN
            BlendMode.Hardlight -> NativeBlendMode.HARD_LIGHT
            BlendMode.Softlight -> NativeBlendMode.SOFT_LIGHT
            BlendMode.Difference -> NativeBlendMode.DIFFERENCE
            BlendMode.Exclusion -> NativeBlendMode.EXCLUSION
            BlendMode.Multiply -> NativeBlendMode.MULTIPLY
            BlendMode.Hue -> NativeBlendMode.HUE
            BlendMode.Saturation -> NativeBlendMode.SATURATION
            BlendMode.Color -> NativeBlendMode.COLOR
            BlendMode.Luminosity -> NativeBlendMode.LUMINOSITY
            else -> NativeBlendMode.SRC_OVER
        }
    }
}

/** A frame's fill, then (when it clips) its box as [canvas]'s clip for the children after it. */
/**
 * Draws [image], which is in [target]'s pixels ([target] being [canvas]'s own bitmap), pixel for
 * pixel onto it, whatever translation [canvas] carries (a region render's).
 */
private fun drawInDevicePixels(canvas: Canvas, image: Bitmap, target: Bitmap, paint: Paint) {
    canvas.save()
    canvas.setMatrix(Matrix())
    canvas.drawBitmap(image, null, android.graphics.Rect(0, 0, target.width, target.height), paint)
    canvas.restore()
}

private fun drawFrameBox(canvas: Canvas, layer: Layer, w: Int, h: Int) {
    if (layer.type != LayerType.FRAME || layer.layoutWidth <= 0f || layer.layoutHeight <= 0f) return
    val box = android.graphics.RectF(
        w / 2f - layer.layoutWidth / 2f, h / 2f - layer.layoutHeight / 2f,
        w / 2f + layer.layoutWidth / 2f, h / 2f + layer.layoutHeight / 2f,
    )
    val r = layer.frameRadius.coerceAtLeast(0f)
    if (layer.clipsContent) {
        val path = android.graphics.Path().apply { addRoundRect(box, r, r, android.graphics.Path.Direction.CW) }
        canvas.clipPath(path)
    }
    layer.frameFillArgb?.let { argb ->
        canvas.drawRoundRect(box, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb.toInt() })
    }
}


@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.feature.editor.export

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.hereliesaz.graffitixr.common.model.ExportRect
import com.hereliesaz.graffitixr.common.model.ExportRegion
import com.hereliesaz.graffitixr.common.model.ExportRegions
import com.hereliesaz.graffitixr.common.model.ExportSources
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.Selection
import com.hereliesaz.graffitixr.common.model.isFrame
import com.hereliesaz.graffitixr.common.photo.DocumentCrop
import com.hereliesaz.graffitixr.feature.editor.CanvasHitTest

/** The world-space rectangles an [ExportRegion] can name, read off the layers and the selection. */
internal fun exportSources(layers: List<Layer>, selection: Selection?, worldW: Int, worldH: Int): ExportSources {
    val w = worldW.toFloat()
    val h = worldH.toFloat()
    fun boxOf(layer: Layer): Rect? = CanvasHitTest.layerScreenCorners(layer, w, h)?.let(::boundsOf)
    val content = layers
        .filter { it.isVisible && it.bitmap != null }
        .mapNotNull(::boxOf)
        .reduceOrNull { a, b -> a.expandedTo(b) }
    val frames = layers.filter { it.isFrame }.associateBy { it.id }
    return ExportSources(
        worldWidth = worldW,
        worldHeight = worldH,
        frame = { id -> frames[id]?.let(::boxOf) },
        selection = selection?.takeIf { it.isUsable }?.let { boundsOf(it.additivePoints()) },
        content = content,
    )
}

private fun Selection.additivePoints(): List<Offset> = rings.filter { it.additive }.flatMap { it.path }

private fun boundsOf(points: List<Offset>): Rect? {
    val xs = points.map { it.x }
    val ys = points.map { it.y }
    return if (points.isEmpty()) null else Rect(xs.min(), ys.min(), xs.max(), ys.max())
}

private fun Rect.expandedTo(o: Rect) =
    Rect(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))

/**
 * The rectangle an export of [region] keeps, as `[left, top, width, height]` in world pixels: the resolved
 * region, or, with a non-identity [crop], the crop's fractions of it.
 */
internal fun exportRegionRect(region: ExportRegion, sources: ExportSources, crop: DocumentCrop?): FloatArray {
    val art = ExportRegions.resolve(region, sources).toArray()
    val c = crop?.takeIf { !it.isIdentity } ?: return art
    return cropped(art, c)
}

internal fun resolveExport(region: ExportRegion, sources: ExportSources): ExportRect =
    ExportRegions.resolve(region, sources)

private fun cropped(art: FloatArray, c: DocumentCrop): FloatArray = floatArrayOf(
    art[0] + c.left * art[2], art[1] + c.top * art[3], (c.right - c.left) * art[2], (c.bottom - c.top) * art[3],
)

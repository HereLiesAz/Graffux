package com.hereliesaz.graffitixr.common.model

import androidx.compose.ui.geometry.Rect
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The only place a bounded size matters (spec/infinite-workspace.md). The workspace has no edge; a
 * rectangle exists only to say which part of it an export renders. It is one of:
 *
 * - [Frame]: the box of one design frame layer;
 * - [SelectionBounds]: the bounding box of the active selection;
 * - [ContentBounds]: everything painted, the default of a project nobody sized;
 * - [Explicit]: a size the user asked for (a social preset, print), centred in the world and fitted to it.
 *
 * Resolution is pure and lives in [ExportRegions] so it can be tested without Android.
 */
@Serializable
sealed interface ExportRegion {
    /** The box of the frame layer [layerId]. */
    @Serializable
    @SerialName("frame")
    data class Frame(val layerId: String) : ExportRegion

    /** The bounding box of the selection that is active when the export runs. */
    @Serializable
    @SerialName("selection")
    data object SelectionBounds : ExportRegion

    /** The bounding box of every layer with pixels. */
    @Serializable
    @SerialName("content")
    data object ContentBounds : ExportRegion

    /** A user-defined [width] x [height] document, in pixels. */
    @Serializable
    @SerialName("size")
    data class Explicit(val width: Int, val height: Int) : ExportRegion

    companion object {
        /** The region of a project nobody sized. */
        val DEFAULT: ExportRegion = ContentBounds

        /** The longest edge an export writes, and the largest user-defined size. */
        const val MAX_EDGE = 8192

        /** The edge reported by legacy `documentWidth`/`documentHeight` readers when there is no user size. */
        const val LEGACY_EDGE = 1080

        /** An [Explicit] region with both sides clamped to `1..MAX_EDGE`. */
        fun explicit(width: Int, height: Int): Explicit =
            Explicit(width.coerceIn(1, MAX_EDGE), height.coerceIn(1, MAX_EDGE))
    }
}

/** The user-defined width this region carries, or [ExportRegion.LEGACY_EDGE] for a region with no size of its own. */
val ExportRegion.legacyWidth: Int get() = (this as? ExportRegion.Explicit)?.width ?: ExportRegion.LEGACY_EDGE

/** The user-defined height this region carries, or [ExportRegion.LEGACY_EDGE] for a region with no size of its own. */
val ExportRegion.legacyHeight: Int get() = (this as? ExportRegion.Explicit)?.height ?: ExportRegion.LEGACY_EDGE

/**
 * An export resolved to the world: the [left], [top], [width] and [height] it reads, in world pixels, and the
 * [outWidth] x [outHeight] pixels it writes. [fitsWorld] is true for the centred, aspect-fitted rectangle of an
 * [ExportRegion.Explicit] (which is how every document was exported before regions), whose render path is
 * unchanged; any other region may reach outside the display-sized world and renders with a translation.
 */
data class ExportRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val outWidth: Int,
    val outHeight: Int,
    val fitsWorld: Boolean,
) {
    /** `[left, top, width, height]`, the array shape `artboardRect` returns. */
    fun toArray(): FloatArray = floatArrayOf(left, top, width, height)
}

/** What an [ExportRegion] is resolved against: the world and the rectangles the other regions name. */
class ExportSources(
    val worldWidth: Int,
    val worldHeight: Int,
    /** The world-space box of the frame layer with this id, or null when there is no such layer. */
    val frame: (String) -> Rect? = { null },
    val selection: Rect? = null,
    val content: Rect? = null,
)

/** Turns an [ExportRegion] into the rectangle an export reads. */
object ExportRegions {
    private const val HALF = 2f

    /**
     * The centred aspect-fit of a [docW] x [docH] document inside a [worldW] x [worldH] world as
     * `[left, top, width, height]`. Degenerate inputs fall back to the whole world.
     */
    fun fitCentred(worldW: Int, worldH: Int, docW: Int, docH: Int): FloatArray {
        if (worldW <= 0 || worldH <= 0 || docW <= 0 || docH <= 0) {
            return floatArrayOf(0f, 0f, worldW.toFloat(), worldH.toFloat())
        }
        val worldAspect = worldW.toFloat() / worldH.toFloat()
        val docAspect = docW.toFloat() / docH.toFloat()
        val w: Float
        val h: Float
        if (docAspect > worldAspect) {
            w = worldW.toFloat()
            h = w / docAspect
        } else {
            h = worldH.toFloat()
            w = h * docAspect
        }
        return floatArrayOf((worldW - w) / HALF, (worldH - h) / HALF, w, h)
    }

    /**
     * [region] against [sources]. A frame that is gone, an empty selection and a project with nothing
     * painted fall back in that order to content bounds and then to the world itself, so an export never
     * has nothing to render.
     */
    fun resolve(region: ExportRegion, sources: ExportSources): ExportRect = when (region) {
        is ExportRegion.Explicit -> explicit(region, sources)
        is ExportRegion.Frame -> boxed(sources.frame(region.layerId) ?: sources.content, sources)
        ExportRegion.SelectionBounds -> boxed(sources.selection ?: sources.content, sources)
        ExportRegion.ContentBounds -> boxed(sources.content, sources)
    }

    private fun explicit(region: ExportRegion.Explicit, sources: ExportSources): ExportRect {
        val art = fitCentred(sources.worldWidth, sources.worldHeight, region.width, region.height)
        return ExportRect(art[0], art[1], art[2], art[3], region.width, region.height, fitsWorld = true)
    }

    private fun boxed(box: Rect?, sources: ExportSources): ExportRect {
        val usable = box?.takeIf { it.width > 0f && it.height > 0f && it.width.isFinite() && it.height.isFinite() }
        val r = usable ?: Rect(0f, 0f, sources.worldWidth.toFloat(), sources.worldHeight.toFloat())
        val scale = min(1f, ExportRegion.MAX_EDGE / max(r.width, r.height))
        val outW = (r.width * scale).roundToInt().coerceAtLeast(1)
        val outH = (r.height * scale).roundToInt().coerceAtLeast(1)
        return ExportRect(r.left, r.top, r.width, r.height, outW, outH, fitsWorld = false)
    }
}

package com.hereliesaz.graffitixr.common.model

import androidx.compose.ui.geometry.Rect
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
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
@Serializable(with = ExportRegionSerializer::class)
sealed interface ExportRegion {
    /** The box of the frame layer [layerId]. */
    data class Frame(val layerId: String) : ExportRegion

    /** The bounding box of the selection that is active when the export runs. */
    data object SelectionBounds : ExportRegion

    /** The bounding box of every layer with pixels. */
    data object ContentBounds : ExportRegion

    /** A user-defined [width] x [height] document, in pixels. */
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
    /** `[left, top, width, height]`, the array shape [ExportRegions.fitCentred] returns. */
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
    fun fitCentred(worldW: Int, worldH: Int, docW: Int, docH: Int): FloatArray =
        fitRect(worldW, worldH, docW, docH).let { floatArrayOf(it.left, it.top, it.width, it.height) }

    private fun fitRect(worldW: Int, worldH: Int, docW: Int, docH: Int): Rect {
        if (minOf(worldW, worldH, docW, docH) <= 0) return Rect(0f, 0f, worldW.toFloat(), worldH.toFloat())
        val worldAspect = worldW.toFloat() / worldH.toFloat()
        val docAspect = docW.toFloat() / docH.toFloat()
        val w = if (docAspect > worldAspect) worldW.toFloat() else worldH.toFloat() * docAspect
        val h = if (docAspect > worldAspect) worldW.toFloat() / docAspect else worldH.toFloat()
        val left = (worldW - w) / HALF
        val top = (worldH - h) / HALF
        return Rect(left, top, left + w, top + h)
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
        val art = fitRect(sources.worldWidth, sources.worldHeight, region.width, region.height)
        return ExportRect(art.left, art.top, art.width, art.height, region.width, region.height, fitsWorld = true)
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

/** The flat JSON shape of an [ExportRegion]: `type` is `frame`, `selection`, `content` or `size`. */
@Serializable
private class ExportRegionJson(
    val type: String = TYPE_CONTENT,
    val layerId: String? = null,
    val width: Int = 0,
    val height: Int = 0,
)

private const val SERIAL_NAME = "com.hereliesaz.graffitixr.common.model.ExportRegion"
private const val TYPE_FRAME = "frame"
private const val TYPE_SELECTION = "selection"
private const val TYPE_CONTENT = "content"
private const val TYPE_SIZE = "size"

/**
 * Writes an [ExportRegion] as one flat object rather than a polymorphic one, so the project model stays free of
 * polymorphic kinds (the archive Uri walker relies on that). An unknown `type`, a frame with no id, or a size with
 * a non-positive side reads as content bounds.
 */
object ExportRegionSerializer : KSerializer<ExportRegion> {
    override val descriptor: SerialDescriptor =
        SerialDescriptor(SERIAL_NAME, ExportRegionJson.serializer().descriptor)

    override fun serialize(encoder: Encoder, value: ExportRegion) {
        val flat = when (value) {
            is ExportRegion.Frame -> ExportRegionJson(TYPE_FRAME, layerId = value.layerId)
            ExportRegion.SelectionBounds -> ExportRegionJson(TYPE_SELECTION)
            ExportRegion.ContentBounds -> ExportRegionJson(TYPE_CONTENT)
            is ExportRegion.Explicit -> ExportRegionJson(TYPE_SIZE, width = value.width, height = value.height)
        }
        encoder.encodeSerializableValue(ExportRegionJson.serializer(), flat)
    }

    override fun deserialize(decoder: Decoder): ExportRegion {
        val flat = decoder.decodeSerializableValue(ExportRegionJson.serializer())
        return when {
            flat.type == TYPE_FRAME && flat.layerId != null -> ExportRegion.Frame(flat.layerId)
            flat.type == TYPE_SELECTION -> ExportRegion.SelectionBounds
            flat.type == TYPE_SIZE && flat.width > 0 && flat.height > 0 ->
                ExportRegion.explicit(flat.width, flat.height)
            else -> ExportRegion.ContentBounds
        }
    }
}

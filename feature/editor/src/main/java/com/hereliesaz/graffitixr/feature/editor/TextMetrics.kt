package com.hereliesaz.graffitixr.feature.editor

import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.hereliesaz.graffitixr.common.model.LayerFrame
import com.hereliesaz.graffitixr.common.model.TextBoxAlign
import com.hereliesaz.graffitixr.common.model.TextLayerParams
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The one place a text layer's box is measured and laid out (spec/text-box.md). [TextRasterizer]
 * draws from it and the on-canvas editor will read the same wrap, line and box geometry, so what is
 * typed, selected and drawn can never disagree.
 *
 * Everything is in pixels at the density passed in; [TextLayerParams.boxWidthDp] and the font size
 * are dp.
 */
object TextMetrics {

    /** No bitmap side is allowed past this; a longer no-wrap line is cropped rather than exhausting memory. */
    const val MAX_SIDE_PX = 4096

    /** How far a shadow's blur visibly reaches, as a multiple of its radius. */
    const val SHADOW_BLUR_REACH = 1.5f

    /** How far, in em, an italic glyph may lean past its advance box. */
    const val ITALIC_OVERHANG_EM = 0.2f

    /** What an empty text layer shows (and measures as). */
    const val PLACEHOLDER = "Text"

    /** The text that is laid out: the layer's, or [PLACEHOLDER] when it is empty. */
    fun displayText(params: TextLayerParams): String = params.text.ifEmpty { PLACEHOLDER }

    /** The box's fixed width in px, or null for an auto-width box. */
    fun boxWidthPx(params: TextLayerParams, density: Float): Int? =
        params.boxWidthDp?.let { max(1, Math.round(it * density)) }

    /** A paint for one pass (fill or outline) of [params]; all passes share size, spacing and face. */
    fun paint(
        params: TextLayerParams,
        density: Float,
        typeface: Typeface?,
        style: Paint.Style,
        color: Int,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = params.fontSizeDp * density
        this.color = color
        letterSpacing = params.letterSpacingEm
        this.typeface = when {
            typeface != null -> typeface
            params.isBold && params.isItalic -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
            params.isBold -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            params.isItalic -> Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
            else -> Typeface.DEFAULT
        }
        this.style = style
    }

    private fun alignmentOf(align: TextBoxAlign): Layout.Alignment = when (align) {
        TextBoxAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
        TextBoxAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
        TextBoxAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
    }

    /** Lays [params]' text out in [paint] at [widthPx]; the same call for every pass. */
    fun buildLayout(params: TextLayerParams, paint: TextPaint, widthPx: Int): StaticLayout {
        val text = displayText(params)
        return StaticLayout.Builder
            .obtain(text, 0, text.length, paint, widthPx)
            .setAlignment(alignmentOf(params.align))
            .setLineSpacing(0f, 1f)
            .setIncludePad(false)
            .build()
    }

    /**
     * Extra pixels the ink reaches past the layout box on every side, added around the box so a tight
     * bitmap does not clip it: the outline (half its width), the drop shadow (1.5 x its blur radius,
     * the faint tail of the blur, plus its offset), the slant of italic glyphs (a fifth of the font
     * size) and the overhang of negative letter spacing. Zero for a plain upright layer.
     */
    fun effectPaddingPx(params: TextLayerParams, density: Float): Int {
        val sizePx = params.fontSizeDp * density
        var pad = 0f
        if (params.isItalic) pad = max(pad, sizePx * ITALIC_OVERHANG_EM)
        if (params.letterSpacingEm < 0f) pad = max(pad, -params.letterSpacingEm * sizePx)
        if (params.hasOutline) pad = max(pad, params.outlineWidthDp * density / 2f)
        if (params.hasDropShadow) {
            pad = max(
                pad,
                params.shadowRadiusDp * density * SHADOW_BLUR_REACH +
                    max(abs(params.shadowDxDp), abs(params.shadowDyDp)) * density,
            )
        }
        return ceil(pad).toInt()
    }

    /**
     * Measures [params]. The box is [boxWidthPx] wide, or, when auto, as wide as its widest line with
     * nothing wrapped; its height is the laid-out lines. [bitmapWidthPx] x [bitmapHeightPx] is the
     * box plus [paddingPx] on every side, capped at [MAX_SIDE_PX].
     */
    fun measure(params: TextLayerParams, density: Float, typeface: Typeface? = null): Measured {
        val probe = paint(params, density, typeface, Paint.Style.FILL, params.colorArgb)
        val fixed = boxWidthPx(params, density)
        val widthPx = fixed
            ?: max(1, ceil(Layout.getDesiredWidth(displayText(params), probe).toDouble()).toInt())
        val layout = buildLayout(params, probe, widthPx)
        val pad = effectPaddingPx(params, density)
        return Measured(
            layout = layout,
            boxWidthPx = widthPx,
            boxHeightPx = max(1, layout.height),
            paddingPx = pad,
            bitmapWidthPx = min(MAX_SIDE_PX, widthPx + 2 * pad),
            bitmapHeightPx = min(MAX_SIDE_PX, max(1, layout.height) + 2 * pad),
        )
    }

    /**
     * Where a tight text bitmap sits in its layer's frame: the frame is the canvas, the bitmap is
     * centred in it (an origin that goes negative when the text is bigger than the canvas), so the
     * layer's pivot stays the canvas centre and the text is drawn at its true size.
     */
    fun frameFor(bitmapWidthPx: Int, bitmapHeightPx: Int, canvasWidthPx: Int, canvasHeightPx: Int): LayerFrame =
        LayerFrame(
            canvasWidthPx,
            canvasHeightPx,
            Math.floorDiv(canvasWidthPx - bitmapWidthPx, 2),
            Math.floorDiv(canvasHeightPx - bitmapHeightPx, 2),
        )

    /** A measured text box; see [measure]. */
    class Measured internal constructor(
        /** The fill layout; its line breaks are the ones every pass draws. */
        val layout: StaticLayout,
        val boxWidthPx: Int,
        val boxHeightPx: Int,
        val paddingPx: Int,
        val bitmapWidthPx: Int,
        val bitmapHeightPx: Int,
    ) {
        val lineCount: Int get() = layout.lineCount

        /** Top and bottom of line [i] in box coordinates (origin = box top-left). */
        fun lineTop(i: Int): Int = layout.getLineTop(i)
        fun lineBottom(i: Int): Int = layout.getLineBottom(i)

        /** Left and right ink extent of line [i] in box coordinates, after alignment. */
        fun lineLeft(i: Int): Float = layout.getLineLeft(i)
        fun lineRight(i: Int): Float = layout.getLineRight(i)

        /** The text offset of the first character on line [i]. */
        fun lineStart(i: Int): Int = layout.getLineStart(i)
    }
}

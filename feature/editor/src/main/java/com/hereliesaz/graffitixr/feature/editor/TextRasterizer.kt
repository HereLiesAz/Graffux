package com.hereliesaz.graffitixr.feature.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import com.hereliesaz.graffitixr.common.model.TextLayerParams

/**
 * Draws a text layer into a bitmap that is tight to its laid-out box (plus effect padding), sized
 * by [TextMetrics]. Where the bitmap sits on the canvas is [TextMetrics.frameFor].
 */
object TextRasterizer {

    fun rasterize(
        params: TextLayerParams,
        density: Float,
        typeface: Typeface? = null
    ): Bitmap {
        val m = TextMetrics.measure(params, density, typeface)
        val bitmap = createBitmap(m.bitmapWidthPx, m.bitmapHeightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pad = m.paddingPx.toFloat()

        // Outline pass (drawn before fill so fill sits on top)
        if (params.hasOutline) {
            val outlinePaint = TextMetrics.paint(
                params, density, typeface, Paint.Style.STROKE, params.outlineColorArgb,
            ).apply {
                strokeWidth = params.outlineWidthDp * density
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            val layout = TextMetrics.buildLayout(params, outlinePaint, m.boxWidthPx)
            canvas.save()
            canvas.translate(pad, pad)
            layout.draw(canvas)
            canvas.restore()
        }

        // Fill pass (with optional drop shadow)
        val fillPaint = TextMetrics.paint(params, density, typeface, Paint.Style.FILL, params.colorArgb)
        if (params.hasDropShadow) {
            fillPaint.setShadowLayer(
                params.shadowRadiusDp * density,
                params.shadowDxDp * density,
                params.shadowDyDp * density,
                params.shadowColorArgb
            )
        }
        val fillLayout = TextMetrics.buildLayout(params, fillPaint, m.boxWidthPx)
        canvas.save()
        canvas.translate(pad, pad)
        fillLayout.draw(canvas)
        canvas.restore()

        return bitmap
    }
}

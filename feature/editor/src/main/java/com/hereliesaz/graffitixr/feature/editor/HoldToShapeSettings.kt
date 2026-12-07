@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.feature.editor

import android.content.Context

/**
 * The user's hold-to-shape choices (spec/hold-to-shape.md): on or off, and how long the stroke must rest.
 * Stored in SharedPreferences, written by Settings and read by [DrawingCanvas] when the canvas is composed.
 */
object HoldToShapeSettings {
    const val PREFS = "hold_to_shape"
    const val KEY_ENABLED = "enabled"
    const val KEY_MS = "ms"

    /** Hold times offered, in ms; [HOLD_TO_SHAPE_MS] is the default. */
    val HOLD_OPTIONS_MS = listOf(300L, HOLD_TO_SHAPE_MS, 700L, 1000L)

    data class Value(val enabled: Boolean, val holdMs: Long)

    fun read(context: Context): Value {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Value(p.getBoolean(KEY_ENABLED, true), p.getLong(KEY_MS, HOLD_TO_SHAPE_MS).coerceIn(MIN_MS, MAX_MS))
    }

    private const val MIN_MS = 200L
    private const val MAX_MS = 2000L
}

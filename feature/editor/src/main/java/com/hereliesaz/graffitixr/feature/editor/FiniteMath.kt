package com.hereliesaz.graffitixr.feature.editor

/**
 * [coerceIn] that survives NaN and infinities. `Float.NaN.coerceIn(a, b)` returns NaN (both
 * comparisons are false), so a NaN from a degenerate gesture or a typed value sailed past every
 * clamp and poisoned the state. A non-finite receiver yields [fallback] (itself clamped to the
 * range); a finite one is clamped as usual.
 */
internal fun Float.coerceInFinite(min: Float, max: Float, fallback: Float = min): Float =
    if (isFinite()) coerceIn(min, max) else (if (fallback.isFinite()) fallback else min).coerceIn(min, max)

package com.hereliesaz.graffux

/**
 * An entry as a number: a comma reads as a point; NaN and infinities (which parse, and then throw in
 * [designNumber]) are not numbers.
 */
internal fun parseDesignNumber(entry: String): Float? =
    entry.trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }

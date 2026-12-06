package com.hereliesaz.graffitixr.feature.editor

/**
 * Runs [block] between [onStart] and [onEnd], guaranteeing [onEnd] even when [block] throws or the
 * surrounding pointer scope is cancelled (a cancelled `awaitPointerEvent` throws
 * `CancellationException`). Gesture begin/end calls bracket undo history and persistence, so a skipped
 * end leaves the bracket open. [onStart] runs outside the `try`: if it throws, the bracket never
 * opened and [onEnd] is not called.
 */
internal inline fun <R> gestureBracket(onStart: () -> Unit, onEnd: () -> Unit, block: () -> R): R {
    onStart()
    try {
        return block()
    } finally {
        onEnd()
    }
}

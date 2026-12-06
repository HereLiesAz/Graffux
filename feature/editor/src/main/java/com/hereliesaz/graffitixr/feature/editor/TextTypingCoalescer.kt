package com.hereliesaz.graffitixr.feature.editor

/**
 * Folds one burst of typing into one undo step. The text dialog reports every keystroke, and each
 * report used to push a history entry; the stack is capped (20), so typing a sentence evicted the
 * stroke undo behind it.
 *
 * A keystroke continues the burst, and so pushes nothing, when it is on the same layer as the last
 * one, came within [windowMs] of it, and the undo stack's top is still the entry the burst pushed
 * (an undo, a redo, a stroke or any other edit in between changes the top and ends the burst).
 * Not thread-safe; main thread only, like the history it watches.
 */
internal class TextTypingCoalescer(private val windowMs: Long = DEFAULT_WINDOW_MS) {
    private var layerId: String? = null
    private var top: Any? = null
    private var lastAtMs = 0L

    /**
     * True when this keystroke needs its own undo entry. Call [recordPush] after pushing it; when
     * this returns false nothing is pushed and the burst's clock moves on.
     */
    fun needsPush(layerId: String, undoTop: Any?, nowMs: Long): Boolean {
        val continues = undoTop != null && layerId == this.layerId && undoTop === top &&
            nowMs - lastAtMs in 0..windowMs
        if (continues) lastAtMs = nowMs
        return !continues
    }

    /** Starts a burst on [layerId] whose pushed entry is [undoTop] (the stack's top after the push). */
    fun recordPush(layerId: String, undoTop: Any?, nowMs: Long) {
        this.layerId = layerId
        top = undoTop
        lastAtMs = nowMs
    }

    /** Forgets the burst, e.g. when the text layer goes away. */
    fun reset() {
        layerId = null
        top = null
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 1500L
    }
}

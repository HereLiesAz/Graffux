package com.hereliesaz.graffux.desktop

/**
 * The result of one Save attempt: a path, or an error message, never both.
 *
 * Deliberately a plain class (identity equality), not a data class: Compose state and `remember`
 * keys compare by `equals`, so two failures with the same message ("No space left on device") must
 * still be two different outcomes, or the second one would not restart the toast and would be
 * invisible.
 */
class SaveOutcome private constructor(val savedPath: String?, val error: String?) {
    companion object {
        fun saved(path: String?) = SaveOutcome(path, null)
        fun failed(message: String) = SaveOutcome(null, message)
    }

    /** What the toast says, or null when there is nothing to say. */
    val text: String?
        get() = when {
            error != null -> "Save failed: $error"
            savedPath != null -> "Saved to $savedPath"
            else -> null
        }
}

package com.hereliesaz.graffitixr.design.components

/** How long after a press a surface opening still counts as that press's doing. */
internal const val PRESS_FRESH_MS = 2000L

/** Whether a press at [pressedAtMs] is recent enough at [nowMs] to be what opened a surface. */
internal fun pressIsFresh(pressedAtMs: Long, nowMs: Long): Boolean = nowMs - pressedAtMs in 0..PRESS_FRESH_MS

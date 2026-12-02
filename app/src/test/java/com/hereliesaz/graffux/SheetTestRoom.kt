package com.hereliesaz.graffux

import androidx.compose.ui.unit.dp

/**
 * The room a harness gives the sheet's drop-down at the foot of a window it shares with overlays and rails that are
 * not under test: the overlays' own touch targets sit above it, as the sheet no longer covers the whole width.
 */
internal val SHEET_TEST_ROOM = 520.dp

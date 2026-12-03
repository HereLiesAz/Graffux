@file:Suppress("MagicNumber") // A palette is literal colours.

package com.hereliesaz.graffitixr.design.theme

import androidx.compose.ui.graphics.Color

/*
 * Graffux is monochrome. Near-black ground, graded greys, one off-white ink. The only chroma on
 * screen is the paint in the user's hand, and that is read from state, never from the theme.
 */

val Black = Color(0xFF000000)
val White = Color(0xFFFFFFFF)

/** The one ink: every glyph, label and selection ring that is not secondary. */
val Ink = Color(0xFFEDEDED)

/** Secondary text and inactive glyphs. 7.1:1 on Black, 4.85:1 on [Graphite700], 5.76:1 on [Graphite800]. */
val Ash = Color(0xFF969696)

/** Secondary text that has to out-rank [Ash]: values, captions on a field. */
val AshLight = Color(0xFFB4B4B4)

/** Near-black for a label or glyph drawn on an [Ink] fill. */
val Ground = Color(0xFF0E0E0E)

/** A raised panel or title bar against the Black ground. */
val Graphite900 = Color(0xFF121212)

/** A card or field one step above [Graphite900]. */
val Graphite800 = Color(0xFF1C1C1C)

/** Hairlines between groups, and the rails' border. */
val Graphite700 = Color(0xFF2A2A2A)

/** Quiet outlines (controls at rest). */
val Graphite600 = Color(0xFF3A3A3A)

/** Outlines that have to be seen: field borders, unselected checkboxes. 3:1 on Black. */
val Graphite500 = Color(0xFF5E5E5E)

/** The grey around the document when zoomed out. */
val Workspace = Color(0xFF2B2B2B)

/** The transparency checkerboard's two squares. */
val CheckerLight = Color(0xFFCFCFCF)
val CheckerDark = Color(0xFF9E9E9E)

/*
 * The old neon accents survive as names only, because MainActivity still imports them and may not
 * be touched in this change. They are monochrome now. Nothing new should use them; delete them
 * together with those imports.
 */
val HotPink = Ink
val Cyan = Ink
val Amber = Ink

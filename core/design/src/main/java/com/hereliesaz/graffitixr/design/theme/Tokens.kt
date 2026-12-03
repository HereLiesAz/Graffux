package com.hereliesaz.graffitixr.design.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design tokens: the only spacing, corner, type and stroke values chrome should reach for.
 * A new number belongs here first. Shared components in this module and the biggest offenders in
 * :app already draw from it; the rest migrate as their files are touched.
 */
@Suppress("MagicNumber", "ObjectPropertyNaming")
object Gx {
    /** A 4/8 grid, plus the 2dp hairline gap. */
    object Space {
        val s2: Dp = 2.dp
        val s4: Dp = 4.dp
        val s8: Dp = 8.dp
        val s12: Dp = 12.dp
        val s16: Dp = 16.dp
        val s24: Dp = 24.dp
    }

    /** Two radii, not eleven: panels are square, controls are barely softened. */
    object Radius {
        val r0: Dp = 0.dp
        val r2: Dp = 2.dp
    }

    /** The shapes those radii make. Round discs and knobs stay [androidx.compose.foundation.shape.CircleShape]. */
    object Corner {
        val Panel: Shape = RectangleShape
        val Control: Shape = RoundedCornerShape(Radius.r2)
    }

    /** Three text sizes carry the whole hierarchy. */
    object Type {
        val Label: TextUnit = 12.sp
        val Body: TextUnit = 14.sp
        val Title: TextUnit = 16.sp
        val LabelLine: TextUnit = 16.sp
        val BodyLine: TextUnit = 18.sp
        val TitleLine: TextUnit = 22.sp

        /** Tracking is for caps labels only; body copy is set tight. */
        val LabelTracking: TextUnit = 0.9.sp
        val BodyTracking: TextUnit = 0.sp
    }

    /** Touch-target sizes. The accessible minimum is the floor; large is for big-controls and big text. */
    object Hit {
        val Min: Dp = 48.dp
        val Large: Dp = 64.dp

        /** The target to use at [fontScale], or whenever [bigControls] is set. */
        fun forScale(fontScale: Float, bigControls: Boolean = false): Dp =
            if (bigControls || fontScale >= LARGE_FONT_SCALE) Large else Min

        const val LARGE_FONT_SCALE = 1.5f
    }

    /** Glyph sizes for inline icons; larger artwork (logo, wheels) is its own geometry. */
    object Icon {
        val Small: Dp = 18.dp
        val Medium: Dp = 20.dp
    }

    /** Hairline and heavy outline widths for the standard theme. */
    val Strokes = Strokes(hair = 1.dp, heavy = 2.dp)

    /** The same, thickened, for the high-contrast theme. */
    val StrokesHighContrast = Strokes(hair = 3.dp, heavy = 4.dp)
}

/** An outline pair: [hair] for resting edges, [heavy] for selection and warning. */
@Immutable
data class Strokes(val hair: Dp, val heavy: Dp)

/** The strokes the current theme draws with; chrome borders read this instead of a literal. */
val LocalStrokes = compositionLocalOf { Gx.Strokes }

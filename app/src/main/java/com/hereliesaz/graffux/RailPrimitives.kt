@file:Suppress("MagicNumber", "MaxLineLength", "LongParameterList", "CyclomaticComplexMethod", "MatchingDeclarationName", "FunctionNaming", "LongMethod", "TooManyFunctions")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import com.hereliesaz.graffitixr.design.theme.Ground
import com.hereliesaz.graffitixr.design.theme.Ink
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import com.hereliesaz.graffitixr.design.components.surfaceTrigger
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.composed
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.chromeObstacle

/*
 * The rails' building blocks: a content-height square panel, its 34dp button faces and the hairline
 * between groups of them. Both rails, the floating toolboxes and the desktop build draw with these,
 * so a rail looks the same wherever it is.
 */

/** Rail fill: opaque black. The canvas is the lighting, not a ghost grey laid over it. */
internal val RailFill = com.hereliesaz.graffitixr.design.theme.Black

/** Rail and menu outline. */
internal val RailBorder = com.hereliesaz.graffitixr.design.theme.Graphite700

/** What a rail draws its glyphs and labels in. */
internal val RailInk = com.hereliesaz.graffitixr.design.theme.Ink

/** The brush-size chip's fill. */
internal val RailChip = com.hereliesaz.graffitixr.design.theme.Graphite800

/** The pill's width (border included); also what a floating window keeps clear of. */
internal val RailWidth = 52.dp

/** The tool rail's width: a [RailPill], so [RailWidth]. A test measures the rail against it. */
internal val ToolRailWidth = RailWidth

/** The layers rail's width: also a [RailPill], so [RailWidth]. A test measures the rail against it. */
internal val LayersRailWidth = RailWidth

/** The visible selection circle; the glyph and accessible touch target remain independent. */
internal val RailButtonSize = 34.dp

/**
 * One rail button's touch target: the 48dp accessibility minimum. The visible face may shrink
 * without reducing the target or changing the rail's vertical pitch.
 */
internal val RailTouchSize = com.hereliesaz.graffitixr.design.theme.Gx.Hit.Min

/** The touch target for [fontScale] (or [bigControls]): [RailTouchSize], or the large target from [Gx.Hit.forScale]. */
internal fun railTouchFor(fontScale: Float, bigControls: Boolean = false): Dp =
    maxOf(RailTouchSize, Gx.Hit.forScale(fontScale, bigControls))

/** How much wider (and, for the top bar, taller) the rails grow at [fontScale] so the larger targets fit the pill. */
internal fun railGrowthFor(fontScale: Float, bigControls: Boolean = false): Dp =
    railTouchFor(fontScale, bigControls) - RailTouchSize

/** The rails' growth at the current font scale, provided once by the editor so every rail and the room around it agree. */
internal val LocalRailGrowth = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** The rail touch target now: [RailTouchSize] at normal text, larger once the font scale reaches [Gx.Hit.LARGE_FONT_SCALE]. */
@Composable
internal fun rememberRailTouch(): Dp = RailTouchSize + LocalRailGrowth.current

/** The rails' growth for the current font scale; what the editor provides as [LocalRailGrowth]. */
@Composable
internal fun rememberRailGrowth(): Dp = railGrowthFor(LocalDensity.current.fontScale)

/** Space between a rail and what opens beside it. */
internal val RailEdgeGap = Gx.Space.s8

/** Space between a rail and the side of the screen it sits on. */
internal val RailSideInset = Gx.Space.s12

/** The tool rail's distance from the top; the logo's too. */
internal val RailTopInset = Gx.Space.s16

/** The top bar's gap below the status bar (or, with it hidden, below the cutout or the screen's top edge). */
internal val TopBarGap = Gx.Space.s4

/** The top bar's height: the same pill thickness as a vertical rail's [RailWidth]. */
internal val TopBarHeight = RailWidth

/** The top of a 48dp button centred in the top bar, from the bar's own top edge inset. */
internal val TopBarButtonTop = TopBarGap + (TopBarHeight - RailTouchSize) / 2

/** The vertical rails' distance from the top: below the top bar, with the rails' edge gap between. */
internal val LayersRailTopInset = TopBarGap + TopBarHeight + RailEdgeGap

/** The room the editor leaves around its rails at a given [railGrowth]; MainActivity and RailHost both use these. */
internal fun railBottomInset(railGrowth: Dp): Dp = RailWidth + railGrowth + RailEdgeGap * 2

/** The layers rail's distance from the top at [railGrowth]. */
internal fun layersRailTopInset(railGrowth: Dp): Dp = LayersRailTopInset + railGrowth

/** The room a rail and its gaps take beside the tool rail at [railGrowth]. */
internal fun besideRailRoom(railGrowth: Dp): Dp = RailWidth + railGrowth + RailEdgeGap * 2

/** The side padding that puts the layers rail beside the tool rail at [railGrowth]. */
internal fun layersBesideToolsInset(railGrowth: Dp): Dp = RailSideInset + RailWidth + railGrowth + RailSideInset

/** Where the first floating toolbox starts, from the edge, at [railGrowth]. */
internal fun toolboxStartDp(railGrowth: Dp): Dp = RailWidth + railGrowth + RailEdgeGap * 3

/** The step between floating toolboxes at [railGrowth]. */
internal fun toolboxStepDp(railGrowth: Dp): Dp = RailWidth + railGrowth + RailEdgeGap

/** The docked panel's header clearance for the logo at [railGrowth]. */
internal fun logoClearanceFor(railGrowth: Dp): Dp =
    RailSideInset + RailPillPadding + RailTouchSize + railGrowth + RailEdgeGap

/**
 * Space between neighbouring 48dp touch targets; the visual faces sit farther apart.
 */
private val RailItemGap = Gx.Space.s2

/**
 * The rails' and the top bar's outline: a pill, fully round at both ends (Gx.Corner.Pill, a 50% radius, so it
 * stays round as the rail widens with font scale). Every other panel and menu stays square.
 */
internal val RailPillShape = com.hereliesaz.graffitixr.design.theme.Gx.Corner.Pill

/** The pill's inner padding along its length (a vertical rail's top and bottom; the top bar's ends). */
internal val RailPillPadding = 5.dp

/** The rail surface every rail and the top bar share: clipped, filled and outlined (thicker in high contrast). */
internal fun Modifier.railPillSurface(): Modifier = composed {
    val line = com.hereliesaz.graffitixr.design.theme.LocalStrokes.current.hair
    val edge = if (line > Gx.Strokes.hair) com.hereliesaz.graffitixr.design.theme.White else RailBorder
    this
        .clip(RailPillShape)
        .background(RailFill)
        .border(line, edge, RailPillShape)
}

private val ButtonShape = com.hereliesaz.graffitixr.design.theme.Gx.Corner.Control

/**
 * A vertical rail: as tall as its buttons, never taller than the space it is given (it scrolls
 * then), round at both ends.
 */
@Suppress("FunctionNaming")
@Composable
internal fun RailPill(
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    // A thicker high-contrast border grows the rail by its extra thickness, so the inner width the
    // 48dp targets sit in stays what it is at rest.
    val borderGrowth = (com.hereliesaz.graffitixr.design.theme.LocalStrokes.current.hair -
        com.hereliesaz.graffitixr.design.theme.Gx.Strokes.hair) * 2 + LocalRailGrowth.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RailItemGap),
        modifier = modifier
            .width(RailWidth + borderGrowth)
            .chromeObstacle()
            .railPillSurface()
            .verticalScroll(scrollState)
            // Keep the historical vertical touch-target inset.
            .padding(vertical = RailPillPadding),
        content = content,
    )
}

/**
 * A horizontal rail (the rail designer's top and bottom edges): as wide as its buttons, never wider than the space
 * it is given (it scrolls then), [RailWidth] tall, round at both ends; the same surface as [RailPill], and a
 * registered chrome obstacle likewise.
 */
@Suppress("FunctionNaming")
@Composable
internal fun RailPillRow(
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RailItemGap),
        modifier = modifier
            .height(RailWidth + LocalRailGrowth.current)
            .chromeObstacle()
            .railPillSurface()
            .horizontalScroll(scrollState)
            .padding(horizontal = RailPillPadding),
        content = content,
    )
}

/** A hairline between groups of buttons in a [RailPill]. */
@Suppress("FunctionNaming")
@Composable
internal fun RailDivider() {
    Box(
        Modifier
            // 8, the nearest token step to the 6 the 48dp targets either side once left (they took 2dp each from the 8dp gap).
            .padding(vertical = Gx.Space.s8)
            .width(28.dp)
            .height(Gx.Strokes.hair)
            .background(RailBorder),
    )
}

/** How a [RailButton] is lit: where you are ([active]) and what is true of it ([secondary]). */
internal data class RailLight(val active: Boolean = false, val secondary: Boolean = false)

/**
 * One rail button. [label] is what TalkBack reads and what the long-press menu is titled; the
 * button draws only [content]. Active takes the filled container and the accent ring; secondary
 * (a linked layer, a live selection) takes the selection ring (`Gx.Mark.Selection`, `onSurface` ink). [badge] sits at the top-right corner.
 * [onClick] null leaves the touch to the caller.
 */
@OptIn(ExperimentalFoundationApi::class)
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun RailButton(
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    light: RailLight = RailLight(),
    enabled: Boolean = true,
    badge: String? = null,
    onLongClick: (() -> Unit)? = null,
    /** What a long-press does, read out by TalkBack ("Choose shape type"); null leaves the platform's. */
    onLongClickLabel: String? = null,
    testTag: String? = null,
    announceSelected: Boolean = true,
    /** Gestures and semantics beyond the click (the wire-mesh button's depth drag), after the click so a drag cancels it. */
    extra: Modifier = Modifier,
    /** The drawn button's size; the touch target grows with it ([railTouchSize]). The colour item enlarges while its sheet is open. */
    faceSize: Dp = RailButtonSize,
    content: @Composable BoxScope.() -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(railTouchSize(faceSize, rememberRailTouch()))
            // Where this control is, so the surface it opens knows a press on it is on its trigger.
            .surfaceTrigger()
            // Null when the caller handles the touch itself (a layer row, which also drags).
            // No onClickLabel: it repeated the label ("Undo, button, double tap to Undo").
            .then(
                if (onClick == null) Modifier else Modifier.combinedClickable(
                    enabled = enabled,
                    role = Role.Button,
                    onLongClick = onLongClick,
                    onLongClickLabel = onLongClickLabel,
                    onClick = onClick,
                ),
            )
            .then(extra)
            .semantics {
                contentDescription = label
                // A plain action (Reset view, Orbit) is never "selected": no "not selected" read out.
                if (announceSelected) selected = light.active
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
    ) {
        RailButtonFace(light, accent, badge, faceSize, content)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun RailButtonFace(
    light: RailLight,
    accent: Color,
    badge: String?,
    faceSize: Dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val ringInk = MaterialTheme.colorScheme.onSurface
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(faceSize)
            .testTag("rail.button.face")
            // The selection ring sits outside the face, so it is drawn before the clip.
            .then(if (light.secondary && !light.active) Modifier.selectionRing(ringInk) else Modifier)
            .clip(ButtonShape)
            .background(if (light.active) accent.copy(alpha = ACTIVE_FILL_ALPHA) else Color.Transparent)
            .border(
                width = if (light.active) 1.5.dp else 0.dp,
                color = if (light.active) accent else Color.Transparent,
                shape = ButtonShape,
            ),
    ) {
        CappedFontScale {
            content()
            if (badge != null) {
                Text(
                    badge,
                    color = Ink,
                    fontSize = Gx.Type.Label,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .testTag("rail.badge")
                        .sizeIn(minWidth = Gx.Mark.Badge.size, minHeight = Gx.Mark.Badge.size)
                        .background(Ground, CircleShape)
                        .border(Gx.Strokes.hair, Ink, CircleShape)
                        .wrapContentSize(Alignment.Center)
                        .padding(horizontal = Gx.Space.s2),
                )
        }
        }
    }
}

/**
 * The largest text scale used inside a fixed-size rail chip. A rail button is a 34dp circle by
 * design (its touch target is already the 48dp minimum), so text inside it cannot grow with the
 * system font scale without spilling out of the circle; above this it is held, and the chip's
 * content description (which TalkBack reads) carries the full value. Text everywhere else — panel
 * rows, sheets, dialogs — still follows the system setting.
 */
internal const val MAX_CHIP_FONT_SCALE = 1.3f

/** [fontScale] as text inside a fixed-size chip uses it; see [MAX_CHIP_FONT_SCALE]. */
internal fun chipFontScale(fontScale: Float): Float = fontScale.coerceAtMost(MAX_CHIP_FONT_SCALE)

/** Runs [content] with the font scale capped for a fixed-size chip ([MAX_CHIP_FONT_SCALE]). */
@Suppress("FunctionNaming")
@Composable
internal fun CappedFontScale(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val capped = chipFontScale(density.fontScale)
    if (capped == density.fontScale) {
        content()
    } else {
        CompositionLocalProvider(LocalDensity provides Density(density.density, capped), content = content)
    }
}

/** A Graffux glyph at rail size (22dp, as the mockup draws them), tinted ink or the accent. */
@Suppress("FunctionNaming")
@Composable
internal fun RailGlyph(icon: Int, active: Boolean = false) {
    Icon(
        painterResource(icon),
        contentDescription = null,
        tint = if (active) MaterialTheme.colorScheme.primary else RailInk,
        modifier = Modifier.size(RailGlyphSize),
    )
}

/** One of the mockup's own rail glyphs ([com.hereliesaz.graffitixr.design.RailIcons]). */
@Suppress("FunctionNaming")
@Composable
internal fun RailGlyph(icon: ImageVector, active: Boolean = false) {
    Icon(
        icon,
        contentDescription = null,
        tint = if (active) MaterialTheme.colorScheme.primary else RailInk,
        modifier = Modifier.size(RailGlyphSize),
    )
}

internal val RailGlyphSize = 22.dp

private const val ACTIVE_FILL_ALPHA = 0.22f
private const val DISABLED_ALPHA = 0.3f

/** The count a rail badge shows: nothing for none, the number up to [Gx.Mark.Badge.MAX_COUNT], then `99+`. */
internal fun railBadgeLabel(count: Int): String? = when {
    count <= 0 -> null
    count > Gx.Mark.Badge.MAX_COUNT -> "${Gx.Mark.Badge.MAX_COUNT}+"
    else -> count.toString()
}

/** Draws the selection ring ([Gx.Mark.Selection]) just outside this face, in [ink]. */
private fun Modifier.selectionRing(ink: Color): Modifier = drawBehind {
    val out = Gx.Mark.Selection.offset.toPx()
    val w = Gx.Mark.Selection.width.toPx()
    drawRoundRect(
        color = ink,
        topLeft = Offset(-out - w / 2f, -out - w / 2f),
        size = Size(size.width + 2 * (out + w / 2f), size.height + 2 * (out + w / 2f)),
        cornerRadius = CornerRadius(Gx.Radius.r2.toPx() + out),
        style = Stroke(width = w),
    )
}

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.AnchoredDropDown
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.DropSide
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind
import com.hereliesaz.graffitixr.design.components.OpenSurfaceScope
import com.hereliesaz.graffitixr.design.components.openSurface

/**
 * Whether the sheet is actually drawn open: the user's choice, overridden shut while the UI is
 * hidden for drawing (a stroke, plus [DRAWING_UI_RETURN_DELAY_MS] after it). [userOpen] is never
 * changed by a stroke, so the sheet comes back on its own after the hold, and one the user had shut
 * stays shut.
 */
internal fun carouselSheetShownOpen(userOpen: Boolean, hiddenForDrawing: Boolean): Boolean =
    userOpen && !hiddenForDrawing

/**
 * The editor's sheet as a drop-down from the left: the same drop-down the app logo opens ([AnchoredDropDown], the
 * look of [MenuPanel]), hung from [anchor] (the sheet button at the start of the top bar), clear of every rail, the top
 * bar, a docked panel and a floating toolbox that is registered with `chromeObstacle()`. Nothing here knows which
 * rails exist, where they are or how many: the registry is the only source, so a layout with another rail, a
 * rail on the other side or none is placed the same way.
 *
 * [content] is the sheet's body (the tab list, the carousel or its grid, the design tabs), laid out as it always
 * was; the drop-down is as wide as the chrome leaves room for (at most [MaxCarouselWidth]) and scrolls when
 * the room is shorter than the body. The stage controls ([stages]) sit over the body's top corners, so
 * stepping through the stages and closing the sheet need no gesture. [nameLabel] puts a small name pill above the body.
 * With no [anchor] it hangs from the top-start corner of the safe area (a standalone preview has no button).
 *
 * [cardDrawn] is false while a photo slider is dragged ([PhotoDrag]): the card, its border and the stage controls are
 * drawn away and the body does not scroll, so only the dragged row's pill shows and stays where the finger is.
 *
 * [hiddenForDrawing] is read, not observed by the caller's composition: while it is true the drop-down is gone at
 * once (a stroke must not wait on it) and it returns when the hold after the stroke has run out. It never calls
 * [onOpenChange], so the user's choice survives.
 * The card registers as an open surface ([openSurface], [surfaceKind]), with the menu button ([anchor]) as its trigger:
 * a light-dismiss one closes on the first pointer-down anywhere outside the card and its button (the root
 * [com.hereliesaz.graffitixr.design.components.openSurfaceObserver] sees the press first and consumes nothing), and the
 * host passes [OpenSurfaceKind.StaysOverCanvas] for the one page that stays (the brush sheet in hand). Dismissal is
 * also Back, the stage controls and the sheet button.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun SheetDropDown(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    anchor: DropRect? = null,
    hiddenForDrawing: () -> Boolean = { false },
    stages: SheetStages? = null,
    nameLabel: () -> String? = { null },
    cardDrawn: () -> Boolean = { true },
    surfaceKind: OpenSurfaceKind = OpenSurfaceKind.LightDismiss,
    /** The card's id in the registry when the host needs to name it (the photo overlays are its children). */
    surfaceId: Any? = null,
    content: @Composable () -> Unit,
) {
    val hiddenNow by rememberUpdatedState(hiddenForDrawing)
    // Only this flag's flips recompose the drop-down; the content lambda is not re-run by them.
    val drawing by remember { derivedStateOf { hiddenNow() } }
    if (!carouselSheetShownOpen(open, drawing)) return
    AnchoredDropDown(
        anchor = anchor,
        modifier = modifier,
        preferredSide = DropSide.BELOW,
        fillWidth = MaxCarouselWidth,
        gap = RailEdgeGap,
        // The widest it may be is not where it is placed: it goes where a menu-wide card fits, then takes the room
        // the chrome leaves beside that spot.
        minWidth = MenuPanelMaxWidth,
        fallbackAnchor = { container ->
            DropRect(container.left, container.top, container.left + 1f, container.top + 1f)
        },
    ) {
        SheetPanel(stages, { onOpenChange(false) }, nameLabel, cardDrawn(), surfaceKind, { anchor }, surfaceId, content)
    }
}

private val SheetShape = Gx.Corner.Panel

/** The drop-down's card: [MenuPanel]'s surface around the body, which scrolls when the room is shorter. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun SheetPanel(
    stages: SheetStages?,
    onClose: () -> Unit,
    nameLabel: () -> String?,
    cardDrawn: Boolean,
    surfaceKind: OpenSurfaceKind,
    trigger: () -> DropRect?,
    givenId: Any?,
    content: @Composable () -> Unit,
) {
    val paneName = stringResource(R.string.menu_pane_title)
    // What the card's own surfaces (the expanded hero card, the View pad) are children of: a press in one is a press
    // in the card, so it does not close it.
    val surfaceId = givenId ?: remember { Any() }
    // The body is laid out against the screen's height as it always was (its detents are fractions of it); the
    // card shows as much of it as the room allows and scrolls the rest.
    val bodyMaxHeight = LocalConfiguration.current.screenHeightDp.dp
    // The body (a carousel, its stage controls) cannot answer the host's question of how tall it wants to be, which
    // would read as "all the room" and send the card to whichever side has most of it. It is placed as the tallest
    // it gets instead, so it hangs below its button like the logo menu does, then shrinks to what it holds.
    val placedHeight = with(LocalDensity.current) { (bodyMaxHeight * SHEET_PLACED_FRACTION).roundToPx() }
    Layout(
        content = {
            Box(
                Modifier
                    .then(
                        if (cardDrawn) {
                            Modifier.clip(SheetShape)
                                .background(RailFill.copy(alpha = 0.97f))
                                .border(1.dp, RailBorder, SheetShape)
                        } else {
                            Modifier
                        },
                    )
                    .semantics { paneTitle = paneName; isTraversalGroup = true }
                    .openSurface(surfaceKind, onClose, trigger = trigger, id = surfaceId)
                    .testTag("carousel.sheet"),
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState(), enabled = cardDrawn)
                        .testTag("carousel.sheet.scroll"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    nameLabel()?.let { name ->
                        NamePill(name)
                    }
                    Box(Modifier.heightIn(max = bodyMaxHeight)) { OpenSurfaceScope(surfaceId, content) }
                }
                // Over the body's top corners, taking no height: see SheetStageControls.
                if (stages != null) {
                    SheetStageControls(
                        stages,
                        onClose = onClose,
                        modifier = Modifier.matchParentSize().alpha(if (cardDrawn) 1f else 0f),
                    )
                }
            }
        },
        measurePolicy = PlacedHeightPolicy(placedHeight),
    )
}

/** The tallest the body gets, as a fraction of the screen (the full grid detent): what the card is placed as. */
private const val SHEET_PLACED_FRACTION = 0.78f

/** Wraps its one child as it is, but answers an intrinsic height question with [placedHeight]. */
private class PlacedHeightPolicy(private val placedHeight: Int) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val placeable = measurables.first().measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
        placedHeight

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
        placedHeight

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0
}

/**
 * A very small pill with [name] in it (the brush in hand). Only a label: no click, no gesture of its own.
 */
@Suppress("FunctionNaming")
@Composable
internal fun NamePill(name: String) {
    val colors = MaterialTheme.colorScheme
    Text(
        name,
        color = colors.onSurface,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .padding(vertical = 4.dp)
            .widthIn(max = PillMaxWidth)
            .background(colors.surface.copy(alpha = PILL_ALPHA), RoundedCornerShape(PILL_ROUND_PERCENT))
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .testTag("carousel.namePill"),
    )
}

internal val PillMaxWidth = 160.dp
private const val PILL_ALPHA = 0.72f
private const val PILL_ROUND_PERCENT = 50

/**
 * The pill's name: the brush in hand, only on the Brushes page ([brushesPage]) and only at the peek
 * detent (the sheet open to its set picker alone, [showingCarousel] false). Null hides it.
 */
internal fun carouselNamePill(brushesPage: Boolean, showingCarousel: Boolean, brushName: String?): String? =
    brushName?.takeIf { brushesPage && !showingCarousel && it.isNotBlank() }

/**
 * The sheet's stages above shut. [onStepUp]: show more (the "Show more" control). [onStepDown]: show less;
 * returns false when there is no stage below, which shuts the sheet instead.
 */
internal class SheetStages(
    val onStepUp: () -> Unit,
    val onStepDown: () -> Boolean,
    /** Whether [onStepUp] would show more: false at the top stage, where the up control is dimmed away. */
    val canStepUp: () -> Boolean,
    /** Whether [onStepDown] would show less (true) or shut the sheet (false), which the control then says. */
    val canStepDown: () -> Boolean,
    /** Whether the stage showing is the set-picker wheel, which fills one bottom corner of the content. */
    val showsSetWheel: () -> Boolean,
    /**
     * Which side the set wheel sits on (right-handed: the right). Passed explicitly because the controls are
     * composed outside the provider that gives the wheel [LocalSetWheelOnRight], and an ambient read there
     * would silently take its default.
     */
    val wheelOnRight: Boolean,
)

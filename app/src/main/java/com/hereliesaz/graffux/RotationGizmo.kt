@file:Suppress(
    "MagicNumber", "LongMethod", "CyclomaticComplexMethod", "LoopWithTooManyJumpStatements", "LongParameterList",
    "FunctionNaming",
)

package com.hereliesaz.graffux

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.stateDescription
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.scene.RotationTriangle
import com.hereliesaz.graffitixr.common.scene.TriangleEdge
import com.hereliesaz.graffitixr.design.theme.Gx
import kotlin.math.max

/** The triangle's legs and touch band, in dp. The bands are the 48dp minimum touch size. */
internal val GizmoWidth = 176.dp
internal val GizmoHeight = 120.dp
internal val GizmoBand = Gx.Hit.Min

/** The docked triangle's scale before it was enlarged (it was drawn at half of [GizmoWidth] x [GizmoHeight]). */
internal const val GIZMO_PREVIOUS_SCALE = 0.5f

/** How much bigger the triangle was made than [GIZMO_PREVIOUS_SCALE], on the owner's request. */
internal const val GIZMO_GROWTH = 1.6f

/**
 * How much of its full size the docked triangle's legs are drawn at (the 48dp touch bands never shrink): 0.8, so
 * the legs are 141 x 96dp and the box 189 x 144dp. That is the largest that still leaves the 360dp-wide portrait
 * phone's tool rail (68dp from the left edge) clear of the right-handed box (it starts near 163dp), and in landscape
 * leaves the layers rail room above it.
 *
 * The drag gain follows the size: the full length of an edge is 180 degrees (spec/3d-space.md), so a longer edge
 * turns fewer degrees per dp of finger travel, 1.6x finer than before (still two swipes for a full turn).
 */
internal const val GIZMO_DEFAULT_SCALE = GIZMO_PREVIOUS_SCALE * GIZMO_GROWTH

/** The leg strokes' width at scale 1 (4dp at the old half size; it follows the scale; the side in use doubles it). */
internal val GizmoStroke = Gx.Space.s8

/** The gap kept between the docked triangle's box and the screen edges and system gesture areas. */
internal val GizmoEdgeMargin = Gx.Space.s8

/** The string resource naming where an edge is ("bottom leg"), spoken after its axis. */
internal fun TriangleEdge.legRes(): Int = when (this) {
    TriangleEdge.BOTTOM -> R.string.gizmo_leg_bottom
    TriangleEdge.SIDE -> R.string.gizmo_leg_side
    TriangleEdge.DIAGONAL -> R.string.gizmo_leg_diagonal
}

/**
 * Where the docked triangle's box goes: the bottom corner on the brush hand's side ([rightHanded]: bottom-right,
 * else bottom-left), [left], [right] and [bottom] pixels in from the container's edges (the system gesture areas
 * and margin). Pure, so both handednesses can be tested.
 */
internal fun gizmoCorner(
    containerWidth: Int,
    containerHeight: Int,
    boxWidth: Int,
    boxHeight: Int,
    rightHanded: Boolean,
    left: Int,
    right: Int,
    bottom: Int,
    /** A control with touch priority (the set wheel) the triangle's box must stay off, in container px. */
    avoid: androidx.compose.ui.geometry.Rect? = null,
    gap: Int = 0,
): IntOffset {
    val x = max(0, if (rightHanded) containerWidth - right - boxWidth else left)
    var y = containerHeight - bottom - boxHeight
    // Slide up the screen edge, no further than needed, when the box would overlap the avoided control.
    val overlapsColumns = avoid != null && x < avoid.right && x + boxWidth > avoid.left
    if (avoid != null && overlapsColumns && y + boxHeight > avoid.top) {
        y = (avoid.top - gap - boxHeight).toInt()
    }
    return IntOffset(x, max(0, y))
}

/**
 * How far the layers rail must stop short of the screen's bottom so it ends [gapPx] above the triangle's top: the
 * triangle occupies [occupiedPx] of the container's height (from [gizmoCorner]'s position, wheel and insets
 * included), and the rail's own container already excludes [safeBottomPx]. 0 with no triangle.
 */
internal fun gizmoRailClearancePx(occupiedPx: Int, safeBottomPx: Int, gapPx: Int): Int =
    if (occupiedPx <= 0) 0 else max(0, occupiedPx - safeBottomPx + gapPx)

/** The clip that makes only the touch bands take pointer input: their union as an outline. */
private class BandsShape(private val triangle: RotationTriangle, private val inset: Float) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: Density,
    ): Outline {
        val path = Path()
        for (poly in triangle.bandOutline()) {
            poly.forEachIndexed { i, (x, y) ->
                if (i == 0) path.moveTo(x + inset, y + inset) else path.lineTo(x + inset, y + inset)
            }
            path.close()
        }
        return Outline.Generic(path)
    }
}

/**
 * The corner triangle (spec/3d-plane-layers.md, "The corner triangle"), the control of the Move and Transform tools
 * and shown only while one is active. The bottom side is X, the vertical side Y, the diagonal Z. Under Transform
 * ([GizmoView.tool]) a drag along a side turns the selection about that axis, the full length of the side being 180
 * degrees with no end stop ([onTurn]); under Move the same drag slides it along the axis ([onSlide], the finger's
 * travel in pixels along the side). It never turns the view. A drag locks to the side it began on, which thickens
 * to twice its width while the other two dim; a side that cannot be used ([GizmoView.disabled], an edge-on axis under
 * Move) is dimmed and takes no input. Only the 48dp touch bands take pointer input; the interior and the rest of the
 * box do not, so a stroke there still reaches the canvas. Each side is also an accessibility node with step actions.
 *
 * [onEnd] closes the gesture; [onStep] is one whole accessibility step.
 */
@Composable
internal fun RotationGizmo(
    onTurn: (RotationAxis, Float) -> Unit,
    onEnd: () -> Unit,
    onStep: (RotationAxis, Float) -> Unit,
    modifier: Modifier = Modifier,
    /** The legs' scale (1 = full size), from [gizmoPlacement]; the touch bands keep their size. */
    scale: Float = 1f,
    /** The tool and the unusable sides; Transform with none by default. */
    view: GizmoView = GizmoView(),
    /** Move: the finger slid this many pixels along the side's axis (signed as the side is). */
    onSlide: (RotationAxis, Float) -> Unit = { _, _ -> },
) {
    val density = LocalDensity.current
    val bandPx = with(density) { GizmoBand.toPx() }
    val inset = bandPx / 2f
    val triangle = remember(density.density, scale) {
        RotationTriangle(
            with(density) { GizmoWidth.toPx() } * scale,
            with(density) { GizmoHeight.toPx() } * scale,
            bandPx,
        )
    }
    val turn by rememberUpdatedState(onTurn)
    val slide by rememberUpdatedState(onSlide)
    val end by rememberUpdatedState(onEnd)
    val viewNow by rememberUpdatedState(view)
    var activeEdge by remember { mutableStateOf<TriangleEdge?>(null) }
    val boxW = GizmoWidth * scale + GizmoBand
    val boxH = GizmoHeight * scale + GizmoBand
    Box(modifier.size(boxW, boxH).testTag("rotationGizmo")) {
        // The look: three coloured edges (X cyan, Y pink, Z green, the rail's axis colours); the one in use
        // gets a wide faint halo showing its touch band.
        Canvas(Modifier.matchParentSize()) {
            fun p(x: Float, y: Float) = Offset(x + inset, y + inset)
            val w = triangle.width
            val h = triangle.height
            val corners = mapOf(
                TriangleEdge.BOTTOM to (p(0f, h) to p(w, h)),
                TriangleEdge.SIDE to (p(w, h) to p(w, 0f)),
                TriangleEdge.DIAGONAL to (p(0f, h) to p(w, 0f)),
            )
            for ((edge, ends) in corners) {
                val strength = gizmoEdgeAlpha(edge, activeEdge, view.disabled)
                val color = edge.axis.railColor().copy(alpha = strength)
                if (edge == activeEdge) {
                    drawLine(color.copy(alpha = 0.25f), ends.first, ends.second, bandPx, StrokeCap.Round)
                }
                // The same pattern the rail's axis chip draws (Gx.Axis), scaled to this leg's width; the side in use
                // doubles.
                val legWidth = GizmoStroke.toPx() * scale * gizmoEdgeWidthFactor(edge, activeEdge)
                val pattern = edge.axis.axisStroke()
                val px = density.density
                val dashes = pattern.intervals(px, legWidth / (px * pattern.width.value))
                drawLine(
                    color, ends.first, ends.second,
                    strokeWidth = legWidth,
                    cap = if (dashes == null) StrokeCap.Round else StrokeCap.Butt,
                    pathEffect = dashes?.let { PathEffect.dashPathEffect(it) },
                )
            }
        }
        // One accessibility node per edge: named (axis and leg, since there are no letters on it), with
        // +/- 15 degree actions (what the slider's semantics gave TalkBack). They draw nothing and take
        // no pointer input.
        for (edge in TriangleEdge.entries) {
            val axisName = edge.axis.name
            val sliding = view.slides
            val unusable = edge in view.disabled
            val leg = stringResource(edge.legRes())
            val named = stringResource(
                if (sliding) R.string.gizmo_move_axis_leg else R.string.gizmo_axis_leg, axisName, leg,
            )
            val degrees = RotationTriangle.ACCESSIBILITY_STEP_DEGREES.toInt()
            val plus = if (sliding) {
                stringResource(R.string.gizmo_move_step_plus, axisName)
            } else {
                stringResource(R.string.gizmo_step_plus, axisName, degrees)
            }
            val minus = if (sliding) {
                stringResource(R.string.gizmo_move_step_minus, axisName)
            } else {
                stringResource(R.string.gizmo_step_minus, axisName, degrees)
            }
            val edgeOn = stringResource(R.string.gizmo_edge_on, axisName)
            val poly = triangle.bandOutline()[edge.ordinal]
            val left = poly.minOf { it.first } + inset
            val top = poly.minOf { it.second } + inset
            val right = poly.maxOf { it.first } + inset
            val bottom = poly.maxOf { it.second } + inset
            val step = RotationTriangle.ACCESSIBILITY_STEP_DEGREES
            Box(
                Modifier
                    .offset { IntOffset(max(0f, left).toInt(), max(0f, top).toInt()) }
                    .size(with(density) { (right - left).toDp() }, with(density) { (bottom - top).toDp() })
                    .testTag("rotationGizmo.${edge.axis.name}")
                    .semantics {
                        contentDescription = named
                        if (unusable) {
                            // An edge-on side is named, says why, and offers no action (never silent).
                            disabled()
                            stateDescription = edgeOn
                        } else {
                            customActions = listOf(
                                CustomAccessibilityAction(plus) {
                                    onStep(edge.axis, step); true
                                },
                                CustomAccessibilityAction(minus) {
                                    onStep(edge.axis, -step); true
                                },
                            )
                        }
                    },
            )
        }
        // The input: a box clipped to the union of the three bands, so nothing else in the gizmo's
        // bounds is hit and canvas strokes through the interior reach the canvas.
        Box(
            Modifier
                .matchParentSize()
                .clip(BandsShape(triangle, inset))
                .testTag("rotationGizmo.input")
                .pointerInput(triangle) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val drag = triangle.beginDrag(down.position.x - inset, down.position.y - inset)
                            ?: return@awaitEachGesture
                        // A side that cannot be used (edge-on under Move) takes no input: the touch is the canvas's.
                        if (drag.edge in viewNow.disabled) return@awaitEachGesture
                        down.consume()
                        activeEdge = drag.edge
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val delta = drag.moveTo(change.position.x - inset, change.position.y - inset)
                                if (delta != 0f && viewNow.slides) {
                                    slide(drag.edge.axis, gizmoSlideTravelPx(delta, triangle.length(drag.edge)))
                                } else if (delta != 0f) {
                                    turn(drag.edge.axis, delta)
                                }
                                change.consume()
                            }
                        } finally {
                            end()
                            activeEdge = null
                        }
                    }
                },
        )
    }
}

/**
 * Puts the triangle in the bottom corner on the brush hand's side, clear of the system gesture areas, the
 * navigation bar and any cutout, whatever the sheet is doing: it does not follow the sheet. It is
 * tucked into the corner, off the rails (the layers rail stops above it). The container takes no pointer
 * input; the triangle's three touch bands do.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun RotationGizmoDock(
    rightHanded: Boolean,
    avoid: () -> androidx.compose.ui.geometry.Rect? = { null },
    /** Told how far the triangle's top is above the container's bottom, in px, whenever it is placed. */
    onOccupied: (Int) -> Unit = {},
    content: @Composable (scale: Float) -> Unit,
) {
    val density = LocalDensity.current
    val gestures = WindowInsets.systemGestures
    val nav = WindowInsets.navigationBarsIgnoringVisibility
    val cutout = WindowInsets.displayCutout
    val margin = with(density) { GizmoEdgeMargin.roundToPx() }
    Box(
        Modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val ld = layoutDirection
                    val at = gizmoCorner(
                        constraints.maxWidth, constraints.maxHeight, placeable.width, placeable.height, rightHanded,
                        left = max(
                            gestures.getLeft(density, ld),
                            max(nav.getLeft(density, ld), cutout.getLeft(density, ld)),
                        ) + margin,
                        right = max(
                            gestures.getRight(density, ld),
                            max(nav.getRight(density, ld), cutout.getRight(density, ld)),
                        ) + margin,
                        bottom = max(gestures.getBottom(density), nav.getBottom(density)) + margin,
                        avoid = avoid(),
                        gap = margin,
                    )
                    onOccupied(constraints.maxHeight - at.y)
                    placeable.place(at)
                }
            }
            .testTag("rotationGizmo.dock"),
    ) { content(GIZMO_DEFAULT_SCALE) }
}


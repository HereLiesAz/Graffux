package com.hereliesaz.graffux

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import com.hereliesaz.graffitixr.common.scene.OrbitStep
import com.hereliesaz.graffitixr.design.GraffuxIcons
import com.hereliesaz.graffitixr.design.R as DesignR
import com.hereliesaz.graffitixr.design.components.AnchoredDropDown
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.InOverlay
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind
import com.hereliesaz.graffitixr.design.components.openSurface
import com.hereliesaz.graffitixr.design.components.screenBounds

/**
 * The non-gesture twins of the 3D-group view gestures: Reset view (the double-tap) and four fixed orbit
 * steps (the two-finger drag). Shown only in a project with a 3D group, as ONE 48dp "View" [RailButton]
 * that opens a small popup holding a 4-way orbit pad with Reset view in its centre. Every control is a
 * 48dp focusable button labelled for TalkBack from string resources.
 *
 * The pad is a light-dismiss open surface in the root layer, placed beside the button: an outside press closes it
 * and goes on to what it landed on (see [ViewPadPopup]). Back dismisses too. An orbit step leaves the pad open so it
 * can be repeated; Reset view closes it. Focus moves into the pad when it opens (and the pad is announced
 * as a pane titled "View controls"), and returns to the View button when it closes. The open state is
 * keyed on [projectId], so a different project starts closed; losing the 3D group removes the button and
 * the pad with it. The orbit steps use the same pivot and pitch clamp as the gesture
 * ([ToolRailActions.onOrbitStep]).
 */
@Suppress("FunctionNaming")
@Composable
internal fun ViewControlButtons(vm: ToolRailActions, projectId: String? = null) {
    var open by remember(projectId) { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(DropRect(0f, 0f, 0f, 0f)) }
    val buttonFocus = remember { FocusRequester() }
    val close = {
        open = false
        runCatching { buttonFocus.requestFocus() }
        Unit
    }
    Box(Modifier.onGloballyPositioned { anchor = it.screenBounds() }) {
        RailButton(
            label = stringResource(DesignR.string.rail_view),
            testTag = "rail.view",
            announceSelected = false,
            modifier = Modifier.focusRequester(buttonFocus),
            onClick = { open = true },
        ) { RailGlyph(GraffuxIcons.RotateView) }
    }
    if (open) ViewPadPopup(vm, anchor, onDismiss = close)
}

/**
 * The View pad, beside [anchor] (the View button, or the menu's View row), as a light-dismiss open surface in the
 * root layer ([InOverlay]) rather than a platform window: a press anywhere outside the pad and its trigger closes it
 * ([onDismiss]) and goes on to whatever it landed on, so one tap both closes the pad and acts. Back closes it too. The
 * pad is placed beside the button and clear of every rail ([AnchoredDropDown]).
 */
@Suppress("FunctionNaming")
@Composable
internal fun ViewPadPopup(vm: ToolRailActions, anchor: DropRect, onDismiss: () -> Unit) {
    val padFocus = remember { FocusRequester() }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    val latestAnchor = rememberUpdatedState(anchor)
    InOverlay {
        AnchoredDropDown(anchor, preferredSide = null) {
            ViewPad(
                vm, padFocus, onReset = onDismiss,
                modifier = Modifier.openSurface(
                    OpenSurfaceKind.LightDismiss, onDismiss, trigger = { latestAnchor.value }, backCloses = false,
                ),
            )
        }
    }
}

/** The orbit pad: up over left / Reset / right over down, so Reset sits where the view is centred. */
@Suppress("FunctionNaming")
@Composable
private fun ViewPad(
    vm: ToolRailActions,
    firstFocus: FocusRequester,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(DesignR.string.rail_view_controls)
    // The pad is composed once the host knows where to put it, so focus moves in when it appears.
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(PadShape)
            .background(RailFill)
            .border(1.dp, RailBorder, PadShape)
            .padding(RailEdgeGap / 2)
            // A tap in the pad's gaps is the pad's, not an outside tap.
            .pointerInput(Unit) { detectTapGestures { } }
            .semantics { paneTitle = title }
            .testTag("rail.view.pad"),
    ) {
        OrbitButton(
            OrbitStep.UP, DesignR.string.rail_orbit_up, "rail.view.orbit.up", vm,
            Modifier.focusRequester(firstFocus),
        )
        Row {
            OrbitButton(OrbitStep.LEFT, DesignR.string.rail_orbit_left, "rail.view.orbit.left", vm)
            RailButton(
                label = stringResource(DesignR.string.rail_reset_view),
                testTag = "rail.view.reset",
                announceSelected = false,
                onClick = { vm.resetViewport(); onReset() },
            ) { RailGlyph(GraffuxIcons.ZoomFit) }
            OrbitButton(OrbitStep.RIGHT, DesignR.string.rail_orbit_right, "rail.view.orbit.right", vm)
        }
        OrbitButton(OrbitStep.DOWN, DesignR.string.rail_orbit_down, "rail.view.orbit.down", vm)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun OrbitButton(
    step: OrbitStep, label: Int, tag: String, vm: ToolRailActions, modifier: Modifier = Modifier,
) {
    // One chevron, turned to point the way the view moves (up is the drawing; the others are rotations).
    val degrees = when (step) {
        OrbitStep.UP -> 0f
        OrbitStep.RIGHT -> RIGHT_DEGREES
        OrbitStep.DOWN -> DOWN_DEGREES
        OrbitStep.LEFT -> LEFT_DEGREES
    }
    RailButton(
        label = stringResource(label), testTag = tag, announceSelected = false, modifier = modifier,
        onClick = { vm.onOrbitStep(step) },
    ) {
        Icon(
            painterResource(GraffuxIcons.ChevronUp),
            contentDescription = null,
            tint = RailInk,
            modifier = Modifier.size(RailGlyphSize).rotate(degrees),
        )
    }
}

private const val RIGHT_DEGREES = 90f
private const val DOWN_DEGREES = 180f
private const val LEFT_DEGREES = 270f

private val PadShape = RoundedCornerShape(PAD_CORNER_DP.dp)
private const val PAD_CORNER_DP = 16

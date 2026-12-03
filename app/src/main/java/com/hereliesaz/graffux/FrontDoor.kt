package com.hereliesaz.graffux

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape
import com.hereliesaz.graffitixr.design.components.RegisterModalSurface
import com.hereliesaz.graffitixr.feature.editor.ProjectGateState

/**
 * Whether the launch lands on the front door rather than the New project form: when the gate is up with no project
 * open ([ProjectGateState.cancellable] false), which is a first run, or the last project having been deleted. A New
 * project over an open project is cancellable and still opens
 * [com.hereliesaz.graffitixr.feature.editor.ProjectGateDialog].
 * (A launch with a project on disk never raises the gate: the editor reopens the most recent one.)
 */
internal fun frontDoorApplies(gate: ProjectGateState): Boolean = !gate.cancellable

/**
 * Whether photos picked at the front door can start the project now: there are some, the door is what is up, and the
 * project is not already being made. Until then they are kept, not dropped.
 */
internal fun frontDoorPhotosReady(pending: List<android.net.Uri>, gate: ProjectGateState?): Boolean =
    pending.isNotEmpty() && gate != null && frontDoorApplies(gate) && gate.busyLabel == null

/** Test tags of [FrontDoor]. */
internal object FrontDoorTags {
    const val PAGE = "frontdoor"
    const val DRAW = "frontdoor.draw"
    const val PHOTO = "frontdoor.photo"
    const val MESSAGES = "frontdoor.messages"
}

/**
 * First run: one line and two ways in, in place of a form of five decisions. [onDraw] starts a blank canvas the size of
 * this screen; [onPhoto] picks image(s) that start the project as layers. While the project is being made ([busy]) both
 * wait. It is a modal surface and takes every pointer press (not keyboard or accessibility focus, which the editor
 * under it never has a reason to hold with no project), so nothing under it is reachable by touch. A failed create
 * (MainActivity's guard warns through [alerts]) is shown here, on the door: the door fills the screen, so a message
 * host under it would never be seen and Draw would appear to do nothing.
 */
@Suppress("FunctionNaming")
@Composable
internal fun FrontDoor(
    busy: Boolean,
    onDraw: () -> Unit,
    onPhoto: () -> Unit,
    modifier: Modifier = Modifier,
    alerts: MessageController? = null,
    okLabel: String = "OK",
    countLabel: (Int) -> String = { "$it times" },
) {
    RegisterModalSurface()
    val title = stringResource(R.string.front_door_line)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Swallow every touch: there is no canvas under this to draw on yet.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
            .safeDrawingPadding()
            .padding(24.dp)
            .semantics { paneTitle = title }
            .testTag(FrontDoorTags.PAGE),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            GraffuxButton(
                text = stringResource(R.string.front_door_draw),
                onClick = onDraw,
                enabled = !busy,
                shape = GraffuxButtonShape.RECTANGLE,
                modifier = Modifier.testTag(FrontDoorTags.DRAW),
            )
            GraffuxButton(
                text = stringResource(R.string.front_door_photo),
                onClick = onPhoto,
                enabled = !busy,
                shape = GraffuxButtonShape.RECTANGLE,
                modifier = Modifier.testTag(FrontDoorTags.PHOTO),
            )
        }
        if (alerts != null) {
            MessageHost(
                controller = alerts,
                okLabel = okLabel,
                countLabel = countLabel,
                modifier = Modifier.align(Alignment.TopCenter).testTag(FrontDoorTags.MESSAGES),
            )
        }
    }
}

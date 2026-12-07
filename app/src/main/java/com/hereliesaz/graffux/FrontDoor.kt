@file:Suppress("LongParameterList")

package com.hereliesaz.graffux

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.hereliesaz.graffitixr.design.theme.Gx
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

/**
 * The photos picked at the front door and whether they have been sent to create the project. Both are saved across
 * process death and move together: a recreated process after the create went out must not send the same photos
 * again into a later new project, and one that never got to send them still holds them for the door.
 */
internal class FrontDoorPhotoState(
    photos: List<android.net.Uri> = emptyList(),
    sent: Boolean = false,
) {
    var photos: List<android.net.Uri> by mutableStateOf(photos)
        private set
    var sent: Boolean by mutableStateOf(sent)
        private set

    /** A fresh pick replaces the last and is due to be sent. */
    fun pick(uris: List<android.net.Uri>) {
        photos = uris
        sent = false
    }

    /** Draw was chosen instead: nothing is kept for the project. */
    fun discard() {
        photos = emptyList()
        sent = false
    }

    /**
     * What to do for [gate] now: the photos to send with the create (and they are marked sent), or null. Once the
     * gate has gone with photos sent, the project exists and they are dropped; with the gate not yet up and nothing
     * sent they wait (the picker can answer before the gate state exists).
     *
     * Deliberately marked sent when handed out, not when the create succeeds: the create is asynchronous and its
     * result does not reach this state, and a mark that waited for it would resend in a loop (or into a later
     * project after process death). The cost is that a failed create keeps the photos but does not resend them on
     * its own; the door stays up with its message, and picking again ([pick]) sends them afresh.
     */
    fun settle(gate: ProjectGateState?): List<android.net.Uri>? {
        if (gate == null && sent) discard()
        val due = !sent && frontDoorPhotosReady(photos, gate)
        if (due) sent = true
        return photos.takeIf { due }
    }

    companion object {
        val Saver: androidx.compose.runtime.saveable.Saver<FrontDoorPhotoState, Any> =
            androidx.compose.runtime.saveable.listSaver(
                save = { listOf(it.sent) + it.photos },
                restore = { saved ->
                    FrontDoorPhotoState(
                        photos = saved.drop(1).map { it as android.net.Uri },
                        sent = saved.first() as Boolean,
                    )
                },
            )
    }
}

/** A [FrontDoorPhotoState] kept across recreation and process death. */
@Composable
internal fun rememberFrontDoorPhotoState(): FrontDoorPhotoState =
    androidx.compose.runtime.saveable.rememberSaveable(saver = FrontDoorPhotoState.Saver) { FrontDoorPhotoState() }

/** Test tags of [FrontDoor]. */
internal object FrontDoorTags {
    const val PAGE = "frontdoor"
    const val DRAW = "frontdoor.draw"
    const val PHOTO = "frontdoor.photo"
    const val MESSAGES = "frontdoor.messages"
}

/**
 * First run: one line and two large ways in (Photo, Blank), in place of a form of five decisions. [onDraw] starts a
 * blank canvas the size of this screen; [onPhoto] picks image(s) that start the project as layers. While the project
 * is being made ([busy]) both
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
                modifier = Modifier.fillMaxWidth().heightIn(min = Gx.Hit.Large).testTag(FrontDoorTags.DRAW),
            )
            GraffuxButton(
                text = stringResource(R.string.front_door_photo),
                onClick = onPhoto,
                enabled = !busy,
                shape = GraffuxButtonShape.RECTANGLE,
                modifier = Modifier.fillMaxWidth().heightIn(min = Gx.Hit.Large).testTag(FrontDoorTags.PHOTO),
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

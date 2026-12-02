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

/** Test tags of [FrontDoor]. */
internal object FrontDoorTags {
    const val PAGE = "frontdoor"
    const val DRAW = "frontdoor.draw"
    const val PHOTO = "frontdoor.photo"
}

/**
 * First run: one line and two ways in, in place of a form of five decisions. [onDraw] starts a blank canvas the size of
 * this screen; [onPhoto] picks image(s) that start the project as layers. While the project is being made ([busy]) both
 * wait. It is a modal surface and takes every touch, so nothing under it (the editor has no project yet) is reachable.
 */
@Suppress("FunctionNaming")
@Composable
internal fun FrontDoor(
    busy: Boolean,
    onDraw: () -> Unit,
    onPhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    RegisterModalSurface()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Swallow every touch: there is no canvas under this to draw on yet.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
            .safeDrawingPadding()
            .padding(24.dp)
            .testTag(FrontDoorTags.PAGE),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Text(
                text = stringResource(R.string.front_door_line),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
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
    }
}

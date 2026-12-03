// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/ProjectGateDialog.kt
package com.hereliesaz.graffitixr.feature.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.ProjectFile
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape
import com.hereliesaz.graffitixr.design.components.RegisterModalSurface
import com.hereliesaz.graffitixr.design.theme.Black
import com.hereliesaz.graffitixr.design.theme.Gx

/**
 * The project dialog: shown whenever there is no project to work in (first launch with no
 * projects) and for File > New. With no project open it is mandatory: taps outside are swallowed and
 * Back does what it does at the app's root (leave the app). Over an open project
 * ([ProjectGateState.cancellable]) it offers Cancel, and Back cancels, returning to that project.
 *
 * Open… opens the system file picker; backing out of the picker returns here. Create makes the
 * project under the typed name. GPU calibration runs in the background while this is open
 * (see gpu/CalibrationCoordinator); the busy state covers its capped tail after the tap.
 *
 * A project is an empty, unbounded workspace, so there is no size to choose: the card asks for a
 * name and, optionally, photos. [onPickImages] opens the host's image picker and [pickedImageCount]
 * reports what it returned, which the host passes to the ViewModel along with the name on Save.
 *
 * The card scrolls its body and keeps Load and Save pinned below it, and lifts above the keyboard,
 * so every field and both actions stay reachable.
 */
@Suppress("FunctionNaming", "LongMethod", "LongParameterList") // Composable naming; one card of sections.
@Composable
fun ProjectGateDialog(
    state: ProjectGateState,
    onLoad: () -> Unit,
    onSave: (name: String) -> Unit,
    pickedImageCount: Int = 0,
    onPickImages: () -> Unit = {},
    onCancel: () -> Unit = {},
    /**
     * Whether Back may cancel. The host turns it off while something outranks the dialog (a running operation), so
     * the dialog's handler, registered after the host's own, does not shadow it.
     */
    backEnabled: Boolean = true,
) {
    if (state.cancellable) BackHandler(enabled = backEnabled, onBack = onCancel)
    RegisterModalSurface()
    // Saveable: a rotation (or process death) on first run must not lose the typed name.
    var name by rememberSaveable(state.defaultName) { mutableStateOf(state.defaultName) }
    val busy = state.busyLabel != null
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Black.copy(alpha = SCRIM_ALPHA))
            // Swallow every touch outside the card: tapping the scrim never dismisses.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
            .imePadding()
            .testTag(TAG_SCRIM),
        contentAlignment = Alignment.Center,
    ) {
        // Dressed like GraffuxAlertDialog: square, translucent surface, outline, no tonal tint.
        Surface(
            shape = RectangleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = SURFACE_ALPHA),
            border = BorderStroke(Gx.Strokes.hair, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier.padding(Gx.Space.s24).widthIn(max = 480.dp).testTag(TAG_DIALOG),
        ) {
            Column(
                modifier = Modifier.padding(Gx.Space.s16).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Gx.Space.s12),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .testTag(TAG_BODY),
                    verticalArrangement = Arrangement.spacedBy(Gx.Space.s12),
                ) {
                    Text(stringResource(R.string.gate_title), style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.gate_project_name)) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().testTag(TAG_NAME),
                    )
                    if (!busy) {
                        GraffuxButton(
                            text = if (pickedImageCount > 0) {
                                stringResource(R.string.gate_images_change, pickedImageCount)
                            } else {
                                stringResource(R.string.gate_import_images)
                            },
                            onClick = onPickImages,
                            shape = GraffuxButtonShape.RECTANGLE,
                            modifier = Modifier.fillMaxWidth().testTag(TAG_IMAGES),
                        )
                    }
                }
                if (busy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Gx.Space.s12),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(Gx.Icon.Medium), strokeWidth = Gx.Space.s2)
                        Text(state.busyLabel.orEmpty(), modifier = Modifier.testTag(TAG_BUSY))
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Gx.Space.s12, Alignment.End),
                    ) {
                        if (state.cancellable) {
                            GraffuxButton(
                                text = stringResource(R.string.gate_cancel),
                                onClick = onCancel,
                                shape = GraffuxButtonShape.RECTANGLE,
                                modifier = Modifier.testTag(TAG_CANCEL),
                            )
                        }
                        GraffuxButton(
                            text = stringResource(R.string.gate_open),
                            onClick = onLoad,
                            shape = GraffuxButtonShape.RECTANGLE,
                            modifier = Modifier.testTag(TAG_LOAD),
                        )
                        GraffuxButton(
                            text = stringResource(R.string.gate_create),
                            onClick = { onSave(ProjectFile.sanitizeName(name)) },
                            shape = GraffuxButtonShape.RECTANGLE,
                            modifier = Modifier.testTag(TAG_SAVE),
                        )
                    }
                }
            }
        }
    }
}

const val TAG_SCRIM = "projectGate.scrim"
const val TAG_DIALOG = "projectGate.dialog"
const val TAG_BODY = "projectGate.body"
const val TAG_NAME = "projectGate.name"
const val TAG_LOAD = "projectGate.load"
const val TAG_SAVE = "projectGate.save"
const val TAG_CANCEL = "projectGate.cancel"
const val TAG_BUSY = "projectGate.busy"
const val TAG_IMAGES = "projectGate.images"
private const val SCRIM_ALPHA = 0.6f

/** GraffuxAlertDialog's (and FloatingWindow's) surface alpha. */
private const val SURFACE_ALPHA = 0.85f

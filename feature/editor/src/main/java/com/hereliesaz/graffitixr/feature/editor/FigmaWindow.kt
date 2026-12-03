// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/FigmaWindow.kt
package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.design.components.selectedBar
import androidx.compose.ui.res.stringResource
import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape
import com.hereliesaz.graffitixr.data.figma.FigmaFrame
import com.hereliesaz.graffitixr.design.components.SurfaceKind
import com.hereliesaz.graffitixr.design.components.ToolSurface
import kotlin.math.roundToInt

/**
 * Import frames from a Figma file. Paste a file link, pick frames, and each arrives as its own
 * layer at the size Figma rendered it.
 *
 * The connect step asks for a Figma **personal access token** rather than running an OAuth sign-in.
 * Figma's OAuth token exchange requires the app's client secret even under PKCE, and a secret inside
 * an APK is extractable — so a proper OAuth flow needs a server to hold it. A token the user creates
 * and can revoke is the honest option until that exists.
 */
@Composable
fun FigmaWindow(
    state: EditorViewModel.FigmaUiState,
    onTokenSubmit: (String) -> Unit,
    onDisconnect: () -> Unit,
    onFileInputChanged: (String) -> Unit,
    onLoadFile: () -> Unit,
    onToggleFrame: (String) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    ToolSurface(kind = SurfaceKind.BROWSER, title = stringResource(R.string.figma_figma), onDismiss = onDismiss) {
        if (!state.isConnected) {
            ConnectSection(isLoading = state.isLoading, error = state.error, onTokenSubmit = onTokenSubmit)
            return@ToolSurface
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.fileInput,
                onValueChange = onFileInputChanged,
                label = { Text(stringResource(R.string.figma_figma_file_link)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onLoadFile() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(Gx.Space.s8))
            GraffuxButton(
                text = stringResource(R.string.figma_open),
                onClick = onLoadFile,
                shape = GraffuxButtonShape.RECTANGLE,
            )
        }

        Spacer(Modifier.height(Gx.Space.s8))

        when {
            state.isLoading -> Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = Gx.Space.s24),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            state.error != null -> Text(
                text = state.error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            state.frames.isEmpty() -> Text(
                text = stringResource(R.string.figma_paste_a_figma_file_link),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            else -> {
                state.fileName?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(Gx.Space.s8))
                }
                // Plain Column, not LazyColumn: this window's content already sits inside
                // ToolSurface's own scrollable Column, and a lazy list nested there is built
                // on SubcomposeLayout -- AzWindow's sizing asks its content for an intrinsic
                // measurement, which Compose refuses to do across a SubcomposeLayout boundary,
                // crashing the instant this window opened. One Figma file's frame list is short
                // enough that virtualization was never buying anything here.
                Column(verticalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
                    state.frames.forEach { frame ->
                        FrameRow(
                            frame = frame,
                            isSelected = frame.id in state.selectedIds,
                            onToggle = { onToggleFrame(frame.id) },
                        )
                    }
                }
                Spacer(Modifier.height(Gx.Space.s8))
                GraffuxButton(
                    text = if (state.selectedIds.isEmpty()) {
                        stringResource(R.string.figma_select_frames_to_import)
                    } else {
                        androidx.compose.ui.res.pluralStringResource(
                            R.plurals.figma_import_frames,
                            state.selectedIds.size,
                            state.selectedIds.size,
                        )
                    },
                    onClick = onImport,
                    shape = GraffuxButtonShape.RECTANGLE,
                )
            }
        }

        Spacer(Modifier.height(Gx.Space.s8))
        GraffuxButton(
            text = stringResource(R.string.figma_disconnect),
            onClick = onDisconnect,
            shape = GraffuxButtonShape.RECTANGLE,
        )
    }
}

@Composable
private fun ConnectSection(isLoading: Boolean, error: String?, onTokenSubmit: (String) -> Unit) {
    var token by remember { mutableStateOf("") }

    Text(
        stringResource(R.string.figma_token_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Gx.Space.s8))
    OutlinedTextField(
        value = token,
        onValueChange = { token = it },
        label = { Text(stringResource(R.string.figma_personal_access_token)) },
        singleLine = true,
        // The token grants full account access, so it's masked like any other credential.
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onTokenSubmit(token) }),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(Gx.Space.s8))
    if (isLoading) {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = Gx.Space.s12), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        GraffuxButton(
            text = stringResource(R.string.figma_connect),
            onClick = { onTokenSubmit(token) },
            shape = GraffuxButtonShape.RECTANGLE,
        )
    }
    error?.let {
        Spacer(Modifier.height(Gx.Space.s8))
        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun FrameRow(frame: FigmaFrame, isSelected: Boolean, onToggle: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                } else {
                    Color.Transparent
                },
                shape = Gx.Corner.Control,
            )
            .selectedBar(isSelected)
            .clickable(onClick = onToggle)
            .padding(horizontal = Gx.Space.s8, vertical = Gx.Space.s8),
    ) {
        Column {
            Text(
                frame.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${frame.pageName} · ${frame.width.roundToInt()}×${frame.height.roundToInt()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

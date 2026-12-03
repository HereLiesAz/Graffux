package com.hereliesaz.graffux

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.hereliesaz.graffitixr.common.model.GraffitiProject
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind
import com.hereliesaz.graffitixr.design.components.openSurface
import com.hereliesaz.graffitixr.design.theme.Gx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Test tags of [NewProjectSheet]. */
internal object NewProjectTags {
    const val SHEET = "newsheet"
    const val RECENT = "newsheet.recent"
    const val MORE = "newsheet.more"

    fun preset(preset: NewProjectPreset): String = "newsheet.preset.${preset.name}"

    fun recent(projectId: String): String = "newsheet.recent.$projectId"
}

/** What the New sheet can do; the host decides how each is carried out. */
internal data class NewProjectActions(
    val onPreset: (NewProjectPreset) -> Unit,
    val onOpenRecent: (String) -> Unit,
    val onMoreOptions: () -> Unit,
    val onDismiss: () -> Unit,
)

/**
 * The short sheet from the logo's New: the Recent strip (newest first, [recent] already filtered to live projects),
 * three presets, and More options, which keeps the full form. It is an [OpenSurfaceKind.LightDismiss] surface whose
 * Back is answered by [BackOwner.NEW_SHEET], so Back closes the sheet only, whatever is open behind it.
 */
@Suppress("FunctionNaming")
@Composable
internal fun NewProjectSheet(
    recent: List<GraffitiProject>,
    actions: NewProjectActions,
    modifier: Modifier = Modifier,
) {
    OwnedBackHandler(BackOwner.NEW_SHEET, onBack = actions.onDismiss)
    val title = stringResource(R.string.new_sheet_title)
    Box(modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Gx.Space.s12),
            modifier = Modifier
                .fillMaxWidth()
                .openSurface(OpenSurfaceKind.LightDismiss, actions.onDismiss, backCloses = false)
                .background(MaterialTheme.colorScheme.surface)
                .border(Gx.Strokes.hair, MaterialTheme.colorScheme.onSurface)
                // The sheet keeps the presses that land on it: nothing under it is drawn on through it.
                .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
                .padding(Gx.Space.s16)
                .semantics { paneTitle = title }
                .testTag(NewProjectTags.SHEET),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (recent.isNotEmpty()) RecentStrip(recent, actions.onOpenRecent)
            PresetRow(actions.onPreset)
            GraffuxButton(
                text = stringResource(R.string.new_sheet_more),
                onClick = actions.onMoreOptions,
                modifier = Modifier.fillMaxWidth().heightIn(min = Gx.Hit.Min).testTag(NewProjectTags.MORE),
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun PresetRow(onPreset: (NewProjectPreset) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8), modifier = Modifier.fillMaxWidth()) {
        for (preset in NewProjectPreset.entries) {
            GraffuxButton(
                text = stringResource(presetLabel(preset)),
                onClick = { onPreset(preset) },
                modifier = Modifier.weight(1f).heightIn(min = Gx.Hit.Large).testTag(NewProjectTags.preset(preset)),
            )
        }
    }
}

private fun presetLabel(preset: NewProjectPreset): Int = when (preset) {
    NewProjectPreset.SCREEN -> R.string.new_sheet_preset_screen
    NewProjectPreset.SQUARE -> R.string.new_sheet_preset_square
    NewProjectPreset.WALL_POSTER -> R.string.new_sheet_preset_wall
}

@Suppress("FunctionNaming")
@Composable
private fun RecentStrip(recent: List<GraffitiProject>, onOpen: (String) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Gx.Space.s4),
        modifier = Modifier.testTag(NewProjectTags.RECENT),
    ) {
        Text(
            text = stringResource(R.string.new_sheet_recent),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Gx.Space.s8), modifier = Modifier.fillMaxWidth()) {
            for (project in recent) {
                RecentCard(project, onOpen, Modifier.weight(1f))
            }
            // A short list keeps every card the same width rather than stretching the few it has.
            repeat(RECENT_LIMIT - recent.size) { Box(Modifier.weight(1f)) }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun RecentCard(project: GraffitiProject, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val path = project.thumbnailUri?.path
    val thumbnail: ImageBitmap? by produceState<ImageBitmap?>(initialValue = null, path) {
        value = path?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(it)?.asImageBitmap() } }
    }
    val label = stringResource(R.string.new_sheet_open_recent, project.name)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .heightIn(min = Gx.Hit.Min)
            .clickable(role = Role.Button) { onOpen(project.id) }
            .semantics { contentDescription = label }
            .testTag(NewProjectTags.recent(project.id)),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            thumbnail?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop) }
        }
        Text(
            text = project.name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.azphalt.Contribution
import com.hereliesaz.graffitixr.data.azphalt.InstalledExtension
import com.hereliesaz.graffitixr.design.theme.Gx

/** Share of the screen height an extension panel's scrolling viewport may occupy. */
internal const val PANEL_MAX_HEIGHT_FRACTION = 0.5f

/**
 * Installed extensions, with a second level for the ones that offer more than one thing to run.
 * A code extension can declare several `contributes.filters`/`.tools`/`.commands`, each its own
 * entry point — tapping the extension used to always run one fixed (and, for a multi-contribution
 * manifest with no top-level entry, sometimes silently no) action; [activeExtension] non-null means
 * this is now showing that extension's own list instead, so the user actually picks which one runs.
 */
@Composable
fun ExtensionsPanel(
    extensions: List<InstalledExtension>,
    activeExtension: InstalledExtension?,
    contributionsOf: (InstalledExtension) -> List<Pair<String, Contribution>>,
    onSelect: (String) -> Unit,
    onSelectContribution: (String, Contribution) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    // The editor overlays this panel in a wrap-content Column. Give its lazy list a
    // finite viewport even when the host has no maximum height constraint.
    val listMaxHeight = LocalConfiguration.current.screenHeightDp.dp * PANEL_MAX_HEIGHT_FRACTION
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (activeExtension != null) {
                    Text(
                        "‹",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.clickable { onBack() }.padding(end = Gx.Space.s8),
                    )
                }
                Text(
                    activeExtension?.manifest?.name ?: "Extensions",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                "Close",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable { onClose() }
                    .padding(Gx.Space.s8)
            )
        }

        if (activeExtension != null) {
            val contributions = contributionsOf(activeExtension)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = listMaxHeight)) {
                items(contributions) { (kindLabel, contribution) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectContribution(activeExtension.id, contribution) }
                            .padding(vertical = Gx.Space.s12, horizontal = Gx.Space.s4),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                contribution.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                kindLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        } else if (extensions.isEmpty()) {
            Text(
                "No code extensions installed.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = Gx.Space.s16)
            )
        } else {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = listMaxHeight)) {
                items(extensions) { extension ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(extension.id) }
                            .padding(vertical = Gx.Space.s12, horizontal = Gx.Space.s4),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = extension.manifest.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            val description = extension.manifest.description
                            if (!description.isNullOrBlank()) {
                                Text(
                                    text = description,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

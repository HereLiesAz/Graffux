@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.scene.SurfaceParse
import com.hereliesaz.graffitixr.common.scene.SurfacePayload
import com.hereliesaz.graffitixr.common.scene.SurfacePrimitives
import com.hereliesaz.graffitixr.common.scene.SurfaceRevolve
import com.hereliesaz.graffitixr.data.azphalt.ExtensionRepository
import com.hereliesaz.graffitixr.data.azphalt.ExtensionRepository.InstalledSurfaceAsset
import com.hereliesaz.graffitixr.design.components.SurfaceKind
import com.hereliesaz.graffitixr.design.components.ToolSurface
import com.hereliesaz.graffitixr.design.theme.Gx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Insert surface": the ready-made surfaces of installed packs of surfaces, each with its front outline.
 * Tapping one inserts it as a new group ([EditorViewModel.onInsertInstalledSurface]) and closes the picker.
 * Reached from the 3D toolbox. A plain Column, as in [BlendModePicker]: the window already scrolls.
 */
@Composable
fun SurfacePicker(vm: EditorViewModel, onDismiss: () -> Unit) {
    val inventory by vm.surfaceInventory.collectAsState(initial = ExtensionRepository.SurfaceInventory.Scanning)
    val items = (inventory as? ExtensionRepository.SurfaceInventory.Ready)?.items.orEmpty()
    ToolSurface(kind = SurfaceKind.PICKER, title = "Insert surface", onDismiss = onDismiss) {
        BuiltInShapes(vm, onDismiss)
        if (inventory is ExtensionRepository.SurfaceInventory.Scanning) {
            Text(
                "Looking for installed surfaces\u2026",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = Gx.Space.s12).testTag("surface.picker.scanning"),
            )
        } else if (items.isEmpty()) {
            Text(
                "No surfaces installed. Open the drop-down menu, choose Add-ons, install a pack of surfaces, " +
                    "then insert one here.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = Gx.Space.s12).testTag("surface.picker.empty"),
            )
        } else {
            Column {
                items.forEach { item ->
                    SurfaceRow(vm, item) {
                        vm.onInsertInstalledSurface(item.extensionId, item.assetIndex)
                        onDismiss()
                    }
                }
            }
        }
    }
}

/** Built-in shapes (cube, cone, sphere, torus) ahead of any pack's surfaces. */
@Composable
private fun BuiltInShapes(vm: EditorViewModel, onDismiss: () -> Unit) {
    Column {
        SurfacePrimitives.Kind.values().forEach { kind ->
            ShapeRow(kind.label, "Built in", SurfacePrimitives.of(kind), "surface.picker.builtin.${kind.name.lowercase()}") {
                vm.onInsertSurface(SurfacePrimitives.of(kind))
                onDismiss()
            }
        }
        RevolveRow(vm, onDismiss)
        val torus = (SurfaceRevolve.torus("Torus", TORUS_MAJOR, TORUS_MINOR) as? SurfaceParse.Ok)?.payload
        if (torus != null) {
            ShapeRow(torus.name, "Built in, revolved", torus, "surface.picker.builtin.torus") {
                vm.onInsertSurface(torus)
                onDismiss()
            }
        }
    }
}

@Composable
private fun RevolveRow(vm: EditorViewModel, onDismiss: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable { vm.onOpenRevolve(); onDismiss() }
            .padding(vertical = Gx.Space.s8).testTag("surface.picker.revolve"),
    ) {
        Text(androidx.compose.ui.res.stringResource(R.string.revolve_row), style = MaterialTheme.typography.bodyLarge)
        Text(
            androidx.compose.ui.res.stringResource(R.string.revolve_row_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val TORUS_MAJOR = 0.3f
private const val TORUS_MINOR = 0.12f

@Composable
private fun ShapeRow(title: String, subtitle: String, payload: SurfacePayload, tag: String, onPick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onPick).padding(vertical = Gx.Space.s8).testTag(tag),
    ) {
        OutlineThumb(payload)
        Column(Modifier.padding(start = Gx.Space.s12)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OutlineThumb(payload: SurfacePayload?) {
    val line = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(56.dp)) {
        val pts = payload?.front ?: return@Canvas
        val pad = 6.dp.toPx()
        val k = size.minDimension - 2 * pad
        val path = Path()
        pts.forEachIndexed { i, (x, y) ->
            val o = Offset(pad + x * k, pad + y * k)
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        if (SurfacePayload.isClosedOutline(pts)) path.close()
        drawPath(path, line, style = Stroke(width = Gx.Space.s2.toPx()))
    }
}

@Composable
private fun SurfaceRow(vm: EditorViewModel, item: InstalledSurfaceAsset, onPick: () -> Unit) {
    // Read off the main thread; a payload that fails validation shows no outline and says why on insert.
    val parsed by produceState<SurfaceParse?>(null, item) {
        value = withContext(Dispatchers.IO) { vm.loadInstalledSurface(item.extensionId, item.assetIndex) }
    }
    val payload = (parsed as? SurfaceParse.Ok)?.payload
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPick)
            .padding(vertical = Gx.Space.s8)
            .testTag("surface.picker.item"),
    ) {
        OutlineThumb(payload)
        Column(Modifier.padding(start = Gx.Space.s12)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (parsed is SurfaceParse.Rejected) "Can't be used" else item.packName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

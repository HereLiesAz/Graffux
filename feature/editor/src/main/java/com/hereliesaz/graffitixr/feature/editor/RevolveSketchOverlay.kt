@file:Suppress("NestedBlockDepth", "MatchingDeclarationName")

package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.model.EditorUiState
import com.hereliesaz.graffitixr.common.scene.RevolveSketch
import com.hereliesaz.graffitixr.common.scene.SurfaceParse

/** Test tags of the revolve sketch. */
internal object RevolveTags {
    const val OVERLAY = "revolve.overlay"
    const val NEXT = "revolve.next"
    const val BACK = "revolve.back"
    const val INSERT = "revolve.insert"
    const val CANCEL = "revolve.cancel"
}

/**
 * The revolve guide (spec/revolve-guide.md): the whole canvas takes a drag to draw the profile, then a tap or drag to
 * place the vertical axis, and Insert adds the lathe as a new group ([EditorViewModel.onInsertSurface]). Shown only
 * while [EditorUiState.revolveOpen]; while open it owns the touch, so nothing else is painted.
 */
@Suppress("FunctionNaming", "LongMethod")
@Composable
internal fun RevolveSketchOverlay(state: EditorUiState, vm: EditorViewModel, modifier: Modifier = Modifier) {
    if (!state.revolveOpen) return
    val profile = remember { mutableStateListOf<Offset>() }
    var axisX by remember { mutableStateOf<Float?>(null) }
    var placingAxis by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var rejected by remember { mutableStateOf<String?>(null) }
    val line = Color.White
    Box(modifier.testTag(RevolveTags.OVERLAY).onSizeChanged { size = it }) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(placingAxis) {
                    if (placingAxis) {
                        detectTapGestures { axisX = it.x }
                    }
                }
                .pointerInput(placingAxis) {
                    if (placingAxis) {
                        detectDragGestures { change, _ -> axisX = change.position.x }
                    } else {
                        detectDragGestures(
                            onDragStart = { profile.clear(); profile.add(it) },
                            onDrag = { change, _ -> profile.add(change.position) },
                        )
                    }
                },
        ) {
            drawSketch(this, profile, axisX, line)
        }
        Surface(
            color = Color.Black,
            contentColor = Color.White,
            border = BorderStroke(1.dp, Color(BAR_BORDER)),
            modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 72.dp)
                .fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    rejected?.let { stringResource(R.string.revolve_rejected, it) }
                        ?: stringResource(
                            if (placingAxis) R.string.revolve_axis_prompt else R.string.revolve_draw_prompt,
                        ),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!placingAxis) {
                        TextButton(
                            onClick = { placingAxis = true; rejected = null },
                            enabled = profile.size >= 2,
                            modifier = Modifier.testTag(RevolveTags.NEXT),
                        ) { Text(stringResource(R.string.revolve_next)) }
                    } else {
                        TextButton(
                            onClick = { placingAxis = false; axisX = null; profile.clear() },
                            modifier = Modifier.testTag(RevolveTags.BACK),
                        ) { Text(stringResource(R.string.revolve_back)) }
                        TextButton(
                            onClick = {
                                val ax = axisX
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val points = profile.map { p -> p.x to p.y }
                                val parsed = ax?.let { RevolveSketch.build("Revolved", points, it, w, h) }
                                when (parsed) {
                                    is SurfaceParse.Ok -> { vm.onInsertSurface(parsed.payload); vm.onCloseRevolve() }
                                    is SurfaceParse.Rejected -> rejected = parsed.reason
                                    null -> Unit
                                }
                            },
                            enabled = axisX != null,
                            modifier = Modifier.testTag(RevolveTags.INSERT),
                        ) { Text(stringResource(R.string.revolve_insert)) }
                    }
                    TextButton(onClick = vm::onCloseRevolve, modifier = Modifier.testTag(RevolveTags.CANCEL)) {
                        Text(stringResource(R.string.revolve_cancel))
                    }
                }
            }
        }
    }
}

/** Draws the profile polyline and the axis. */
private fun drawSketch(
    scope: androidx.compose.ui.graphics.drawscope.DrawScope,
    profile: List<Offset>,
    axisX: Float?,
    line: Color,
) {
    with(scope) {
        if (profile.size >= 2) {
            val path = Path().apply {
                moveTo(profile.first().x, profile.first().y)
                profile.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(path, line, style = Stroke(width = 2.dp.toPx()))
        }
        axisX?.let { drawLine(line, Offset(it, 0f), Offset(it, size.height), strokeWidth = 1.dp.toPx()) }
    }
}

private const val BAR_BORDER = 0xFF444444

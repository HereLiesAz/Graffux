package com.hereliesaz.graffitixr.common.model

import androidx.compose.ui.geometry.Offset

/**
 * What reopening a project puts back (spec/chrome-restructure.md, stage 3): the active tool, the brush size and the
 * canvas view as they were when the project was last closed or backgrounded. Kept per project id in app-private
 * settings, never in the `.fux`. [toolName] is a [Tool] name (a name survives a reorder; an unknown one falls back).
 */
data class ProjectSession(
    val toolName: String,
    val brushSize: Float,
    val zoom: Float,
    val offsetX: Float,
    val offsetY: Float,
    val rotation: Float,
) {
    val offset: Offset get() = Offset(offsetX, offsetY)

    companion object {
        /** The session a project with nothing stored opens with: the baseline tool, default size and view. */
        val DEFAULT = ProjectSession(
            toolName = Tool.NONE.name,
            brushSize = 50f,
            zoom = 1f,
            offsetX = CanvasViewport.DEFAULT_OFFSET.x,
            offsetY = CanvasViewport.DEFAULT_OFFSET.y,
            rotation = 0f,
        )
    }
}

/** The text form of a [ProjectSession], one `|`-separated line led by a version tag. */
object ProjectSessionCodec {
    private const val TAG = "v1"

    fun encode(s: ProjectSession): String =
        listOf(TAG, s.toolName, s.brushSize, s.zoom, s.offsetX, s.offsetY, s.rotation).joinToString("|")

    /** The session [text] holds, or null when it is absent, from another version, or damaged in any field. */
    fun decode(text: String?): ProjectSession? {
        if (text.isNullOrBlank()) return null
        val p = text.split('|')
        if (p.size != 7 || p[0] != TAG || p[1].isEmpty()) return null
        val n = p.drop(2).map { it.toFloatOrNull()?.takeIf { v -> v.isFinite() } ?: return null }
        return ProjectSession(p[1], n[0], n[1], n[2], n[3], n[4])
    }
}

/** What [resolveSession] decided to apply. */
data class ResolvedSession(val tool: Tool, val brushSize: Float, val zoom: Float, val offset: Offset, val rotation: Float)

/** Tools that paint into the active layer's pixels, so need a layer that takes paint. */
private fun Tool.paintsActiveLayer(): Boolean = when (this) {
    Tool.NONE, Tool.PEN, Tool.FRAME, Tool.SELECT, Tool.TEXT -> false
    else -> true
}

/**
 * Turns a stored [session] into what to apply to a project whose layers are [layers] (active one [activeLayerId]) and
 * whose artboard is [docWidth] x [docHeight] on a canvas of [canvasWidth] x [canvasHeight] pixels (0 when not measured
 * yet). A tool that no longer exists, or a paint tool with no layer to paint on, becomes [Tool.NONE]; the zoom and size
 * are clamped to their ranges and the view is pulled back so some of the artboard stays on screen.
 */
fun resolveSession(
    session: ProjectSession,
    layers: List<Layer>,
    activeLayerId: String?,
    docWidth: Int,
    docHeight: Int,
    canvasWidth: Int = 0,
    canvasHeight: Int = 0,
): ResolvedSession {
    val stored = Tool.entries.firstOrNull { it.name == session.toolName } ?: Tool.NONE
    val active = layers.firstOrNull { it.id == activeLayerId }
    val takesPaint = active != null && active.isVisible && !active.isAdjustment && !active.isContainer
    val tool = if (stored.paintsActiveLayer() && !takesPaint) Tool.NONE else stored

    val zoom = session.zoom.coerceIn(0.1f, 10f)
    val artW = docWidth.coerceAtLeast(1) * zoom
    val artH = docHeight.coerceAtLeast(1) * zoom
    val viewW = if (canvasWidth > 0) canvasWidth.toFloat() else artW
    val viewH = if (canvasHeight > 0) canvasHeight.toFloat() else artH
    val keep = minOf(MIN_VISIBLE_PX, artW, artH, viewW, viewH)
    val x = session.offsetX.coerceIn(keep - artW, viewW - keep)
    val y = session.offsetY.coerceIn(keep - artH, viewH - keep)
    return ResolvedSession(tool, session.brushSize.coerceIn(1f, 200f), zoom, Offset(x, y), session.rotation % 360f)
}

private const val MIN_VISIBLE_PX = 48f

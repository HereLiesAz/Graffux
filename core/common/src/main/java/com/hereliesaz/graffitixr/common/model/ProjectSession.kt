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
    private const val SEPARATOR = '|'
    private const val FIELD_COUNT = 7
    private const val TOOL_FIELD = 1
    private const val NUMBER_FIELDS_FROM = 2
    private const val NUMBER_COUNT = 5
    private const val NUMBER_ZOOM = 1
    private const val NUMBER_OFFSET_X = 2
    private const val NUMBER_OFFSET_Y = 3

    fun encode(s: ProjectSession): String =
        listOf(TAG, s.toolName, s.brushSize, s.zoom, s.offsetX, s.offsetY, s.rotation).joinToString("$SEPARATOR")

    /** The session [text] holds, or null when it is absent, from another version, or damaged in any field. */
    fun decode(text: String?): ProjectSession? {
        val parts = text?.split(SEPARATOR)
            ?.takeIf { it.size == FIELD_COUNT && it.first() == TAG && it[TOOL_FIELD].isNotEmpty() }
        val numbers = parts?.drop(NUMBER_FIELDS_FROM)
            ?.mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite) }
            ?.takeIf { it.size == NUMBER_COUNT }
        return if (parts == null || numbers == null) {
            null
        } else {
            ProjectSession(
                toolName = parts[TOOL_FIELD],
                brushSize = numbers.first(),
                zoom = numbers.elementAt(NUMBER_ZOOM),
                offsetX = numbers.elementAt(NUMBER_OFFSET_X),
                offsetY = numbers.elementAt(NUMBER_OFFSET_Y),
                rotation = numbers.last(),
            )
        }
    }
}

/** What [resolveSession] decided to apply. */
data class ResolvedSession(
    val tool: Tool,
    val brushSize: Float,
    val zoom: Float,
    val offset: Offset,
    val rotation: Float,
)

private const val MIN_ZOOM = 0.1f
private const val MAX_ZOOM = 10f
private const val MIN_BRUSH_SIZE = 1f
private const val MAX_BRUSH_SIZE = 200f
private const val FULL_TURN = 360f

/** Tools that paint into the active layer's pixels, so need a layer that takes paint. */
private fun Tool.paintsActiveLayer(): Boolean = when (this) {
    Tool.NONE, Tool.PEN, Tool.FRAME, Tool.SELECT, Tool.TEXT, Tool.MOVE, Tool.TRANSFORM -> false
    else -> true
}

/** Whether this (the active layer, or null for none) is a layer a paint tool can paint into. */
fun Layer?.takesPaint(): Boolean = this != null && isVisible && !isAdjustment && !isContainer

/**
 * Turns a stored [session] into what to apply to a project whose active layer [takesPaint] or not. A tool that no
 * longer exists, or a paint tool with no layer to paint on, becomes [Tool.NONE]; the zoom and size are clamped to
 * their ranges. The view offset is restored as stored: the workspace is infinite (spec/infinite-workspace.md), so
 * there is no artboard or canvas to pull it back toward.
 */
fun resolveSession(session: ProjectSession, takesPaint: Boolean): ResolvedSession {
    val stored = Tool.entries.firstOrNull { it.name == session.toolName } ?: Tool.NONE
    val tool = if (stored.paintsActiveLayer() && !takesPaint) Tool.NONE else stored
    return ResolvedSession(
        tool,
        session.brushSize.coerceIn(MIN_BRUSH_SIZE, MAX_BRUSH_SIZE),
        session.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM),
        session.offset,
        session.rotation % FULL_TURN,
    )
}

@file:Suppress("MagicNumber")

package com.hereliesaz.graffitixr.common.guides

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The list operations on a project's guides, pure so the reducer stays one line per intent and the rules (the cap,
 * unique ids, no edit of what is not there) are tested without the editor.
 */
object GuideOps {
    /** [guides] with [guide] added, unless the project is at [DrawingGuide.MAX_GUIDES] or the id is already taken. */
    fun add(guides: List<DrawingGuide>, guide: DrawingGuide): List<DrawingGuide> =
        if (guides.size >= DrawingGuide.MAX_GUIDES || guides.any { it.id == guide.id }) guides else guides + guide

    /** [guides] with the guide of [updated]'s id replaced; unchanged when there is none. */
    fun update(guides: List<DrawingGuide>, updated: DrawingGuide): List<DrawingGuide> =
        if (guides.none { it.id == updated.id }) guides else guides.map { if (it.id == updated.id) updated else it }

    fun remove(guides: List<DrawingGuide>, id: String): List<DrawingGuide> = guides.filterNot { it.id == id }

    /** [guides] with [id]'s visibility flipped. */
    fun toggleVisible(guides: List<DrawingGuide>, id: String): List<DrawingGuide> =
        guides.map { if (it.id == id) it.copy(visible = !it.visible) else it }

    /**
     * A project's guides as read: bounded to [DrawingGuide.MAX_GUIDES], repeated ids dropped (the first kept), and a
     * non-finite number replaced by 0 so a hand-edited or damaged file can never put NaN into the snap loop.
     */
    fun sanitized(raw: List<DrawingGuide>): List<DrawingGuide> {
        val seen = HashSet<String>()
        return raw.filter { seen.add(it.id) }.take(DrawingGuide.MAX_GUIDES).map { g ->
            fun f(v: Float) = if (v.isFinite()) v else 0f
            g.copy(x = f(g.x), y = f(g.y), x2 = f(g.x2), y2 = f(g.y2), a = f(g.a), b = f(g.b), angle = f(g.angle))
        }
    }

    /**
     * [g] carried through the camera: a world-space guide as it sits on the screen, for
     * `screen = offset + zoom * R(rot) * world`
     * (the editor's forward view map). Positions, radii and angles all follow, so the snapper can work in pixels.
     */
    fun toScreen(g: DrawingGuide, offsetX: Float, offsetY: Float, zoom: Float, rotationDeg: Float): DrawingGuide {
        val r = rotationDeg * (PI.toFloat() / 180f)
        val c = cos(r)
        val s = sin(r)
        fun px(x: Float, y: Float) = offsetX + zoom * (x * c - y * s)
        fun py(x: Float, y: Float) = offsetY + zoom * (x * s + y * c)
        return g.copy(
            x = px(g.x, g.y), y = py(g.x, g.y),
            x2 = px(g.x2, g.y2), y2 = py(g.x2, g.y2),
            a = g.a * zoom, b = g.b * zoom,
            angle = g.angle + rotationDeg,
        )
    }
}

package com.hereliesaz.graffitixr.common.guides

import kotlinx.serialization.Serializable

/**
 * What a [DrawingGuide] is. [key] is the stored spelling and never changes meaning; a kind this build does not know
 * is kept as it was read (see [DrawingGuide.kind]) and simply does nothing, so a project written by a later build
 * still opens and saves without losing it.
 *
 * [constrains] says how the guide acts on a stroke (spec/drawing-guides.md): a CURVE guide pulls a stroke that starts
 * near it onto itself; a DIRECTIONS guide is ambient, offering a family of straight directions a stroke can lock to.
 */
enum class GuideKind(val key: String, val constrains: Constraint) {
    /** An infinite straight line through a point, at an angle (vertical by default). */
    AXIS_LINE("axis", Constraint.CURVE),

    /** A (rotatable) ellipse outline. */
    ELLIPSE("ellipse", Constraint.CURVE),

    /** A straightedge: a finite segment, the stroke clamped to its ends. */
    RULER("ruler", Constraint.CURVE),

    /** One-point perspective: a vanishing point; strokes lock to a ray to it, the vertical or the horizontal. */
    PERSPECTIVE_1("persp1", Constraint.DIRECTIONS),

    /** Two-point perspective: two vanishing points; strokes lock to a ray to either, or the vertical. */
    PERSPECTIVE_2("persp2", Constraint.DIRECTIONS),

    /** Isometric: strokes lock to the vertical or either 30-degree axis. */
    ISOMETRIC("iso", Constraint.DIRECTIONS),
    ;

    enum class Constraint { CURVE, DIRECTIONS }

    companion object {
        fun ofKey(key: String): GuideKind? = entries.firstOrNull { it.key == key }
    }
}

/**
 * One drawing guide, in the editor's world (container) space. Stored flat, one class for every kind, so a guide from
 * a later build with a [kind] this one has never heard of still round-trips through project.json; the meaning of the
 * fields is per kind:
 *
 * | kind | (x, y) | (x2, y2) | a, b | angle |
 * |---|---|---|---|---|
 * | `axis` | a point on the line | unused | unused | the line's angle in degrees, 90 = vertical (y grows down) |
 * | `ellipse` | the centre | unused | the x and y radii | the rotation in degrees |
 * | `ruler` | one end | the other end | unused | unused |
 * | `persp1` | the vanishing point | unused | unused | unused |
 * | `persp2` | the left vanishing point | the right one | unused | unused |
 * | `iso` | where the axes are drawn from | unused | unused | unused |
 *
 * Pure data: no Android or Compose types, so every rule about guides is JVM-tested.
 */
@Serializable
data class DrawingGuide(
    val id: String,
    val kind: String,
    val visible: Boolean = true,
    val x: Float = 0f,
    val y: Float = 0f,
    val x2: Float = 0f,
    val y2: Float = 0f,
    val a: Float = 0f,
    val b: Float = 0f,
    val angle: Float = 0f,
) {
    /** The kind this build understands, or null for one it does not (the guide is then inert but kept). */
    val type: GuideKind? get() = GuideKind.ofKey(kind)

    companion object {
        /** The most guides a project holds; further adds are ignored (keeps the overlay and the snap loop cheap). */
        const val MAX_GUIDES = 24

        /**
         * A new guide of [kind] centred on ([cx], [cy]) and sized to [extent] (the shorter side of what the user sees,
         * in world units), so it appears whole in the middle of the view.
         */
        fun create(id: String, kind: GuideKind, cx: Float, cy: Float, extent: Float): DrawingGuide {
            val e = extent.coerceAtLeast(MIN_EXTENT)
            return when (kind) {
                GuideKind.AXIS_LINE -> DrawingGuide(id, kind.key, x = cx, y = cy, angle = 90f)
                GuideKind.ELLIPSE -> DrawingGuide(id, kind.key, x = cx, y = cy, a = e * 0.35f, b = e * 0.22f)
                GuideKind.RULER -> DrawingGuide(id, kind.key, x = cx - e * 0.35f, y = cy, x2 = cx + e * 0.35f, y2 = cy)
                GuideKind.PERSPECTIVE_1 -> DrawingGuide(id, kind.key, x = cx, y = cy)
                GuideKind.PERSPECTIVE_2 ->
                    DrawingGuide(id, kind.key, x = cx - e * 0.6f, y = cy, x2 = cx + e * 0.6f, y2 = cy)
                GuideKind.ISOMETRIC -> DrawingGuide(id, kind.key, x = cx, y = cy)
            }
        }

        private const val MIN_EXTENT = 8f
    }
}

package com.hereliesaz.graffitixr.common.scene

import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.model.isContainer
import kotlin.math.max
import kotlin.math.min

/**
 * The scene-space pose of a plane that sits under the groups in [chain] (outermost first) and has [this] as its own
 * pose: the decomposition of `chainModel(chain + this)`. Null when the composition cannot be written as a [PlanePose]
 * (a group stretched on one axis under a turned child shears it, see [SceneMath.decompose]).
 */
fun PlanePose.inScene(chain: List<PlanePose>, extent: LayerExtent): PlanePose? =
    SceneMath.decompose(SceneMath.chainModel(chain + this, extent), extent.width, extent.height)

/**
 * [this], a pose in scene space (a world pose), re-expressed under the groups in [parentChain] (outermost first): the
 * pose `p` with `chainModel(parentChain + p)` equal to `model(this)`, that is
 * `inverse(chainModel(parentChain)) * model(this)`. An empty [parentChain] returns [this]. Null when the parent chain
 * is singular or the result is not a pose.
 */
fun PlanePose.inParent(parentChain: List<PlanePose>, extent: LayerExtent): PlanePose? {
    if (parentChain.isEmpty()) return this
    return SceneMath.chainModel(parentChain, extent).inverse()?.let { inverse ->
        SceneMath.decompose(inverse * SceneMath.model(this, extent), extent.width, extent.height)
    }
}

/**
 * [this], a pose under the groups [from] (outermost first), re-expressed under the groups [to] so that the plane stays
 * exactly where it is in scene space: `inverse(chainModel(to)) * chainModel(from) * model(this)`. The duplicate of a
 * layer into a new group uses it, so the copy does not jump when its parent changes. Null when the result is not a pose
 * (see [SceneMath.decompose]) or [to] is singular; the caller then keeps the pose as it is.
 */
fun PlanePose.reparented(from: List<PlanePose>, to: List<PlanePose>, extent: LayerExtent): PlanePose? {
    val world = SceneMath.chainModel(from, extent) * SceneMath.model(this, extent)
    return SceneMath.chainModel(to, extent).inverse()?.let { inverse ->
        SceneMath.decompose(inverse * world, extent.width, extent.height)
    }
}

/** An axis-aligned box in scene space. */
data class SceneBox(
    val minX: Float,
    val minY: Float,
    val minZ: Float,
    val maxX: Float,
    val maxY: Float,
    val maxZ: Float,
) {
    val centerX: Float get() = (minX + maxX) / 2f
    val centerY: Float get() = (minY + maxY) / 2f
    val centerZ: Float get() = (minZ + maxZ) / 2f
    val width: Float get() = maxX - minX
    val height: Float get() = maxY - minY
}

/**
 * Content bounds of layers in scene space (spec/plane-layers P3). Unlike a layer's own box, every layer goes through
 * its WHOLE group chain ([planeChain]), so a layer nested in posed groups is bounded where it is seen, and a group
 * is bounded by its descendants rather than by a box of its own.
 */
object SceneBounds {
    /**
     * The scene-space box of the layers [ids] (a group stands for its non-group descendants, each counted once, even
     * when it and its child are both listed). [extent] is the box every pose is relative to. [contentBox] gives a
     * layer's painted box as left, top, right, bottom in its own box coordinates; null (the default) means the whole
     * extent. Null when no layer is left or a corner is not finite.
     */
    fun of(
        layers: List<Layer>,
        ids: Set<String>,
        extent: LayerExtent,
        contentBox: (Layer) -> FloatArray? = { null },
    ): SceneBox? {
        val leaves = leavesOf(layers, ids)
        if (leaves.isEmpty() || !extent.isUsable) return null
        val acc = FloatArray(AXES * 2) { if (it < AXES) Float.MAX_VALUE else -Float.MAX_VALUE }
        for (leaf in leaves) {
            val box = contentBox(leaf)?.takeIf { it.size == BOX_SIDES }
                ?: floatArrayOf(0f, 0f, extent.width, extent.height)
            val model = SceneMath.chainModel(planeChain(layers, leaf.id), extent)
            for ((u, v) in corners(box)) grow(acc, model.apply(u, v, 0f))
        }
        return SceneBox(acc[0], acc[1], acc[2], acc[AXES], acc[AXES + 1], acc[AXES + 2])
            .takeIf { acc.all { it.isFinite() } }
    }

    private fun corners(box: FloatArray) = listOf(
        box[LEFT] to box[TOP], box[RIGHT] to box[TOP], box[LEFT] to box[BOTTOM], box[RIGHT] to box[BOTTOM],
    )

    private fun grow(acc: FloatArray, p: FloatArray) {
        for (axis in 0 until AXES) {
            acc[axis] = min(acc[axis], p[axis])
            acc[axis + AXES] = max(acc[axis + AXES], p[axis])
        }
    }

    /** The non-group layers [ids] stand for, in list order, each once. */
    private fun leavesOf(layers: List<Layer>, ids: Set<String>): List<Layer> {
        val children = layers.groupBy { it.parentId }
        val seen = HashSet<String>()
        val out = HashSet<String>()
        val stack = ArrayDeque(layers.filter { it.id in ids })
        while (stack.isNotEmpty()) {
            val layer = stack.removeLast()
            if (!seen.add(layer.id)) continue
            if (layer.isContainer) stack.addAll(children[layer.id].orEmpty()) else out += layer.id
        }
        return layers.filter { it.id in out }
    }

    private const val BOX_SIDES = 4
    private const val LEFT = 0
    private const val TOP = 1
    private const val RIGHT = 2
    private const val BOTTOM = 3
    private const val AXES = 3
}

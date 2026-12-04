package com.hereliesaz.graffitixr.common.scene

import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.model.Layer
import kotlin.math.cos
import kotlin.math.sin

/** Which stretch a scale edit changes: both together, or the plane's own x or y alone (single layer, spec P3). */
enum class ScaleAxis { UNIFORM, X, Y }

/** [this] with its plane placement replaced by [pose]. */
fun Layer.withPose(pose: PlanePose): Layer = copy(
    offset = Offset(pose.offsetX, pose.offsetY), positionZ = pose.positionZ,
    rotationX = pose.rotationX, rotationY = pose.rotationY, rotationZ = pose.rotationZ,
    scale = pose.scale, scaleX = pose.scaleX, scaleY = pose.scaleY,
)

/**
 * Pose edits for the Move and Transform tools (spec/3d-plane-layers.md, section 4), pure: each takes the layer list,
 * the ids to edit (from [targets]) and a scene-space operation, and returns the list with only those layers' poses
 * changed. Every edit is made in the scene (world) and re-expressed in the layer's own parent space, so a layer in a
 * posed group, or two selected layers in different groups, move rigidly together. A layer whose result cannot be
 * written as a pose (a stretched group over a turned child shears it) is left as it was.
 */
object PoseOps {
    /** The world axes: scene x right, y down, z away. */
    val WORLD_AXES: List<FloatArray>
        get() = listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), floatArrayOf(0f, 0f, 1f))

    /**
     * The layers an edit of [selected] acts on, in list order: unlocked, and not below another of them (a group
     * carries its subtree through its own pose, so a selected child of a selected group is not edited again).
     */
    fun targets(layers: List<Layer>, selected: Set<String>): List<String> {
        val editable = layers.filter { it.id in selected && !it.isImageLocked }.map { it.id }.toSet()
        return layers.filter { l -> l.id in editable && ancestorIds(layers, l).none { it in editable } }.map { it.id }
    }

    /**
     * The three axes (unit vectors, scene space) a Move or Transform uses: the plane's own right, down and normal
     * (the columns of the layer's whole-chain model) of [sourceId], or the world's when [world] or the source is
     * missing or degenerate.
     */
    fun frameAxes(layers: List<Layer>, sourceId: String?, world: Boolean, extent: LayerExtent): List<FloatArray> {
        val chain = sourceId?.let { planeChain(layers, it) }.orEmpty()
        if (world || chain.isEmpty()) return WORLD_AXES
        val model = SceneMath.chainModel(chain, extent)
        val cols = (0 until AXES).map { model.column(it) }
        val usable = cols.all { c -> c.all { it.isFinite() } && SceneMath.dot(c, c) > MIN_LENGTH_SQ }
        return if (usable) cols.map(SceneMath::normalize) else WORLD_AXES
    }

    /** The pivot of the edit: the centre of the scene box of [ids]; the first one's own centre when it has no box. */
    fun pivot(layers: List<Layer>, ids: List<String>, extent: LayerExtent): FloatArray? {
        val box = SceneBounds.of(layers, ids.toSet(), extent)
        val first = ids.firstOrNull()
        return when {
            box != null -> floatArrayOf(box.centerX, box.centerY, box.centerZ)
            first == null -> null
            else -> SceneMath.chainModel(planeChain(layers, first), extent)
                .apply(extent.width / 2f, extent.height / 2f, 0f).takeIf { p -> p.all { it.isFinite() } }
        }
    }

    /** [ids] moved by [delta] in the scene. Exact: the shift is added to each layer's offset and depth. */
    fun translated(layers: List<Layer>, ids: List<String>, delta: FloatArray, extent: LayerExtent): List<Layer> =
        edit(layers, ids) { layer ->
            val parent = SceneMath.chainModel(planeChain(layers, layer.id).dropLast(1), extent).inverse()
            parent?.applyVector(delta[0], delta[1], delta[2])?.let { v ->
                val p = layer.planePose
                p.copy(offsetX = p.offsetX + v[0], offsetY = p.offsetY + v[1], positionZ = p.positionZ + v[2])
            }
        }

    /** [ids] turned by [turn] (a [WorldMaps.rotationAbout]), rigidly together. */
    fun rotated(layers: List<Layer>, ids: List<String>, turn: Affine3, extent: LayerExtent): List<Layer> =
        inWorld(layers, ids, turn, extent)

    /** [ids] scaled by [factor] about [pivot], rigidly together: the arrangement keeps its shape. */
    fun scaledAbout(layers: List<Layer>, ids: List<String>, factor: Float, pivot: FloatArray, extent: LayerExtent) =
        inWorld(layers, ids, WorldMaps.scalingAbout(factor, pivot), extent)

    /** Each of [ids] scaled by [factor] about its own centre, offsets unchanged ("each in place"). */
    fun scaledInPlace(layers: List<Layer>, ids: List<String>, factor: Float, axis: ScaleAxis): List<Layer> =
        edit(layers, ids) { layer ->
            layer.planePose.let { p ->
                when (axis) {
                    ScaleAxis.UNIFORM -> p.copy(scale = clampScale(p.scale * factor))
                    ScaleAxis.X -> p.copy(scaleX = clampScale(p.scaleX * factor))
                    ScaleAxis.Y -> p.copy(scaleY = clampScale(p.scaleY * factor))
                }
            }
        }

    private fun inWorld(layers: List<Layer>, ids: List<String>, world: Affine3, extent: LayerExtent): List<Layer> =
        edit(layers, ids) { layer ->
            val parent = SceneMath.chainModel(planeChain(layers, layer.id).dropLast(1), extent)
            parent.inverse()?.let { inverse ->
                val local = inverse * world * parent * SceneMath.model(layer.planePose, extent)
                SceneMath.decompose(local, extent.width, extent.height)
            }
        }

    private fun edit(layers: List<Layer>, ids: List<String>, pose: (Layer) -> PlanePose?): List<Layer> {
        val set = ids.toSet()
        return layers.map { layer ->
            val edited = if (layer.id in set) pose(layer)?.takeIf(::isFinitePose) else null
            if (edited != null) layer.withPose(edited) else layer
        }
    }

    /** [value] kept inside [MIN_SCALE]..[MAX_SCALE]. */
    fun clampScale(value: Float): Float = value.coerceIn(MIN_SCALE, MAX_SCALE)

    /** The smallest scale (uniform or per-axis) an edit may leave a layer with. */
    const val MIN_SCALE = 0.01f

    /** The largest scale an edit may leave a layer with. */
    const val MAX_SCALE = 100f

    private const val MIN_LENGTH_SQ = 1e-12f
    private const val AXES = 3
}

private fun ancestorIds(layers: List<Layer>, layer: Layer): List<String> {
    val byId = layers.associateBy { it.id }
    val out = ArrayList<String>()
    var next = layer.parentId?.let(byId::get)
    while (next != null && next.id !in out) {
        out += next.id
        next = next.parentId?.let(byId::get)
    }
    return out
}


private fun isFinitePose(p: PlanePose) = listOf(
    p.offsetX, p.offsetY, p.positionZ, p.rotationX, p.rotationY, p.rotationZ, p.scale, p.scaleX, p.scaleY,
).all { it.isFinite() }

/** Scene-space maps a rigid or uniform edit is made with. */
object WorldMaps {
    /** The turn of [degrees] about the unit [axis] through [pivot] (Rodrigues), as a scene map. */
    fun rotationAbout(axis: FloatArray, degrees: Float, pivot: FloatArray): Affine3 {
        val a = Math.toRadians(degrees.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        val t = 1f - c
        val (x, y, z) = axis.toList()
        val r = floatArrayOf(
            c + x * x * t, x * y * t - z * s, x * z * t + y * s,
            y * x * t + z * s, c + y * y * t, y * z * t - x * s,
            z * x * t - y * s, z * y * t + x * s, c + z * z * t,
        )
        return Affine3(withFixedPoint(r, pivot))
    }

    fun scalingAbout(factor: Float, pivot: FloatArray): Affine3 =
        Affine3(withFixedPoint(floatArrayOf(factor, 0f, 0f, 0f, factor, 0f, 0f, 0f, factor), pivot))

    /** The row-major 3x4 of the linear [r] with the translation that leaves [pivot] where it is. */
    private fun withFixedPoint(r: FloatArray, pivot: FloatArray): FloatArray {
        val m = FloatArray(AFFINE_SIZE)
        for (row in 0 until AXES) {
            for (col in 0 until AXES) m[row * AFFINE_COLUMNS + col] = r[row * AXES + col]
            m[row * AFFINE_COLUMNS + AXES] = pivot[row] -
                (r[row * AXES] * pivot[0] + r[row * AXES + 1] * pivot[1] + r[row * AXES + 2] * pivot[2])
        }
        return m
    }

    private const val AXES = 3
    private const val AFFINE_COLUMNS = 4
    private const val AFFINE_SIZE = 12
}

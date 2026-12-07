@file:Suppress("MagicNumber", "ReturnCount", "LongParameterList", "MaxLineLength")

package com.hereliesaz.graffitixr.common.scene

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.hereliesaz.graffitixr.common.mesh.Mesh
import com.hereliesaz.graffitixr.common.mesh.MeshPicker
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * A 3D model layer's content (spec/3d-space.md, "3D model layers"): an imported OBJ mesh placed in
 * the canvas space by the layer's plane pose, with a texture the user paints on.
 *
 * Only the file names are saved in project.json; both files live in the project folder, so they
 * ride along in a `.fux`. [mesh] and [texture] are the runtime copies, filled when the project
 * loads (and by a co-op peer's model data). Both compare by identity, so a layer list compares
 * cheaply, and an undo snapshot holding a layer holds exactly the texture revision it had.
 *
 * Like a 3D strokes layer it is RASTER with no bitmap, so an older build opens it as an empty layer.
 */
@Serializable
data class ModelLayerContent(
    /** The OBJ file's name in the project folder. */
    val objFile: String,
    /** The painted texture's PNG in the project folder; null = never painted. */
    val textureFile: String? = null,
    val textureWidth: Int = DEFAULT_TEXTURE_SIZE,
    val textureHeight: Int = DEFAULT_TEXTURE_SIZE,
    @Transient val mesh: ModelMesh? = null,
    /** The current paint; null = unpainted (or, with a [textureFile], not loaded yet). */
    @Transient val texture: ModelTexture? = null,
) {
    companion object {
        /** Square and modest: a paint surface on a phone (4 MB at 1024). */
        const val DEFAULT_TEXTURE_SIZE = 1024

        /** A file name the project folder may hold: no separators, no `..`, nothing hidden. */
        fun isSafeFileName(name: String): Boolean =
            name.isNotEmpty() && name.length <= 128 && !name.startsWith(".") &&
                name.all { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }
    }
}

/** Why painting on a model layer must not start yet (see [paintBlock]). */
enum class ModelPaintBlock { NONE, TEXTURE_LOADING, TEXTURE_UNREADABLE }

/**
 * Whether a stroke may start on this model. A layer with a saved texture file whose [ModelLayerContent.texture] is still
 * null has not loaded it (the restore is asynchronous): a stroke started now would begin from a BLANK bitmap and the
 * next save would overwrite the saved paint with it. So painting waits ([ModelPaintBlock.TEXTURE_LOADING]); and if the
 * saved texture could not be read at all ([loadFailed]) it is refused outright ([ModelPaintBlock.TEXTURE_UNREADABLE]),
 * since saving over an unreadable file would destroy it.
 */
fun ModelLayerContent.paintBlock(loadFailed: Boolean): ModelPaintBlock = when {
    textureFile == null || texture != null -> ModelPaintBlock.NONE
    loadFailed -> ModelPaintBlock.TEXTURE_UNREADABLE
    else -> ModelPaintBlock.TEXTURE_LOADING
}

/** A parsed mesh, compared by identity. Its bounds are what the layer frames the model by. */
class ModelMesh(val mesh: Mesh) {
    val center: FloatArray = mesh.center()
    val radius: Float = mesh.radius()

    /** The mesh's UV islands, built on first paint: only painting needs them. */
    val islands: com.hereliesaz.graffitixr.common.mesh.UvIslands by lazy {
        com.hereliesaz.graffitixr.common.mesh.UvIslands.of(mesh)
    }
}

/**
 * One revision of a model's paint, immutable in content. It is held as pixels, as PNG, or both:
 * the current revision keeps its pixels for the renderer, older ones (only undo still holds them)
 * are [compact]ed to PNG, and a revision loaded from disk or a peer starts as PNG and decodes when
 * first drawn. Compared by identity.
 */
class ModelTexture private constructor(private var bitmap: Bitmap?, private var png: ByteArray?) {
    /** The pixels, decoded on first use. Never mutate them. Null when the PNG cannot be read. */
    @Synchronized
    fun pixels(): Bitmap? {
        bitmap?.takeUnless { it.isRecycled }?.let { return it }
        val bytes = png ?: return null
        // Bounds first: a PNG header can declare a canvas far larger than its bytes, and the decode allocates it.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outWidth.toLong() * bounds.outHeight > MAX_TEXTURE_PIXELS
        ) return null
        bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inMutable = false
            inPremultiplied = true
        })
        return bitmap
    }

    /** The PNG, encoded on first use. */
    @Synchronized
    fun encoded(): ByteArray? {
        png?.let { return it }
        val b = bitmap?.takeUnless { it.isRecycled } ?: return null
        png = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        return png
    }

    /** Keeps only the PNG (an old revision's pixels are 4 MB; its PNG is mostly empty space). */
    @Synchronized
    fun compact() {
        if (encoded() != null) bitmap = null
    }

    companion object {
        /** The most pixels a stored texture may declare (16384 x 4096 = 256 MB of RGBA): past it the PNG is not decoded. */
        const val MAX_TEXTURE_PIXELS = 64L * 1024 * 1024

        /** A revision from pixels the caller no longer mutates. */
        fun ofPixels(bitmap: Bitmap) = ModelTexture(bitmap, null)

        fun ofPng(png: ByteArray) = ModelTexture(null, png)
    }
}

/** A paint stroke on a model layer in progress: the pixels being painted, and a token per dab. */
class ModelDraft(val layerId: String, val bitmap: Bitmap, val version: Long)

/**
 * The model layer's maths (spec/3d-space.md, "3D model layers"): where the mesh sits in the layer's
 * box, and the ray from the camera through a touch down to a UV on the surface. Pure.
 */
object ModelSpace {
    /** The model's bounding radius, as a fraction of the canvas's shorter side. */
    const val FRAME_FRACTION = 0.3f

    /**
     * Mesh coordinates into the layer's box-local 3D space: the bounding centre on the box centre,
     * the radius [FRAME_FRACTION] of the canvas's shorter side, and the OBJ's y up / z toward the
     * viewer turned into the scene's y down / z away (a half turn about x, not a mirror).
     */
    fun meshToLocal(mesh: ModelMesh, width: Float, height: Float): Affine3 {
        val k = FRAME_FRACTION * minOf(width, height) / mesh.radius
        val c = mesh.center
        return Affine3(floatArrayOf(
            k, 0f, 0f, width / 2f - k * c[0],
            0f, -k, 0f, height / 2f + k * c[1],
            0f, 0f, -k, k * c[2],
        ))
    }

    /** Mesh coordinates into the scene, through the layer's whole group chain. */
    fun meshToScene(chain: List<PlanePose>, mesh: ModelMesh, width: Float, height: Float): Affine3 =
        SceneMath.chainModel(chain, width, height) * meshToLocal(mesh, width, height)

    /** The camera's ray through canvas point ([x], [y]), in mesh coordinates. */
    fun ray(x: Float, y: Float, toScene: Affine3, frame: CameraFrame): MeshPicker.Ray? {
        val inv = toScene.inverse() ?: return null
        val origin = inv.apply(frame.eye[0], frame.eye[1], frame.eye[2])
        val d = frame.rayDirection(x, y)
        val dir = inv.applyVector(d[0], d[1], d[2])
        val len = sqrt(SceneMath.dot(dir, dir))
        if (len < 1e-12f || !len.isFinite()) return null
        return MeshPicker.Ray(origin, FloatArray(3) { dir[it] / len })
    }

    /** The nearest surface point under canvas point ([x], [y]), with its UV; null on a miss. */
    fun pick(mesh: ModelMesh, x: Float, y: Float, toScene: Affine3, frame: CameraFrame): MeshPicker.Hit? =
        ray(x, y, toScene, frame)?.let { MeshPicker.raycast(mesh.mesh, it) }

    /** A canvas-space segment, in pixels. */
    class Segment(val fromX: Float, val fromY: Float, val toX: Float, val toY: Float)

    /** The most samples [pickAlong] takes along one segment, so a fast flick stays cheap. */
    const val MAX_PICK_SAMPLES = 8

    /**
     * The surface under each sample along [segment], nearest the start first, ending with the
     * destination itself. A sample that hits nothing is null.
     *
     * A stroke joins one touch to the next only if the surface is under the finger the whole way:
     * two hits on opposite limbs of a sphere are on the same island, but the line between them in
     * UV space runs through paint the finger never crossed. Sampling every [stepPx] (at most
     * [MAX_PICK_SAMPLES]) shows the gap as a null the caller breaks on.
     */
    fun pickAlong(
        mesh: ModelMesh,
        segment: Segment,
        toScene: Affine3,
        frame: CameraFrame,
        stepPx: Float,
    ): List<MeshPicker.Hit?> {
        val dx = segment.toX - segment.fromX
        val dy = segment.toY - segment.fromY
        val distance = hypot(dx, dy)
        val samples = if (distance <= 0f) 1 else ceil(distance / stepPx.coerceAtLeast(MIN_STEP_PX)).toInt()
            .coerceIn(1, MAX_PICK_SAMPLES)
        return (1..samples).map { i ->
            val t = i.toFloat() / samples
            pick(mesh, segment.fromX + dx * t, segment.fromY + dy * t, toScene, frame)
        }
    }

    private const val MIN_STEP_PX = 1e-3f

    /**
     * Texture pixels per canvas pixel on triangle [triangle] as the camera sees it: how big a brush
     * of a given on-screen size is in the texture there. The square root of the triangle's texel
     * area over its projected area; null when either is degenerate (edge-on, off-screen, no UVs), so
     * the caller keeps the radius it already had instead of inventing a scale from nothing.
     */
    fun texelsPerPixel(
        mesh: ModelMesh,
        triangle: Int,
        toScene: Affine3,
        frame: CameraFrame,
        textureWidth: Int,
        textureHeight: Int,
    ): Float? {
        val m = mesh.mesh
        val stride = Mesh.FLOATS_PER_VERTEX
        val screen = ArrayList<Pair<Float, Float>>(3)
        val uv = ArrayList<Pair<Float, Float>>(3)
        for (corner in 0..2) {
            val v = m.indices.getOrNull(triangle * 3 + corner) ?: return null
            val o = v * stride
            val p = toScene.apply(m.vertices[o], m.vertices[o + 1], m.vertices[o + 2])
            screen += frame.project(p) ?: return null
            uv += (m.vertices[o + Mesh.UV_OFFSET] * textureWidth) to (m.vertices[o + Mesh.UV_OFFSET + 1] * textureHeight)
        }
        fun area(t: List<Pair<Float, Float>>) = abs(
            (t[1].first - t[0].first) * (t[2].second - t[0].second) -
                (t[2].first - t[0].first) * (t[1].second - t[0].second),
        ) / 2f
        val screenArea = area(screen)
        val uvArea = area(uv)
        if (screenArea < 1e-3f || uvArea < 1e-6f) return null
        return sqrt(uvArea / screenArea).coerceIn(0.01f, 100f)
    }
}

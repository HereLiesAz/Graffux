// FILE: feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/CanvasHitTest.kt
@file:Suppress("CyclomaticComplexMethod")

package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.scene.SceneCamera
import com.hereliesaz.graffitixr.common.scene.SceneMath

import com.hereliesaz.graffitixr.common.model.isContainer
import androidx.compose.ui.unit.IntRect
import com.hereliesaz.graffitixr.common.model.frame
import androidx.compose.ui.geometry.Offset
import com.hereliesaz.graffitixr.common.model.FrameOps
import com.hereliesaz.graffitixr.common.model.Layer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure hit-testing for canvas taps → layer selection. Kept free of Android/Compose runtime types
 * (only the value-class [Offset] and plain [Layer] data) so the geometry is unit-testable without a
 * device.
 *
 * The geometry mirrors the per-layer render transform in `EditorScreen` exactly: every layer's
 * content is centred on the canvas centre, then `graphicsLayer` applies **scale** and **Z-rotation
 * about that centre** and finally a **pixel translation** by the layer's `offset`
 * (`transformOrigin = Center` on a full-screen node). To decide whether a screen-space [tap] lands
 * on a layer we invert that: subtract the offset and centre, un-rotate, un-scale, then test against
 * the layer's local content half-extents.
 *
 * Layers placed in the 3D space are hit through their plane ([com.hereliesaz.graffitixr.common
 * .scene.SceneMath.worldToLayerFlat]), nearest first. Raster bounds assume the `ContentScale.Fit`
 * rect of the bitmap in the full canvas.
 */
internal object CanvasHitTest {

    /**
     * Returns the id of the topmost visible layer whose transformed content contains [tap]
     * (canvas pixels), or null if the tap misses every layer. Layers are tested front-to-back so
     * the visually topmost one wins.
     */
    @Suppress("LongParameterList", "ReturnCount")
    fun topHit(
        layers: List<Layer>,
        tap: Offset,
        canvasWidth: Float,
        canvasHeight: Float,
        viewportOffset: Offset = Offset.Zero,
        viewportZoom: Float = 1f,
        viewportRotation: Float = 0f,
        camera: SceneCamera = SceneCamera(),
        density: Float = 1f,
    ): String? {
        if (canvasWidth <= 0f || canvasHeight <= 0f || viewportZoom <= 0f) return null
        // Undo the camera first: screen → world (container) space, where the per-layer math lives.
        // screen = viewportOffset + zoom · R(rot) · world  ⇒  world = R(-rot) · (screen - offset) / zoom.
        val d = (tap - viewportOffset) / viewportZoom
        val camRad = Math.toRadians(-viewportRotation.toDouble())
        val camC = cos(camRad)
        val camS = sin(camRad)
        val worldTap = Offset(
            (d.x * camC - d.y * camS).toFloat(),
            (d.x * camS + d.y * camC).toFloat(),
        )
        val cx = canvasWidth / 2f
        val cy = canvasHeight / 2f
        // In the 3D space the visually topmost layer is the nearest plane under the tap, so a scene
        // hits all candidates and takes the nearest (spec/3d-space.md, "Tilted layers").
        // A model layer is hit on its surface, which only the scene hit-test casts onto.
        if (needsSceneHits(layers, camera)) {
            return allHits(
                layers, tap, canvasWidth, canvasHeight, viewportOffset, viewportZoom, viewportRotation, camera, density,
            ).firstOrNull()
        }
        // Render order is bottom-to-top, so the topmost layer is last; test in reverse.
        // Parents' transforms are folded into their children (as they render), and a layer under a
        // hidden or clipping parent is passed over, so a grouped layer is hit where it shows.
        for (layer in FrameOps.flattenTransforms(layers).asReversed()) {
            if (!layer.isVisible || layer.scale <= 0f) continue
            if (layer.parentId != null && !FrameOps.showsAt(layers, layer.id, worldTap)) continue
            val box = localBox(layer, canvasWidth, canvasHeight)?.grabbable(layer, viewportZoom, density) ?: continue
            if (box.isEmpty) continue

            // Invert the render transform: undo translation + centre, then rotation, then scale.
            val dx = worldTap.x - layer.offset.x - cx
            val dy = worldTap.y - layer.offset.y - cy
            val rad = Math.toRadians(layer.rotationZ.toDouble())
            val c = cos(rad)
            val s = sin(rad)
            val localX = ((dx * c + dy * s) / layer.scale).toFloat()
            val localY = ((-dx * s + dy * c) / layer.scale).toFloat()

            if (box.contains(localX, localY)) return layer.id
        }
        return null
    }

    /**
     * Returns the ids of all visible layers whose transformed content contains [tap] (canvas pixels),
     * ordered front-to-back (topmost layer first).
     */
    @Suppress("LongParameterList", "ReturnCount", "CyclomaticComplexMethod", "LongMethod")
    fun allHits(
        layers: List<Layer>,
        tap: Offset,
        canvasWidth: Float,
        canvasHeight: Float,
        viewportOffset: Offset = Offset.Zero,
        viewportZoom: Float = 1f,
        viewportRotation: Float = 0f,
        camera: SceneCamera = SceneCamera(),
        density: Float = 1f,
    ): List<String> {
        if (canvasWidth <= 0f || canvasHeight <= 0f || viewportZoom <= 0f) return emptyList()
        val d = (tap - viewportOffset) / viewportZoom
        val camRad = Math.toRadians(-viewportRotation.toDouble())
        val camC = cos(camRad)
        val camS = sin(camRad)
        val worldTap = Offset(
            (d.x * camC - d.y * camS).toFloat(),
            (d.x * camS + d.y * camC).toFloat(),
        )
        val cx = canvasWidth / 2f
        val cy = canvasHeight / 2f
        val hits = mutableListOf<String>()
        // Layers drawn through the 3D scene: the tap is cast onto each one's plane and tested at
        // the flat point the layer's own 2D transform maps it to; hits sort nearest-first.
        val sceneIds = com.hereliesaz.graffitixr.common.scene.SceneRenderPath.sceneLayerIds(layers, camera)
        val depths = HashMap<String, Float>()
        // A flat layer is tested where its parents' transforms render it (as topHit does); a scene
        // layer keeps its own values because the plane chain below already folds its parents.
        val flat2d = FrameOps.flattenTransforms(layers).associateBy { it.id }
        for (original in layers.asReversed()) {
            if (!original.isVisible || original.scale <= 0f) continue
            val inScene = original.id in sceneIds || original.model?.mesh != null
            val layer = if (inScene) original else flat2d[original.id] ?: original
            // A hidden or clipping parent hides a flat child here too.
            if (!inScene && layer.parentId != null && !FrameOps.showsAt(layers, layer.id, worldTap)) continue
            // A model layer: the tap's ray against the mesh itself, at the depth it meets the surface.
            if (layer.model?.mesh != null) {
                modelHitDepth(layers, layer, worldTap, canvasWidth, canvasHeight, camera)?.let {
                    depths[layer.id] = it
                    hits.add(layer.id)
                }
                continue
            }
            val box = localBox(layer, canvasWidth, canvasHeight)?.grabbable(layer, viewportZoom, density) ?: continue
            if (box.isEmpty) continue
            val at = if (layer.id in sceneIds) {
                val chain = com.hereliesaz.graffitixr.common.scene.planeChain(layers, layer.id)
                val scene = SceneMath
                val surfaces = com.hereliesaz.graffitixr.common.scene.SurfaceMath
                val owner = if (surfaces.isOnSurface(layers, layer.id)) surfaces.ownerOf(layers, layer.id) else null
                val flat = if (owner != null) {
                    surfaces.worldToFlat(worldTap.x, worldTap.y, owner, camera, canvasWidth, canvasHeight)
                } else {
                    scene.worldToLayerFlat(worldTap.x, worldTap.y, chain, camera, canvasWidth, canvasHeight)
                } ?: continue
                val depth = if (owner != null) {
                    surfaces.hitDepth(worldTap.x, worldTap.y, owner, camera, canvasWidth, canvasHeight)
                } else {
                    scene.hitDepth(worldTap.x, worldTap.y, chain, camera, canvasWidth, canvasHeight)
                }
                depth?.let { depths[layer.id] = it }
                Offset(flat.first, flat.second)
            } else {
                worldTap
            }
            val dx = at.x - layer.offset.x - cx
            val dy = at.y - layer.offset.y - cy
            val rad = Math.toRadians(layer.rotationZ.toDouble())
            val c = cos(rad)
            val s = sin(rad)
            val localX = ((dx * c + dy * s) / layer.scale).toFloat()
            val localY = ((-dx * s + dy * c) / layer.scale).toFloat()

            if (box.contains(localX, localY)) {
                hits.add(layer.id)
            }
        }
        if (sceneIds.isEmpty() && layers.none { it.model?.mesh != null }) return hits
        val plan = com.hereliesaz.graffitixr.common.scene.DepthComposite.plan(layers, camera)
        val focal = SceneMath.focalLength(canvasHeight, camera.fovY) * camera.distanceScale
        return stackOrder(layers, hits, plan, depths, focal)
    }

    /**
     * Front-to-back order of [hits] (given topmost first) as the canvas composites them: the depth
     * pass draws all its members together, just under the anchor's subtree, ordered among
     * themselves by depth; every other layer (a blend-mode or clipped layer included, even on the
     * scene path) keeps its stack position around the pass.
     */
    private const val HALF_RANK = 0.5

    internal fun stackOrder(
        layers: List<Layer>,
        hits: List<String>,
        plan: com.hereliesaz.graffitixr.common.scene.DepthComposite,
        depths: Map<String, Float>,
        flatDepth: Float,
    ): List<String> {
        if (plan.isEmpty) return hits
        // Draw order is the renderer's: a pre-order walk of buildLayerTree (a container, then its
        // children bottom-first), not the flat list, where reordering can separate a child from
        // its parent. The pass draws just before the anchor's root node.
        val index = HashMap<String, Int>(layers.size)
        var passRank = -HALF_RANK
        fun walk(nodes: List<com.hereliesaz.graffitixr.common.model.LayerNode>, root: Boolean) {
            for (n in nodes) {
                if (root && n.layer.id == plan.anchorTopLevelId) passRank = index.size - HALF_RANK
                index[n.layer.id] = index.size
                walk(n.children, false)
            }
        }
        walk(com.hereliesaz.graffitixr.common.model.buildLayerTree(layers), true)
        // Stable sort: rank descending (topmost first); within the pass, nearest first.
        return hits.sortedWith(
            compareByDescending<String> { if (it in plan) passRank else (index[it] ?: 0).toDouble() }
                .thenBy { if (it in plan) depths[it] ?: flatDepth else 0f },
        )
    }

    /**
     * The four screen-space corners of [layer]'s content bounding box, in local TL, TR, BR, BL
     * order (connect them cyclically to draw the outline). This is the forward of [topHit]'s
     * inverse: the local box's corners are scaled and Z-rotated about the canvas centre,
     * then translated by the layer offset. Returns null when the layer has no measurable content or
     * the canvas is empty. Used to render the selection outline.
     */
    fun layerScreenCorners(
        layer: Layer,
        canvasWidth: Float,
        canvasHeight: Float,
        viewportOffset: Offset = Offset.Zero,
        viewportZoom: Float = 1f,
        viewportRotation: Float = 0f,
    ): List<Offset>? {
        if (canvasWidth <= 0f || canvasHeight <= 0f) return null
        // A sized frame (a group with a declared layout box) has no pixels of its own but does have
        // a box — outlined here so it gets transform handles, and its resize handle resizes that
        // box (EditorViewModel.onTransformGesture). Deliberately not in localBox: tapping
        // inside a frame still picks the artwork in it, not the frame.
        val box = frameHalfExtents(layer)?.let { (halfW, halfH) -> LocalBox(-halfW, -halfH, halfW, halfH) }
            ?: localBox(layer, canvasWidth, canvasHeight)
            ?: return null
        val cx = canvasWidth / 2f
        val cy = canvasHeight / 2f
        val rad = Math.toRadians(layer.rotationZ.toDouble())
        val c = cos(rad)
        val s = sin(rad)
        val camRad = Math.toRadians(viewportRotation.toDouble())
        val camC = cos(camRad)
        val camS = sin(camRad)
        val locals = listOf(
            box.left to box.top,     // TL
            box.right to box.top,    // TR
            box.right to box.bottom, // BR
            box.left to box.bottom,  // BL
        )
        return locals.map { (lx, ly) ->
            // World (container) position, then apply the camera: screen = offset + zoom·R(rot)·world.
            val wx = cx + layer.offset.x + (layer.scale * (lx * c - ly * s)).toFloat()
            val wy = cy + layer.offset.y + (layer.scale * (lx * s + ly * c)).toFloat()
            val rx = (wx * camC - wy * camS).toFloat()
            val ry = (wx * camS + wy * camC).toFloat()
            Offset(viewportOffset.x + rx * viewportZoom, viewportOffset.y + ry * viewportZoom)
        }
    }

    /**
     * Maps a screen point into [layer]'s local space — the space a [com.hereliesaz.graffitixr.common
     * .model.VectorShape]'s points live in, centred on the layer origin. This is [topHit]'s inverse
     * transform without the bounds check, so node editing and hit-testing agree by construction.
     * Null when the canvas is empty or the layer is degenerate.
     */
    fun screenToLayerLocal(
        layer: Layer,
        point: Offset,
        canvasWidth: Float,
        canvasHeight: Float,
        viewportOffset: Offset = Offset.Zero,
        viewportZoom: Float = 1f,
        viewportRotation: Float = 0f,
    ): Offset? {
        if (canvasWidth <= 0f || canvasHeight <= 0f || viewportZoom <= 0f || layer.scale <= 0f) return null
        val d = (point - viewportOffset) / viewportZoom
        val camRad = Math.toRadians(-viewportRotation.toDouble())
        val camC = cos(camRad)
        val camS = sin(camRad)
        val worldX = (d.x * camC - d.y * camS).toFloat()
        val worldY = (d.x * camS + d.y * camC).toFloat()

        val dx = worldX - layer.offset.x - canvasWidth / 2f
        val dy = worldY - layer.offset.y - canvasHeight / 2f
        val rad = Math.toRadians(layer.rotationZ.toDouble())
        val c = cos(rad)
        val s = sin(rad)
        return Offset(
            ((dx * c + dy * s) / layer.scale).toFloat(),
            ((-dx * s + dy * c) / layer.scale).toFloat(),
        )
    }

    /** The forward of [screenToLayerLocal] — where a local point lands on screen. */
    fun layerLocalToScreen(
        layer: Layer,
        local: Offset,
        canvasWidth: Float,
        canvasHeight: Float,
        viewportOffset: Offset = Offset.Zero,
        viewportZoom: Float = 1f,
        viewportRotation: Float = 0f,
    ): Offset {
        val rad = Math.toRadians(layer.rotationZ.toDouble())
        val c = cos(rad)
        val s = sin(rad)
        val wx = canvasWidth / 2f + layer.offset.x + (layer.scale * (local.x * c - local.y * s)).toFloat()
        val wy = canvasHeight / 2f + layer.offset.y + (layer.scale * (local.x * s + local.y * c)).toFloat()
        val camRad = Math.toRadians(viewportRotation.toDouble())
        val camC = cos(camRad)
        val camS = sin(camRad)
        val rx = (wx * camC - wy * camS).toFloat()
        val ry = (wx * camS + wy * camC).toFloat()
        return Offset(viewportOffset.x + rx * viewportZoom, viewportOffset.y + ry * viewportZoom)
    }

    /**
     * A **world (container) space** point expressed in screen pixels — the camera's forward map,
     * `screen = viewportOffset + zoom · R(rot) · world`.
     *
     * Overlays that are drawn *outside* the viewport's `graphicsLayer` (the Distort/Warp handle
     * grid is one) hold geometry the rest of the editor authors in world space, and have to push it
     * through the camera themselves or they float free of the artwork the moment the canvas is
     * panned, zoomed or rotated.
     */
    fun worldToScreen(
        world: Offset,
        viewportOffset: Offset = Offset.Zero,
        viewportZoom: Float = 1f,
        viewportRotation: Float = 0f,
    ): Offset {
        val rad = Math.toRadians(viewportRotation.toDouble())
        val c = cos(rad)
        val s = sin(rad)
        val rx = (world.x * c - world.y * s).toFloat()
        val ry = (world.x * s + world.y * c).toFloat()
        return Offset(viewportOffset.x + rx * viewportZoom, viewportOffset.y + ry * viewportZoom)
    }

    /** The inverse of [worldToScreen]: where a screen point sits in world (container) space. */
    fun screenToWorld(
        screen: Offset,
        viewportOffset: Offset = Offset.Zero,
        viewportZoom: Float = 1f,
        viewportRotation: Float = 0f,
    ): Offset {
        val z = if (viewportZoom > 1e-4f) viewportZoom else 1f
        val d = (screen - viewportOffset) / z
        val rad = Math.toRadians(-viewportRotation.toDouble())
        val c = cos(rad)
        val s = sin(rad)
        return Offset(
            (d.x * c - d.y * s).toFloat(),
            (d.x * s + d.y * c).toFloat(),
        )
    }

    /**
     * Index of the corner in [corners] nearest to [point] and within [radius] px, or null if none
     * is close enough. Used to decide whether a drag started on a selection resize handle.
     */
    fun nearestCornerIndex(point: Offset, corners: List<Offset>, radius: Float): Int? {
        var best = -1
        var bestDist = radius
        corners.forEachIndexed { i, c ->
            val d = (point - c).getDistance()
            if (d <= bestDist) {
                bestDist = d
                best = i
            }
        }
        return if (best >= 0) best else null
    }

    /**
     * The screen position of the rotation handle: out beyond the top edge's midpoint ([corners] TL,
     * TR), along the outward normal, by [distancePx]. Null if [corners] is degenerate. The handle
     * follows the box's rotation because it is derived from the (already-rotated) corners.
     */
    fun rotationHandlePos(corners: List<Offset>, distancePx: Float): Offset? {
        if (corners.size < 4) return null
        val topMid = (corners[0] + corners[1]) / 2f
        val boxCenter = (corners[0] + corners[1] + corners[2] + corners[3]) / 4f
        val dir = topMid - boxCenter
        val len = dir.getDistance()
        if (len < 0.001f) return null
        return topMid + (dir / len) * distancePx
    }

    /**
     * The signed angle (degrees, normalised to (-180, 180]) swept from [from] to [to] as seen from
     * [center] — the per-frame rotation delta for a rotation-handle drag. Positive follows the
     * screen's clockwise sense (y-down), matching `graphicsLayer.rotationZ`.
     */
    fun angleDeltaDegrees(center: Offset, from: Offset, to: Offset): Float {
        val a0 = Math.atan2((from.y - center.y).toDouble(), (from.x - center.x).toDouble())
        val a1 = Math.atan2((to.y - center.y).toDouble(), (to.x - center.x).toDouble())
        var d = Math.toDegrees(a1 - a0)
        while (d <= -180.0) d += 360.0
        while (d > 180.0) d -= 360.0
        return d.toFloat()
    }

    /** The visual centre of the box (average of its four [corners]); the pivot a rotate/resize
     *  drag turns about. */
    fun boxCenter(corners: List<Offset>): Offset =
        (corners[0] + corners[1] + corners[2] + corners[3]) / 4f

    /**
     * A screen-space drag delta expressed in **world (container) space**, which is where a layer's
     * `offset` lives.
     *
     * `screen = viewportOffset + zoom · R(rot) · world`, so a *difference* of two screen points is
     * `zoom · R(rot) · worldDelta` — the camera's translation cancels and only the zoom and the
     * rotation have to be undone. Without this a drag at 2× zoom moved the layer twice as far as the
     * finger, and under a rotated camera it moved off at an angle to it.
     */
    fun screenDeltaToWorld(delta: Offset, viewportZoom: Float, viewportRotation: Float): Offset {
        val z = if (viewportZoom > 1e-4f) viewportZoom else 1f
        val d = delta / z
        val rad = Math.toRadians(-viewportRotation.toDouble())
        val c = cos(rad)
        val s = sin(rad)
        return Offset(
            (d.x * c - d.y * s).toFloat(),
            (d.x * s + d.y * c).toFloat(),
        )
    }

    /**
     * The perpendicular distance from [p] to the line **segment** [a]–[b] (not the infinite line, so
     * a point beyond an end is measured to that end).
     */
    fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
        val abx = b.x - a.x
        val aby = b.y - a.y
        val lenSq = abx * abx + aby * aby
        // A degenerate edge is a point; measuring to either end is the same answer.
        if (lenSq <= 1e-6f) return (p - a).getDistance()
        val t = (((p.x - a.x) * abx + (p.y - a.y) * aby) / lenSq).coerceIn(0f, 1f)
        return (p - Offset(a.x + t * abx, a.y + t * aby)).getDistance()
    }

    /**
     * True when [p] lands within [tolerancePx] of any edge of the closed polygon [corners] — the
     * grab test for "I took hold of the bounding box itself".
     *
     * Edges, not the filled box: a drag that starts well inside the artwork is a different gesture
     * (it belongs to whatever tool is in hand), and only the outline is the frame you pick the layer
     * up by.
     */
    fun nearBoxEdge(corners: List<Offset>, p: Offset, tolerancePx: Float): Boolean {
        if (corners.size < 2 || tolerancePx <= 0f) return false
        for (i in corners.indices) {
            if (distanceToSegment(p, corners[i], corners[(i + 1) % corners.size]) <= tolerancePx) return true
        }
        return false
    }

    /**
     * A sized group frame's half-extents in its own local (pre-transform) space, centred on the
     * origin; null for anything else.
     */
    private fun frameHalfExtents(layer: Layer): Pair<Float, Float>? {
        val sized = layer.isContainer && layer.layoutWidth > 0f && layer.layoutHeight > 0f
        return if (sized) (layer.layoutWidth / 2f) to (layer.layoutHeight / 2f) else null
    }

    private fun modelBox(
        m: com.hereliesaz.graffitixr.common.scene.ModelMesh,
        canvasWidth: Float,
        canvasHeight: Float,
    ): LocalBox? {
        val b = m.mesh.bounds() ?: return null
        val fraction = com.hereliesaz.graffitixr.common.scene.ModelSpace.FRAME_FRACTION
        val k = fraction * minOf(canvasWidth, canvasHeight) / m.radius
        val halfW = (b[3] - b[0]) / 2f * k
        val halfH = (b[4] - b[1]) / 2f * k
        return LocalBox(-halfW, -halfH, halfW, halfH)
    }

    private fun needsSceneHits(layers: List<Layer>, camera: SceneCamera): Boolean =
        com.hereliesaz.graffitixr.common.scene.SceneRenderPath.sceneLayerIds(layers, camera).isNotEmpty() ||
            layers.any { it.model?.mesh != null }

    /** Camera depth where the tap's ray meets [layer]'s model surface; null on a miss. */
    @Suppress("LongParameterList", "ReturnCount")
    private fun modelHitDepth(
        layers: List<Layer>,
        layer: Layer,
        worldTap: Offset,
        canvasWidth: Float,
        canvasHeight: Float,
        camera: SceneCamera,
    ): Float? {
        val mesh = layer.model?.mesh ?: return null
        val space = com.hereliesaz.graffitixr.common.scene.ModelSpace
        val chain = com.hereliesaz.graffitixr.common.scene.planeChain(layers, layer.id)
        val toScene = space.meshToScene(chain, mesh, canvasWidth, canvasHeight)
        val frame = SceneMath.frame(camera, canvasWidth, canvasHeight)
        val ray = space.ray(worldTap.x, worldTap.y, toScene, frame) ?: return null
        val hit = com.hereliesaz.graffitixr.common.mesh.MeshPicker.raycast(mesh.mesh, ray) ?: return null
        val p = FloatArray(3) { ray.origin[it] + ray.direction[it] * hit.distance }
        return frame.toCamera(toScene.apply(p[0], p[1], p[2]))[2]
    }

    /**
     * [box] with each thin axis of a vector shape padded to [MIN_GRAB_DP] on screen at [density] (px per dp),
     * about its centre: a line's box is its stroke width, which a finger cannot land on. The box is in the
     * layer's local space, which reaches the screen through [zoom] and the layer's scale, so the pad is
     * the minimum divided by both. A raster, a model, an empty box and a shape already that big are untouched.
     * Pure: the density is passed in.
     */
    private fun LocalBox.grabbable(layer: Layer, zoom: Float, density: Float): LocalBox {
        if (layer.shapes.isEmpty() || layer.model != null || isEmpty) return this
        val minHalf = MIN_GRAB_DP * density / 2f / (zoom * layer.scale)
        val cx = (left + right) / 2f
        val cy = (top + bottom) / 2f
        val halfW = maxOf((right - left) / 2f, minHalf)
        val halfH = maxOf((bottom - top) / 2f, minHalf)
        return LocalBox(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    }

    /** The smallest a vector shape's hit box is on screen along either axis, in dp: see [grabbable]. */
    const val MIN_GRAB_DP = 24f

    /** A box in a layer's local (pre-transform) space, the canvas centre at (0, 0). */
    private data class LocalBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val isEmpty: Boolean get() = right <= left || bottom <= top
        fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom
    }

    /**
     * The layer's content in its own local (pre-transform) space. Vector layers use the largest shape
     * box, centred; raster layers use their bitmap where it sits in the layer's frame (LayerFrame),
     * the frame fitted uniformly to the canvas and centred on it — once grown, only its painted
     * pixels ([ContentBounds]), however far past the frame they reach. Null when the layer has no measurable content.
     */
    @Suppress("ReturnCount")
    private fun localBox(layer: Layer, canvasWidth: Float, canvasHeight: Float): LocalBox? {
        // A model layer: its mesh's x/y bounds as framed in the box (ModelSpace.meshToLocal), for
        // the selection outline and handles. Hit-testing casts onto the surface instead (allHits).
        layer.model?.mesh?.let { return modelBox(it, canvasWidth, canvasHeight) }
        if (layer.shapes.isNotEmpty()) {
            val halfW = layer.shapes.maxOf { it.width } / 2f
            val halfH = layer.shapes.maxOf { it.height } / 2f
            return LocalBox(-halfW, -halfH, halfW, halfH)
        }
        return layer.bitmap?.takeIf { it.width > 0 && it.height > 0 }?.let { bmp ->
            val f = layer.frame(bmp.width, bmp.height)
            if (layer.textParams != null) {
                // A text layer's bitmap is its box (tight to the laid-out text, spec/text-box.md), so
                // the box is the whole bitmap where it sits in the frame, never the inked pixels.
                val fit = minOf(canvasWidth / f.width, canvasHeight / f.height)
                val left = (f.originX - f.width / 2f) * fit
                val top = (f.originY - f.height / 2f) * fit
                return@let LocalBox(left, top, left + bmp.width * fit, top + bmp.height * fit)
            }
            // A layer that has grown is measured by what is painted on it, not by how far its
            // bitmap reaches; one that never grew keeps its whole bitmap as its box.
            val grown = bmp.width != f.width || bmp.height != f.height || f.originX != 0 || f.originY != 0
            val content = if (grown) ContentBounds.of(bmp) else IntRect(0, 0, bmp.width, bmp.height)
            content?.let { c ->
                val fit = minOf(canvasWidth / f.width, canvasHeight / f.height)
                val left = (f.originX + c.left - f.width / 2f) * fit
                val top = (f.originY + c.top - f.height / 2f) * fit
                LocalBox(left, top, left + c.width * fit, top + c.height * fit)
            }
        }
    }
}

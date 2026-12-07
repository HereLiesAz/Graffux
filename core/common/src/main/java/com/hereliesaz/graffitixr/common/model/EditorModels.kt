// FILE: core/common/src/main/java/com/hereliesaz/graffitixr/common/model/EditorModels.kt
package com.hereliesaz.graffitixr.common.model

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import com.hereliesaz.graffitixr.common.serialization.BlendModeSerializer
import com.hereliesaz.graffitixr.common.serialization.FiniteFloatOrOneSerializer
import com.hereliesaz.graffitixr.common.serialization.FiniteFloatOrZeroSerializer
import com.hereliesaz.graffitixr.common.serialization.OffsetSerializer
import com.hereliesaz.graffitixr.common.serialization.UriSerializer
import com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Defines the functional role of a layer in the scene graph.
 *
 * FILTER and MASK were removed (they were never constructed anywhere in this codebase — a
 * misleading discriminant that promised a distinction the type system never actually made).
 * VECTOR is likewise only meaningful going forward from where [Layer.shapes] is actually set at
 * construction (see the two `Layer(..., type = LayerType.VECTOR, shapes = ...)` call sites) — the
 * real, load-bearing vector/raster distinction elsewhere in this codebase is still
 * `shapes.isNotEmpty()` (see [Layer.isRaster]), not this field; `type` itself is branched on for
 * [GROUP], and for [RASTER] by [Layer.supportsAlphaLock].
 */
@Serializable
enum class LayerType {
    RASTER,
    VECTOR,
    GROUP,
    /**
     * A design frame (Figma's frame / artboard): a container like [GROUP] that also has a box of
     * its own ([Layer.layoutWidth] x [Layer.layoutHeight], centred on its origin), an optional fill
     * ([Layer.frameFillArgb]) and corner radius, and clips its children to that box when
     * [Layer.clipsContent] is set. A document holds any number of them on the unbounded canvas; see
     * [FrameOps]. Saved as a GROUP with `isFrame` so an app that predates frames still opens it.
     */
    FRAME,
}

/** A layer that holds other layers: a [LayerType.GROUP] or a [LayerType.FRAME]. */
val Layer.isContainer: Boolean
    get() = type == LayerType.GROUP || type == LayerType.FRAME

/** A paint image of one view of another layer ([Layer.surfaceViewOf]): not a layer the user sees. */
val Layer.isSurfaceViewImage: Boolean
    get() = surfaceViewOf != null

/** A design frame (see [LayerType.FRAME]). */
val Layer.isFrame: Boolean
    get() = type == LayerType.FRAME

/**
 * Represents a single graphical layer in the editor with all aesthetic and spatial parameters.
 * Serializable fields cover all wire-transferable state. Bitmap is runtime-only and excluded.
 */
// The retired per-layer `is3D` switch was removed (spec/3d-space.md): a co-op peer or snapshot from
// an older build may still carry the key, so unknown keys are skipped rather than rejected.
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@kotlinx.serialization.json.JsonIgnoreUnknownKeys
@Serializable
data class Layer(
    val id: String,
    val name: String,
    val type: LayerType = LayerType.RASTER,
    val parentId: String? = null,
    @Serializable(with = UriSerializer::class)
    val uri: Uri? = null,
    @Transient
    val bitmap: Bitmap? = null,
    /**
     * Row-major paint-thickness map (roadmap item 12 / Phase 5 `ImpastoEngine`), same dimensions
     * as [bitmap]. The field stays transient so project.json never carries canvas-sized float
     * arrays; canonical height is persisted separately in the versioned sparse material sidecar
     * and restored into this runtime mirror when the layer bitmap loads. `null` means the layer
     * currently has no material height channel.
     */
    @Transient
    val heightMap: FloatArray? = null,
    val isVisible: Boolean = true,
    @Serializable(with = FiniteFloatOrOneSerializer::class)
    val opacity: Float = 1.0f,
    @Serializable(with = FiniteFloatOrZeroSerializer::class)
    val brightness: Float = 0.0f,
    @Serializable(with = FiniteFloatOrOneSerializer::class)
    val contrast: Float = 1.0f,
    @Serializable(with = FiniteFloatOrOneSerializer::class)
    val saturation: Float = 1.0f,
    @Serializable(with = FiniteFloatOrOneSerializer::class)
    val colorBalanceR: Float = 1.0f,
    @Serializable(with = FiniteFloatOrOneSerializer::class)
    val colorBalanceG: Float = 1.0f,
    @Serializable(with = FiniteFloatOrOneSerializer::class)
    val colorBalanceB: Float = 1.0f,
    val isImageLocked: Boolean = false,
    /**
     * Procreate's Alpha Lock: while set, painting on this layer only lands where pixels already
     * have alpha — strokes recolour existing content and never extend its silhouette.
     */
    val alphaLock: Boolean = false,
    /**
     * Procreate's Clipping Mask: while set, this layer only paints where the layer(s) below it
     * (down to the next non-clipped layer, or the stack's base) already have alpha — same idea as
     * Alpha Lock, but clipping to what's *underneath* rather than to the layer's own existing pixels.
     */
    val clipToLayerBelow: Boolean = false,
    val isSketch: Boolean = false,
    val textParams: TextLayerParams? = null,
    val isLinked: Boolean = false,
    /**
     * Animation Assist (see [AnimationFrames]) treats every top-level layer as one frame, with no
     * third category — a plain top-level layer added while animating (a watermark, a guide) used
     * to become an extra frame with no way to opt out, silently miscounting the flipbook and
     * showing up as its own blank-except-for-the-watermark frame during playback. Set on a
     * top-level layer to exclude it from frame counting/onion-skinning/playback entirely and
     * render it, unfaded, over every frame instead. Meaningless (and ignored) on a non-top-level
     * layer — only a frame's own top-level root is ever a candidate to BE a frame in the first
     * place.
     */
    val isPinnedAcrossFrames: Boolean = false,
    @Serializable(with = BlendModeSerializer::class)
    val blendMode: BlendMode = BlendMode.SrcOver,
    val warpMesh: List<Float> = emptyList(),
    @Serializable(with = OffsetSerializer::class)
    val offset: Offset = Offset.Zero,
    @Serializable(with = FiniteFloatOrZeroSerializer::class)
    val rotationX: Float = 0f,
    @Serializable(with = FiniteFloatOrZeroSerializer::class)
    val rotationY: Float = 0f,
    @Serializable(with = FiniteFloatOrZeroSerializer::class)
    val rotationZ: Float = 0f,
    /**
     * The plane's depth in the canvas's 3D space (spec/3d-space.md), scene pixels, positive away
     * from the viewer. With [rotationX] and [rotationY] it is what places a layer in 3D
     * ([isPlacedIn3D]); 0 for every layer saved before format 7.
     */
    @Serializable(with = FiniteFloatOrZeroSerializer::class)
    val positionZ: Float = 0f,
    /**
     * A 3D strokes layer's ink and guide (spec/3d-space.md). Null for every other layer. Like an
     * adjustment layer it is RASTER with no bitmap, so an older build shows it as an empty layer.
     */
    val spatial: com.hereliesaz.graffitixr.common.scene.SpatialLayerContent? = null,
    /**
     * A 3D model layer's mesh and painted texture (spec/3d-space.md, "3D model layers"). Null for
     * every other layer. RASTER with no bitmap, like a 3D strokes layer.
     */
    val model: com.hereliesaz.graffitixr.common.scene.ModelLayerContent? = null,
    /**
     * A group's surface (spec/3d-space.md, "Group surfaces"): the profile its layers are painted
     * on. Null = flat, exactly as 2D. Only meaningful on a container.
     */
    val surface: com.hereliesaz.graffitixr.common.scene.SurfaceProfile? = null,
    /**
     * Project format 11 (spec/3d-space.md, "Paint per view"): when set, this layer is not a layer the
     * user sees but the paint image of one view ([surfaceView]) of the paint layer [surfaceViewOf],
     * on a group whose surface is drawn from more than one view. It is an ordinary raster in every
     * other respect (its own bitmap file, stroke log and undo entries), kept beside its primary in
     * the same group; the layer panel and the flat compositors skip it.
     */
    val surfaceViewOf: String? = null,
    val surfaceView: com.hereliesaz.graffitixr.common.scene.SurfaceView? = null,
    @Serializable(with = FiniteFloatOrOneSerializer::class)
    val scale: Float = 1.0f,
    /**
     * Per-axis scale of the layer's own plane (spec/plane-layers P3): its x and y stretch on top of the uniform
     * [scale], so the plane is drawn `scale * scaleX` wide and `scale * scaleY` tall. 1 for every layer saved before
     * the field existed (an absent key reads as the default), which is a uniform scale.
     */
    @Serializable(with = FiniteFloatOrOneSerializer::class)
    val scaleX: Float = 1.0f,
    @Serializable(with = FiniteFloatOrOneSerializer::class)
    val scaleY: Float = 1.0f,
    /**
     * A raster layer's frame: the fixed reference rectangle its transform and the canvas mapping
     * act on (see [LayerFrame]), and where [bitmap] sits inside it. The bitmap is only the painted
     * extent and grows past the frame on any side; the frame never changes, so a layer keeps its
     * place on screen however far its paint reaches. 0 = the bitmap's own size (every layer before
     * frames existed), origin 0 = the bitmap's corner at the frame's.
     */
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val originX: Int = 0,
    val originY: Int = 0,
    val isInverted: Boolean = false,
    // Vector content. When non-empty this is a vector layer (rendered from these shapes via Canvas);
    // when empty the layer is the usual raster layer backed by [bitmap]. Defaulted for back-compat.
    val shapes: List<VectorShape> = emptyList(),
    /**
     * Figma's components. When set, this layer is a MAIN component with this id — the definition
     * instances copy their content from. When [instanceOf] is set instead, this layer is an INSTANCE
     * of that component id. A layer is never both; see [ComponentOps] for the rules and for which
     * fields an instance inherits versus owns.
     */
    val componentId: String? = null,
    val instanceOf: String? = null,
    /**
     * Figma's constraints: how this layer reacts when its parent frame resizes. Ignored when the
     * parent declares an [autoLayout], which owns its children's placement outright — see [LayoutOps].
     */
    val constraints: Constraints = Constraints(),
    /** Auto-layout settings for this layer AS A FRAME, i.e. applied to its children. */
    val autoLayout: AutoLayout = AutoLayout(),
    /**
     * Layout extent for a layer with no shape to measure (a raster or group frame). A raster layer's
     * true pixel size lives on its bitmap, which this pure module can't see, so the size that
     * participates in layout is declared rather than guessed.
     */
    @Serializable(with = FiniteFloatOrZeroSerializer::class)
    val layoutWidth: Float = 0f,
    @Serializable(with = FiniteFloatOrZeroSerializer::class)
    val layoutHeight: Float = 0f,
    /**
     * Krita's "hold frame": how many animation ticks this frame's Animation Assist frame (see
     * [AnimationFrames]) stays on screen before playback advances to the next one, as a multiple
     * of the shared [EditorUiState.animationFrameDurationMs] base tick. Only meaningful on a
     * top-level layer (a frame root) — lets uneven timing (a long hold on a key pose, a quick
     * in-between) live on the frame itself instead of needing a duplicate layer to eat the extra
     * ticks. 1 (no hold) for every ordinary layer and for every frame until the user asks
     * otherwise.
     */
    val frameHoldCount: Int = 1,
    /**
     * A [LayerType.FRAME]'s fill, drawn behind its children inside its box; null draws none. ARGB,
     * as a Long like [VectorShape.fillArgb]. Ignored on every other layer type.
     */
    val frameFillArgb: Long? = null,
    /** Whether a [LayerType.FRAME] clips its children to its box (Figma's "Clip content"). */
    val clipsContent: Boolean = false,
    /** A [LayerType.FRAME]'s corner radius, in the same units as its box. */
    @Serializable(with = FiniteFloatOrZeroSerializer::class)
    val frameRadius: Float = 0f,
    /**
     * Set on a photo **adjustment layer** (the photo sheet's Light, Color, HSL, Curves, Detail,
     * Effects, Heal and Red-eye tabs each make their own). Such a layer keeps no pixels of its own:
     * [bitmap] is a render of the layers below it, adjusted, times its mask, redone whenever they or
     * these settings change (`AdjustmentLayerRenderer`, feature/editor). Null on every other layer.
     */
    val adjustment: com.hereliesaz.graffitixr.common.photo.PhotoAdjustment? = null,
)

/** Where "Build surface from image" is: looking for a depth model, running it, or building the surface. */
enum class ReliefBuildStage { CHECKING, ESTIMATING, BUILDING }

/** A relief surface being built from the photo layer [layerId] (view state: never history or project data). */
data class ReliefBuildState(val layerId: String, val stage: ReliefBuildStage)

/** The Draw-surface chip's one-off messages (the UI words them; see the chrome strings). */
enum class SurfaceDrawNotice { NO_LAYER, LOCKED, UNAVAILABLE, TOO_SHORT, HAS_ART, NOT_READABLE, DONE, VIEW_DONE }

/**
 * Whether "Draw surface" is armed: on an existing group, or (see [EditorUiState.surfaceDrawWrapLayerId])
 * on a layer to be grouped.
 */
val EditorUiState.surfaceDrawArmed: Boolean
    get() = surfaceDrawGroupId != null || surfaceDrawWrapLayerId != null || surfaceGuide?.capturing == true ||
        surfaceGuide?.capturingRing == true

/** Whether this is a photo adjustment layer (see [Layer.adjustment]). */
/** Placed in the 3D space: a depth or an X/Y tilt (spec/3d-space.md). No toggle sets this. */
val Layer.isPlacedIn3D: Boolean
    get() = positionZ != 0f || rotationX != 0f || rotationY != 0f

/**
 * A 3D layer, as opposed to a 2D one (spec/3d-space.md, "2D and 3D layers"): placed in 3D by any
 * means (a depth or an X/Y tilt, [isPlacedIn3D]), paint on a group surface (the layer's group, or
 * the group itself, has a profile), a 3D strokes layer or a 3D model layer. Only a 3D layer has a
 * rotation axis. [layers] is the document the layer is in.
 */
fun Layer.is3DIn(layers: List<Layer>): Boolean =
    isPlacedIn3D || spatial != null || model != null ||
        com.hereliesaz.graffitixr.common.scene.SurfaceMath.ownerOf(layers, id) != null

/** [is3DIn] over the document's layers by id, built once by a caller asking for many layers. */
fun Layer.is3DIn(byId: Map<String, Layer>): Boolean =
    isPlacedIn3D || spatial != null || model != null ||
        com.hereliesaz.graffitixr.common.scene.SurfaceMath.ownerOf(byId, id) != null

/** A 3D strokes layer (spec/3d-space.md). */
val Layer.isSpatial: Boolean
    get() = spatial != null

/** A 3D model layer (spec/3d-space.md, "3D model layers"). */
val Layer.isModel: Boolean
    get() = model != null

val Layer.isAdjustment: Boolean
    get() = adjustment != null

/**
 * Whether Alpha Lock means anything for this layer.
 *
 * It confines paint to pixels that already carry alpha, so it needs a layer that is painted into and
 * has pixels of its own. A **group** has no bitmap — it composites its children — and a **vector**
 * layer is rendered from its shapes, so a stroke does not go into it either. Toggling it on either
 * sets a flag that no paint will ever consult.
 *
 * Declared here because three separate places offered the control and each used a different rule:
 * the layer row's menu allowed anything that was not a group, the layer window required no shapes,
 * and the quick menu asked nothing at all beyond a layer being active. So the same layer could offer
 * Alpha Lock in one place, refuse it in another, and silently accept a no-op in a third.
 */
val Layer.supportsAlphaLock: Boolean
    get() = type == LayerType.RASTER && shapes.isEmpty() && adjustment == null

/**
 * The subset of a layer's visual/aesthetic properties that can be changed without replacing
 * the whole layer. Used by Op.LayerPropsChange to stream property-only mutations over the wire.
 */
@Serializable
data class LayerProps(
    val isVisible: Boolean = true,
    val opacity: Float = 1.0f,
    val brightness: Float = 0.0f,
    val contrast: Float = 1.0f,
    val saturation: Float = 1.0f,
    val colorBalanceR: Float = 1.0f,
    val colorBalanceG: Float = 1.0f,
    val colorBalanceB: Float = 1.0f,
    val isImageLocked: Boolean = false,
    val alphaLock: Boolean = false,
    val isInverted: Boolean = false,
    @Serializable(with = BlendModeSerializer::class)
    val blendMode: BlendMode = BlendMode.SrcOver,
    val clipToLayerBelow: Boolean = false,
    val isPinnedAcrossFrames: Boolean = false,
    /**
     * The rest of a layer's non-pixel state. Null from a peer that predates it, which then updates
     * only the fields above; present, it replaces every field it holds.
     */
    val extended: LayerExtProps? = null,
)

/**
 * The layer state [LayerProps] didn't originally carry: the photo adjustment (with its mask, heal
 * and red-eye spots), design constraints and auto-layout, component links, frame styling, the warp
 * mesh, the name and a text layer's [textParams]. Every field is the layer's actual value (a null
 * adjustment is no adjustment), except [textParams]: null there means "not sent" (a peer that
 * predates it), so a receiver keeps its own, since props never turn a text layer into a non-text one.
 *
 * The mask's pixels are not here, only its revision: they travel in [Op.AdjustmentMaskData].
 */
// A peer that predates surfaces may still send the retired `plane3D` key: skipped, not rejected.
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@kotlinx.serialization.json.JsonIgnoreUnknownKeys
@Serializable
data class LayerExtProps(
    val name: String,
    val type: LayerType = LayerType.RASTER,
    val adjustment: com.hereliesaz.graffitixr.common.photo.PhotoAdjustment? = null,
    val constraints: Constraints = Constraints(),
    val autoLayout: AutoLayout = AutoLayout(),
    val componentId: String? = null,
    val instanceOf: String? = null,
    val warpMesh: List<Float> = emptyList(),
    val frameFillArgb: Long? = null,
    val clipsContent: Boolean = false,
    val frameRadius: Float = 0f,
    val frameHoldCount: Int = 1,
    val isSketch: Boolean = false,
    val isLinked: Boolean = false,
    /** The text layer's content and formatting (font, size, colour, spacing, style); null = not sent. */
    val textParams: TextLayerParams? = null,
    /** [Layer.surface]; only read when [surfaceSent] (a peer that predates surfaces sends neither). */
    val surface: com.hereliesaz.graffitixr.common.scene.SurfaceProfile? = null,
    val surfaceSent: Boolean = false,
)

/** Everything [LayerProps] carries, read from this layer. */
fun Layer.toLayerProps(): LayerProps = LayerProps(
    isVisible = isVisible,
    opacity = opacity,
    brightness = brightness,
    contrast = contrast,
    saturation = saturation,
    colorBalanceR = colorBalanceR,
    colorBalanceG = colorBalanceG,
    colorBalanceB = colorBalanceB,
    isImageLocked = isImageLocked,
    alphaLock = alphaLock,
    isInverted = isInverted,
    blendMode = blendMode,
    clipToLayerBelow = clipToLayerBelow,
    isPinnedAcrossFrames = isPinnedAcrossFrames,
    extended = LayerExtProps(
        name = name,
        type = type,
        adjustment = adjustment,
        constraints = constraints,
        autoLayout = autoLayout,
        componentId = componentId,
        instanceOf = instanceOf,
        warpMesh = warpMesh,
        frameFillArgb = frameFillArgb,
        clipsContent = clipsContent,
        frameRadius = frameRadius,
        frameHoldCount = frameHoldCount,
        isSketch = isSketch,
        isLinked = isLinked,
        textParams = textParams,
        surface = surface,
        surfaceSent = true,
    ),
)

/** This layer with [props] applied: what a peer's [Op.LayerPropsChange] does to it. */
fun Layer.withLayerProps(props: LayerProps): Layer {
    val base = copy(
        isVisible = props.isVisible,
        opacity = props.opacity,
        brightness = props.brightness,
        contrast = props.contrast,
        saturation = props.saturation,
        colorBalanceR = props.colorBalanceR,
        colorBalanceG = props.colorBalanceG,
        colorBalanceB = props.colorBalanceB,
        isImageLocked = props.isImageLocked,
        alphaLock = props.alphaLock,
        isInverted = props.isInverted,
        blendMode = props.blendMode,
        clipToLayerBelow = props.clipToLayerBelow,
        isPinnedAcrossFrames = props.isPinnedAcrossFrames,
    )
    val x = props.extended ?: return base
    return base.copy(
        name = x.name,
        type = x.type,
        adjustment = x.adjustment,
        constraints = x.constraints,
        autoLayout = x.autoLayout,
        componentId = x.componentId,
        instanceOf = x.instanceOf,
        warpMesh = x.warpMesh,
        frameFillArgb = x.frameFillArgb,
        clipsContent = x.clipsContent,
        frameRadius = x.frameRadius,
        frameHoldCount = x.frameHoldCount,
        isSketch = x.isSketch,
        isLinked = x.isLinked,
        textParams = x.textParams ?: textParams,
        surface = if (x.surfaceSent) x.surface else surface,
    )
}

/**
 * A completed brush stroke, coarse-grained: only emitted once the user lifts their finger.
 * Points are encoded as interleaved [x0, y0, x1, y1, ...] for compact wire transfer.
 */
@Serializable
data class BrushStroke(
    val points: List<Float> = emptyList(),
    val colorArgb: Long = 0xFFFFFFFF,
    val brushSize: Float = 50f,
    val brushFeathering: Float = 0f,
    // Despite the name, a [Tool] ordinal (read back with Tool.entries[...]); the default is the
    // Brush. It used to be 3 with a "BlendMode.SrcOver" comment, which decodes as Tool.BLUR.
    // Projects are written with encodeDefaults = true, so no saved stroke relies on the default.
    val blendModeOrdinal: Int = Tool.BRUSH.ordinal,
    val opacity: Float = 1f,
    // Aligned 1:1 with `points` (one per x,y pair, not per float). Empty reads as full pressure.
    val pressures: List<Float> = emptyList(),
    // [InkUtensil.id] of the Jetpack Ink utensil that drew this stroke; null for every other brush.
    // A guest that knows the id re-renders the stroke through that Ink family; one that doesn't
    // (unknown id) falls back to the round brush, as every Ink stroke did before this field existed.
    // Null is the default and is not encoded, so round-brush strokes are byte-identical on the wire.
    val inkUtensilId: String? = null,
)

/**
 * UI panels available for interaction within the editor interface.
 *
 * No `LAYERS` and no `ADJUSTMENTS`. The layers moved into their own floating rail, so the panel that
 * constant selected was deleted along with the intent that used to select it — and `ADJUSTMENTS` was
 * never referenced anywhere at all, a second spelling of `ADJUST` that no reducer produced and no
 * screen rendered. A constant nothing can produce is a branch every reader has to rule out.
 */
enum class EditorPanel {
    NONE,
    TRANSFORM,
    COLOR,
    ADJUST,
    EXTENSIONS
}

/**
 * Transformation axes for 3D manipulation.
 */
/** What a Move or Transform drag is changing, for its readout. */
enum class PoseHudKind { SLIDE, TURN, SCALE }

/**
 * A live Move or Transform drag as the triangle shows it: [value] is the running total (scene pixels moved, degrees
 * turned, or the scale multiplier), on [axis] when one side is being dragged. [axisLine] is Move's projected-axis line
 * `[x0, y0, x1, y1]` in canvas pixels, empty when there is none (edge-on, or not Move).
 */
data class PoseHud(
    val kind: PoseHudKind,
    val axis: RotationAxis?,
    val value: Float,
    val axisLine: List<Float> = emptyList(),
)

enum class RotationAxis {
    X,
    Y,
    Z
}

/**
 * Real-time stroke rendering: the mutable bitmap being actively drawn into, and which layer it
 * belongs to. [version] is incremented after each stroke segment so the one composable displaying it
 * re-reads the modified pixels.
 *
 * Deliberately its **own** [StateFlow][kotlinx.coroutines.flow.StateFlow]
 * (`EditorViewModel.liveStroke`), not a field on [EditorUiState]: a brush stroke updates this at up to
 * the input sample rate (60+ Hz) while the finger is down, and `EditorUiState` is one big data class
 * threaded through most of the editor's composables as a single parameter. Publishing every stroke
 * segment through *that* StateFlow made every composable holding a `uiState: EditorUiState` parameter
 * — every layer in the stack, not just the one being painted — recompose on every sample, because
 * Compose's skip check is `uiState == previousUiState`, and a changed [version] makes that false for
 * the whole object regardless of which layer actually changed. On a stroke of any real length the
 * per-sample work fell behind the incoming touch samples and the visible line lagged the finger by as
 * much as a second. Splitting this out means only the specific layer whose id equals [layerId]
 * observes a change; everything else keeps the same, skippable value.
 */
data class LiveStroke(
    val layerId: String? = null,
    val bitmap: Bitmap? = null,
    val version: Int = 0,
)

/**
 * The global state for the Editor UI.
 */
data class EditorUiState(
    val projectId: String? = null,
    val layers: List<Layer> = emptyList(),
    val backgroundBitmap: Bitmap? = null,
    val activeLayerId: String? = null,
    /**
     * Layers selected together (spec/3d-plane-layers.md, section 3). Session only, never saved. INSERTION-ORDERED
     * (always a [LinkedHashSet]-ordered set; the reducer builds it so): the first element is the first layer selected
     * ([firstSelectedLayerId]), later ones in the order they were added. Empty means plain
     * single selection by [activeLayerId]; when not empty, [activeLayerId] is a member (the one touched last). Read it
     * through [effectiveSelectedLayerIds], which also drops ids that are gone.
     */
    val selectedLayerIds: Set<String> = emptySet(),
    /**
     * Move and Transform frame chip (spec/3d-plane-layers.md, "Move tool"): false takes the three axes from the
     * selection's own plane (the first selected layer's, for a mixed selection), true from the world. Session only.
     */
    val moveFrameWorld: Boolean = false,
    /** Transform's multi-layer scale variant chip: each layer scales about its own centre. Session only. */
    val scaleEachInPlace: Boolean = false,
    /** The live Move or Transform drag's readout for the triangle; null when no drag is on. Never saved. */
    val poseHud: PoseHud? = null,
    val activePanel: EditorPanel = EditorPanel.NONE,
    // FIX: Default to NONE so transform gestures are always the baseline
    val activeTool: Tool = Tool.NONE,
    /** What the Shape tool ([Tool.FRAME]) draws; mirrors the persisted preference (see EditorViewModel's init). */
    val shapeToolMode: ShapeToolMode = ShapeToolMode.DEFAULT,
    val lastCropTool: String = "tool.crop",
    val hideUiForCapture: Boolean = false,
    val isRightHanded: Boolean = true,
    /** Mirrors the persisted Settings "Imperial units" toggle — see EditorViewModel's init collector. */
    val isImperialUnits: Boolean = false,
    /** Mirrors the persisted per-gesture action mapping — see EditorViewModel's init collector. */
    val gestureMapping: Map<GestureSlot, GestureAction> = DEFAULT_GESTURE_MAPPING,
    val gestureInProgress: Boolean = false,
    val showRotationAxisFeedback: Boolean = false,
    val activeRotationAxis: RotationAxis = RotationAxis.Z,
    /**
     * "Draw surface" armed on this group (spec/3d-space.md, "Group surfaces"): the next stroke is
     * its profile instead of paint. Null = not armed.
     */
    val surfaceDrawGroupId: String? = null,
    /**
     * "Draw surface" armed on the layer [surfaceDrawWrapLayerId], which sits in no group: the group
     * it needs is made only when the profile is captured (the wrap and the profile are one undo
     * step), so arming and cancelling change nothing in the document. Null = not armed this way.
     */
    val surfaceDrawWrapLayerId: String? = null,
    /**
     * What the Draw-surface prompt chip says besides its prompt: why the 3D slot could not arm, why
     * a captured line was refused, or that the surface is set. Null = nothing to say.
     */
    val surfaceDrawNotice: SurfaceDrawNotice? = null,
    /**
     * Which view the armed "Draw surface" stroke is (spec/3d-space.md, multi-view surfaces): the front
     * is drawn from wherever the camera is; the side and top first turn the camera to look along them.
     */
    val surfaceDrawView: com.hereliesaz.graffitixr.common.scene.SurfaceView =
        com.hereliesaz.graffitixr.common.scene.SurfaceView.FRONT,
    /** The camera to put back when a side or top view is captured or cancelled; null = nothing to restore. */
    val surfaceReturnCamera: com.hereliesaz.graffitixr.common.scene.SceneCamera? = null,
    /**
     * The guided surface flow (spec/guided-surface.md): the open walk through up to three surfaces and the drawings it
     * holds until Done. Null = closed. View state: never saved, never in history, never sent to co-op.
     */
    val surfaceGuide: com.hereliesaz.graffitixr.common.scene.SurfaceGuideState? = null,
    /** Why the guided flow is not offered, or closed itself, for the UI to word; null = nothing to say. View state. */
    val surfaceGuideReason: com.hereliesaz.graffitixr.common.scene.SurfaceGuideReason? = null,
    /** How the guided flow last ended (nothing made, cancelled, committed), for the chip to say so; null = none. */
    val surfaceGuideEnd: com.hereliesaz.graffitixr.common.scene.GuideEnd? = null,
    /**
     * The surface guide grid toggle (spec/3d-space.md, "Guide grid"). Every visible group's
     * surface shows its mesh ([com.hereliesaz.graffitixr.common.scene.SurfaceMath.gridGroupIds]).
     * Off by default: the guide is explicit, so no wire-mesh box sits in the way of 3D work until the
     * rail's "#" asks for it. View state, never saved, so there is nothing to migrate.
     */
    val surfaceGridVisible: Boolean = false,
    /**
     * The camera-facing stroke rule (R1, spec/3d-space.md "Adopting the view plane"): on, a stroke goes on the plane
     * that faces the camera; off, strokes are attributed as before it. On by default, independent of whether the
     * wire mesh ([surfaceGridVisible]) is drawn. View state, never saved.
     */
    val cameraFacingStrokes: Boolean = true,
    /**
     * The canvas's own reference grid (`InfiniteGrid`), the rail's "#" in a project with no 3D group. View
     * state, never saved, like [surfaceGridVisible]. Separate from it on purpose: it only hides or shows the
     * drawn grid, and no stroke rule reads it (the camera-facing rule is [surfaceGridVisible]'s). A project
     * with a 3D group always shows the grid.
     */
    val canvasGridVisible: Boolean = true,
    /**
     * The 3D button's chooser of the active surface group's views (front, side, top) is up. View
     * state, never saved; see EditorViewModel.onAxisSlotTapped.
     */
    val surfaceViewsMenuOpen: Boolean = false,
    /**
     * The draw plane's depth, relative to the automatic one (spec/3d-space.md, "Draw plane depth"): null =
     * automatic. Session only, never saved;
     * it lapses by itself (see [DrawPlaneDepth.holdsIn]) when the camera, the active layer or the project changes.
     */
    val drawPlane: DrawPlaneDepth? = null,
    /** The draw-plane guide wireframe shows: while the depth is dragged and about a second after. View state. */
    val drawPlaneGuideShown: Boolean = false,
    /**
     * "Snap to planes" (spec/3d-space.md, "Snap to stroked planes"): the draw-plane depth drag and the two-finger orbit
     * pull magnetically to planes that carry brush strokes. On by default; session only, never saved.
     */
    val snapToPlanes: Boolean = true,
    /** The stroked layer whose plane a snap just captured, for the brief highlight; null = none. View state. */
    val snapPlaneLayerId: String? = null,
    /** "Build surface from image" in progress, for the chip's progress line and Cancel; null = not building. */
    val reliefBuild: ReliefBuildState? = null,
    val undoCount: Int = 0,
    val redoCount: Int = 0,
    val isLoading: Boolean = false,
    /** How many long operations are running; [isLoading] is `loadingJobs > 0`. */
    val loadingJobs: Int = 0,
    /** What the newest running operation is doing ("Exporting PNG…"), shown under the spinner. */
    val loadingLabel: String? = null,
    /** Whether the running operation offers Cancel. */
    val loadingCancellable: Boolean = false,
    val brushSize: Float = 50f,
    // Mirrors the persisted Settings "Brush size locked to screen" toggle -- see EditorViewModel's
    // init collector. Off (default): brushSize is a document-space footprint, like Photoshop/
    // Procreate's default -- the same slider value paints the same real mark on the artwork
    // regardless of zoom, so it looks bigger on screen zoomed in and smaller zoomed out. On: the
    // slider value is instead the on-screen footprint -- the brush looks the same size at every zoom
    // level, so the real mark it leaves shrinks as you zoom in and grows as you zoom out. See
    // EditorViewModel.effectivePaintBrushSize, the single place this is applied.
    val brushSizeFixedOnScreen: Boolean = false,
    // Mirrors the persisted Settings "Clean up surface outlines" toggle (default on): when a surface
    // outline stroke ends, EditorViewModel.onSurfaceProfileDrawn runs OutlineAssist on it.
    val surfaceOutlineAssist: Boolean = true,
    // Feathering [0..1]: 0 = hard edge, 1 = fully soft (blur radius = brushSize)
    val brushFeathering: Float = 0f,
    // Stroke-level opacity ceiling [0..1] for the built-in round brush (Tool.BRUSH with no azphalt
    // stamp selected) — Procreate's "Opacity". Unlike flow (below), this caps the WHOLE stroke's
    // resulting coverage regardless of self-overlap, so a translucent stroke that loops back on
    // itself doesn't paint darker where it crosses. Ignored by every other tool and by stamp brushes,
    // which use flow instead.
    val brushOpacity: Float = 1f,
    // Selected azphalt stamp-brush name, or null for the legacy built-in round brush. When set, the
    // brush control's second axis is flow (below) rather than hardness. Defaults to the bundled GPU
    // "Round" (BuiltInBrushes.DEFAULT_NAME; kept in sync by BuiltInBrushesTest).
    val activeBrushName: String? = "Round",
    // Flow [0..1] for an azphalt stamp brush: per-dab paint build-up. Ignored by the built-in brush.
    val brushFlow: Float = 1f,
    val stabilizerLevel: Int = 0,
    // Which of StrokeStabilizer's three algorithms `stabilizerLevel` drives — see
    // docs/Native Rendering Engine Design.md §6.
    val stabilizerAlgorithm: StabilizerAlgorithm = StabilizerAlgorithm.STABILIZATION,
    // Ceiling on touch samples rendered per second while drawing (0 = unthrottled). The editor
    // renders a frame per recorded sample, so this is the main lever on drawing's power draw.
    val inputSampleRateHz: Int = 60,
    // Fraction of screen resolution new layers allocate at. Every layer is a full ARGB_8888 bitmap,
    // so halving this quarters the bytes per layer — the main lever on memory.
    val canvasRenderScale: Float = 1f,
    val wrapAroundMode: Boolean = false,
    // Procreate's time-lapse: while true, EditorViewModel streams a downsampled canvas snapshot to
    // a GIF file after every committed stroke (see TimeLapseRecorder). Transient UI state, not history.
    val isTimeLapseRecording: Boolean = false,
    // Procreate's Animation Assist: each top-level layer is a frame (see AnimationFrames). Entering
    // this mode doesn't touch any layer's persisted isVisible — the canvas renderer computes a
    // per-frame opacity override instead, so turning it off leaves every layer exactly as it was.
    val isAnimationMode: Boolean = false,
    val isAnimationPlaying: Boolean = false,
    val activeFrameIndex: Int = 0,
    val onionSkinEnabled: Boolean = false,
    // Krita's onion skin: past and future neighbours fade in independently, so you can e.g. see
    // three frames of history behind a clean line with nothing ahead of it. Each count is frames
    // shown faded on that side of the active one when onion skinning is on.
    val onionSkinPastCount: Int = 1,
    val onionSkinFutureCount: Int = 1,
    val animationFrameDurationMs: Int = 100,
    val animationLoopMode: AnimationLoopMode = AnimationLoopMode.LOOP,
    /**
     * Krita's playback range: which frames Play and GIF export actually cycle through, distinct
     * from which frames *exist* — so a subrange can be previewed/exported without touching the
     * layer stack. -1 means "the last frame, whatever that currently is" rather than a frame count
     * baked in here, since the frame count is derived from the layer stack and can change out from
     * under this state. Frame stepping (Prev/Next/onSelectFrame) ignores the range and always
     * reaches every frame — the range only gates Play and export.
     */
    val animationRangeStart: Int = 0,
    val animationRangeEnd: Int = -1,
    // Brush Studio's working copy. Non-null means the editor is open; the draft is applied to the
    // live brush on every edit (so the canvas previews it), and only written to disk on Save.
    val brushStudioDraft: com.hereliesaz.graffitixr.common.azphalt.AzphaltBrush? = null,
    // Set when the draft came from an existing saved brush, so Save overwrites it instead of
    // forking a near-duplicate every time it's reopened.
    val brushStudioEditingId: String? = null,
    // In-app azphalt store browse (spec/repository-api.md): Graffux is a client of the Repository API,
    // not a delegated-only host — see BrowseStoreWindow. Transient UI state, not history.
    val storeBrowseQuery: String = "",
    val storeBrowseResults: List<com.hereliesaz.graffitixr.common.azphalt.PackageSummary> = emptyList(),
    val storeBrowseLoading: Boolean = false,
    /** Set on a failed search/browse fetch; null means no error is currently showing. */
    val storeBrowseError: String? = null,
    /** Installed extension id -> the newer version the repository reports (POST /updates), for the
     *  "Update" badge in [StoreWindow]. Absent = no known update, not "checked and none exists". */
    val storeUpdatesAvailable: Map<String, String> = emptyMap(),
    /** Package ids currently downloading/installing from the in-app browse, for a per-card spinner. */
    val storeInstallingIds: Set<String> = emptySet(),
    // Vector node editing (Figma's vector pen): the id of the PATH layer whose nodes are being
    // edited, or null when not in node-edit mode. Transient UI state — the *edits* are undoable,
    // entering the mode isn't.
    val pathEditLayerId: String? = null,
    val selectedNodeIndex: Int? = null,
    // Shared styles (see StyleOps). Unlike components, which are derived from the layer stack,
    // a style has no layer to live on — these ARE the definitions, and the artwork stores only ids.
    val colorStyles: List<ColorStyle> = emptyList(),
    val textStyles: List<TextStyle> = emptyList(),
    // Procreate's selection: while set, every raster tool is confined to this region and a
    // marching-ants outline traces it. Transient UI state, not history — the *edits* made inside
    // a selection are undoable, the act of selecting isn't.
    val selection: Selection? = null,
    // How the next drag on the selection canvas is read (Procreate's selection modes). It outlives
    // the selection it makes, so picking Ellipse once keeps drawing ellipses until it's changed —
    // the mode is a setting on the tool, not a property of the region it produced.
    val selectionShape: SelectionShape = SelectionShape.FREEHAND,
    // What a completed selection drag does to the selection already there. Orthogonal to the shape
    // — any shape can be added or removed, which is how a lasso subtracted from a rectangle gets a
    // region neither could draw on its own.
    val selectionOp: SelectionOp = SelectionOp.NEW,
    // Per-channel colour distance the Automatic selection treats as "the same colour", 0..255.
    // Shared with nothing: the paint bucket keeps its own default, because reaching for the wand
    // and reaching for the bucket are different intents even where the spread is identical.
    val magicWandTolerance: Int = 32,
    // Where Tool.CLONE samples from, in screen space. Null means the tool is armed but unaimed — a
    // tap sets it, and until then a drag would have nothing to copy. Survives strokes, so a source
    // picked once serves every stroke after it until it is reset.
    val cloneSource: Offset? = null,
    // On a multi-view surface the view image [cloneSource] is a flat point of (spec/3d-space.md, "Paint per
    // view"); a clone stroke copies within that image only. Null on every other layer.
    val cloneSourceView: com.hereliesaz.graffitixr.common.scene.SurfaceView? = null,
    // Whether Paste has anything to paste. The pixels themselves live in the ViewModel, not here —
    // a full-canvas bitmap in UiState would be compared on every recomposition for no gain, and
    // the UI only ever needs the yes/no.
    val hasClipboard: Boolean = false,
    // Named selections the user has put aside (Procreate's Save & Load). Stored as part of the
    // project, so a region worked out once survives closing the app.
    val savedSelections: List<SavedSelection> = emptyList(),
    // The editor canvas's current size in px. Screen-space geometry — selections, clone sources,
    // warp handles — is only meaningful against the canvas it was authored on, and until now the
    // only record of that was whatever the last brush stroke happened to set.
    val canvasSize: IntSize = IntSize.Zero,
    // Which Transform mode the panel is in, and — while it is a bending one — where the handles
    // currently sit, in screen space like every other gesture-authored geometry here. Empty means
    // the grid has not been laid over the layer yet.
    val transformMode: TransformMode = TransformMode.FREEFORM,
    val warpHandles: List<Offset> = emptyList(),
    // Transient HUD confirmations, Procreate-style: a short-lived pill ("Undo", "Redo") at the top
    // of the canvas, and a brush-diameter preview circle while the size slider moves.
    // Procreate's QuickMenu: the screen point the radial menu is open at, or null when closed.
    val quickMenuAt: Offset? = null,
    val hudMessage: String? = null,
    val brushHudVisible: Boolean = false,
    val activeColor: Color = Color.White,
    /** Krita-style background/secondary paint colour used by gradient Source/Mix brushes. */
    val secondaryColor: Color = Color.Black,
    /**
     * The paint bucket's gradient: null fills flat with [activeColor]; an angle in degrees (0 = left to right, 90 =
     * top to bottom) ramps the region from [activeColor] to [secondaryColor] along it. Session state, not saved.
     */
    val fillGradientAngle: Float? = null,
    val showColorPicker: Boolean = false,
    val showDiagOverlay: Boolean = false,

    // The workspace colour behind every layer and under the export. Dark gray until the user picks their own.
    val canvasBackground: Color = DEFAULT_CANVAS_BACKGROUND,
    // The only bounded size: the part of the infinite workspace an export renders (spec/infinite-workspace.md).
    val exportRegion: ExportRegion = ExportRegion.DEFAULT,
    // The drawing guides (spec/drawing-guides.md): the project's axis lines, ellipses, rulers, perspective and
    // isometric guides, in world space. Saved with the project (format 19). Not the layer-alignment snap lines.
    val drawingGuides: List<com.hereliesaz.graffitixr.common.guides.DrawingGuide> = emptyList(),
    // Whether strokes are pulled onto the drawing guides. A session setting, on by default: a guide that does not
    // pull is only a picture of one, and the panel's switch turns it off.
    val guideSnap: Boolean = true,
    // Symmetry (spec/drawing-guides.md): each stroke is repeated about a centre when it ends. Session state.
    /** The curve-copy session (spec/curve-copy.md), or null when none is open. Session state, never saved. */
    val curveCopy: CurveCopyState? = null,
    /** The revolve sketch (profile, then axis) is open (spec/revolve-guide.md). */
    val revolveOpen: Boolean = false,
    val symmetry: com.hereliesaz.graffitixr.common.guides.SymmetrySettings =
        com.hereliesaz.graffitixr.common.guides.SymmetrySettings(),
    /** The focal-length panel is open (the 3D rail's Focal length control). Session state. */
    val focalPanelOpen: Boolean = false,

    // The Guides panel (the 3D rail's Guides control) is open, and the guide whose handles are showing.
    val guidePanelOpen: Boolean = false,
    val selectedGuideId: String? = null,
    // The project's canvas surface (SubstratePreset.id in core/engine): the tooth every stamp brush
    // with a non-zero substrate response deposits against. "smooth" is the historical, tooth-free path.
    val canvasSubstrateId: String = "smooth",
    // One-shot: set to a freshly-created text layer's id so the UI can immediately open its
    // edit-text box. Cleared once consumed.
    val autoEditTextLayerId: String? = null,

    // Infinite-canvas camera: maps the layer "world" (the screen-sized document space each layer's
    // offset/scale is expressed in) onto the physical screen. screen = viewportOffset + world *
    // viewportZoom (top-left origin). Identity (Zero / 1f) reproduces the pre-camera behaviour.
    val viewportOffset: Offset = CanvasViewport.DEFAULT_OFFSET,
    val viewportZoom: Float = 1f,
    // Camera rotation in degrees (two-finger twist rotates the whole canvas about the pinch centroid).
    val viewportRotation: Float = 0f,
    // Active snap guide lines (world-space) shown while dragging a layer: vertical lines at these x's,
    // horizontal at these y's. Empty when not snapping.
    val snapGuidesX: List<Float> = emptyList(),
    val snapGuidesY: List<Float> = emptyList(),
    // Hold-to-compare on the photo sheet: while true the canvas draws no adjustment layer, so the
    // photo shows as it was. Transient UI state, never history.
    val photoCompare: Boolean = false,
    // The document's crop and geometry (the photo sheet's Crop tab): a whole-document setting,
    // non-destructive, so reopening Crop shows the full photo again. Saved with the project.
    val documentCrop: com.hereliesaz.graffitixr.common.photo.DocumentCrop =
        com.hereliesaz.graffitixr.common.photo.DocumentCrop(),
    // True while the Crop tab is open: the canvas shows the whole transformed photo with the crop
    // frame over it instead of only what the crop keeps. Transient UI state.
    val cropEditing: Boolean = false,
    // True while the export-frame preview is up (a 3D project, before a document export runs): the
    // canvas shows the artboard rectangle the export will crop to, with Export / Cancel. Transient.
    val exportPreview: Boolean = false,
    // The 3D view's depth of field (spec/3d-depth-of-field.md). Off by default; a view setting, never saved.
    val sceneDof: com.hereliesaz.graffitixr.common.scene.DofSettings =
        com.hereliesaz.graffitixr.common.scene.DofSettings(),
    // The canvas's 3D camera (spec/3d-space.md). Saved with the project; the default projects the
    // scene onto the canvas exactly as the 2D canvas draws. View state, not history.
    val sceneCamera: com.hereliesaz.graffitixr.common.scene.SceneCamera =
        com.hereliesaz.graffitixr.common.scene.SceneCamera(),
    // The 3D view's render pass: lighting, ground shadow, toon (spec/3d-render-pass.md). Off by default;
    // a view setting like the camera, never saved with the project.
    val sceneRender: com.hereliesaz.graffitixr.common.scene.RenderSettings =
        com.hereliesaz.graffitixr.common.scene.RenderSettings(),
    // A paint stroke on a 3D model layer in progress (its texture being painted), or null.
    // Transient, like the live 2D stroke; the depth pass draws it in place of the saved texture.
    val modelDraft: com.hereliesaz.graffitixr.common.scene.ModelDraft? = null,
)


/** The canvas surround colour a new document starts with, until the user sets their own. */
private const val DARK_GRAY_ARGB = 0xFF2B2B2BL
val DEFAULT_CANVAS_BACKGROUND: Color = Color(DARK_GRAY_ARGB)

/**
 * The editor's reference grid and the default framing of the canvas against it. The canvas starts
 * (and Fit returns) [MARGIN_SQUARES] grid squares in from the top and left screen edges, so that much
 * of the grid shows outside the artboard on those sides.
 */
object CanvasViewport {
    /** World-pixel size of one reference-grid square. Keep equal to the `spacing` default of the
     *  grid and rulers in EditorScreen.kt. */
    const val GRID_SPACING = 48f
    const val MARGIN_SQUARES = 1.5f
    val DEFAULT_OFFSET: Offset = Offset(GRID_SPACING * MARGIN_SQUARES, GRID_SPACING * MARGIN_SQUARES)
}

/**
 * A draw-plane depth, relative to the automatic one: the [factor] the automatic eye-to-plane distance is multiplied by
 * (1 = automatic), and the view it was set in. The automatic distance follows the camera, the pivot and the last
 * stroke's
 * plane (spec/3d-space.md, "Draw plane depth"), so the effective distance is worked out from them each time it is used.
 * It holds only while that view does ([holdsIn]): any orbit, pan, zoom or Reset view, another active layer, a resized
 * canvas or another project makes the plane automatic again.
 */
data class DrawPlaneDepth(
    val factor: Float,
    val camera: com.hereliesaz.graffitixr.common.scene.SceneCamera,
    val viewportZoom: Float,
    val viewportOffset: Offset,
    val viewportRotation: Float,
    val activeLayerId: String?,
    val projectId: String?,
    val canvasSize: IntSize,
) {
    /** Whether [state] is still the view this depth was set in (a resized canvas is another view). */
    fun holdsIn(state: EditorUiState): Boolean =
        canvasSize == state.canvasSize && camera == state.sceneCamera && viewportZoom == state.viewportZoom &&
            viewportOffset == state.viewportOffset && viewportRotation == state.viewportRotation &&
            activeLayerId == state.activeLayerId && projectId == state.projectId

    companion object {
        /** [factor] set in [state]'s view. */
        fun of(factor: Float, state: EditorUiState) = DrawPlaneDepth(
            factor, state.sceneCamera, state.viewportZoom, state.viewportOffset, state.viewportRotation,
            state.activeLayerId, state.projectId, state.canvasSize,
        )
    }
}

/**
 * The layer that was selected first: the head of the ordered [EditorUiState.selectedLayerIds] (or the active layer
 * for a single selection). A multi-selection with no common plane takes its Move and Transform axes from it.
 */
val EditorUiState.firstSelectedLayerId: String?
    get() = effectiveSelectedLayerIds.firstOrNull()

/**
 * The layers an operation acts on: [EditorUiState.selectedLayerIds] without ids no longer in the stack, or, when
 * that is empty or lacks the active layer (a write that bypassed the reducer), just the active layer.
 */
val EditorUiState.effectiveSelectedLayerIds: Set<String>
    get() {
        val live = selectedLayerIds.filterTo(LinkedHashSet()) { id -> layers.any { it.id == id } }
        val active = activeLayerId
        return if (live.isNotEmpty() && (active == null || active in live)) live else setOfNotNull(active)
    }

/**
 * An open curve-copy session: the curves drawn on [sourceLayerId] since it began can be copied ([copied] is how many
 * the last copy took) and pasted onto another layer.
 */
data class CurveCopyState(val sourceLayerId: String, val copied: Int = 0)

package com.hereliesaz.graffitixr.common.model

import android.net.Uri
import androidx.compose.ui.geometry.Offset
import kotlinx.serialization.Serializable
import com.hereliesaz.graffitixr.common.serialization.UriSerializer
import com.hereliesaz.graffitixr.common.serialization.OffsetSerializer
import java.util.UUID

/** Horizontal alignment of a text layer's lines inside its box (format 16). Stored by name. */
@Serializable
enum class TextBoxAlign { LEFT, CENTER, RIGHT }

/**
 * A text layer's content and formatting. Since format 16 the layer is a real box: [boxWidthDp] null
 * is "auto" (the box is as wide as the widest line and nothing wraps, which is how every earlier
 * layer renders); a number wraps the text at that width. [align] places each line inside the box.
 */
@Serializable
data class TextLayerParams(
    val text: String = "",
    val fontName: String = "Roboto",
    val fontSizeDp: Float = 150f,
    val colorArgb: Int = 0xFFFFFFFF.toInt(),
    val letterSpacingEm: Float = 0f,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val hasOutline: Boolean = false,
    val outlineWidthDp: Float = 4f,
    val outlineColorArgb: Int = 0xFF000000.toInt(),
    val hasDropShadow: Boolean = false,
    val shadowRadiusDp: Float = 8f,
    val shadowDxDp: Float = 4f,
    val shadowDyDp: Float = 4f,
    val shadowColorArgb: Int = 0x88000000.toInt(),
    /**
     * Shared text-style reference (see [StyleOps]). When set, the typography below is owned by the
     * named token; [StyleOps.resolve] writes its values into these fields. [text] is never part of
     * a style — content stays per-layer.
     */
    val styleId: String? = null,
    /**
     * Box width in dp; null = auto (as wide as the widest line, no wrapping). Format 16.
     *
     * Reserved for the text-on-canvas work (spec/text-box.md): nothing writes it yet (no UI sets it), so every
     * layer carries null and rasterizes as before. It is in the format now so projects saved by that work open
     * here; the migration is the only other writer.
     */
    val boxWidthDp: Float? = null,
    /**
     * Line alignment inside the box. Format 16.
     *
     * Reserved for the text-on-canvas work alongside [boxWidthDp]: no UI writes it yet. It is not the layer
     * alignment of the Align controls (`alignActiveLayer`), which moves the layer on the canvas.
     */
    val align: TextBoxAlign = TextBoxAlign.LEFT,
)

@Serializable
data class OverlayLayer(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Layer",
    @Serializable(with = UriSerializer::class)
    val uri: Uri,
    val scale: Float = 1.0f,
    @Serializable(with = OffsetSerializer::class)
    val offset: Offset = Offset.Zero,
    val rotationX: Float = 0f,
    val rotationY: Float = 0f,
    val rotationZ: Float = 0f,
    val opacity: Float = 1.0f,
    val blendMode: BlendMode = BlendMode.SrcOver,
    val brightness: Float = 0f,
    val contrast: Float = 1.0f,
    val saturation: Float = 1.0f,
    // Neutral colour-balance multiplier is 1.0 (matches Layer/LegacyVisuals). The old 0f default
    // meant a save missing these keys decoded to 0 and rendered every channel black on load.
    val colorBalanceR: Float = 1.0f,
    val colorBalanceG: Float = 1.0f,
    val colorBalanceB: Float = 1.0f,
    val isImageLocked: Boolean = false,
    val alphaLock: Boolean = false,
    val clipToLayerBelow: Boolean = false,
    // Layer hierarchy — Layer already carried these at runtime, but this mapping never persisted
    // them, so a group (or a group membership) silently reset to flat/RASTER on reload.
    val parentId: String? = null,
    val layerType: LayerType = LayerType.RASTER,
    // Component links, persisted for the same reason as the hierarchy above: without them a main
    // component and its instances would reload as unrelated copies that no longer track each other.
    val componentId: String? = null,
    val instanceOf: String? = null,
    // Layout, persisted for the same reason as the hierarchy and component links above: without
    // these a reopened frame would forget how it arranges its children and how they resize.
    val constraints: Constraints = Constraints(),
    val autoLayout: AutoLayout = AutoLayout(),
    val layoutWidth: Float = 0f,
    val layoutHeight: Float = 0f,
    // A raster layer's frame and where its (possibly grown) bitmap sits in it (Layer.frameWidth).
    // Absent from older saves: 0 / 0 = the bitmap is the frame, as it always was then.
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val originX: Int = 0,
    val originY: Int = 0,
    val isVisible: Boolean = true,
    val warpMesh: List<Float>? = null,
    val isSketch: Boolean = false,
    val textParams: TextLayerParams? = null,
    val isLinked: Boolean = false,
    val isInverted: Boolean = false,
    // Vector content — non-empty for a vector layer (uri is Uri.EMPTY in that case). Defaulted for
    // back-compat with projects saved before vector layers existed.
    val shapes: List<VectorShape> = emptyList(),
    // A photo adjustment layer's settings (Layer.adjustment). Absent from saves before format
    // version 2 (GraffitiProject.formatVersion). Its type stays RASTER on disk, so an app that
    // predates adjustment layers still opens the file and only shows the layer as an empty one.
    val adjustment: com.hereliesaz.graffitixr.common.photo.PhotoAdjustment? = null,
    // A design frame (LayerType.FRAME), format version 4. Written with layerType GROUP and this
    // flag, so an app that predates frames still opens the file and shows the frame as a group.
    val isFrame: Boolean = false,
    val frameFillArgb: Long? = null,
    val clipsContent: Boolean = false,
    val frameRadius: Float = 0f,
    // Format 7 (spec/3d-space.md): the plane's depth in the 3D space, and a 3D strokes layer's
    // ink. Absent from older saves: depth 0, not a strokes layer.
    val positionZ: Float = 0f,
    // Format 18 (spec/3d-plane-layers.md, P3 and P7): the plane's per-axis scale on top of `scale`. 1 (a uniform
    // scale) when absent or not finite, as `Layer.scaleX` reads it.
    @Serializable(with = com.hereliesaz.graffitixr.common.serialization.FiniteFloatOrOneSerializer::class)
    val scaleX: Float = 1f,
    @Serializable(with = com.hereliesaz.graffitixr.common.serialization.FiniteFloatOrOneSerializer::class)
    val scaleY: Float = 1f,
    // The retired per-layer `plane3D` flag (formats 7-8) is ignored on load: such a layer is flat
    // unless placed in 3D or on a group surface (spec/3d-space.md, "Group surfaces").
    val spatial: com.hereliesaz.graffitixr.common.scene.SpatialLayerContent? = null,
    // Format 8: a 3D model layer's file names (spec/3d-space.md). Absent from older saves.
    val model: com.hereliesaz.graffitixr.common.scene.ModelLayerContent? = null,
    // Format 9: a group's surface profile (spec/3d-space.md, "Group surfaces"). Absent: flat.
    val surface: com.hereliesaz.graffitixr.common.scene.SurfaceProfile? = null,
    // Format 11: this layer is the paint image of one view of the paint layer `surfaceViewOf`
    // (spec/3d-space.md, "Paint per view"). Absent from older saves: an ordinary layer.
    val surfaceViewOf: String? = null,
    val surfaceView: com.hereliesaz.graffitixr.common.scene.SurfaceView? = null,
)
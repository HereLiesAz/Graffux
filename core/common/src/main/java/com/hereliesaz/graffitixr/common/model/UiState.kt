// FILE: core/common/src/main/java/com/hereliesaz/graffitixr/common/model/UiState.kt
package com.hereliesaz.graffitixr.common.model

/**
 * Editor tool selection. NONE is the transform/move baseline (no active brush).
 */
enum class Tool {
    NONE, BRUSH, ERASER, BLUR, HEAL, BURN, DODGE, LIQUIFY, COLOR,
    /** Vector pen: a freeform drag traces an open PATH vector shape on a new layer. */
    PEN,
    /** Flood fill (Procreate's ColorDrop): a tap fills the contiguous region under the finger. */
    FILL,
    /**
     * Freehand selection (Procreate's lasso). A drag traces a region; every raster tool is then
     * confined to it until it is cleared. Dragging inside an existing selection moves its pixels.
     */
    SELECT,
    // No CROP. It was declared here and referenced by nothing: no rail item selected it, no branch
    // of ImageProcessor's tool switch handled it, and no gesture produced it. Cropping is the
    // artboard's job (the document size dialog), not a brush you pick up.
    SHARPEN,
    SMUDGE,
    CLONE,
    TEXT,
    /**
     * The Shape tool (the rail calls it "Shape"; the constant, its id and its ordinal are unchanged). A drag
     * on empty canvas draws a new frame or a vector shape, per [ShapeToolMode]; a drag on a layer moves it,
     * a tap selects. Last on purpose: a stroke persists its tool by ordinal (BrushStroke.blendModeOrdinal).
     */
    FRAME,
    /**
     * 3D Move (spec/3d-plane-layers.md, section 4): moves the selected layers along an axis of their own plane or
     * the world. Paints nothing. Appended last: a stroke persists its tool by ordinal.
     */
    MOVE,
    /** 3D Transform: rotates about X, Y or Z and scales the selected layers. Paints nothing. Appended last. */
    TRANSFORM,
}

/** Move and Transform: the tools the corner triangle belongs to (it is shown for them and for nothing else). */
val Tool.isPoseTool: Boolean get() = this == Tool.MOVE || this == Tool.TRANSFORM

enum class BlendMode {
    SrcOver, Multiply, Screen, Overlay, Darken, Lighten, ColorDodge, ColorBurn,
    HardLight, SoftLight, Difference, Exclusion, Hue, Saturation, Color, Luminosity,
    Clear, Src, Dst, DstOver, SrcIn, DstIn, SrcOut, DstOut, SrcAtop, DstAtop,
    Xor, Plus, Modulate
}

package com.hereliesaz.graffitixr.common.model

import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import com.hereliesaz.graffitixr.common.serialization.BlendModeSerializer
import com.hereliesaz.graffitixr.common.serialization.OffsetSerializer
import com.hereliesaz.graffitixr.common.serialization.UriSerializer
import kotlinx.serialization.Serializable
import java.util.UUID

/** The project.json format version this build writes; see [GraffitiProject.formatVersion]. */
const val CURRENT_FORMAT_VERSION = 20

/**
 * True when [formatVersion] is newer than this build writes. Such a project is opened read-only:
 * this build can't carry the fields it doesn't know, so saving would drop them.
 */
fun isNewerFormat(formatVersion: Int): Boolean = formatVersion > CURRENT_FORMAT_VERSION

/** What a project.json without a `formatVersion` key is. */
const val LEGACY_FORMAT_VERSION = 1

/**
 * Grouping of legacy editor fields to reduce top-level field count in GraffitiProject.
 */
@Serializable
data class LegacyVisuals(
    val opacity: Float = 1f,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val colorBalanceR: Float = 1f,
    val colorBalanceG: Float = 1f,
    val colorBalanceB: Float = 1f,
    val scale: Float = 1f,
    val rotationX: Float = 0f,
    val rotationY: Float = 0f,
    val rotationZ: Float = 0f,

    @Serializable(with = OffsetSerializer::class)
    val offset: Offset = Offset.Zero,

    @Serializable(with = BlendModeSerializer::class)
    val blendMode: BlendMode = BlendMode.SrcOver
)

/**
 * The primary data model representing a user's graffiti project.
 */
@Serializable
data class GraffitiProject(
    /**
     * The project.json format: [CURRENT_FORMAT_VERSION] for every project this build writes. A
     * file without the key is version 1 (before photo adjustment layers); `ProjectManager` reads
     * the key before decoding and migrates (see its `migrateFormat`). Each bump lists what changed:
     * - 2: `OverlayLayer.adjustment`, photo adjustment layers. Nothing in a version 1 file changes.
     * - 3: [documentCrop], the Crop tab's whole-document geometry. Absent before: no crop.
     * - 4: design frames (`OverlayLayer.isFrame`, its fill, radius and clip). A sized group from an
     *   older file (a group given a Frame Size) becomes a frame with no fill and no clip, so it
     *   looks exactly as it did.
     * - 5: [spatialStrokes], editable 3D ink. Old projects default to an empty sketch.
     * - 6: [spatialGuide], persistent guide geometry and transforms. Existing XYZ strokes
     *   remain untouched; older projects get the original camera-facing guide.
     * - 7: the one 3D space (spec/3d-space.md): `OverlayLayer.positionZ`, `OverlayLayer.spatial`
     *   and [sceneCamera]. A version 6 file's [spatialStrokes] and [spatialGuide] move into a
     *   "3D strokes" layer on top; the project-level fields are written empty from then on.
     * - 8: 3D model layers (`OverlayLayer.model`). A version 7 file's floating-window model
     *   ([modelPath], [modelTexturePath]) becomes a model layer on top; those fields are written
     *   empty from then on.
     * - 9: group surfaces (`OverlayLayer.surface`).
     * - 10: a surface may also be drawn from the side and top (`SurfaceProfile.side`, `.top`). A
     *   version 9 file has neither, which is the single-view surface; the step only records the version.
     * - 11: a paint image per view of a multi-view surface (`Layer.surfaceViewOf`, `.surfaceView`).
     * - 12: relief surfaces (`SurfaceProfile.relief`, a photo's depth grid). A version 11 file has none;
     *   the step only records the version.
     * - 13: [orbitPivot], a rotation point the user placed. Retired: the field is still read (a 13 or 14 file may
     *   carry it) and ignored, and it is no longer written; the step only records the version.
     * - 14: `SurfaceProfile.reach`, how far a flat sheet's sweep reaches (the default surface). A version 13
     *   file has none (unbounded, as drawn surfaces are); the step only records the version.
     * - 15: `SurfaceProfile.base`, `.front` and `.solid` (spec/guided-surface.md, "Any perspective first"): a surface's
     *   first outline may be drawn from any perspective, and a closed one is a solid. A version 14 file has none (the
     *   front is the first, and nothing is solid), which is what it always was; the step only records the version.
     *   An older build would read a side-first group's root as a front and draw it in the wrong plane, hence the bump.
     * - 16: the text box model (spec/text-box.md): `TextLayerParams.boxWidthDp` (null = auto, no wrap) and `.align`.
     *   A version 15 text layer gets auto width and centre alignment, and keeps its saved bitmap and frame. A text
     *   layer's bitmap is now tight to its box and placed in a canvas-sized frame, which an older build would draw
     *   wrongly were it to edit the layer, hence the bump.
     * - 17: the infinite workspace (spec/infinite-workspace-vm.md): [exportRegion] replaces the artboard. A
     *   version 16 file's [documentWidth] x [documentHeight] becomes an explicit export region of that size, so its
     *   exports are unchanged; [documentWidth], [documentHeight] and [canvasBackground] are still written (the size
     *   mirrors an explicit region, else the legacy default) for one release so an older reader sees sane values.
     * - 18: `OverlayLayer.scaleX` and `.scaleY`, the plane's per-axis scale (spec/3d-plane-layers.md, P3 and P7). A
     *   version 17 layer has neither, which is a uniform scale, so the step only records the version. The bump is what
     *   protects a stretched layer: a build that predates the fields drops them on save, so it opens a version 18
     *   project read-only ([isNewerFormat]) instead of flattening the stretch.
     * - 19: [guides], the drawing guides (spec/drawing-guides.md). A version 18 file has none, which is no guides, so
     *   the step only records the version. The bump is what protects the guides: a build that predates the field
     *   drops it on save, so it opens a version 19 project read-only instead of losing them.
     */
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Untitled",
    val created: Long = System.currentTimeMillis(),
    val lastModified: Long = System.currentTimeMillis(),

    @Serializable(with = UriSerializer::class)
    val backgroundImageUri: Uri? = null,

    @Serializable(with = UriSerializer::class)
    val overlayImageUri: Uri? = null,

    @Serializable(with = UriSerializer::class)
    val originalOverlayImageUri: Uri? = null,

    @Serializable(with = UriSerializer::class)
    val thumbnailUri: Uri? = null,

    val targetImageUris: List<@Serializable(with = UriSerializer::class) Uri> = emptyList(),
    val refinementPaths: List<RefinementPath> = emptyList(),

    // Legacy visual state grouped to fix binary compatibility issues with large data classes.
    val legacyVisuals: LegacyVisuals = LegacyVisuals(),

    val drawingPaths: List<List<Pair<Float, Float>>> = emptyList(),

    // Named selections put aside in the editor (Procreate's Save & Load). Part of the project
    // rather than of the session: a region refined with a dozen Add/Remove strokes is real work,
    // and it would be strange for it to survive switching tools but not closing the app.
    val savedSelections: List<SavedSelection> = emptyList(),

    // Unused: nothing reads or writes this any more. Kept only for file compatibility. Removing it
    // would be safe for *this* build's reader (ProjectManager's Json has ignoreUnknownKeys = true, so
    // old project JSON carrying the key still parses), but an older app build reading a project
    // written by this one is only safe because this key keeps a default. Keeping the field costs
    // nothing and avoids reasoning about every reader, so leave it until a format-version bump.
    val progressPercentage: Float = 0f,
    val evolutionImageUris: List<@Serializable(with = UriSerializer::class) Uri> = emptyList(),

    // Multi-layer support
    val layers: List<OverlayLayer> = emptyList(),

    // Shared styles (see StyleOps). The layers above store only style IDs, so the definitions have
    // to live with the project — without them a reopened document would keep the values it last
    // resolved to but lose every link, silently turning shared styles into one-off colours.
    val colorStyles: List<ColorStyle> = emptyList(),
    val textStyles: List<TextStyle> = emptyList(),

    val isRightHanded: Boolean = true,

    // Per-host AzNavRail expansion state (host id -> expanded), so the rail restores exactly as the
    // user left it on reopen. Defaulted for back-compat. Populated via onRailHostExpansionChanged once
    // AzNavRail exposes a per-host expansion-change callback (onExpandedChange, expected 10.11); until
    // then it stays empty and the reactive initiallyExpanded/expandWhen rules drive the rail.
    val railExpansion: Map<String, Boolean> = emptyMap(),

    // Artboard / document dimensions in pixels — the fixed output size the design targets (social
    // preset, print, or custom). Defaulted to a 1080² square for back-compat with projects saved
    // before the document model existed.
    // Legacy origin-frame hint (format 17): read only to migrate a version 16 file into [exportRegion]; written as
    // a mirror of an explicit region for one release.
    val documentWidth: Int = 1080,
    val documentHeight: Int = 1080,

    // The only bounded size in a project: the part of the infinite workspace an export renders (format 17).
    val exportRegion: ExportRegion = ExportRegion.DEFAULT,

    // The workspace colour (ARGB; formerly the artboard's page colour), behind every layer and filling the export.
    // Part of the document, as in Procreate and Photoshop: null (every project saved before this field) opens with the
    // default colour
    // (the Settings preference, which no control writes yet, so the built-in default today) and leaves it
    // unsaved until the user picks one. Additive with a default, so no format bump: an older
    // build reads the file with ignoreUnknownKeys and only loses the colour if it re-saves.
    val canvasBackground: Int? = null,

    // The canvas surface (SubstratePreset.id: "smooth", "cold_press", "canvas_weave",
    // "brick_concrete") every stamp stroke in this project deposits against. Stored as the stable id
    // string so the file format doesn't depend on the engine's enum; projects saved before substrates
    // existed (and any id this build doesn't know) open as Smooth, their historical look.
    val canvasSubstrateId: String = "smooth",

    // The 3D model loaded into the project, and the texture painted onto it. Both are copied into
    // the project folder rather than referenced where the user picked them: a document picker URI
    // is a grant that expires, so a project reopened next week would find its own model gone. Being
    // in the folder also means both ride along in a `.fux` and reopen intact on another device.
    // All null on projects without a model, which is most of them. Format 8 moves the model into a
    // 3D model layer (OverlayLayer.model); these are read only to migrate a version 7 file.
    val modelPath: String? = null,
    val modelName: String? = null,
    val modelTexturePath: String? = null,

    // True 3D artwork, independent of imported model textures and 2D layer snapshots.
    // Saved in project.json and consequently included in the .fux archive.
    val spatialStrokes: List<com.hereliesaz.graffitixr.common.mesh.SpatialStroke> = emptyList(),

    // Guide geometry affects only FUTURE stylus samples. Editing a guide never moves stored ink.
    val spatialGuide: com.hereliesaz.graffitixr.common.mesh.SpatialGuide =
        com.hereliesaz.graffitixr.common.mesh.SpatialGuide(),

    // The canvas's 3D camera (format 7). Absent = the default, which is the flat 2D view.
    val sceneCamera: com.hereliesaz.graffitixr.common.scene.SceneCamera =
        com.hereliesaz.graffitixr.common.scene.SceneCamera(),

    // Retired (format 13 wrote it): a hand-placed rotation point. Kept only so a file that carries it still loads;
    // the editor ignores it and writes null. The orbit point is derived from the surfaces (OrbitPivot).
    val orbitPivot: List<Float>? = null,

    // The Crop tab's crop and geometry (format version 3). Non-destructive: the layers keep every
    // pixel; the canvas and the export draw them through this.
    val documentCrop: com.hereliesaz.graffitixr.common.photo.DocumentCrop =
        com.hereliesaz.graffitixr.common.photo.DocumentCrop(),

    // The drawing guides (format 19): axis lines, ellipses, rulers, perspective and isometric, in world space.
    // Absent = none. Read through GuideOps.sanitized by the editor.
    val guides: List<com.hereliesaz.graffitixr.common.guides.DrawingGuide> = emptyList(),
)
// Format 20: SceneCamera.fovY, the lens; never written while it is the default, so no other field changes.

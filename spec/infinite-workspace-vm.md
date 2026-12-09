# Infinite workspace: state, persistence and export (VM lane)

Companion to `spec/infinite-workspace.md` (engine contract). The workspace has no edge. A bounded
rectangle exists in exactly two cases, and only to that degree: an **export region**, and a
**user-defined size**.

## ExportRegion

`core/common/.../model/ExportRegion.kt`. The only place a bounded size matters.

| Region            | Rectangle it exports                                               |
|-------------------|--------------------------------------------------------------------|
| `Frame(layerId)`  | the box of that frame layer (falls back to content)                |
| `SelectionBounds` | the bounding box of the active selection (falls back to content)   |
| `ContentBounds`   | the union of every visible layer with pixels (the default)         |
| `Explicit(w, h)`  | a user-defined size, centred in the world and aspect-fitted        |

`ExportRegions.resolve(region, ExportSources)` is pure and returns an `ExportRect`: the world rectangle it
reads and the pixel size it writes (each side at most `MAX_EDGE`). With nothing painted every region
falls back to the world itself. `Explicit` keeps the exact pre-region render path (`fitsWorld`); every
other region is cut out wherever it lies, including outside the display-sized world
(`ExportManager.compositeLayers(origin = ...)`). DPI and print units are unchanged and apply to the
resolved size.

`EditorUiState.exportRegion` replaces `documentWidth`/`documentHeight` (the getters are gone; a caller that
needs a number reads `exportRegion.legacyWidth`/`legacyHeight`: the explicit size, else `LEGACY_EDGE`).
`EditorIntent.SetExportRegion` sets it;
Set a user-defined size with `SetExportRegion(ExportRegion.explicit(w, h))`.

## Persistence (format 17)

- `GraffitiProject.exportRegion` is new. Key `type` is `frame`, `selection`, `content` or `size`.
- Reading a file older than 17: its `documentWidth` x `documentHeight` (1080 square when absent) becomes
  `Explicit`, so its exports do not change. This is the legacy origin-frame hint.
- Reading a 17 file ignores the legacy keys.
- Writing: `documentWidth`, `documentHeight` and `canvasBackground` are still written for one release
  (the size mirrors an explicit region, else 1080), because an older reader decodes them as non-null.
  Remove them in the release after this one.
- `canvasBackground` is the workspace colour; the key keeps its name.

## Selection

Rings are world space and no size gates them. `Selection.canvasSize` defaults to zero and is only the
reference box the mask rasteriser fits a layer's frame into. `isUsable` and `blocksAll` ignore it, and
`SelectionGeometry.compose` no longer replaces the selection when it differs.

## 3D

`LayerExtent(width, height)` is the box a 3D pose is relative to. `SceneMath.model/chainModel`,
`ArtSheet.boxOf/plan`, `DefaultSurface.rect/profile` and `SurfaceGuide.available` take it (the bare-side
overloads remain). The default sheet fits the layer content when there is any and only falls back to a
share of the view in an empty project, so the surface box no longer fits a canvas.

## Vector and ink export

`VectorScene.documentPage` takes the resolved `ExportRect`, so the SVG/PDF page sits at the region's own place in the
world (a content, frame or selection region outside the display-sized world included); its raster area and background
cover the world and the region together. `InkAffine.worldToDocument(ExportRect)` maps ink strokes the same way, per
stroke canvas size. `artboardRect` is gone: `DocumentCropRender.render` takes the region's rectangle, and
`ExportManager.compositeToDocument` with no region resolves an `Explicit` one itself.

## Surface guide default

`EditorUiState.surfaceGridVisible` defaults to false. It is session state, never persisted, so there is no saved
value to migrate and a project that turned it on starts the next session with it off like every other. The rail's
"#" and the long-press menu still toggle it, and only it. The camera-facing stroke rule (R1) is the separate
`cameraFacingStrokes` flag, default true, so users who never toggle see no change in how strokes land. The mesh helpers `SurfaceLook.fill` and `SurfaceMath.fillGroupIds/passFillGroups/
fillTriangles/fillKey` are deleted.

## Raster layer growth (`LayerGrowth`)

A paint layer's bitmap is storage, not a canvas. It grows (`growLayerToView`, at stroke start) to cover everything
visible plus padding, in 256 px steps, on any side. Nothing about the layer's frame limits it: the old cap of two
frames per axis is gone. Only the device's limits are (8192 px a side, 24 MP). When the view is too large for them
(zoomed far out), the window squeezes towards the stroke's start rather than refusing, so paint lands where the stroke
begins. Still bounded by that rectangle, and still blocked on alpha-lock-less layers and wrap-around (which tiles the
bitmap itself): a sparse tile store is the real fix (see the engine contract).

Layers carrying a height map, wetness or Impasto material grow too. `MaterialGrowth` shifts every per-pixel array
with the pixels (`dx = frame.originX - target.left`, `dy = frame.originY - target.top`): the height map / base,
the wetness field (clock kept) and the Impasto raw colour, with a zero / dry / transparent margin, and remaps the
per-tile media (exactly when the shift is a whole number of tiles, which the 256 px step and the 64 px tile make the
normal case; otherwise each new tile takes the heaviest overlapping old tile). `LayerStore.putGrownBase` installs the
grown base and the regrown material in one step (`putBase` would drop them, their size no longer matching), and any
allocation failure aborts before anything is published. History snapshots carry no height map, so undo has nothing of
the old size to reattach. The cost: each of these arrays is `width * height` (height and wetness 4 bytes a pixel,
raw colour 4, each held as a base and a live copy), so a grown material layer holds far more memory than its bitmap
alone; at the 24 MP cap that is on the order of several hundred MB.

## Not yet done

- Shims removed by the APP follow-up: `vm.setDocumentSize`, `EditorIntent.SetDocumentSize`,
  `EditorUiState.documentWidth/documentHeight`, `exportFrameRect`, and every app/feature reader of them. The
  Crop tab, the Crop-tab canvas modifier (`documentCrop`), the poster size and the layer menu's frame-size
  fallback read the region (`cropBoundsRect/cropBoundsSize`, `legacyWidth/legacyHeight`).
- `compositeToDocument(docW, docH)` still takes the size beside the region: a null region means the
  centred fit of an explicit size, which `ExportRegions.resolve` computes. Fold it into the region.
- `resolveSession` no longer clamps the restored view (no artboard or canvas parameters).
- `Selection.canvasSize` stays, on purpose. It is not a bound (nothing gates on it) but the coordinate frame of
  the stored rings: they are in the on-screen canvas's pixels (`EditorUiState.canvasSize`, the view), and
  `SelectionMask` / `SelectionGeometry` fit a layer's frame into that box to rasterise them. The wand and
  surface-selection staleness guards (`selection.canvasSize == st.canvasSize`, `tracedOn`) compare it to the live
  view so a traced mask from another viewport size is dropped, not mis-placed. Removing it means storing rings
  in world pixels and changing every ring producer (lasso, wand, surface footprints, `traceMaskRings`) and the
  rasteriser together, which changes stored selections and needs the engine and app lanes. Not safe here.
- 3D poses are still stored relative to the view-sized box (`LayerExtent` carries it); making that box a
  true per-layer extent changes stored poses and the renderers, which need the engine and app lanes.
- Content bounds ignore nested group transforms; the 3D scene export clips to the display-sized world.
- Drop the mirrored legacy keys (`documentWidth`, `documentHeight`) one release after 17.

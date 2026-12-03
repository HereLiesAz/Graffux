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

`EditorUiState.exportRegion` replaces `documentWidth`/`documentHeight`, which remain as deprecated
read-only getters (the explicit size, else `LEGACY_EDGE`). `EditorIntent.SetExportRegion` sets it;
`SetDocumentSize` is a shim that sets an `Explicit` region.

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

## Not yet done

- APP lane callers of the shims: `vm.setDocumentSize` (MainActivity DocumentSizeDialog), `uiState.documentWidth`
  and `documentHeight` (MainActivity, LayerMenu), `uiState.canvasBackground`. Remove with the UI that uses them.
- `startNew(width, height)` size params: still honoured (an explicit region); drop with the preset row.
- Vector (SVG/PDF) export places the page by the region's aspect, centred, not at the region's place
  (`VectorScene.documentPage`, `artboardRect`, outside this lane).
- `artboardRect`, `exportFrameRect` and `compositeToDocument(docW, docH)` remain for `Explicit` and for
  the EditorScreen artboard draw. PhotoCrop should call `EditorViewModel.cropBoundsRect/cropBoundsSize`
  instead of `artboardRect(docW, docH)` (APP lane); delete the old functions when that lands.
- `resolveSession` no longer clamps the restored view (no artboard or canvas parameters).
- `Selection.canvasSize`, `SelectionMask` and the wand-surface staleness guards still use a reference box.
- 3D poses are still stored relative to the view-sized box (`LayerExtent` carries it); making that box a
  true per-layer extent changes stored poses and the renderers, which need the engine and app lanes.
- Content bounds ignore nested group transforms; the 3D scene export clips to the display-sized world.
- Drop the mirrored legacy keys (`documentWidth`, `documentHeight`) one release after 17.

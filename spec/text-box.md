# Text box model (project format 16)

Slice 1 of on-canvas text editing: a text layer is a real box. No handles or editor overlay
here; those are later slices and read the geometry defined below. The view model has the writers
(`onTextBoxWidthChanged`, `onTextAlignChanged`); the text sheet's box controls (below) call them.

## Controls (the text sheet)

`TextEditDialog` has two box controls, between Tracking and the colour swatches. `MainActivity` wires them to the
writers for the layer being edited. Both are on `Gx` tokens (`Gx.Space`, `GraffuxButton`) like the rest of the sheet.

- Box width: an "Auto width" toggle (a check mark when on) and a slider (16 to 1000 dp; the view model accepts up to
  2000). Auto is `boxWidthDp = null`. Switching auto off starts the box at 240 dp; switching it on clears the width. The
  slider is disabled while auto is on. It updates its label while dragging but reports once, when the drag ends, so a
  drag is one undo step (the writer pushes history on every call).
- Text align: "Text left", "Text center", "Text right" set `align`, the current one marked with a check and
  `selected` semantics. They are named "Text ..." so they are not confused with the Left, Center, Right and Top, Middle,
  Bottom buttons below them, which place the whole layer on the artboard.

`TextBoxControlsUiTest` pins the toggle, the one-report-per-drag slider and the align buttons.

## Fields

`TextLayerParams` (core/common, `OverlayLayer.kt`) gains two fields; everything else is unchanged.

| Field | Type | Meaning |
| --- | --- | --- |
| `boxWidthDp` | `Float?` | null is auto: the box is as wide as the widest line and nothing wraps. A number wraps the text at that width (dp, so it scales with density). |
| `align` | `TextBoxAlign` (`LEFT`, `CENTER`, `RIGHT`) | Where each line sits inside the box. Default `LEFT`. |

Alignment maps to `ALIGN_NORMAL`, `ALIGN_CENTER` and `ALIGN_OPPOSITE`, so in a right-to-left run
"left" follows the text direction.

## Layout: `TextMetrics`

`TextMetrics` (feature/editor) is the only place text is measured and laid out. `TextRasterizer`
draws from it, and the editing overlay will read the same `Measured` (box size, line count, line
top, bottom, left, right and start offset) so wrap and line geometry cannot disagree.

- Box width is `boxWidthPx` when set, else the widest line (`Layout.getDesiredWidth`).
- Box height is the laid-out lines. `setIncludePad(false)`, no extra line spacing.
- `effectPaddingPx` is how far the outline (half its width) and drop shadow (1.5 x its blur radius, plus its offset)
  reach past the box. It is added on every side so effects are not clipped; it is 0 for a plain layer.
- The ink of italic glyphs (a fifth of the font size) and of negative letter spacing is padded the same way;
  `TextBoxModelTest` renders several faces and fails if any ink touches the bitmap edge.
- A bitmap side is capped at `MAX_SIDE_PX` (4096). A longer no-wrap line is cropped, not rendered.

## Raster: tight bitmap in a canvas-sized frame

`TextRasterizer.rasterize(params, density, typeface)` returns a bitmap of the box plus padding, not a
screen-sized one. The renderers fit a layer's frame to the canvas, so the tight bitmap is placed in the
layer's frame (`Layer.frameWidth`, `frameHeight`, `originX`, `originY`; see `LayerFrame`) with
`TextMetrics.frameFor`: the frame is the canvas size and the bitmap is centred in it, the origin going
negative when the text is bigger than the canvas. The layer pivot stays the canvas centre. Like every layer,
the frame is then fit to the draw area, so the text is at its true size where the draw area is the size
the frame was made for (the device screen) and scales with it otherwise. Centring uses integer division, so
the box can sit up to one pixel off the exact centre. `EditorIntent.RenderTextLayer` carries that frame (null keeps the layer's own).

## Undo and redo

A text edit's history entry holds the params, not pixels. Restoring one keeps the live bitmap, so it keeps
the live frame and origin with it (`withLivePixels`), never an older frame beside a newer bitmap. A text
layer whose params moved is then drawn again from the restored params (`rerasterizeRestoredText`), which
places the new tight bitmap. A legacy format 15 layer that is edited and then undone ends up with a tight
bitmap in a canvas-sized frame, not its original full-canvas bitmap (those pixels are not kept).

## When a text edit is saved

Until a re-raster lands, the state holds the previous params, bitmap and frame, so a save made then would
write a manifest that disagrees with the PNG the raster is about to write. Every text edit therefore saves
after its raster lands: a content, font, colour or style edit asks for it, a size or kerning slider saves on
commit (once per drag, not per move; a commit that arrives while a raster is in flight saves when it lands),
and an undo or redo that moves a text layer's params saves after the redraw. The save is owed by the layer, so a
raster superseded by a newer edit hands it to the newer one. A new raster waits for the one it supersedes to
finish, so two never write the same PNG at once.

Edits build on the newest params, landed or not. While a raster is in flight the state still holds the previous
params, so each edit (content, font, size, kerning, colour, style, box width, align, a peer's content op) starts
from the layer's pending params (`textParamsFor`), not from the state. Editing size while a content raster is in
flight keeps the new text. An undo or redo supersedes a raster still in flight.

A raster that fails leaves the layer as it last landed. The undo entries that edit pushed come off again, as
long as nothing else was pushed above them, and a corrective `TextContentChange` with the landed text goes to
peers. The save the edit owed is paid for that old state, and the user is told. A layer whose uri has no file path
skips the disk write but still lands and saves.

Limits. A slider drag re-rasters on every move and each raster rewrites the PNG, but the manifest is written only
on commit, so a process kill mid-drag leaves the new pixels beside the previous params and frame until the
next save. A commit defers its save only for the layer it names (the text dialog passes its own layer, active or
not); any other layer saves at once. A raster that throws (out of memory, font load) is caught, not rethrown: if
it was the newest for its layer, its in-flight mark is dropped, the owed save is paid for the state as it is
(the previous params beside the previous pixels), and a warning notice says the edit was not applied. A raster
superseded by a newer one leaves the layer's marks to the newer one. A layer removed mid-raster drops its marks
with its jobs.

## Local box

`CanvasHitTest.localBox` for a layer with `textParams` is the whole bitmap where it sits in the frame,
never its inked pixels, so hit-testing, selection corners and snapping use the text box (including its
effect padding). A legacy format 15 layer, whose saved bitmap is the full canvas, keeps the box it had.

## Migration 15 to 16

`ProjectManager.migrateTextToBox` writes `boxWidthDp = null` and `align = CENTER` on every text layer.
CENTER, not the new-layer default LEFT, because format 15 drew every line centred: the step is not a no-op
and a migrated multi-line layer keeps its look when it is next drawn. The saved PNG and frame are untouched,
so the layer renders exactly as before until its text is edited. `CURRENT_FORMAT_VERSION` is 16; an older
build opens a 16 project read-only (`isNewerFormat`).

What auto width cannot reproduce: format 15 wrapped text at the canvas width in pixels (a long paragraph
became several lines). The migration has no canvas or density to turn that into a `boxWidthDp`, and an
auto-width box never wraps. A migrated layer that relied on that wrapping keeps its saved bitmap until its
text is edited, then lays out on one line per newline (wider than the canvas for a long paragraph) until the
user sets a box width. Explicit newlines, with auto width and CENTER, draw the same lines as before.

## Co-op

`TextLayerParams` travels whole inside `LayerProps` (`Op.LayerPropsChange`) and in `Op.LayerAdd`, so
`boxWidthDp` and `align` go with it; `OpTest` round-trips them through `Cbor`. This repository (Graffux)
binds a no-op op emitter, so the wire is only exercised by the sibling co-op app. The op codec there is the
default `Cbor`, which does NOT ignore unknown keys: a peer on a build from before format 16 should be
expected to reject an op that carries the new fields, not skip them. Guard that with a co-op protocol or
version gate in that app; nothing here does.

## Known differences from format 15 rendering

- See "What auto width cannot reproduce" above for wrapped paragraphs.
- Centring the tight bitmap uses integer division, so a layer can sit up to one pixel from where the
  full-canvas bitmap put it.
- Left and right alignment follow the text direction in right-to-left runs.

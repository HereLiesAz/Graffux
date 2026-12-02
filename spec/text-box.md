# Text box model (project format 16)

Slice 1 of on-canvas text editing: a text layer is a real box. No UI, handles or editor overlay
here; those are later slices and read the geometry defined below.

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
- `effectPaddingPx` is how far the outline (half its width) and drop shadow (radius plus offset)
  reach past the box. It is added on every side so effects are not clipped; it is 0 for a plain layer.
- A bitmap side is capped at `MAX_SIDE_PX` (4096). A longer no-wrap line is cropped, not rendered.

## Raster: tight bitmap in a canvas-sized frame

`TextRasterizer.rasterize(params, density, typeface)` returns a bitmap of the box plus padding, not a
screen-sized one. The renderers fit a layer's frame to the canvas, so the tight bitmap is placed in the
layer's frame (`Layer.frameWidth`, `frameHeight`, `originX`, `originY`; see `LayerFrame`) with
`TextMetrics.frameFor`: the frame is the canvas size and the bitmap is centred in it, the origin going
negative when the text is bigger than the canvas. The layer pivot stays the canvas centre and the text is
drawn at its true size. `EditorIntent.RenderTextLayer` carries that frame (null keeps the layer's own).

## Local box

`CanvasHitTest.localBox` for a layer with `textParams` is the whole bitmap where it sits in the frame,
never its inked pixels, so hit-testing, selection corners and snapping use the text box (including its
effect padding). A legacy format 15 layer, whose saved bitmap is the full canvas, keeps the box it had.

## Migration 15 to 16

`ProjectManager.migrateTextToBox` writes `boxWidthDp = null` and `align = LEFT` on every text layer
(the field defaults, so a file that never carried them decodes the same). The saved PNG and frame are
untouched: the layer renders exactly as before until its text is next edited. `CURRENT_FORMAT_VERSION`
is 16; an older build opens a 16 project read-only (`isNewerFormat`).

## Co-op

The co-op layer props carry `TextLayerParams` as a whole, so the new fields travel with it. A peer on an
older build ignores unknown keys and keeps its own box until it updates.

## Known differences from format 15 rendering

- A format 15 layer was always drawn centred line by line inside a canvas-wide box and wrapped at the
  canvas width. After migration the first re-raster draws left-aligned lines in an auto-width box, with no
  wrapping. A single line looks identical; a multi-line layer's lines re-align left, and a line wider than
  the canvas no longer wraps (set `boxWidthDp` to wrap).

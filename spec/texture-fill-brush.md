# Texture-fill brush — `spec/texture-fill-brush.md`

Status: engine side built and tested on lavapipe (Vulkan). Android plumbing (C++, JNI, Kotlin) written
to the same shape as `setMaskedContentIds` and **not compiled** (no NDK or Android SDK in the cloud
session). No brush settings, brush pack field or UI yet: nothing in the editor passes a pattern.

Source: the "pattern brush" in the Feather 3D reel (bark filling a stroke's silhouette), the foliage
brush, and repeating roof tiles (`/feather3d/gap-list.md` items 4, 14, 22).

## What it does

A masked stamp (`stampMaskedDabs`) takes its colour from a tile instead of the stroke colour. The tip
mask still decides the shape, so the tile shows only inside the stroke's silhouette.

Per covered pixel, with `tile` the texel the pixel lands on:

~~~
rgb   = mix(tile.rgb, tile.rgb * stroke.rgb, tint)
alpha = base_alpha * dab_alpha * dab_flow * tip_coverage * grain * tile.a
~~~

`tint` 0 gives the tile's own colours (bark); 1 multiplies it by the stroke colour (a grey leaf tile
becomes any green). Everything after (erase, alpha lock, substrate gating, rounding) is the existing
composite, so an erase or alpha-locked pattern stroke behaves as its plain counterpart.

## Anchoring

| `canvasLocked` | Tile coordinate | Looks like |
|---|---|---|
| true | layer pixel `/ scale + phase` | bark seen through a stencil: unbroken across dabs and strokes |
| false | dab-local, rotated with the dab | one leaf per dab, turning with the stroke direction |

Lookup is nearest with wrap (`textureLoad`), so a tile repeats with no seam and a canvas-locked texel
is the same for every dab covering the pixel.

## API

- Rust: `Engine::set_stamp_pattern(Option<PatternParams>)`, applied to the next `stamp_masked_dabs`
  only (like `set_masked_content_ids`). An unusable tile (zero size, short buffer) is dropped.
- C: `gfx_wgpu_set_stamp_pattern` (`include/graffux_wgpu.h`). Optional symbol; engines without it
  paint the stroke colour.
- C++: `StampEngine::setStampPattern` (virtual, default false).
- Kotlin: `GpuStampEngine.stampMaskedDabs(..., pattern: StampPattern? = null)`.

## Rules

- Off is the old path: `has_pattern = 0` leaves `coverage` and `src_rgb` untouched; no existing test
  changed.
- A pattern stamp takes the direct path, like erase and alpha lock, **not** multipass: multipass
  drafts have no tile. With multipass on, a pattern stroke is therefore not drafted but is drawn at
  full quality per batch.
- The tile is uploaded when its bytes change (content hash), one texture, binding 12.
- Desktop JNI (`jni_api.rs`) does not expose it.

## Not built

- Brush-setting fields (tile asset, scale, anchoring, tint) and `.azphalt` pack support.
- Tile picker UI; belongs to the editor thread.
- A premultiplied tile input. Tiles are straight RGBA.
- Linear filtering for scaled tiles (nearest only).

## Tests

`core/wgpu-engine/tests/pattern.rs`: CPU lookup per pixel and no spill outside the tip; one-call
lifetime; tint 0 and 1; tile alpha times soft-tip coverage; locked vs unlocked anchoring across
dabs; unusable tile ignored. The GL backend has no adapter in the cloud session and is skipped.

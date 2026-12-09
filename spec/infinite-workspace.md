# Infinite workspace: engine contract

Status: engine lane (core/wgpu-engine, core/engine). The VM and app lanes consume this; they are
out of scope here.

## Principle

There is no bounded canvas. The workspace is infinite and unobtrusive. A *canvas* exists in
exactly two cases, and only to that degree:

1. an **export region** (the rectangle that gets rendered out), and
2. a **user-defined size** (the user asked for a document of a given size).

Neither is a property of the engine. The engine knows only **layer extents**.

## Vocabulary

- **World space**: signed integer pixel coordinates, unbounded in principle, origin arbitrary.
- **Extent**: the world-space rectangle `(origin_x, origin_y, width, height)` a layer currently has
  storage for. It is a storage detail, not a boundary the user can see.
- **Local space**: pixel coordinates inside the allocated storage, `local = world - origin`.
  Every existing engine entry point works in local space and still does.

## Contract

1. A layer has a **growable extent**. It starts at the size passed to the constructor
   (`Engine::new(width, height)`, `gfx_wgpu_create`, the JNI create call), with origin `(0, 0)`.
   That size is now the *initial* extent, not a limit.
2. Painting beyond the extent **grows storage** to cover the painted region instead of clamping
   the dab region to the layer. Growth is on demand (grow-on-paint), only on the sides that need
   it, and rounded outward to a multiple of a growth step so a slow pan does not reallocate on
   every dab. Existing pixels keep their world position; new area is transparent.
3. Growth is **bounded by the device, not by a canvas**: it fails (returns false, nothing changes)
   when the grown layer would exceed the device's buffer limits or the caller's per-axis cap.
   A failed growth leaves the engine exactly as it was, and the dab is clamped as before.
4. **Backward compatible API.** No existing function changes signature or meaning. The C and JNI
   surface gains nothing it must call: a caller that never asks for growth gets the fixed-size
   behaviour bit for bit (clamping included). New behaviour is opt-in through new functions:

   ~~~
   Engine::origin() -> (i32, i32)            // world position of local (0, 0); (0, 0) until grown
   Engine::extent() -> Extent                // world-space rectangle of the storage
   Engine::grow_to_cover(world: Rect) -> bool
   Engine::localize_dabs(&mut [GpuDab]) -> bool   // grow to cover, then shift dabs to local space
   ~~~

5. **Readback is local.** Rectangles returned by `readback_rect`, `read_region`, `stroke_rect` stay
   in local space; the host adds `origin()` to place them in the world. This keeps the readback
   buffers, dirty tracking and every existing test unchanged.
6. **Growth is safe mid-stroke**: stroke-max state and the dirty/stroke rectangles move with the
   pixels.
7. **Refusal cases.** Growth returns false (and the engine keeps clamping) while a subsystem holds
   storage sized to the old extent that this change does not yet migrate: resident or document
   layers, the selection mask, impasto, wet simulation, retouch, multipass, direct display, or an
   uploaded substrate. These are listed so each can be migrated by its own change.

## Sparse versus grow-on-paint

The first implementation is **grow-on-paint with a dense rectangle** (one buffer, the union of
everything painted, quantised). It is the smallest change that removes the artboard without
touching any shader. A sparse tile store keyed by `(tx, ty)` is the intended later refinement; the
`Extent` type and the tile maths below are written so that swap does not change callers.

## Tile maths (Kotlin, core/engine)

`WorldExtent` mirrors the Rust `Extent` and is the host-side view of the same contract:

- `grownToCover(region, step, maxDimension)` returns the extent after growth, or null when the cap
  would be exceeded. Unchanged when `region` is already covered.
- `toLocal(region)` / `toWorld(region)` translate a `DirtyRegion` between spaces.
- `tileGrid(tileSize)` is a `TileGrid` over the extent; `TileGrid(width, height, tileSize)` itself
  is unchanged for fixed-size callers.

## Sparse tile store: phases

`SparseRaster` (core/engine, commonMain) is a world-anchored, unbounded ARGB tile store: negative
coordinates, lazily allocated tiles, all-zero tiles dropped (empty-tile invariant), `contentBounds()`
with the same alpha != 0 semantics as `ContentBounds.of(bitmap)`, `fromDense`/`toDense` bridges and
`SparseRasterCodec` (little-endian: version, tileSize, tileCount, then `tx ty pixels`).

1. Done: tile store, dense bridges, codec, tests (`SparseRasterTest`).
2. Done: `TileGrowthPlanner.plan(visible, existing, anchor)`, a pure per-window budget (default
   4096 px per axis around the anchor, no global canvas cap) that replaces the squeeze in
   `LayerGrowth.coverage`, which is bounded by the layer's whole bounding rectangle.
   Plug-in: the stroke handler passes the dab rect, pointer and `nonEmptyTiles()`, allocates only
   `plan.tiles`, paints inside `plan.window`, then `writeRegion`s the result back.
3. Open: Layer facade over `SparseRaster` (dense layers keep working).
4. Open: windowed GPU stroke buffer plus tile residency (reuse the Rust `resident.rs` LRU).
5. Open: persistence format bump, co-op tile operation, Rust engine sparse storage (it has none today).

Findings: per-pixel sidecars (height, wetness, impasto) stay dense, so layers using them stay on the
dense path until they get their own tiled form. The Rust engine has no sparse storage; `resident.rs`
is reusable for residency.

## Where a canvas may still appear

Export and user-defined sizes are *clips applied by the caller* over an extent: the host reads the
rectangle it wants with `read_region` (local = world - origin). The engine never needs to know
which rectangle that is, and never refuses to paint outside it.

## Out of scope here

VM state (`EditorReducer`, `EditorViewModel`), app chrome, and removing the artboard from the UI.
Substrate grain stays anchored to local space until the host adjusts `substrate_offset` by
`origin()`.

VM, persistence, export region and selection: see `spec/infinite-workspace-vm.md`.

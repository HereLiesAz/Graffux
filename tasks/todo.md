# 3D render pass, scene DOF, texture-fill brush

Source: /mnt/project-files/feather3d/gap-list.md items 4, 10c, 10d, 14, 17, 18, 22.

## Finding that changes the brief

The 3D scene is not drawn by wgpu. `feature/editor/.../threed/DepthCompositor.kt` (GLES 3) composites
planes, ink and models into one depth buffer; wgpu only paints strokes into layer bitmaps
(spec/3d-space.md, "Rendering choice", "Why HWUI, not a wgpu pass"). So:

- Render pass and DOF belong in `DepthCompositor` (GLES 3 shaders), with their parameters and maths in
  `core/common` (JVM-testable).
- The texture-fill brush belongs in the wgpu stamp engine (`stamp_masked.wgsl`), testable on lavapipe.

## Verification limits (cloud env)

- Rust/WGSL: built and run on lavapipe.
- Kotlin and GLES: no Android SDK, no GL context. Pure maths is tested on the JVM if Gradle resolves;
  shaders and the compositor are reviewed, not run. Said plainly in each PR.

## PR 1: texture-fill brush  (core/wgpu-engine, nativebridge, docs)

- [x] `PatternParams` (RGBA tile, scale, phase, canvas-locked, tint mix) on `MaskedParams`.
- [x] `stamp_masked.wgsl`: sample tile at canvas or stroke-local coords; colour from tile, alpha =
      tip coverage x tile alpha. Off = byte-identical to today.
- [x] Multipass: pattern stamps take the direct path (layout gains binding 12); C ABI / JNI / `GpuStampEngine.kt`.
- [x] Rust tests (lavapipe): off == baseline bytes; tile follows silhouette; canvas-locked tiling is
      continuous across dabs; tint mix; stroke-local rotation.
- [x] Docs: spec/texture-fill-brush.md.

## PR 2: render pass  (core/common RenderSettings, DepthCompositor, DepthScene, export)

- [ ] `RenderSettings(enabled, lightDir, ambient, toonBands, groundShadow, shadowOpacity, groundY)`.
- [ ] Lighting + toon banding in MODEL/SURFACE/QUAD fragment shaders behind `uRender`; off = unchanged.
- [ ] Cast ground shadow: planar projection of every member (alpha-textured, so painted cut-outs cast
      their own silhouette) onto the ground plane, drawn before the scene, live with the drawing.
- [ ] Per-brush "material" flag deferred to the editor thread; engine reads `RenderSettings` only.
- [ ] Scene.render field + `EditorUiState` hook for the Render toggle (coordinated with the 3D rail thread).
- [ ] JVM tests: shadow projection, toon band quantiser, settings defaults/round-trip.

## PR 3: scene depth-of-field  (DepthCompositor)

- [ ] `DofSettings(enabled, focusDepth, aperture)` in `RenderSettings`; circle-of-confusion maths in core/common.
- [ ] Post pass over the scene colour + depth targets (separable, CoC-weighted), applied after the
      composite, before blit.
- [ ] JVM tests for CoC.

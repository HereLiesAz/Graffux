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

---

# 3D tools rail + drawing guides (Feather 3D gaps, editor side)

Source: `/mnt/project-files/feather3d/gap-list.md`. Out of scope (other thread): render pass, texture-fill brush
(`core:nativebridge`, `core/engine`, `core/wgpu-engine`).

Verification limit: no Android SDK here. Pure `core:common` code is compiled and tested with a standalone `kotlinc` +
JUnit; Compose / app / editor tests are written but not run.

## PRs, in order (one per feature)

- [x] 1. 3D tools rail: new default rail `tools3d` (HAND edge, START), stacked under the brush-size rail. Holds Axis, View;
      later PRs add Guides, Symmetry, Focal. Stored layouts untouched. Docs: spec/rail-designer.md.
- [x] 2. Drawing guides + snapping (gap 3b): `core/common` guide model (axis line, ellipse, ruler, 1-pt / 2-pt perspective,
      isometric), pure snap math, project format bump; editor overlay + snap in stroke path (`SnapEngine`).
- [x] 3. Symmetry / mirror drawing (3c): shares the snap hook.
- [x] 4. Ring / loft guide authoring with Cancel / Done bar (11, 21).
- [x] 5. Guide library: save / reuse (13).
- [x] 6. Guide joystick (12).
- [x] 7. Focal length control + mm readout (10b, 19).
- [x] 8. Curve copy between planes (20): buffer, copy, paste and bar done; the Curve copy control is on the 3D rail (after View) and in the menu.
- [x] 9. Revolve guide: `SurfaceRevolve` (lathe, torus with its hole), `RevolveSketch` and the draw-profile-then-axis overlay; a hull approximation, not an exact lathe (spec/revolve-guide.md).
- [x] 10. Built-in primitive shapes (cube, cone, sphere, torus) in the surface picker.
- [x] 11. Gradient fill (engine, state, intent and the Gradient menu/rail control done): unverified; first check whether an existing fill tool covers it, build only the gap.
- [x] 12. Hold to shape (smart smooth and shape on a held stroke end): `ShapeGuess` (line, arc, circle, ellipse, polygon, polyline, smoothing), preview and one-stroke replacement in `DrawingCanvas` (spec/hold-to-shape.md).
- [x] Render and DOF toggles (`toggleSceneRender()` / `toggleSceneDof()`, `uiState.sceneRender.enabled` / `sceneDof.enabled`;
  PR #970, #972): added to the 3D rail once those merge. No-ops on flat documents.
- Joystick (6) and curve copy (8) are confirmed by more videos.

## Rules held in every PR

Docs + KDoc updated with the code; regression tests beside it; no behaviour change for stored layouts / projects;
`version.properties` untouched; new `Tool` entries appended only.

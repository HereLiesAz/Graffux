# 3D render pass — `spec/3d-render-pass.md`

Status: written, **not compiled and not run**. The GLES shaders and `DepthCompositor` changes had no
Android SDK or GL context in the cloud session. The maths (`SceneLighting`) is covered by
`SceneLightingTest` and was run on a JVM outside Gradle. Nothing was seen on a device.

Source: the Feather 3D "Render" toggle (lighting, cast ground shadow, toon shading) and the live
ground shadow under a wall being painted (`/feather3d/gap-list.md` items 10c, 17, 18).

## Where it lives

The scene is not drawn by wgpu. `DepthCompositor` (GLES 3) draws planes, ink and models into one
depth buffer (spec/3d-space.md, "Rendering choice"). The render pass is three additions there:

- lighting and toon banding in the plane, surface and model fragment shaders;
- a ground shadow drawn after the opaque members;
- the settings: `RenderSettings` in `core/common` (`scene/RenderSettings.kt`), with the maths in
  `SceneLighting`, which the GLSL mirrors.

## Settings

`RenderSettings` is a view setting like the camera: `EditorUiState.sceneRender`, never saved, not
undoable. Off (default) the depth pass draws exactly as before: the shaders multiply by 1.0 and the
shadow pass does not run.

| Field | Default | Meaning |
|---|---|---|
| `enabled` | false | the Render toggle |
| `lightAzimuthDeg` | -35 | 0 = from the viewer's side, positive = toward +x |
| `lightElevationDeg` | 50 | above the horizon, 0..90 |
| `ambient` | 0.4 | colour no light removes |
| `toon`, `toonBands` | true, 3 | flat steps, 2..8 |
| `groundShadow`, `shadowOpacity` | true, 0.45 | |
| `groundY` | null | scene y of the ground; null = lowest point of the planes and models |

Scene axes: x right, y **down**, z away. Up is -y.

## Lighting

~~~
lambert = clamp(abs(dot(normal, toLight)), 0, 1)      two-sided
lit     = toon ? band(lambert, bands) : lambert
shade   = ambient + (1 - ambient) * lit
colour  = paint.rgb * shade
~~~

`band(l, n) = min(floor(l * n), n - 1) / (n - 1)`.

Normals: a flat plane uses the cross of its two placed axes (`SceneLighting.planeNormal`); a group
surface takes a flat per-triangle normal from the slope of its scene position (`dFdx`/`dFdy`, highp);
a model uses its vertex normals. Render on replaces the model's headlight with the scene light. 3D
ink is not lit.

## Ground shadow

Light is parallel, so the shadow is an affine map: every point drops along the light onto
`y = groundY` (`SceneLighting.shadowMap`, applied as `shadow * model`). Each plane and model is
drawn again through it in black at `shadowOpacity` times its own paint alpha, so a painted cut-out
casts its own silhouette, not its rectangle. It follows edits live because it is redrawn every frame.

- Black source-over blending (`ZERO, ONE_MINUS_SRC_ALPHA`; alpha `ONE, ONE_MINUS_SRC_ALPHA`): a shadow darkens paint and keeps premultiplied alpha. Overlapping shadows compound.
- Depth-tested against the opaque members, never depth-writing, drawn before the translucent run.
- No shadow when the light is below 2 degrees (it would run to infinity).

## Rules

- Render on bypasses the inactive-layer cache (a cached render holds no light). Costs speed in
  Render mode only; Render off is the cached path untouched.
- Export: `ExportManager.sceneRender` (set with the view) feeds the same pass, so an export matches.
- The depth pass runs only when the scene has 3D members (spec/3d-space.md), so Render does
  nothing to a flat document.

## API for the editor

- `EditorViewModel.toggleSceneRender()` and `setSceneRender(RenderSettings)`.
- The 3D rail only needs a toggle that calls `toggleSceneRender()` and reads `uiState.sceneRender.enabled`.

## Not built

- Per-brush "material" flag (Feather gates lighting by a brush material). Every plane and model is lit.
- Shadow on anything but a flat ground; no self-shadowing, no shadow of 3D ink, no soft edge.
- Shadows of paint inside a translucent isolated group's own target are drawn there, at the group's
  opacity, not onto the shared ground.
- Light and toon controls UI. Only the toggle has an API; the rest are fields.
- Ground auto-detection recomputes `Mesh.bounds()` for each model whenever the scene is rebuilt.
- No device run, no screenshot.

## Tests

`core/common/.../scene/SceneLightingTest.kt`: light vector, banding, shade (two-sided, ambient floor),
shadow map (known points, collinearity with the light, horizon cut-off), ground, GL matrix, plane normal.

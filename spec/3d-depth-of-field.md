# 3D depth of field — `spec/3d-depth-of-field.md`

Status: written, **not compiled and not run**. No Android SDK or GL context in the cloud session.
The fragment shader passes glslang (ESSL 3.00); `DepthOfFieldTest` ran on a JVM outside Gradle.
Nothing was seen on a device.

Source: the blurred forest backdrop in the Feather 3D reveal (`/feather3d/gap-list.md` item 10d).
`Tool.BLUR` is a paint tool; this is a scene effect.

## What it does

With depth of field on, `DepthCompositor` draws the scene into an offscreen colour + depth target
(the one the isolated groups use) and puts it on screen through a gather blur. Each pixel's radius
comes from its own depth:

~~~
blur = clamp(aperture * abs(z - focus) / z, 0, 1) * maxBlurPx
~~~

`z` is camera depth in scene pixels (`DepthOfField.linearDepth` undoes the projection). `focus`
defaults to the distance to the orbit target (`DepthOfField.focus`). Anything near the focus stays
sharp; far things approach `aperture * maxBlurPx`; close foreground reaches `maxBlurPx`. Empty pixels
count as the far plane, so the backdrop under the work is soft too.

The shader is a 24-tap golden-angle disc gather. A tap behind the pixel counts only inside the
pixel's own radius, so a soft backdrop does not bleed over a sharp edge in front of it. A tap in
front counts by its own radius, so foreground blur spreads over what is behind. Every pixel gathers
over the full `maxBlurPx` (24 taps), so a sharp pixel still receives a nearer object's blur; the
price is that taps are sparse at large radii (grain) and the cost no longer drops for sharp pixels.

## Settings and API

`DofSettings` (`core/common`, `scene/DepthOfField.kt`): `enabled` (false), `focusDepth` (null),
`aperture` (0.5), `maxBlurPx` (12). A view setting: `EditorUiState.sceneDof`, never saved.

- `EditorViewModel.toggleSceneDof()`, `setSceneDof(DofSettings)`. The 3D rail's toggle calls the first.
- Exports follow the view: `ExportManager.sceneDof` feeds the same pass.

## Rules

- Off (default): the depth pass draws to the screen exactly as before.
- On: the inactive-layer cache is bypassed (a cached render holds no depth) and the scene is drawn
  uncached each frame. If the offscreen target cannot be made, the scene draws sharp.
- Only scenes with a depth pass (3D members) are affected; a flat document has none.

## Not built

- Translucent members: a translucent plane or model draws without depth writes, so it enters the
  target with colour but no depth and blurs by whatever is behind it. Known limitation.
- Tap-to-set focus; the default is the orbit target, or a number.
- Bokeh shape, highlights, or a separable/half-resolution blur: one full-resolution pass, so the cost
  grows with `maxBlurPx` only through the fixed 24 taps, but is unmeasured on a device.
- Blur of 3D ink beyond what the depth pass already does (it is in the same target, so it blurs).
- Controls UI beyond the toggle API.
- Interaction with the render pass (PR for lighting): independent; both bypass the cache.

## Tests

`core/common/.../scene/DepthOfFieldTest.kt`: defaults, depth-buffer inversion against the real clip
matrix, focus default, radius at focus / far / near / clamped, closed aperture, sanitising.

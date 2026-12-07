# Revolve guide and built-in shapes

Gap rows 25 and 26 of the Feather 3D list.

## Built-in shapes

`SurfacePrimitives` (`core/common`, `scene/`) builds cube, cone and sphere as `SurfacePayload`s through
`SurfacePayload.parse`, so they pass the same validation as a pack surface and insert through
`EditorViewModel.onInsertSurface`. The surface picker lists them first, then any installed pack's surfaces.

## Revolve

`SurfaceRevolve.lathe(name, profile, axisX)` turns a profile (unit-box points, y down) about the vertical
line `x = axisX`:

~~~
radius(point) = |x - axisX|
front, side   = profile mirrored about the axis, closed
top           = circle of the widest radius (32 points)
~~~

The solid is scaled uniformly to fit the unit box, aspect kept. A profile with no height or no radius is
rejected. Profiles over the point limit are thinned. `SurfaceRevolve.torus(name, major, minor)` revolves a
circle of radius `minor` centred `major` from the axis.

## Limits

A silhouette hull cannot carve a hole, so a torus comes out as its outer disc. The picker offers it as
"Torus (revolved)" for that reason; a true hole needs a hull that takes an annular top outline.

The in-canvas gesture (draw the profile, then trace the axis) is not built yet; the pure revolve is
what it will call.

## Tests

`SurfaceRevolveTest` (symmetry, off-axis profile, rejection, thinning, torus, every primitive builds).

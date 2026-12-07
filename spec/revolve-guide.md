# Revolve guide and built-in shapes

Gap rows 25 and 26 of the Feather 3D list.

## Built-in shapes

`SurfacePrimitives` (`core/common`, `scene/`) builds cube, cone and sphere as `SurfacePayload`s through
`SurfacePayload.parse`, so they pass the same validation as a pack surface and insert through
`EditorViewModel.onInsertSurface`. The surface picker lists them first (with a torus), then any installed pack's.

## Revolve

`SurfaceRevolve.lathe(name, profile, axisX)` turns a profile (unit-box points, y down) about the vertical line
`x = axisX`. The radius of a profile point is its distance from the axis.

~~~
front, side = the solid's silhouette: for each of 48 heights, the widest radius the profile reaches there, mirrored
top        = circle of the widest radius; an annulus (one outline with a hairline slit) when the profile never
             reaches the axis, so the solid has a hole through it
~~~

The solid is scaled uniformly to fit the unit box, aspect kept. A profile with no height or no radius is rejected;
profiles over the point limit are thinned. `SurfaceRevolve.torus(name, major, minor)` revolves a circle of radius
`minor` centred `major` from the axis (0 < minor < major).

## The sketch

`RevolveSketch` maps the screen to the unit box (a square centred in the drawing area), thins the stroke and calls the
lathe. `RevolveSketchOverlay` is the gesture: Insert a shape > Revolve a profile opens it (`EditorUiState.revolveOpen`),
a drag on the canvas draws the profile, Axis, then a tap or drag places the vertical axis, Insert adds the lathe as a
new group. Redraw starts again; Cancel closes.

## What the model cannot do

A group's surface is the hull of at most three closed outlines (front, side, top), each extruded along its view axis
(`SurfaceHull`). A surface of revolution is not that: a sphere is the intersection of two cylinders and a disc
extruded, a torus the same with its top view an annulus. The result matches the silhouette from the front, the side and
above and has the hole, but between those views it is the hull, not the round surface. An exact lathe would need a new
surface kind next to `SurfaceProfile`, with its own hit-test, paint images and export, and a project-format bump;
that is not built.

## Tests

`SurfaceRevolveTest` (symmetry, off-axis profile, rejection, thinning, torus hole, solid has none, sphere bulge, every
primitive builds) and `RevolveSketchTest` (unit-box mapping, clamping, thinning, a sketched bowl).

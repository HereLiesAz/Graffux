# Gradient fill

The paint bucket (`Tool.FILL`) can ramp a region instead of filling it flat.

- `EditorUiState.fillGradientAngle`: null is a flat fill with the active colour; an angle in degrees (0 = left to
  right, 90 = top to bottom) ramps the region from the active colour to the secondary colour along it.
- `GradientFill` (`core/common`, pure) maps a pixel to a position along the ramp over the filled region's bounding box
  and interpolates ARGB channel by channel (alpha included).
- `ImageProcessor.floodFill(gradient = ...)` floods exactly as before (same tolerance, selection clip and visited
  set), then overwrites the filled pixels with the ramp, so the region is the one a flat fill would have painted.
- `StrokeCommand.fillGradientAngle` snapshots the angle (and `secondaryBrushColor` already snapshots the second
  colour), so undo, redo and the bake replay the same pixels whatever the settings are later.
- Not saved with the project; a multi-view flood planned off the main thread fills flat.

The brush colour sources (plain, gradient, random) are a separate, per-stroke feature of the brush and are unchanged.

## Control

The Gradient control (`tool.gradient`, in the menu and assignable to any rail) turns the ramp on at 90 degrees (top to
bottom) or off. Not on a rail by default; stored layouts are untouched.

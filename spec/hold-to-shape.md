# Hold to shape

Feather 3D's smart smooth-and-shape: draw a stroke, hold at its end, and the stroke becomes what it was meant to be.

## Gesture

- Applies to the Brush and Eraser (the Brush family), not to a stroke that sprays on the pen clock.
- A stroke that rests at its end for `HOLD_TO_SHAPE_MS` (450 ms) within the touch slop is *held*. Rest is measured from the
  last movement past the slop, on pointer time (the clock the events are stamped on).
- On hold the shape is guessed and previewed (a soft body at brush width under a hairline) with a haptic tick.
- Lift while the preview shows: the drawn stroke is cancelled (`onStrokeCancel`: live pixels rolled back, no history entry)
  and the shape is replayed through the same `onStrokeStart/Point/End` callbacks. One stroke, one undo step.
- Move on during the hold (past the slop): the guess is dropped and the stroke carries on as drawn. The hold timer restarts.
- Lift before the hold, a second finger, or no guess: nothing changes.
- Settings > Interface: a Hold to shape switch (default on) and a Hold time choice (300, 450, 700, 1000 ms), stored by
  `HoldToShapeSettings` and read when the canvas is next composed. `DrawingCanvas(holdToShape = ...)` also turns it off.

Replaying through the callbacks, rather than painting directly, is what keeps every existing stroke feature working on the
shape: drawing guides pull its points, symmetry repeats it, and the plane mapping puts it on the active 3D plane or hull
exactly as a hand-drawn stroke.

## The guess (`core/common/util/ShapeGuess`)

Pure and deterministic. Input: the stroke's screen points. Output: the points to paint (spaced `SPACING` = 4 px apart,
densified so a stroke paints solid) and the kind. Tried in this order:

1. **Line**: every point within max(6 px, 3.5% of the chord) of the end-to-end chord.
2. **Closed** (end within 16% of the path length of the start): **ellipse** by a moment fit (tilt kept; within 12% of round
   it becomes a **circle**), else **polygon** (3 to 8 corners from Douglas-Peucker, kept only if every corner turns sharply
   within two samples and the polygon hugs the stroke), else a looser ellipse fit.
3. **Open**: **arc** (algebraic circle fit, radial error under 4%, sweep between 0.45 and 5.8 rad, direction kept), else
   **polyline** (3 to 7 sharp corners hugging the stroke).
4. Otherwise **smooth**: the freehand curve resampled evenly and relaxed, ends pinned (a closed loop stays closed).

Fewer than 8 points, or a stroke shorter than 24 px, is not guessed.

## Relation to QuickShape

`QuickShape.kt` (vector pen, line and axis-aligned ellipse) is separate and unchanged.

## Not built

- Rectangle and ellipse beziers for the vector pen.

## Tests

`ShapeGuessTest` (core/common, 16 cases) and `HoldToShapeGestureTest` (editor, Robolectric: held circle replaced as one
stroke, lift before the hold, moving on, switch off).

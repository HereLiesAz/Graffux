# Curve copy between planes

Copy the curves just drawn on one plane layer onto another ("2 curves copied", then Done), so a wing can be built at an
angle to a facade from the same strokes.

Strokes are pixels once committed, so there is no per-layer curve list to select from. Instead:

- `CurveTrail` (`core/common`, pure) keeps the last 200 finished Brush curves with the layer each was drawn on, as the
  replayable `StrokeCommand`. It is the only thing that knows where curves come from, so a store that reads curves
  retained on layers can replace it later without changing the flow.
- A session (`EditorUiState.curveCopy`, `CurveCopyState`) starts with `onBeginCurveCopy` on the active layer. Curves
  drawn on that layer from then on are the copyable ones.
- Copy (`onCopyCurves`) takes them and posts the notice "N curves copied". Paste here (`onPasteCurves`) replays each onto
  the active layer, which must be a different, painted layer, under that layer's own scale, offset and rotation, through
  the same commit path as a bucket fill (`DrawingEngine.applySingleStroke`). Done (`onEndCurveCopy`) closes the session.
- The copied points are layer-space, so on a tilted plane layer the curves land where the same strokes drawn on that
  plane would. Each pasted curve is its own undo step. Undone strokes still in the trail are copied; Copy after Undo
  to avoid that. Only Brush strokes are recorded.
- No format change: the session is not saved.

`CurveCopyBar` is the bar. The rail/menu entry that calls `onBeginCurveCopy` follows once the open rail PRs have landed.

## Control

The Curve copy control (`tool.curvecopy`) opens a copy session on the active layer, or ends the open one. It is the last button of the
default 3D tools rail (after the View pad, which stays on the rail; a short rail scrolls to it), a menu row, and draws only
with a 3D group.

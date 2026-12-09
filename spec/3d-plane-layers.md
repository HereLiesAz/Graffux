# Plane layers: selection by layer, duplicate, 3D Move and Transform

Status: P1, P2 (with the duplicate of P5), P3, P7 (with the view-model half of P7b), and the APP stages P4, P6 and P8a are implemented; the rest is design. Implemented: every plane adoption makes a new layer `Plane N` (`plane_layer_name`), `EditorUiState.selectedLayerIds` with `ToggleLayerSelect`, `SelectLayerRange`, `ClearLayerSelection`, `SetLayerSelection`, and `EditorViewModel.onDuplicateSelected` (`onLayerDuplicated` is its N = 1 case). P3 added `PlanePose.scaleX`/`scaleY` (and `Layer.scaleX`/`scaleY`), `SceneMath.decompose`, `PlanePose.inScene`/`inParent`/`reparented` and `SceneBounds.of` (`scene/PoseSpace.kt`); the duplicate keeps each copy's world pose; `Plane N` counts by name. No text entry anywhere: naming is automatic. Extends `spec/3d-space.md` ("Adopting the view plane", "Draw plane
depth", "Snap to stroked planes") and `spec/smart-stroke.md`; interlocks with `spec/chrome-restructure.md` stages 9 and 11.

## Constraint: numeric entry is a ScrubField

Owner policy (see `spec/text-entry-audit.md`, "Policy"): no free text-entry fields, and no sliders, knobs or steppers.
Numbers are shown as numbers and changed by dragging the number (a **ScrubField**, one shared component in
`core/design`), with tap-to-type (numeric keyboard only) as the secondary path. In this spec the primary control stays
the gesture, handle or triangle side; the X, Y, Z, degree and scale readouts for MOVE and TRANSFORM are ScrubFields, not
read-only text. Nudge buttons are optional (see "Non-gesture alternatives"); they are kept but may be dropped.

## Owner design (verbatim intent)

- Selections work via layers. A layer is created automatically for each drawing plane drawn on; the user can still
  create more layers.
- To duplicate, the user selects the layers to duplicate. Duplicating more than one layer at once creates a layer
  group that every duplicated layer is added to automatically.
- Add MOVE and TRANSFORM tools that work in 3D: move, rotate and scale a layer or group, including moving the copy onto a
  different plane.
- Camera-facing strokes are always on, with no toggle. Removing the `cameraFacingStrokes` flag and `onToggleCameraFacing`
  (introduced in #948), always true, is a follow-up item (stage 8 below).

## 1. How it is modelled today

A plane is not a separate object. A layer's pose is its plane: `Layer.offset`, `positionZ`, `rotationX/Y/Z`, `scale`
(`core/common/.../model/EditorModels.kt:129-140`), read as a `PlanePose` through `Layer.planePose`
(`core/common/.../scene/SceneLayers.kt:23`; `PlanePose` at `scene/SceneMath.kt:16`). Placed in 3D means
`positionZ != 0 || rotationX != 0 || rotationY != 0` (`EditorModels.kt:256`). Groups compose: `planeChain`
(`SceneLayers.kt:29`) returns poses outermost group first, and `SceneMath.chainModel` (`SceneMath.kt:186`) multiplies them
(spec/3d-space.md "Data model": a child's plane is its parent's model times its own). The box a pose is relative to is a
`LayerExtent` (`scene/LayerExtent.kt:9`), the layer's world size, not a canvas.

Groups are `Layer`s of `LayerType.GROUP` linked by `parentId` in a flat list (`EditorModels.kt:70`). They are made one
pair at a time: `onGroupWithLayerAbove` (`EditorViewModel.kt:11891`) calls `LayerListOps.group(a, b)`
(`LayerListOps.kt:117`), which refuses two siblings already in one group. `onUngroupLayer` (`EditorViewModel.kt:11919`)
dissolves.

Selection is a single id: `EditorUiState.activeLayerId` (`EditorModels.kt:518`), set by `EditorIntent.ActivateLayer`
(`EditorReducer.kt:158`) from the rail (`onLayerActivated`, `EditorViewModel.kt:6208`) or a canvas tap
(`onCanvasTap`, `EditorViewModel.kt:6465`, `CanvasHitTest.topHit`). There is no multi-select of layers. The only
multi-select is `FigmaWindow`'s `selectedIds` for imported frames (`EditorViewModel.kt:18210`), unrelated.

Drawing on a plane today (`adoptViewPlaneForStroke` -> `adoptViewPlaneNow`, `EditorViewModel.kt:14768-14789`), in order:
`adoptDrawDepthPlane` (`:15373`), then, with `cameraFacingStrokes` (`EditorModels.kt:579`, default true), `adoptFacingPlane`
(`:14826`), else the legacy `adoptEmptyLayerViewPlane`. A plane that faces the camera within `FACE_ON_DEGREES` keeps taking
paint. Otherwise an empty layer is moved onto the view plane, or a layer with art keeps its pose and `createPlaneLayer`
(`:15396`) adds a new layer, named `"Sketch N"` (`:15409`), `isSketch = true`, placed above its predecessor, made active.
Paint on a group surface goes to a new layer outside the group (`adoptPlaneBesideSurface`, `:14866`). The change rides the
stroke's undo entry as a `PlaneSwap` (`EditHistory.kt:441`, `EditCommand.Draw.plane`); `revertPlaneAdoption` (`:15463`)
removes the made layer on undo and `reinsertPlaneLayer` brings it back on redo.

Planes are not objects and are not tracked. In 3D the infinite xy, xz and yz planes (and any plane facing the camera)
always exist as geometry; the only record of what was drawn on one is a layer. If a layer is later moved to another plane
nothing cares about the old plane. The layer is the only unit. Today the adoption paths already make a `Sketch N` layer
in some cases and reposition an empty existing layer in others; the decision below makes every adoption make a new layer.

Duplicate today is single-layer only: `onLayerDuplicated` (`EditorViewModel.kt:7198`) from `LayerMenu.kt:87`. It copies the
bitmap, height, wetness and impasto state, makes `"<name> Copy"` with the same pose and `parentId`, copies multi-view
images (`duplicateViewImages`, `:7283`), pushes one history entry (`:7243`, inside the NonCancellable main step) and
`AddLayer`. It ignores any group the layer is in beyond keeping `parentId`.

Content bounds (P3, implemented): `artSheetOf` (`EditorViewModel.kt`) now passes the layer's whole `planeChain` to
`ArtSheet.plan(box, chain, extent)`, so art inside posed groups is bounded where it is seen (a flat chain only; a group
placed in 3D refuses, as a layer placed in 3D always did). `SceneBounds.of(layers, ids, extent, contentBox)` applies the
full chain per descendant and gives a group the bounds of its non-group descendants, each once. The sheet's wrap commit
still only wraps a top-level layer (`wrappedInGroup`), where the chain is the layer's own pose, so its behaviour is
unchanged.

Today's nearest "move" and "transform": `Tool.FRAME` drag moves a layer (UiState.kt:25-30), `onTransformGesture`
(`EditorViewModel.kt:6478`, pan, zoom, one rotation about `activeRotationAxis`, with `applyMoveSnap`) and the rotation
triangle (spec/3d-space.md "Rotation triangle"). These edit the active layer in screen space; none moves in depth or
re-parents.

## 2. Plane to layer auto-creation (decided)

Rule: **drawing on a plane always creates a new layer; an existing layer is never reused or repositioned for it.** There is
no plane registry, no plane identity, no empty-plane sweep and no "reuse the plane's layer" lookup.

- **Reading of "always".** A plane adoption (the three paths `adoptDrawDepthPlane`, `adoptFacingPlane`,
  `adoptPlaneBesideSurface`, called from `adoptViewPlaneNow`, `EditorViewModel.kt:14777`) makes a new layer and the
  strokes go into that layer. They keep going into it, stroke after stroke, until the next plane adoption. The next
  adoption is what the existing rule already triggers (spec/3d-space.md "Adopting the view plane": the view turned more than
  `PlaneSnap.ORBIT_CAPTURE_DEGREES` off face-on, a draw-plane depth set, or paint on a surface). So a stroke made while
  the camera still faces the layer from the last adoption lands in that same layer; it does not start a layer per stroke.
- **What changes in code.** `adoptEmptyLayerViewPlane` and the "empty layer moves onto the plane" branches
  (`:14839`, `:15383`) go: the empty layer stays where it is, a new layer takes the plane through `createPlaneLayer`
  (`:15396`). The first stroke of a fresh project is the same: adoption only happens where the existing rules call for a
  plane, and at the default view with nothing in 3D the 2D fast path stays (`wantsViewPlane`, `:14814`).
- **Naming.** `Plane N`, localized (`values/strings.xml`), N one more than the count of existing layers named by this
  rule: layers whose name is the localized `plane_layer_name` with a whole number in it (`planeLayerCount`), not
  `isSketch` layers, which other paths also make. Replaces `"Sketch ${n}"`. Counting by name needs no marker field;
  a renamed plane layer leaves the count, and a deleted one frees its number for reuse. Renaming stays as the app does it today; this spec adds no text entry.
- **No marker field.** No `autoPlane` flag is added; the layer is an ordinary layer. (`isSketch` already marks it.)
- **User-made layers.** Unchanged: `onAddLayer` and the rail still create layers.
- **Undo.** Unchanged: creation is part of the stroke's undo entry (`PlaneSwap.created`), so one undo removes the stroke
  and the layer together; redo restores both.
- **Co-op.** `emitMembership(Op.LayerAdd)` (`:15439`) already carries it.

## 3. Multi-layer selection and duplicate

### State

Add `EditorUiState.selectedLayerIds: Set<String>` (session only, never saved), **insertion-ordered**: the first element
is the first layer selected (`firstSelectedLayerId`), the rest in the order added; a range puts its anchor first; the
reducer only ever builds it as an ordered set. `activeLayerId` is kept as the primary (last touched) member. Invariant: `activeLayerId in selectedLayerIds` whenever the set is non-empty; plain tap or
`ActivateLayer` resets the set to that one id, so every existing single-select path is unchanged.

New intents: `ToggleLayerSelect(id)`, `SelectLayerRange(fromId, toId)` (rail), `ClearLayerSelection`. Reducer cases in
`EditorReducer.kt` next to `ActivateLayer` (`:158`). Selecting a group selects it and, for operations, its subtree once
(descendants are not added to the set; verbs expand them, see below). Locked or hidden layers may be selected; the verbs
that edit refuse them with the existing gate. Deleting a layer removes it from the set.

UI (APP, decided: the layers rail only, no canvas multi-select; a canvas tap still selects one layer): a rail
multi-select mode. Today's long-press opens the menu (`LayersRail.kt`; chrome-restructure "tap on an already selected
object" stays untouched), so the entry is a "Select" item in `LayerMenu` before stage 11 and a checkbox affordance in the
layers sheet at stage 11. Selected tiles use `Gx.Mark.Selection`; a count chip shows `N selected`.

### Duplicate semantics

`onDuplicateSelected()` replaces the menu's `onLayerDuplicated` entry point, which becomes the N=1 case.

- **N = 1, a plain layer:** exactly today's behaviour (one `"<name> Copy"`, same parent, one history entry). Not grouped.
- **N = 1, a group:** copy the group and its subtree (new ids, parents remapped), one history entry. No wrapper group.
- **N > 1:** copy each selected layer (subtrees for groups, de-duplicated so a layer selected together with its ancestor
  is copied once), then create ONE new `LayerType.GROUP` named `"<first name> group"` (localized `Group copy`), parented
  where the bottom-most selected layer's parent is and placed immediately below the bottom-most source layer in the stack
  (decided), containing all copies in their original relative stack order. The copies
  are not parented under the source groups. Selection becomes the copies (the new group is active, its members selected).
- **Poses are cloned, keeping their world pose (implemented, P3).** Each copy keeps its `PlanePose` (`offset`,
  `positionZ`, `rotationX/Y/Z`, `scale`, `scaleX`, `scaleY`). When a copy's parent changes (a root copy goes under the
  new group, whose parent is the bottom-most source's parent, by stack order), the pose is converted so the world pose is unchanged:
  `local = inverse(chainModel(newParentChain)) * chainModel(oldParentChain) * model(pose)`, re-decomposed
  (`PlanePose.reparented`, `SceneMath.decompose`). Only roots convert; copies deeper in a copied subtree keep their pose
  inside their copied parent. Where decomposition is ill-conditioned (a group stretched on one axis over a turned child
  shears it; a mirror) the copy keeps the source's local pose and no conversion is made. The new group's own pose is
  identity.
- **Undo is one step.** One `pushHistory()` before the single `SetLayers` that adds copies and group, as
  `onDeleteGroup` does (`:11940`). The async bitmap work happens first for all copies (same cancellable spinner as
  `:7203`), then the main-thread step adopts all of them together, so a failure or cancel part-way adds nothing. Peers:
  `Op.LayerAdd` per copy then the group, mirroring `onUngroupLayer`'s ordering in reverse.
- **Not duplicable:** the layer kinds `onLayerDuplicated` already refuses stay refused; a mixed selection duplicates the
  rest and reports the skipped count in one notice.

## 4. Move and Transform tools (3D)

Two new tools, `Tool.MOVE` and `Tool.TRANSFORM`, appended after `FRAME` in `Tool` (`UiState.kt:30`; order is persisted by
`BrushStroke.blendModeOrdinal`, so new entries go last). They act on `selectedLayerIds` (a group acts on its subtree
through its own pose; see composition). With nothing selected they act on the active layer. Neither paints: they sit in
the `activeTool` switch beside `FRAME` so every raster tool path ignores them. `Tool.FRAME`'s drag-moves-a-layer behaviour
is untouched and stays the 2D quick move.

### Gestures and handles

Handles are drawn by the canvas scene overlay (APP lane) on the selection's pivot (selection bounds centre, from stage 3
bounds), in screen-constant size (`Gx.Hit`).

MOVE:
- One-finger drag on the handle's centre: move in the selection's current plane (the layer's own x/y, perspective-correct,
  so the pixel under the finger follows it). 
- Drag an axis arrow: constrain to that axis. Axes follow the Gx.Axis glyphs (stage 1 THEME: X solid, Y dashed, Z dotted):
  X and Y along the plane's own right and down, Z along the plane's normal (changes `positionZ`).
- Drag a plane square (between two arrows): constrain to that plane. Default frame (decided): the selection's own plane axes
  (the layer's own); an optional chip flips to world axes.
- Two-finger vertical pinch while holding the handle: move along Z (depth) without hitting the small arrow.
- Position is set primarily by the handle and the triangle sides. The X, Y, Z readout (scene px) is a ScrubField: drag the
  number to move along that axis, tap to type a value (secondary). Optional nudge buttons remain.

TRANSFORM:
- Scale depends on the selection (decided; default proposed). **Single layer:** per-axis scale is allowed (the plane's own
  x and y, via edge handles; the model has one `scale` today, so P3 added `scaleX`/`scaleY` to `Layer` and `PlanePose`,
  default 1, multiplied with `scale` (`totalScaleX = scale * scaleX`; z uses `scale`), serialized with the same
  non-finite-to-1 rule as `scale`, in `OverlayLayer` (project format 18; see P7 below)). Corner handles stay uniform.
  **More than one layer (or a group):** uniform about the shared pivot is the default (proposed): each layer's pose is
  scaled rigidly about the common centre, so the arrangement keeps its shape. Variant **each in place**: every layer scales
  about its own centre, offsets unchanged; chosen by a chip beside the handles, remembered for the session.
- Rotate ring (screen-facing) turns about the plane normal (`rotationZ`); the three arcs (reuse the Rotation triangle's
  axis colouring, spec/3d-space.md "Rotation triangle") turn about X or Y. The triangle's sides do the same about X, Y, Z. Body-fixed axes, as the sliders (spec "Body-fixed
  axes"), via `turnedAboutPivot` (`EditorViewModel.kt`).
- Rotation and scale are set primarily by the ring, arcs, handles and triangle sides. The degree and scale readout is a
  ScrubField (drag the number, tap to type as secondary). Optional nudge buttons remain.

All gestures apply a delta in scene space then write poses with `LayerListOps.mapLayer` + `applyPlane`-style updates; the
camera, not the layers, is never changed by these tools.

### The corner triangle (owner addition)

Owner rule: the triangle in the corner is used ONLY for the Move and Transform tools, and is visible ONLY while one of them
is active. Hidden otherwise.

What it is today: the rotation triangle (`RotationGizmo`, `app/.../graffux/RotationGizmo.kt:159`, docked by
`RotationGizmoDock` at `:306`, composed in `MainActivity.kt:1531-1536`; maths in `core/common/.../scene/RotationTriangle.kt`;
spec/3d-space.md "Rotation triangle"). Its visibility gate is `EditorViewModel.rotationGizmoVisible` (`EditorViewModel.kt:6935`):
the active layer is, or is paint on, an unlocked group with a surface. Its three legs (X bottom, Y side, Z hypotenuse)
call `onRotationGizmoTurn` (`:6954`), `onRotationGizmoEnd` (`:6990`) and `onRotationGizmoStep` (`:7011`), which turn the
VIEW (camera orbit about the pivot, never history), not a layer. `gizmoTurning` (`:6940`) and `cancelGizmoTurn` (`:7000`)
cancel a live drag when the gate drops (`:7540`).

Spec:
- **Gate changes.** `rotationGizmoVisible` becomes `activeTool in {MOVE, TRANSFORM}` with a selection that is not locked.
  The surface-group condition goes: it shows for any layer or group. It is hidden for every other tool, including with a
  surface group active (this removes today's always-on-with-surface behaviour).
- **What must go or move.** The view-orbit meaning of the legs leaves the triangle. Orbit stays on the two-finger drag
  ("One orbit, two inputs") and the non-gesture alternatives in spec/3d-space.md; nothing is lost, only the triangle
  entry point. Today's step actions ("Rotate X +15") move to the tool's ScrubField readout (and its optional nudge buttons).
- **New meaning, per tool.** MOVE: the three legs are the X, Y and Z axis handles for the selection (drag along a leg moves
  along that axis, Z leg is depth); the plane constraint is a two-leg touch near a vertex. TRANSFORM: the legs rotate the
  selection about X, Y, Z (body-fixed, degrees = projected drag over leg length times 180, as `RotationTriangle.angle`);
  scale is the canvas pinch and the corner handles; the hypotenuse does not scale. Colours and the no-letters rule stay (Gx.Axis, stage 1). The readout is a ScrubField showing the
  tool's own value ("X +12 px" or "X 37 deg"); dragging it edits that axis, and the triangle side stays the primary control. Edits are one undo step per drag, unlike the view turn.
- **Cancel rule** stays: switching tool, losing the selection or locking it ends a live drag and saves nothing.
- **Layout rules** of the dock (corner by handedness, insets, 48dp bands, layers-rail clearance, Colour-sheet hiding)
  are unchanged. The triangle is the explicit control; the optional smart canvas move (below) never replaces it.

### Move tool: sliding along a triangle side

While `Tool.MOVE` is active, sliding a finger along a side of the corner triangle moves the selection along that axis.

- **Side to axis.** Same as today's legs and the Gx.Axis glyphs: bottom leg = X (cyan, solid), vertical leg = Y (pink,
  dashed), hypotenuse = Z (green, dotted). Slide direction signs are today's: right along the bottom, up the side and
  up-right along the hypotenuse are positive.
- **Frame (decided).** Default: the selection's own plane axes. X is the plane's right, Y its down, Z its normal
  (`PlanePose` x/y/`positionZ`, via `chainModel(planeChain)` column 0, 1, 2). The other frame is world axes (scene x right,
  y down, z away, spec/3d-space.md "Data model"). An optional frame chip beside the triangle flips to it, so one setting
  changes the mapping and nothing else. For a group the plane axes are the group's own. A multi-selection whose layers
  share a plane uses that plane's axes; a multi-selection with NO common plane inherits the axes of the FIRST layer
  selected (`firstSelectedLayerId`, the head of the ordered `selectedLayerIds`), not the world axes. The chip's world
  frame overrides all of these.
- **Hit-testing.** Unchanged from today (spec/3d-space.md "Rotation triangle"): a 48dp band centred on each side
  (`Gx.Hit.Min`, `Gx.Hit.Large` from `forScale` for big controls or large fonts); only the bands take input, the interior
  passes strokes through; a vertex touch picks the nearest side by distance to the segment (ties: bottom, side,
  hypotenuse). A drag locks to the side it began on.
- **Distance to world units.** Finger travel projected on the side's direction, in px, becomes a scene-pixel delta along
  the axis: `delta = travelPx * unitsPerPx(axis)`, where `unitsPerPx` is the inverse of the axis's on-screen length: take
  the selection pivot P and P + 1 scene unit along the axis, project both with `SceneMath` through the scene camera, and
  use `1 / |screen(P+axis) - screen(P)|`. So the selection follows the finger one to one at the pivot, in perspective. It is
  evaluated each frame from the live camera and pose, never cached across a drag.
- **Screen direction of each axis.** The finger direction that increases an axis is not the side's own direction: it is
  the side's sign above, but the delta magnitude uses the axis's projected length. The projected axis direction is drawn on
  the canvas at the pivot as a short line in the axis colour while dragging, so the user sees where the object will go.
- **Highlight.** While dragging, the active side thickens to 2x (`Gx.Strokes.heavy`), the other two dim to 40 percent, the
  projected axis line shows, and the readout (ScrubField) says `X +24 px` (frame named in its accessibility text). Reduced motion: no
  animation, state only.
- **Edge-on.** When an axis projects shorter than 8 screen px per scene unit times 48 (that is, the axis is within about
  3 degrees of the view direction, so `unitsPerPx` would blow up), the side is disabled: dimmed to 25 percent, its band
  ignores input, and the readout says "Turn the view to move along Z" (a string, never silent; the ScrubField is disabled and does not scrub or open the keyboard). `unitsPerPx` is also
  clamped to at most 4x the value at the camera's default so a near edge-on axis cannot jump. A drag already under way
  that reaches the limit freezes there until the axis recovers.
- **Undo.** One history entry per drag, pushed at drag start (`onGestureStart` pattern, `EditorViewModel.kt:6601`), poses
  written live, co-op emit at drag end only. A cancel (tool switch, selection lost or locked) restores the start poses and
  leaves no entry. Snap-to-plane (Snap, below) applies on release of a plane-constrained or free drag, not on an axis drag.

### Transform tool: the triangle (decided)

Under Transform the triangle's three sides rotate the selection about the pivot, body-fixed, in the same side-to-axis
mapping as Move: bottom turns about X, vertical about Y, hypotenuse about Z, degrees = projected travel over side length
times 180 (`RotationTriangle.angle`), no end stop. There is no hypotenuse scaling: scale is a pinch anywhere on the
canvas while TRANSFORM is active, plus the corner handles (P8). Axes follow the Move frame rule above (own axes, first
selected layer's for a mixed selection, optional world chip). Edge-on does not apply to rotation. The hit, highlight,
readout (`X 37 deg`, a ScrubField) and one-undo-per-drag rules are the same as MOVE.

### Optional smart move on the canvas (late, optional)

An on-canvas one-finger drag with MOVE active may pick its axis by itself; the triangle stays the explicit control and is
unaffected. Rule: at touch-down note the drag's initial direction over the first 12 dp of travel; for each axis (frame per
the Move frame rule) project the axis at the pivot to the screen (as `unitsPerPx` does) and choose the axis whose projected direction has
the smallest angle to the drag, ignoring edge-on axes (the same disable rule as the triangle). The choice **locks** once the
travel passes 12 dp and the best axis beats the runner-up by at least 15 degrees; until then the drag moves freely in the
selection's plane. After the lock the drag moves along that axis only, using the triangle's distance-to-units mapping, the
projected axis line is drawn in the axis colour, and the ScrubField readout shows it. Lifting ends it; undo is one step per drag.
Setting: off by default (a stored switch beside the frame chip) until the owner says otherwise. This is stage P11, last.

### Snap

- Existing `applyMoveSnap` (artboard and layer edges, 2D) stays for in-plane moves.
- **Snap to plane, to put a copy on another plane.** While dragging a MOVE handle, planes under the finger (the infinite
  planes xy, xz, yz and the planes of other layers; spec/3d-space.md "Snap to stroked planes", the `snapToPlanes` setting
  applies) highlight when the drag point is within a capture radius of the plane's surface. Releasing there places the
  selection on that plane: **its pose only** (decided; no re-parenting, the tree is unchanged): same normal, rotation and
  depth as the target plane, x and y chosen so the selection's centre lands at the release point projected into the plane.
  **The copy keeps its size** (decided; scene size unchanged, no fit-to-plane).
- Rotation snaps: 5 degree steps near 0 and 90 on the ring, with a haptic tick, off by a toggle beside the frame chip.

### Undo and composition

- **One step per gesture:** `onGestureStart` already pushes history (`:6601`); a MOVE or TRANSFORM drag is one entry like
  `onTransformGesture`'s. A move-the-copy sequence (duplicate then move) is two
  entries (decided).
- **Groups.** Acting on a group edits only the group layer's own pose; children follow through `planeChain`. Acting on N
  selected layers that are not in one group edits each layer's pose by the same rigid delta about the shared pivot,
  in the world frame, each re-expressed in its own parent's space (needs `PlanePose.inParent`, stage 3). Selected layers
  that are children of different groups are moved in world space, not by the groups.
- **Content bounds caveat (see section 1):** the pivot and the bounds box for a group come from a new
  `SceneBounds.of(layers, ids)` that applies the full chain per descendant. Until stage 3 lands, `artSheetOf`'s own-pose
  bounds are wrong for nested layers and must not be reused for handles.
- **Co-op:** emit `emitGeometryChanges(before, after)` (`:11923` pattern) at gesture end, not per frame.
- **Accessibility:** every handle has a non-drag equivalent: the ScrubField readout's adjustable semantics (increase, decrease, edit value) and,
  optionally, nudge buttons (as the triangle's `Non-gesture alternatives`).

### P7 as built (view model)

- **Tools and state.** `Tool.MOVE`, `Tool.TRANSFORM` (last, ordinals kept), `Tool.isPoseTool`. `EditorUiState.moveFrameWorld`
  (frame chip), `scaleEachInPlace` (variant chip), `poseHud` (live readout: kind, axis, running total, Move's projected
  axis line), all session only. `rotationGizmoVisible` is `activeTool.isPoseTool` with at least one unlocked selected layer.
  The surface-group condition and the view-orbit meaning of the legs are gone (`OrbitRig.gizmoAngles` stays, unused).
- **Targets and frame.** `PoseOps.targets`: the effective selection, unlocked, minus children of a selected group. Axes
  `PoseOps.frameAxes`: the first selected layer's own plane (columns of its whole-chain model, normalised) or the world.
  The pivot is the centre of `SceneBounds.of` over the targets (whole-extent box per layer).
- **Edits** are made in scene space and re-expressed in each layer's parent space (`PoseOps`, `PoseDrag`); translation is exact,
  rotation and pivot scale go through `SceneMath.decompose`, and a layer whose result would shear is left as it was.
  Poses are rebuilt from the start poses and running totals every update, so cancel is "put the start poses back".
- **Edge-on and speed, pinned (`AxisProjection`).** `L` = screen length of one scene unit along the axis at the pivot,
  `L0 = focal / depth(pivot)` = the same for an axis square to the view. `L / L0 = sin(angle to the view direction)`. Edge-on
  (side disabled, no travel applied, a drag in flight freezes) iff `L / L0 < sin(3 deg)` or an end of the step is behind the near
  plane. `unitsPerPx = min(1 / L, 4 / L0)`; "the camera's default" is read as the square-on value at the pivot. Finger travel is
  divided by the viewport zoom first (screen px to canvas px).
- **Drag API.** `onMoveGizmoSlide(axis, travelPx)` (Move), `onRotationGizmoTurn(axis, degrees)` (Transform; a no-op under Move),
  `onTransformScale(factor, ScaleAxis)` (pinch or handles), `onRotationGizmoEnd()` commits: one history entry pushed at drag start,
  save, and one co-op `emitGeometryChanges` at the end. A change of tool, selection, lock or project cancels: start poses restored,
  entry dropped. `onRotationGizmoStep` is the accessibility step. Nudges `onMoveNudge` (10 px), `onTransformNudge` (15 deg),
  `onScaleNudge` (5 percent); ScrubField setters `onMoveReadoutSet`, `onTransformReadoutSet`, `onScaleReadoutSet`, each one undo entry;
  readouts `moveReadout` (pivot along the frame axis), `rotateReadout` (body angle), `scaleReadout`; `moveAxisReadings` gives the
  APP lane each side's edge-on flag. Chips: `onSetMoveFrameWorld`, `onSetScaleEachInPlace`.
- **Not in P7:** snap to plane on release (P9), the smart canvas move (P11), the handles overlay and triangle drawing (APP).
- **Format 18.** P3 added `Layer.scaleX/scaleY` but the project save mapping did not carry them (a save dropped any stretch).
  `OverlayLayer.scaleX/scaleY` now do, and the format is bumped to 18: a build that predates the fields drops them on save, so
  per the format rule (an older build opens a newer project read-only, `isNewerFormat`) the bump is what protects a stretched
  layer. A 17 file reads as uniform; the step only records the version. The co-op `LayerTransform` codec sends the stretch in
  slots 7 and 8; an older peer's 0 (or a short message) reads as 1.

## 5. Lane split into PR-sized stages

Lane rule from `spec/chrome-restructure.md` (one open stage per lane; VM = `EditorViewModel.kt`/`EditorReducer.kt`/UiState,
APP = `app/.../graffux/*`, THEME = tokens). ENGINE here is `core/common` pure code (`scene/*`, `model/*`), which the
restructure does not lane-limit but which these stages keep file-disjoint from VM. Stage numbers below are this spec's own
(`P1`...); the restructure's stages are cited as `R9`, `R11`.

| # | Stage | Lane | Depends on |
|---|---|---|---|
| P1 | Every adoption makes a new layer (empty-layer reposition removed), `Plane N` naming, strings | VM | none |
| P2 | `selectedLayerIds` state, intents, reducer, tests (pure) | VM | R9 for the context value (see below); can precede it |
| P3 (done) | `SceneBounds.of`, `PlanePose.inParent`/`reparented` and `SceneMath.decompose`, per-axis scale in `PlanePose`/`Layer`, tests; group-aware art bounds; duplicate keeps world pose | ENGINE + VM | none |
| P4 (done) | Multi-select UI in the layers rail (Select button, tile ring, count badge) | APP | P2 |
| P5 | `onDuplicateSelected`: N=1 unchanged, N>1 group, one history step, co-op ordering | VM | P2, P3 |
| P6 (done, rail only) | Rail entry for duplicate-selected; the menu's single entry point is not retired yet | APP | P4, P5 |
| P7 (done) | `Tool.MOVE`/`TRANSFORM`, pose-delta ops, nudge intents (optional), ScrubField set-value intent, undo, co-op emit | VM | P2, P3 |
| P7b | Triangle gate and per-tool meaning in `rotationGizmoVisible`, `onRotationGizmoTurn/End/Step` (view orbit removed); side-to-axis delta (`unitsPerPx` via `SceneMath`, edge-on clamp and disable flag, frame chip state, one undo per drag, cancel restores) with pure tests | VM (+ ENGINE for `unitsPerPx`) | P3, P7 |
| P8a (done; readouts are ScrubFields) | Triangle repurposed in `RotationGizmo.kt`/`MainActivity.kt:1531`: show only for MOVE/TRANSFORM, side highlight and dimming, projected-axis line, edge-on disabled state and string, frame chip, ScrubField readouts (uses the shared `core/design` ScrubField), a11y names | APP | P7b |
| P8 | Handles overlay and gestures for MOVE and TRANSFORM; ScrubField readout | APP (+ THEME if a token is missing, one-line PR first) | P7 |
| P9 | Snap-to-plane re-parent of a copy onto another plane | VM + APP | P7, P8 |
| P11 | Optional smart canvas move (axis by drag direction, lock, axis line, setting off) | VM + APP | P7b, P8a |
| P10 | Remove `cameraFacingStrokes` and `onToggleCameraFacing`, always true (follow-up) | VM | none; land after P1 to avoid a conflict in `adoptViewPlaneNow` |

Parallelism the lane rule allows: P3 (ENGINE) with P1 or P2 (VM); P4 (APP) with P5 (VM) once P2 is in. Two VM stages never
overlap. Each stage ships off by default behind no new setting except P8/P9, which hide the new tools behind a stored
setting until P9 lands (matching restructure ground rule 1).

### P10, the always-on flag (follow-up, specified here)

Camera-facing strokes are always applied; there is no toggle. Both modes stay: the camera-facing rule is not exclusive, and
the grid/mesh mode (`surfaceGridVisible`, the rail's "#", the wire mesh) stays as it is. P10 removes only the flag and its
toggle.

Delete `EditorUiState.cameraFacingStrokes` (`EditorModels.kt:579`) and `EditorViewModel.onToggleCameraFacing`
(`:16246`). In `adoptViewPlaneNow` (`:14788-14790`) the branch becomes unconditional `wantsViewPlane(...) &&
adoptFacingPlane(...)`; `adoptEmptyLayerViewPlane` (`:14797`) is already gone after P1. Tests that call
`onToggleCameraFacing` to reach the off path (`NearestEdgePlaneTest.kt:264,291,635,650,713`,
`DrawPlaneDepthTest.kt:583-601,682-685`, `EditorViewModelInkUtensilTest.kt:530,565,581`) are rewritten: the off-path
assertions go, the on-path ones stay. Specs to update: `spec/smart-stroke.md` (lines 47, 49, 52, 66, 445), which uses the
flag as its "grid on/off" stroke-mode input, so that input is re-pointed to the grid/mesh mode (`surfaceGridVisible`) in the
same PR; `spec/3d-thickness.md:245`, `spec/3d-space.md:1455` and `spec/infinite-workspace-vm.md:67`.

### Interplay with the chrome restructure

- **R9 (Selection context model, VM, `SelectionContext`):** today it is a pure derivation with one selected layer
  (`SelectionContext.Layer(id, kind, verbs)`). Multi-select needs a `Layers(ids, verbs)` case. P2 should add its state
  with R9's shape in mind: if R9 lands first, P2 extends `SelectionContext` (add `Layers`, verbs `DUPLICATE`, `MOVE`,
  `TRANSFORM`, `GROUP`); if P2 lands first, R9 is told to read `selectedLayerIds`. R9's rule that the context "adds no stored
  state" holds: `selectedLayerIds` is `UiState`, the context is derived. Both are VM lane, so they serialize.
- **R11 (Layers sheet, APP):** the multi-select checkboxes and the `N selected` bar belong in the sheet, not only the
  rail; P4 builds them in the shared row model (`LayerRailPlan.kt`, as R11 prescribes) so the sheet inherits them. R10's
  contextual bar gets `Duplicate` as the multi-aware verb. P4 and R11 are both APP: one at a time.

### P4, P6 and P8a as built (app)

- **Layers rail multi-select** (superseded: the rail's standing Select toggle, Range switch and Duplicate button are gone;
  select mode is now entered from a layer's menu ("Select", also the "Select layer" accessibility action): taps toggle
  layers (`railTap`), a Done button (`rail.layer.selectDone`) clears the selection and leaves the mode. The top bar's Copy duplicates the selected layers, or the active one; the view-model's `ToggleLayerSelect`,
  `SelectLayerRange` and `ClearLayerSelection` remain). As first built: a Select button under the Add button turned select
  mode on; it carries the count badge (`N selected` for TalkBack) while more than one layer is selected, and a second
  press leaves the mode and calls `ClearLayerSelection`. In select mode a tap on a tile toggles it
  (`ToggleLayerSelect`), a group included (it does not expand), and the Range switch, when on, makes the next tap select
  every layer from the first selected to the tapped one (`SelectLayerRange`), then switches off. Selected tiles take the
  `Gx.Mark.Selection` ring in ink (the rail's existing secondary light); the active tile keeps its own ring. Long-press
  and drag keep their meaning (menu, reorder). A Duplicate button appears in select mode and calls
  `onDuplicateSelected` with the owner's semantics (one layer: a copy; several: a group of copies directly below the
  bottom-most source). No canvas multi-select. The entry is a rail button, not a `LayerMenu` item (the sheet's checkboxes
  at R11 will share `railSelectTap`).
- **The three selection verbs.** Resolved: `EditorViewModel` now has public `onToggleLayerSelect`, `onSelectLayerRange`
  and `onClearLayerSelection` members that dispatch the matching intents, so the app calls them directly. The interim
  `LayerSelectionActions.kt` extensions (over the module's intent seam) are deleted.
- **Corner triangle** (`RotationGizmo.kt`, `GizmoPlan.kt`, `GizmoOverlay.kt`). Shown while `rotationGizmoVisible` (Move or
  Transform with an editable selection). Under Move a drag along a side calls `onMoveGizmoSlide(axis, travelPx)`, the
  finger's travel along the side in pixels (`gizmoSlideTravelPx`, the inverse of `RotationTriangle.angle`); under
  Transform it calls `onRotationGizmoTurn(axis, degrees)`; `onRotationGizmoEnd` closes either. The view never turns.
  The side in use is drawn at twice its width and the other two at 40 percent; a side whose axis is edge-on
  (`moveAxisReadings`) is drawn at 25 percent, takes no input (the touch reaches the canvas), is a disabled
  accessibility node whose state says "Turn the view to move along Z", and the readout says the same. While a Move side
  is dragged the projected axis line (`poseHud.axisLine`) is drawn on the canvas through the canvas camera in that axis's
  colour and pattern (`Gx.Axis`). Chips above the triangle: "World axes" (`onSetMoveFrameWorld`) and, under Transform with
  several layers selected, "Each in place" (`onSetScaleEachInPlace`).
- **Move and Transform tool buttons.** `Tool.MOVE` and `Tool.TRANSFORM` are entries of `TOOL_CATALOG` and of the
  Transform group in the menu carousel (`PickTool`, so the same tap arms and disarms them); the Transform group's rail
  host lights while either is armed.
- **Readouts are ScrubFields** (`GizmoReadoutFields` in `GizmoOverlay.kt`, over the shared `core/design` `ScrubField`,
  which wraps Convey's `ConveyScrubField`; see `spec/text-entry-audit.md`, "ScrubField as built"). Above the triangle:
  X, Y, Z fields in scene pixels under Move (an edge-on axis has no field; its notice is the text line above) and X, Y,
  Z in degrees plus a Scale field in percent under Transform. Drag a number to change it; tap it to type one (the
  sanctioned text entry, secondary). Each field calls an existing view-model setter, one undo entry per change:
  `onMoveReadoutSet`, `onTransformReadoutSet`, `onScaleReadoutSet` (uniform), through `GizmoPanelActions`. The values
  follow the selection live, including while a triangle side is dragged. The live drag's running total (`X +24 px`,
  `X 37°`, `Scale 120%`) and the edge-on notice stay as one text line, because the running total is a distance from
  where the drag began, not the absolute value the setters take. Ranges: Move +-100000 px, Turn +-180 degrees (the body
  angle), Scale 1 to 1000 percent. Captions beside the fields (`X px`, `X°`, `Scale %`) and the accessibility names
  (`Move X, scene pixels`, `Rotate X, degrees`, `Scale, percent`) are string resources. Not done: Move's per-axis edge-on
  disabled field (the field is left out instead), per-axis scale (only uniform is wired), nudge buttons.
- **Not in this change:** the handles overlay and canvas pinch (P8), snap to plane (P9), the smart canvas move (P11).

## 6. Decisions

Decided by the owner and folded in above: plane naming ("Plane N"), planes are not objects (the layer is the only unit),
drawing on a plane always creates a new layer, multi-select in the layers rail only, per-axis scale for one layer and
uniform about the shared pivot for several, a copy moved onto another plane changes pose only and keeps its size,
duplicate then move is two undo entries, both camera-facing and grid modes stay, the duplicate group goes immediately
below the bottom-most source layer, an optional smart canvas move is a late stage, Move defaults to the layer's own axes
(a mixed selection inherits the first selected layer's axes; the world-axes chip is optional), and under Transform the
triangle's three sides rotate about X, Y, Z with scale by canvas pinch and corner handles.

Nothing is open.

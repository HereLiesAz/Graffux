# Drawing guides

Status: implemented, not yet device-verified (written without an Android SDK; the pure parts are JVM-tested).
Source: the Feather 3D reel gap list, item 3b (`/mnt/project-files/feather3d/gap-list.md`).

Guides are lines and curves in the editor's world space that pull a stroke onto them: a vertical axis, an ellipse, a
ruler, one- and two-point perspective, isometric. They are for drawing, not for aligning layers (that is `SnapEngine`).

## Model (`core/common`, `common/guides`)

`DrawingGuide` is one flat, serialisable class: `id`, `kind` (a string key), `visible`, and fields whose meaning is per
kind (table in its KDoc). `kind` is stored as the key, not an enum, so a guide of a kind a later build adds still
round-trips and is simply inert. At most `DrawingGuide.MAX_GUIDES` (24); `GuideOps` holds the list rules (add, update,
remove, toggle, `sanitized` on read, `toScreen` through the camera).

Stored in `GraffitiProject.guides`, project format 19 (a version 18 file has none). Held in
`EditorUiState.drawingGuides`; `guideSnap` (default on), `guidePanelOpen` and `selectedGuideId` are session state.

## Behaviour (`GuideSnapper`, one per stroke, in screen pixels)

- **Curve guides** (axis line, ellipse, ruler). A stroke that *starts* within the capture radius (24 dp) of one is
  captured by the nearest and is drawn on it: each point is the nearest point on the guide (a ruler clamps at its
  ends). If the raw point strays more than 3 capture radii the stroke is released for the rest of the stroke.
- **Direction guides** (1-point, 2-point, isometric). With nothing captured, the stroke holds at its start until the pen
  has moved the capture radius, then locks to whichever of the guide's directions is closest in angle to where the pen
  went, and runs along that line from the start. Perspective: the ray to each vanishing point and the vertical (and,
  for one point, the horizontal). Isometric: the vertical and the two 30-degree axes. The first such guide in list
  order is used.
- A curve capture beats a direction lock. Hidden guides do nothing. Unknown kinds do nothing.
- Only the position of a sample is replaced; speed and distance stay the pen's own.
- Off while `guideSnap` is off, with no visible guide, or while the 3D camera is orbited (guides are flat, drawn in the
  view as it is when not orbited, and not shown then either).

## Editor

`GuideStroke` (`feature/editor`) wraps the stroke feed in `EditorScreen`: the raw screen sample goes through it before
the plane mapping. `GuidesLayer` (`GuidesUi.kt`) draws the guides and, while the panel is open, the selected guide's
handles (handle 0 moves the guide; others reshape it, `GuideEdit`) and the panel: add a kind (at the view centre,
sized to the view), the snap switch, a list with select / hide / delete. Guide edits are not on the undo stack.

The Guides control is `RailControls.GUIDES` (`tool.guides`), first on the 3D tools rail (spec/rail-designer.md) and a
row of the menu's Tools page when no rail holds it. It uses the existing grid-overlay icon.

## Symmetry

`SymmetrySettings` (`common/guides/Symmetry.kt`; `EditorUiState.symmetry`, session state, not saved): mode off, vertical,
horizontal, quadrant (both mirrors, four strokes) or radial (`radialCount` 2..12 equal turns), plus a centre in world
space. The Symmetry control (`RailControls.SYMMETRY`, `tool.symmetry`, on the 3D rail between Guides and View) steps the
mode each tap; turning it on from off puts the centre at the view centre. `SymmetryMath` maps one screen point to its
copies; the world's vertical axis lies at `90 + viewRotation` on screen.

`SymmetryReplay` records the stroke's screen samples (after the guides pulled them). The original paints live; when it
ends, each copy is fed through the same stroke feed after it, a stroke of its own with its own undo step. Not applied while
the 3D camera is orbited. Pressure and speed are the pen's; the tilt angle is not mirrored. The axes are drawn dashed
by `GuidesLayer`. The centre has no handle yet (it is set when symmetry is turned on).

## Library

`GuideLibrary` (`common/guides/GuideLibrary.kt`): up to 20 named sets of guides, kept across projects in the app's
settings (`SettingsRepository.guideLibrary`, key `guide_library_v1`, one JSON text; `updateGuideLibrary` is one
read-modify-write). The Guides panel's "Saved sets" section saves the project's guides as "Set N", adds a set back (fresh
ids, visible, as many as fit under the 24-guide cap) or deletes it. A full library keeps what it has (no set is dropped to
make room); damaged text reads as empty; unknown guide kinds round-trip. Not in a project file, so no format bump.

## Not yet

## Joystick

With a guide selected the Guides panel shows a pad and, for a guide that has an orientation, two turn buttons.
Holding the thumb off the pad centre creeps the guide in that screen direction (`GuideJoystick.velocity`: 12% dead
zone, speed squared in the deflection, 240 px/s at the rim, mapped to world units through the view). The turn buttons
rotate at 45 degrees per second while held (`GuideEdit.rotate`: axis lines and ellipses about their anchor, rulers and
two-point perspective about their midpoint; one-point perspective and isometric have no orientation, so no buttons).
The project saves when the thumb or button lifts.

The remaining pieces of the series are in `tasks/todo.md`.

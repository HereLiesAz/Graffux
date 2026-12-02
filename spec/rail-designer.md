# Rail designer

The user decides what goes on which rails, where they sit and how many. Reach it from the logo menu's View page
("Rail designer...") or from Settings.

## Model (`RailLayout`, `core:common`)

- A layout has 0..4 rails (`RailLayout.MAX_RAILS`). A rail has a unique id, an edge (`HAND`, `LEFT`, `RIGHT`, `TOP`,
  `BOTTOM`), a place along it (`START`, `CENTER`, `END`) and an ordered list of control ids.
- `HAND` is the edge the tool rail has always had (away from the drawing hand); `LEFT`/`RIGHT` are the screen's own, and
  are resolved against the layout direction.
- Controls: brush size, Fill, Text, Vector, Selection, Transform, Retouch, Axis, Grid, View. A control sits on at most
  one rail. Every control no rail holds is in the Adjust drop-down (`unassigned`, derived, never stored), so removing a
  rail or emptying the layout never loses a control or the brush size.
- Axis, Grid and Fit/View keep their conditions wherever they are placed: Axis only on a 3D layer, Grid only on a flat
  one, View in a project with a 3D group or once the view has moved. A rail with nothing to show draws nothing.
- Default: one rail (`tools`) on the `HAND` edge at the start holding the brush size; everything else in the drop-down.
  This is exactly the chrome before the designer existed, so nothing changes until the user edits.

## Encoding

`graffux.rails.v1`, then one tab-separated line per rail: id, edge key, place key, comma-separated control ids, stored in
the settings DataStore under `rail_layout_v1`. Nothing stored, an unknown version, a bad line, an unknown edge or place,
a bad or repeated id or more than 4 rails reads as the default; an unknown control id is dropped (its tool is in the
drop-down). An empty layout (header only) is valid. Reset removes the key.

## Rendering

`ConfiguredRails` places each rail by slot (start, end, top, bottom) and place; rails sharing a place stack in layout
order. Vertical rails step in past the layers rail or a docked panel on the same edge, and keep above the rotation
gizmo on its side; top and bottom rails keep clear of the side rails. Every rail is a registered chrome obstacle, so
menus, sheets and panels avoid it without knowing it exists. `SideRailAnchors.anchorOf(id)` resolves a control's menu
anchor, falling back to the Adjust button.

## Designer UI

Preview of the screen, rail count, per-rail cards (edge chips, position chips, controls with earlier / later / take-off
buttons), a location chip row per control (Adjust or Rail n), Add rail (disabled at the cap) and Reset. Every target is
at least 48dp with a spoken label; nothing needs a drag. Edits apply live: the real rails redraw behind it.

## Limits

Many rails or controls on one edge may overlap or run past the screen; the designer does not prevent it. The gizmo is
cleared by a vertical lift only. Reset has no confirmation.

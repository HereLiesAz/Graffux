# Rail designer

The user decides what goes on which rails, where they sit and how many. Reach it from the logo menu's View page
("Rail designer...") or from Settings.

## Model (`RailLayout`, `core:common`)

- A layout has 0..4 rails (`RailLayout.MAX_RAILS`). A rail has a unique id, an edge (`HAND`, `LEFT`, `RIGHT`, `TOP`,
  `BOTTOM`), a place along it (`START`, `CENTER`, `END`) and an ordered list of control ids.
- `HAND` is the edge the tool rail has always had (away from the drawing hand); `LEFT`/`RIGHT` are the screen's own, and
  are resolved against the layout direction.
- Controls: brush size, Fill, Text, Vector, Selection, Transform, Retouch, Axis, Grid, View. A control sits on at most
  one rail. Every control no rail holds is in the menu (`unassigned`, derived, never stored), so removing a
  rail or emptying the layout never loses a control or the brush size.
- Axis and Grid always apply (the top bar holds Copy now, not either of them); Fit/View keeps its condition wherever it
  is placed: in a project with a 3D group, or once the view has moved. A rail with nothing to show draws nothing.
- Default: two rails on the `HAND` edge at the start. `tools` holds the brush size; `tools3d` (the 3D tools rail, below)
  is stacked under it. Everything else is in the drop-down. A layout the user has stored is never rewritten to match: it
  keeps exactly the rails it was saved with, so only a fresh install, Reset, or "Add rail" gets the 3D rail.

## The 3D tools rail

`RailLayout.TOOLS_3D_ID` (`tools3d`): same edge and place as `tools`, so by the stacking rule below it sits directly
under the brush-size chip, in both hands. Its controls are `RailLayout.TOOLS_3D_CONTROLS` (the axis slot, which heads it, then the grid, Guides,
Symmetry, Loft, Render, Depth of field, Focal length and Fit / View). Render and Depth of field
toggle the scene render pass and depth of field (spec/3d-render-pass.md, spec/3d-depth-of-field.md); they are drawn only
in a project with a 3D group, and are no-ops on a flat document. Loft opens the guided
surface (`tool.loft`, `SurfaceGuideBar`) and cancels it when tapped again. Each keeps its own
condition (Fit / View in a 3D group or once the view moves); the axis slot, the grid and Guides apply on any
layer, so the rail is always there. The axis slot reads "3D" on a flat layer and makes it 3D. A rail whose controls all do not apply draws nothing
and registers no chrome obstacle. It is
an ordinary rail: the designer can move, reorder, empty or remove it, and its controls fall back to the menu.

## Encoding

`graffux.rails.v1`, then one tab-separated line per rail: id, edge key, place key, comma-separated control ids, stored in
the settings DataStore under `rail_layout_v1`. Nothing stored, an unknown version, a bad line, an unknown edge or place,
a bad or repeated id or more than 4 rails reads as the default; an unknown control id is dropped (its tool is in the
drop-down). An empty layout (header only) is valid. Reset removes the key.

## Rendering

`ConfiguredRails` places each rail by slot (start, end, top, bottom) and place; rails sharing a place stack in layout
order. Vertical rails step in past the layers rail or a docked panel on the same edge, and keep above the rotation
gizmo on its side; top and bottom rails keep clear of the side rails, including the layers rail that stands one rail further in beside the tool rail while a panel is docked. Each place along an edge (start, middle, end) gets an equal share of the edge, so places never overlap; rails sharing a place split their share and a rail taller (or wider) than its share scrolls inside it, so a control is never covered, only scrolled to. Every rail is a registered chrome obstacle, so
menus, sheets and panels avoid it without knowing it exists. `SideRailAnchors.anchorOf(id)` resolves a control's menu
anchor, falling back to the menu button.

## Surface

Every rail, the top bar and the menu card share one surface (`railPillSurface`, `RailPrimitives.kt`): opaque `Black`, a
hairline `Graphite700` border, and square corners (`Gx.Corner.Panel`). The name `RailPill` is kept for the composable, not
the shape. Nothing about a rail is translucent: the canvas is the lighting, not a grey laid over it. Button faces are
`Gx.Corner.Control` (2dp). The 48dp touch target (`RailTouchSize`, now `Gx.Hit.Min`), the 34dp face and the 52dp rail width
are unchanged, and every test that measures a rail still measures against them. In the high-contrast theme the border is
white and `LocalStrokes.hair` thick.

## Designer UI

Preview of the screen, per-rail cards (edge chips, position chips, controls with earlier / later buttons), a location chip row
per control (Menu or Rail n), Add rail (disabled at the cap, with a line that says so), One-hand layout and Reset. Every target
is at least 48dp with a spoken label; nothing needs a drag. Every edit is shown at once and then stored, in order; if the store refuses it, the layout goes back to the stored one and a line says the change could not be saved. Until the store has answered, every control is disabled and a line says so (an edit on the default shown while loading would overwrite the saved layout). A failed first read is tried three times, half a second and then a second apart; if none answers, the line changes to say the layout could not be read and that closing and reopening the app tries again, and the controls stay off. When several edits are queued, a failed write only takes the screen back (and raises the line) if no newer edit exists, since a newer edit is built on it and may still be stored. The schematic preview redraws; the designer is a full-screen page, so the real rails (already updated) are seen when it is closed. It is not a live preview over the real screen.

Reduced from the first design without removing a capability: a control had three buttons on its rail row (earlier, later and a
take-off cross) and a chip row in the Controls list, and the take-off cross did exactly what the Controls list's "Menu" chip
does. The cross is gone, so each control has one way to leave a rail (the Menu choice) and the rail row keeps only ordering. The
"n of 4 rails" line is gone too: the preview's spoken summary carries the count and the Add rail line says when the cap is
reached. Edge, position and location are `GraffuxChoiceChip`s, so the chosen one carries a check mark and a heavier border as well
as its fill. Every width, gap and type size comes from `Gx` (spacing, `Gx.Hit.Min`, `Gx.Corner`); the preview's 150 x 260dp
screen and its bars are drawing geometry, not chrome, and stay as numbers.

## One-hand layout

A preset, not a mode: `RailPresets.oneHand()` is an ordinary `RailLayout`, applied by the designer's "One-hand
layout" button through the same `onChange` and storage as any edit (so it is shown at once, stored in order, edited and
Reset like a layout the user built). It replaces the layout with one vertical rail, `tools`, on the edge of the
holding hand (the `HAND` edge, so it follows the hand setting and stands where the usual tool rail has always stood) at its
bottom end (`END`), where the thumb rests, holding six controls in order: brush size, Fill, Text, Vector, Selection,
Transform. Everything else is in the menu, as for any layout. A bottom row was tried first and rejected: a lone top or
bottom rail is only as wide as the side rails leave (259dp at 411dp wide) and takes the whole row whatever its place, so
six controls scroll and it cannot sit at a thumb's end. Because the edge is `HAND`, switching hands moves the rail with it. The preset replaces the whole layout, so the
designer keeps the layout it replaced and shows "Restore previous layout" (until the designer closes); Reset restores the
usual default, not the previous layout.

Not in the preset, because the model cannot say it: larger touch targets (a layout has no size; the rail keeps the
standard 48dp targets), and undo, redo and the eraser as rail controls (they are not `RailControls`; undo and redo live
on the history pill). `RailPresetUiTest` applies it through the real designer and checks the real rail.

## Limits

The middle place gets a third (or half) of the edge, not the screen's true middle. A crowded rail scrolls, so a control can
be off-screen until scrolled to; it is still on its rail and never lost. The gizmo is cleared by a vertical lift only. Reset
has no confirmation.

Top and bottom rows need room between the side rails, a docked panel and the layers rail (which stands beside the tool rail
while a panel is docked). When that room is under `RailRowMinRoom` (two rail widths, 104dp), `visibleRailLayout` leaves
those rails out for as long as it lasts and their controls are in the menu instead; the stored layout is not
changed and the rows come back when the panel is undocked or the screen is wider. With the 320dp panel docked, a
phone never has that room, and a 600dp tablet gets 128dp (drawn) while the layers rail is hidden but only 64dp (left
out) while it is shown, because it then stands beside the tool rail and takes another 64dp; an 800dp tablet has room
either way. The designer does not say which rows are hidden right now.

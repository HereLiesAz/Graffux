# Chrome layout

Status: the safe area, the top bar and the rails are implemented (`TopBar.kt`, `RailPrimitives.kt`);
placement below is implemented in `:core:design` and is the contract for every menu and tool surface that opens over
the chrome.

## Drop-down placement

A drop-down never covers a rail, the top bar, a docked panel or a floating toolbox. It does this without knowing which
exist, where they are, which hand the user draws with or how many there are: everything the chrome
occupies is an obstacle rectangle, and the menu goes where none is. Tool surfaces (`ToolSurface`) follow the same
rule; see "Tool surfaces".

### The obstacle registry

`ChromeObstacles` (`core/design`, `ChromeObstacles.kt`) is a live set of rectangles in **screen** pixels
(`LayoutCoordinates.screenBounds()`, from `positionOnScreen()`), so a popup, which is its own window, and the main
window agree on where things are. `MainActivity` creates one and provides it as `LocalChromeObstacles` at its root, so
the editor's surfaces, which are composed outside the chrome's frame, see the same chrome. `ChromeSafeArea` records its
own bounds as `safeArea` (and creates a registry only if the root provided none); with none provided (a standalone
preview) there is nothing to avoid.

- An element reports itself with `Modifier.chromeObstacle()`. It records the element's
  screen bounds (`screenBounds()`) after every layout and withdraws it when the element leaves composition, so
  rotation, insets, handedness, a docked panel and the number of rails are all reflected live.
- Registered today: every `RailPill` (an opaque pill, fully round at both ends; tool rails, the layers rail, the history pill, floating
  toolboxes), the top bar's pill, and the docked `PropertiesPanel`. A new rail built from `RailPill`
  (the rail designer's) registers itself; anything else that must be avoided adds the modifier.
- Apply it to the drawn surface, not to a padded or larger parent.

### The placement function

`placeDropDown(anchor, menuSize, container, obstacles, gap, preferredSide, minSize)`
(`core/design`, `DropDownPlacement.kt`) is pure Kotlin with no Compose types, so it is unit-tested on the JVM
(`DropDownPlacementTest`, `ValuePopoverFuzzTest`). Units and space are whatever the caller uses (the editor: screen pixels).

- Inside `container` (the safe area), never overlapping an obstacle (each inflated by `gap`) or the anchor. An anchor
  outside the container (a press in the status bar) does not let a candidate spill out of it.
- Tries all four sides of the anchor, `preferredSide` first. On a side it may slide anywhere free; it
  lines up with the anchor's edge (end edge for an anchor in the container's right half, start edge
  otherwise, same vertically) when that spot is free, else moves the least distance.
- Ranking: fits at natural size; else fits reduced to no smaller than `minSize` (the menu scrolls
  inside its rectangle, `MenuPanel` already does); else the largest room. Within a tier: preferred
  side, opposite side, others; then larger area; then smaller move.
- No free room at all: clamped inside the container on the preferred side, `clear = false`.
- Deterministic: obstacle order does not matter.
- "Beside" an anchor (`besideSide`): toward the middle of the container from whichever half it is in.

### The host

`AnchoredDropDown` (`core/design`, `ChromeObstacles.kt`) and `AnchoredMenuPanel` (`:app`) measure the content's natural size
(intrinsics; content that cannot answer an intrinsic question is taken to want all the room), call `placeDropDown` with the live registry, then constrain the content to the answer.
They fill the parent but draw and hit-test only the menu. The container handed to `placeDropDown` is the registry's `safeArea` intersected with the layer the host fills, never the whole layer: a popup spans the whole window, status bar and cutout included. Dismissal is unchanged: the canvas touch
that closes menus, and the rows that close themselves.

### Consumers

| Menu | Anchor | Preferred side |
| --- | --- | --- |
| Logo menu (`LogoMenu`) | the logo button | below |
| Brush menu | the brush-size chip, wherever its rail is (`anchorOf(BRUSH_SIZE)`) | beside |
| Wire-mesh menu | the grid control (`anchorOf(GRID)`) | beside |
| Surface drawings menu | the axis control (`anchorOf(AXIS)`) | beside |
| Layer menu | the layers rail | beside |
| The menu (`SheetDropDown`) | the top bar's menu button (`menuButtonAnchor`), right of the colour dot | below |
| View pad (`ViewControlButtons`, in a popup) | the View button | beside |
| Floating toolbox menu (`FloatingToolbox`) | the toolbox's own pill, wherever it is dragged | beside |
| Value popover (`AnchoredValuePopover`: `SurfaceKind.VALUE`, a tablet's `PICKER`) | the last press (`LocalSurfaceAnchor`, screen pixels), the control that opened it | below |

By default the left (tool) rail keeps only the brush-size chip (the user can rearrange rails; see
[rail-designer.md](rail-designer.md)). Every control no rail holds is a row of the one menu (`menuControlEntries`,
`MenuControls`): Fill, Text and the brush size on the Tools page, the axis, grid, Fit and the View pad on the View
page; the Vector, Selection, Transform and Retouch groups are pages (sets) of the menu itself. There is one
drop-down, the hamburger's sheet; the old Adjust drop-down and its sliders button are gone, and the hamburger sits right
next to the colour dot. `SideRailAnchors.tools` is the bounds of the rail holding the brush size; no menu reads it any
more (menus use `anchorOf(id)`), it is kept for the tests that check where that rail stands.
`MenuControlsUiTest` composes the production menu (`UnifiedMenuStack`: the real `SheetDropDown`, `BottomCarousel` and
`MenuControls`) with a recording view-model: each row does what its rail button did, and the conditional ones (axis only
on a 3D layer, grid only on a flat one, Fit only once the view moved, the View pad in a 3D-group project) are only there
when they apply.

**Where the old Adjust drop-down's things went** (every control is in exactly one place):

| Old Adjust location | Now |
| --- | --- |
| Fill, Text rows | Tools set, rows `tool.fill` / `tool.text`, only if no designer rail holds them |
| Brush size chip (when unassigned) | Tools set, row `ctl.brush.size` (tap Tool Options, long-press the brush menu, drag size and hardness, TalkBack slider kept) |
| Vector / Selection / Transform / Retouch group buttons | the "Vector", "Selection", "Transform" and "Retouch" sets (`fx.tools`, Filters, LUTs, Options) |
| Axis | View set, `ctl.view.axis`, only on a 3D layer |
| Grid | View set, `ctl.view.grid`, only on a flat layer (tap toggles, long-press the mesh menu in a 3D-group project, depth drag) |
| Fit | View set, `ctl.view.fit`, only once the view moved |
| View pad | View set row that opens `ViewPadPopup` (3D-group projects) |
| Photo tabs (Light, Colour, HSL, Curves, Detail, Effects, Crop, Heal, Red-eye, Local) | photo sets in the left column (`carousel.set.<key>`); their controls in the right pane (`photo.pane`) |
| A plain layer's own opacity, brightness, contrast, saturation | the "Layer" photo set (`PhotoTab.LAYER`), sliders `photo.slider.layer.*`, backed by the four reducer intents through `LayerKnobActions` |
| The layer menu's Adjust row | unchanged: it opens the legacy docked `AdjustmentsPanel` (`EditorPanel.ADJUST`) |
| The sliders (Adjust) button | removed; the hamburger takes its slot |

**An outside press closes the menu at once.** The menu's card is an open surface ([Open surfaces](#open-surfaces)):
`SheetDropDown` applies `Modifier.openSurface(surfaceKind, close, trigger = menu button)`, so the root observer
(`trackSurfaceAnchor`) closes it on the first pointer-down anywhere outside the card and the menu button (canvas,
rails, top bar, another menu's button), with no delay and no second tap, and the press still reaches its target (it is
observed, never consumed). The one exception is the brush sheet while a brush is in hand: `menuSurfaceKind` makes the
card `StaysOverCanvas` then: a press on the canvas leaves it up (it only hides while a finger draws), but a press on a rail,
the top bar, the layers rail or another menu's button closes it. `SheetDropDownUiTest` presses the canvas, a rail, the top
bar and another menu's button. Opening any other menu shuts it on every page (`afterOtherMenuOpened`). Back and a tool
pick still close it.

The side rails' anchors reach the menus through `SideRailAnchors` (`toolRailAnchor`, `layersRailAnchor`, and
`menuButtonAnchor` for the top bar's menu button), the one wiring `MainActivity` and `MenuAvoidsRailsUiTest` both
use; `SideRailAnchorsWiringTest` fails if the app stops using it. `MainActivity` itself is not composed in tests (it
needs Hilt and the engine), so `SheetDropDownWiringTest` and `MenuWiringTest` check its source. The rail designer's rails
use the same two calls: every rail is a `RailPill`/`RailPillRow`, so it reports itself with `chromeObstacles`, and every
menu is placed by `placeDropDown`/`AnchoredDropDown` clear of it. A control's menu opens from the control itself
(`SideRailAnchors.anchorOf(id)`, reported by `railControlAnchor`) and falls back to the menu button while the control
lives in the menu. `RailHostUiTest` composes the production rail host with the real registry and top bar (2D, 3D, Fit,
View pad, Retouch, close-on-pick, both hands); `RailDesignerUiTest` composes the real designer beside it on one shared
layout; `RailDesignerWiringTest` checks MainActivity's wiring.

Top bar at phone widths: the menu button replaces the Adjust button, right next to the colour dot, and the start-of-bar slot the old
floating button needed is free. Measured (`TopBarUiTest`, same at 1x and 1.3x font): the bar spans 12 to 308dp at 320dp, 12 to 348dp at 360dp and 12 to 399dp at 411dp; the brush chip's right edge meets the logo slot's left edge exactly at 360dp (295dp) and 411dp (346dp), and at 320dp it overruns it by 2dp (257 against 255), the pre-existing overflow the in-flight top-bar compaction (#916) addresses. `TopBarUiTest` measures it.

Rows that do not fit. A top or bottom rail needs room between the side rails, a docked panel and the layers rail. When
that room is under `RailRowMinRoom` (104dp), `visibleRailLayout` (`fittingRows`) leaves top and bottom rails out, and the
rails and the menu are both given that one result, so a control whose row is left out is in the menu
(and its menus anchor to the menu button) rather than drawn squeezed or lost. The stored layout is unchanged and the
rows return when the room does. See [rail-designer.md](rail-designer.md) for the widths.

Default menu anchor. On the default layout only the brush size is on a rail, so the brush menu hangs from its chip and
every other control's menu (wire mesh, surface drawings, and any other) hangs from the Adjust button;
`SideRailAnchors.anchorOf(id)` returns the control's own bounds while it is on a visible rail and the Adjust button
otherwise, including when the designer moves it to or from a rail.

Rail designer page. `RailDesigner` is a full-screen page (not placed), so it registers no obstacle. It disables every
control with a line until the settings store has answered, says so when the store could not be read after its retries,
and says so when a change could not be saved and was taken back.

The quick menu (`QuickMenu`) is not placed by these rules on purpose: it opens centred on the point where four fingers
landed, a position the user chose with their hand, and dismisses on the next touch; moving it would defeat the gesture.

`placeDropDown` never throws on fractional pixel geometry: every clamp goes through `clampSafe`.

`MenuAvoidsRailsUiTest` composes the real rails, top bar and docked panel, with a real status-bar inset, and checks
each menu above (the toolbox at several drag positions, the View pad in its popup, the value popover opened by real
presses beside each rail, in the bar, at the bottom and beside a toolbox) in portrait, landscape, with a
docked panel, mirrored and at 352/384/408/440/480dpi: clear of every rail and inside the safe area, rows reachable.

## Tool surfaces

`ToolSurface` (`AdaptiveSurfaces.kt`) opens in the container its kind calls for, and every container keeps clear of the
registered chrome:

- A popover (`AnchoredValuePopover`) is a drop-down: anchored to the last press, placed by `placeDropDown` as if it were
  its minimum width (240dp), then widened (`widenWithin`) into the room the chrome leaves beside that spot, up to its
  natural width, so a card between two rails narrows beside the control instead of moving below the rails. It stays
  16dp inside the safe area on every side.
- The editor's sheet (brushes, photo tabs, design tabs) is a drop-down from the left: `SheetDropDown` hangs from
  `SheetMenuButton`, the mirror of the logo at the start of the top bar, through the same `AnchoredDropDown` and
  `placeDropDown` the logo menu uses. It is placed from the registry alone, so it clears every rail, the top bar, a docked
  panel, a toolbox and any rail a layout adds, and scrolls inside the room the chrome leaves. A canvas touch (outside
  the card) or back closes it.
- A centred card and a docked panel take the widest stretch of the safe area that the chrome leaves
  free across the vertical band they occupy (`ChromeRunLayer`, `clearRun`). The band is the content's natural height
  (a card centred) or from below the top bar to the bottom edge (a side panel), so a rail
  that does not reach the card does not narrow it, and a floating toolbox in the way moves it to the wider side. A
  content that came out taller than its band scrolls inside it. A side panel docks at the end of the free stretch
  nearer a screen edge (the layout's end edge when equally near). Nothing is told which side a rail is on.
- Nothing extends above the bottom of the top bar (`LocalTopChromeBottom` plus `BelowTopChromeGap`).
- A full-screen page is the whole screen by definition and is not placed.

`ChromeSurfacesUiTest`, `ValuePopoverPlacementUiTest` and `ClearRunTest` cover these in `:core:design`.

## Open surfaces

Owner rule: "no matter what, if I click away from something that is open, it should be closed immediately."

`OpenSurfaceHost` (`core/design`, `OpenSurfaceHost.kt`) is the one registry of what is open over the editor. It
absorbs the old `SurfaceBackStack` (still available as a typealias, with `LocalSurfaceBackStack` for
`LocalOpenSurfaceHost`): Back calls `closeTop()`, which runs the most recently opened surface's own `dismiss`, as
before. A surface whose own window or handler already answers Back (a dialog, the project gate, the quick menu)
registers with `backCloses = false`, so Back is unchanged for it, and it does not hold the surface Back layer up
(`OpenSurfaceHost.backOpen`), so Back reaches the layer below.

- A surface is an `OpenSurface(id, kind, bounds, dismiss, backCloses, parent, own, trigger)`. `Modifier.openSurface(kind,
  dismiss, trigger, id, backCloses, parent)` registers it while composed and reports its screen bounds the way
  `chromeObstacle()` does (`positionOnScreen`). `trigger` is the live rectangle of the control that opened it, so
  pressing the trigger does not close and re-open it. `dismiss` is the close button's own lambda.
- Kinds: `Modal` (never closed by a press; blocks closing everything below it), `LightDismiss` (closes on an outside
  press), `Persistent` (never closed by a press, never blocks) and `StaysOverCanvas` (a light-dismiss surface that
  survives a press on the canvas only: the brush sheet while the brush is in hand; a press on a rail, the top bar, the
  layers rail, a panel or any registered control still closes it; the host supplies "canvas" as `host.canvasAt`, from
  the chrome obstacles).
- One root observer, `Modifier.openSurfaceObserver(host, restoreFocus)`, watches `PointerEventPass.Initial`, acts on the
  first DOWN only (a drag that starts inside never closes anything, and a second finger does not either), consumes
  nothing, and calls `host.onPress`. It closes the light-dismiss surfaces whose bounds do not contain the press,
  top-most first, synchronously, and the press goes on to whatever is under it: a stroke, drag or pan that starts
  outside closes the surface and still acts. `trackSurfaceAnchor` (already on the root node) installs it from
  `LocalOpenSurfaceHost`, so the host needs no extra wiring.
- The decision is the pure function `surfacesToClose(surfaces, press, modalActive, canvasPress)`, unit-tested
  (`OpenSurfaceDecisionTest`); `OpenSurfaceHostUiTest` and `ClickAwayUiTest` drive real touches through every family.

### Trigger bounds

A control that opens a surface reports its live screen bounds with `Modifier.surfaceTrigger()` and the surface reads
them with `rememberPressedTrigger()`: the control under the first press, taken from the host's control registry
(`registerControl`, `controlBounds`, `lastPressedControl`). A press on the trigger is inside the surface, so it
toggles exactly once (it neither closes then re-opens, nor opens twice). `rememberPressedTrigger(fallbackHalfSize)`
falls back to a padded 48dp square around the press only for an opener that is not registered as a control
(`ToolSurface`'s own); every first-party opener is registered.

## Back from the editor's modes

A mode that is not a surface (no popover, sheet or panel to register) still answers system Back, so Back never closes the
app from under it. They are `BackLayer`s in `MainActivity`'s one `BackHandler` list (`BackLayer.kt`: `ModeBackState`,
`modeBackLayersAbove`, `modeBackLayersBelow`), tested by `ModeBackLayersTest` and pinned to the source by `BackWiringTest`.

### Who answers Back

Compose gives Back to the handler registered last, so with several enabled handlers the winner used to be whichever
screen composed last: Settings, the Rail designer, the project dialog and an expanded hero card each registered a
`BackHandler` after MainActivity's list and so shadowed the running-operation and hidden-UI layers below. Now exactly one
`BackOwner` is on top (`BackOwners.top`, computed once in `MainActivity` and provided as `LocalBackOwner`), and every
handler is enabled only while its own owner is on top (`OwnedBackHandler`; the project dialog takes `backEnabled`).
Topmost first:

1. `MODE`: a running long operation, then hidden UI (the list's first two layers). Over everything below, whichever of
   the screens below is up.
2. `FRONT_DOOR`: the first-run front door (no project open). No handler is enabled, so Back leaves the app: there is
   nothing to go back to. (The door, like the project dialog, is a modal surface, which on its own holds the surface Back
   layer up and swallows Back; the owner turns the list off so Back is the Activity's.) The door takes pointer input
   only (a press never reaches the editor under it); it is not a focus trap. It names itself for accessibility
   (`paneTitle`, and its line is a heading), and it hosts its own message line: a failed create warns through the
   message host, which would otherwise sit under the opaque door, so the warning is drawn on the door.
   `PROJECT_GATE`: the project dialog while it is cancellable (File > New over an open project): Back cancels.
   `NEW_SHEET`: the New project sheet (the logo's New, `NewProjectSheet`): Back closes the sheet only, whatever is open
   behind it (Settings, the Rail designer, a menu). It is a `LightDismiss` open surface that does not answer Back itself
   (`backCloses = false`); `OwnedBackHandler(NEW_SHEET)` does.
3. `RAIL_DESIGNER`, then `SETTINGS` (a page opened from Settings parks it, so only one is up).
4. `HERO_CARD`: an expanded hero card collapses, leaving the sheet.
5. `EDITOR`: the list: the open surfaces that answer Back, menus, About and Gestures, the workspace toolboxes (an open
   toolbox panel is a press-away surface that does not answer Back itself, so its flag's layer folds it:
   `toolboxIdsOpen`), windows (latest opened first), the active panel, the sheet, then Animation Assist and a Warp
   session. The armed surface-draw prompt, the relief build chip and the View pad register their own handlers at this
   tier, so among them and the list the latest opened answers first.

`BackOrderUiTest` presses Back through the activity's dispatcher with the real Settings, Rail designer, hero card and
project dialog composed after the list, as MainActivity composes them, for each of these against a running operation and
hidden UI. `SurfaceBackUiTest` composes the real Transform and Extensions panels (registered by `dockedPanelSurface`, the
one definition `EditorUi` uses) and a floating toolbox under the list.

- Above all other chrome, topmost first: a running long operation (its scrim covers everything). Back on a cancellable one
  (an export, a merge, a duplicate) asks "Stop this?" and stops it on Stop (a duplicate stopped before it lands leaves the
  document as it was); on one that cannot stop (flatten) it says so.
  Then hidden UI (four-finger tap, full-screen art): Back brings the interface back.
- Under the menus, sheets and windows (they close first, one level at a time): Animation Assist closes; a Warp or Distort
  session asks Apply, Discard or keep editing (tap outside), since the deformation is already in the layer's pixels.
- Crop editing is the photo menu's Crop tab being open, so the sheet's own Back layer already ends it.
- Picking another tool during a Warp or Distort session applies the session, undoably, and says so (the handle overlay
  would otherwise cover the new tool's surface).
- Settings' Canvas size, Background and Rail designer pages open over the editor with Settings stepped aside
  (`SettingsNav`); closing one returns to Settings, scroll position kept, and a page opened from elsewhere (the View menu's
  Rail designer) returns to the editor.
- A brush or other raster tool on a locked or hidden layer says why (a transient notice with Unlock or Show layer) instead
  of doing nothing: `EditorViewModel.onPaintGateClosed`, `paintGateReason`.

These layers sit in the same list as the surface layer (`surfaceBackLayer`, up only while `OpenSurfaceHost.backOpen`).

### Parent and child surfaces

A press inside a child surface is a press in its parent: a `LightDismiss` surface closes only when the press is outside
its bounds and outside the bounds of every descendant. The link is, in order, an explicit `parent` id, the
`LocalOpenSurfaceParent` the child is composed under (`OpenSurfaceScope(id)`, which a root-layer pop-up inherits), or
inferred when the child's trigger lies inside an earlier surface's own bounds. The expanded hero card and the View pad
are children of the menu card; the photo overlays are children of the menu (below).

### Registered families

| Family | Kind | Trigger |
| --- | --- | --- |
| The menu sheet (`SheetDropDown`) | `LightDismiss`; `StaysOverCanvas` while the brush is in hand (`menuSurfaceKind`) | the menu button |
| Logo, View, poster, brush, mesh, surface-views and layer menus, the floating toolbox (`AnchoredMenuPanel`) | `LightDismiss` | the control that opened it |
| Value popover, bottom sheet and centred sheet (`ToolSurface`) | `LightDismiss` | the control, else the padded press |
| Docked panel, full-screen page | `Persistent` | none |
| Expanded hero card | `LightDismiss`, child of the menu | its tile |
| View pad (root layer, `InOverlay`; no platform `Popup`) | `LightDismiss`, child of the menu | the View button or row |
| Adjustments panel | `LightDismiss` | its opener |
| Transform and Extensions panels (`activePanel`) | `LightDismiss` | the rail item |
| Photo overlays: Crop frame, Heal, Red-eye, Local mask brush, HSL eyedropper (`PhotoOverlaySurface`) | `Persistent`, child of the menu | none |
| Confirm, gate, long operation, export preview, `QuickMenu` | `Modal` | none |

The scrim of a popover or sheet is a visual dim only: it takes no touch, so the outside press reaches what is under it.

The photo overlays are composed only while their photo tab is up and each claims every press on the photo, so a press
on one is a press in the menu that holds the tab: without the child registration the observer would shut the menu on the
first press, the overlay would leave the composition mid-gesture and the gesture would be cut after `start`.
(`PhotoOverlayClickAwayUiTest` drives a whole gesture through each overlay with the real observer.)

A tool pick or an engaged tool keeps its own semantics: a panel closes on an outside press, but the tool that was picked
stays in hand. Opening any other menu (logo, View, poster, brush, mesh, surface-views, layer) shuts the sheet on
every page, whether or not that menu was already open (`afterOtherMenuOpened`).

### Keyboard rule

A press outside every open surface takes focus off a focused text field and hides the soft keyboard; a press inside a
surface leaves the field alone. A text field does not report its bounds to an ancestor, so a press on the field itself
drops its focus too and the field's own tap takes it back on the same press. The root hands focus to `keysFocus`
(`restoreFocus`) so a hardware keyboard's shortcuts keep a target.

### Guard

`OpenSurfaceGuardTest` fails when a production file opens a platform `Dialog(`, `Popup(`, `AlertDialog(`,
`DropdownMenu(` or `ModalBottomSheet(` without registering it (`openSurface`, `RegisterModalSurface`,
`RegisterOpenSurface`, `InOverlay`) and without an entry in its allow-list saying why it is not an open surface (the
layers rail's decorative drag ghost). `MainActivity` keeps no list of closers: the registry is the only thing that closes
what is open on a press. Back goes through the `BackLayer` list: the surface layer (`surfaceBackLayer`) is up only while a
surface that answers Back, or a modal, is open (`OpenSurfaceHost.backOpen`), so a surface registered with
`backCloses = false` (a menu, the View pad, the Transform, Extensions and Adjust/Color panels) never claims Back and the layer
that owns it (its menu flag, `activePanel`, the sheet) closes it. `SurfaceBackUiTest` pins this.

Platform-window dialogs are not in the main window's pointer stream, so their `Modal` entry only protects the surfaces
below by registration, not by touch.

## Content below the top bar

Full-bleed content in modules that cannot see the app's chrome (the editor's HUD, 3D toolbar and nib dial) hangs
below the top bar by `Modifier.belowTopChrome()`. The app provides `LocalTopChromeBottom` once
(`rememberTopChromeBottom()`: the safe-area inset plus the bar's gap and height, the same inset the bar sits under);
an offset of its own (a bare number of dp, or the app's bar height copied into a module) is a bug: content hangs
below the bar through `belowTopChrome()` (or, for a surface that also avoids the rails, `ChromeRunLayer`, which reads
the same `LocalTopChromeBottom`). `BelowTopChromeConsumersTest` composes the three overlays under a provided bar bottom
and checks each sits below it; `ReferenceWindowTest` does the same for the pinned reference thumbnail.

## Touch targets and font scale

The floor is `Gx.Hit.Min` (48dp); `Gx.Hit.forScale(fontScale, bigControls)` answers `Gx.Hit.Large` (64dp) from a font
scale of `Gx.Hit.LARGE_FONT_SCALE` (1.5) or whenever big controls are on. What is guaranteed, at every font scale:

| Primitive | Guarantee |
|---|---|
| `RailButton`, the brush chip, a layer tile and the trash | the touch target is `railTouchFor(fontScale)`: at least 48dp square, 64dp from 1.5x. The drawn face stays `RailButtonSize` (34dp) |
| `RailPill` / `RailPillRow` | one rail wider (or, for a row, taller) by `railGrowthFor(fontScale)`, so the larger target fits inside the pill |
| `EditorTopBar`, `SheetMenuButton`, the logo's target | the bar is taller by the same growth; the buttons take the target |
| `MenuPanel` rows (action, page, check, toggle) | `heightIn(min = menuRowHeight())`: 48dp, 64dp from 1.5x; the row grows past it with its text |

The editor provides the growth once (`LocalRailGrowth`, from `rememberRailGrowth()`) and the room around the rails follows
it: `RailSurroundings.railGrowth` widens `railInnerInset`, `railRowClearance` and the rail host's edge padding, and
`MainActivity` adds it to the layers rail's top and bottom insets, the toolboxes' start, the docked panel's logo
clearance and `LocalTopChromeBottom`, through the pure helpers `railBottomInset`, `layersRailTopInset`, `besideRailRoom`,
`layersBesideToolsInset`, `toolboxStartDp`, `toolboxStepDp` and `logoClearanceFor` (shared with `RailHost`'s padding), and the
pack wheel's far reserve grows the same way (`packWheelFarReserve`). A rail never overlaps what it was placed beside at
large text.

Text follows the system font scale everywhere except inside a rail chip, which is held at `MAX_CHIP_FONT_SCALE` (1.3):
the chip is a fixed face, and its content description carries the full value. `RailAccessibilitySizingUiTest` composes
each primitive above at 1.0, 1.3, 1.5 and 2.0 and fails if a target is under the minimum, if a pill does not grow with
its targets, or if the room around the rails does not. It also checks each of those helpers at 1.5x (16dp growth), that `MainActivity` and `RailHost` call them
(`MainActivity` is not composed in tests, so that part is a source check), and `RailPackWheelUiTest` checks the wheel
clears the grown layers rail.

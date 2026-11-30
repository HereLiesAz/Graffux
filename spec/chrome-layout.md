# Chrome layout

Status: the safe area, the top bar and the rails are implemented (`TopBar.kt`, `RailPrimitives.kt`);
drop-down placement below is implemented and is the contract for every menu that opens over the chrome.

## Drop-down placement

A drop-down never covers a rail, the top bar or a docked panel. It does this without knowing which
exist, where they are, which hand the user draws with or how many there are: everything the chrome
occupies is an obstacle rectangle, and the menu goes where none is.

### The obstacle registry

`ChromeObstacles` (`ChromeObstacles.kt`) is a live set of rectangles in **screen** pixels (`LayoutCoordinates.screenBounds()`), so a popup, which is its own window, and the main window agree on where things are.
`ChromeSafeArea` creates one, records its own bounds as `safeArea`, and provides it as `LocalChromeObstacles`; with none provided (a
standalone preview) there is nothing to avoid.

- An element reports itself with `Modifier.chromeObstacle()`. It records the element's
  `boundsInWindow()` after every layout and withdraws it when the element leaves composition, so
  rotation, insets, handedness, a docked panel and the number of rails are all reflected live.
- Registered today: every `RailPill` (tool rails, the layers rail, the history pill, floating
  toolboxes), the top bar's pill, and the docked `PropertiesPanel`. A new rail built from `RailPill`
  (the rail designer's) registers itself; anything else that must be avoided adds the modifier.
- Apply it to the drawn surface, not to a padded or larger parent.

### The placement function

`placeDropDown(anchor, menuSize, container, obstacles, gap, preferredSide, minSize)`
(`DropDownPlacement.kt`) is pure Kotlin with no Compose types, so it is unit-tested on the JVM
(`DropDownPlacementTest`). Units and space are whatever the caller uses (the editor: window pixels).

- Inside `container` (the safe area), never overlapping an obstacle (each inflated by `gap`) or the anchor.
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

`AnchoredDropDown` / `AnchoredMenuPanel` (`ChromeObstacles.kt`) measure the content's natural size
(intrinsics), call `placeDropDown` with the live registry, then constrain the content to the answer.
They fill the parent but draw and hit-test only the menu. The container handed to `placeDropDown` is the registry's `safeArea` intersected with the layer the host fills, never the whole layer: a popup spans the whole window, status bar and cutout included. Dismissal is unchanged: the canvas touch
that closes menus, and the rows that close themselves.

### Consumers

| Menu | Anchor | Preferred side |
| --- | --- | --- |
| Logo menu (`LogoMenu`) | the logo button | below |
| Brush menu | the side tool rail | beside |
| Wire-mesh menu | the side tool rail | beside |
| Surface drawings menu | the side tool rail | beside |
| Layer menu | the layers rail | beside |
| View pad (`ViewControlButtons`, in a popup) | the View button | beside |
| Floating toolbox menu (`FloatingToolbox`) | the toolbox's own pill, wherever it is dragged | beside |

The left drop-down and the rail designer use the same two calls.

`placeDropDown` never throws on fractional pixel geometry: every clamp goes through `clampSafe`.

`MenuAvoidsRailsUiTest` composes the real rails, top bar and docked panel, with a real status-bar inset, and checks
each menu above (the toolbox at several drag positions, the View pad in its popup) in portrait, landscape, with a
docked panel, mirrored and at 352/384/408/440/480dpi: clear of every rail and inside the safe area, rows reachable.

## Content below the top bar

Full-bleed content in modules that cannot see the app's chrome (the editor's HUD, 3D toolbar and nib dial) hangs
below the top bar by `Modifier.belowTopChrome()`. The app provides `LocalTopChromeBottom` once
(`rememberTopChromeBottom()`: the safe-area inset plus the bar's gap and height, the same inset the bar sits under);
no module carries a top offset of its own.

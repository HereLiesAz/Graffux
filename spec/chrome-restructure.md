# Chrome restructure

Status: proposal. Spec only; no code changes ship with this document. It turns the second design audit
(`graffux-audit2-design`, redesigns R1 to R14) into staged, independently mergeable pull requests, and extends
`spec/chrome-layout.md` (the placement, open-surface and Back contracts, which every stage below keeps) and
`spec/design-tokens.md` (the only source of spacing, corner, type and hit values).

## Why

The editor carries twelve navigation systems over one canvas (top bar, rails, layers rail, history pill, sheet, logo
menu, per-control drop-downs, floating toolbox, docked panels, windows, full pages, gesture layer) and about 44% of a
360 x 640 phone is rail and bar before anything opens. The engineering effort has gone into stopping those systems from
colliding (`ChromeObstacles`, `placeDropDown`, `OpenSurfaceHost`) instead of reducing their number. The target is one
concept: the canvas, and one thing summoned at the thumb. Everything else is a property of the selected thing, or rare.

This spec does not delete the rails. The rails (`RailLayout`, `RailHost`, the Rail designer) become the **pinned**
mode, which a user keeps if they want it; the **summoned** mode is the new default only at the last, gated stage.

## Ground rules for every stage

1. **Independently mergeable.** Each stage compiles, passes CI and leaves the app usable with the later stages absent.
   New behaviour ships off by default behind a stored setting until the stage that says otherwise.
2. **Lane rule.** At most one open stage per lane at a time:
   - `VM`: touches `EditorViewModel.kt` or `EditorReducer.kt` (or `UiState.kt`, which they share).
   - `APP`: touches `MainActivity.kt` or any app chrome file under `app/src/main/java/com/hereliesaz/graffux/`
     (rails, top bar, sheet, menus, layers rail, front door).
   - `THEME`: touches theme tokens (`core/design/.../theme/Tokens.kt`, `Color.kt`, `Theme.kt`, and
     `spec/design-tokens.md`).
   A stage may occupy more than one lane; then it blocks both. Stages in different lanes may run in parallel only if
   they share no file; the stage tables name the files so a reviewer can check.
3. **Precondition.** The chrome builder currently editing chrome code lands first. Every stage rebases on that work and
   re-reads the files named here before starting; line numbers in the audits were taken at `6e455ce` and are not
   authoritative.
4. **New surfaces register as `OpenSurface`s** (`Modifier.openSurface`, `spec/chrome-layout.md` "Open surfaces"). None
   adds a `show*` flag or a layer to `MainActivity`'s `BackHandler` list. Audit finding 5 (a later-composed
   `BackHandler` in Settings, the Rail designer, an expanded hero or the project gate wins over the early list) means
   any new Back behaviour must be tested across handlers, not only inside `BackLayer.kt`.
5. **All numbers from `Gx`.** Targets are `Gx.Hit.forScale(...)`; spacing, corners, type and strokes come from
   `Tokens.kt`. A new number goes into `Tokens.kt` first, in the THEME lane (this is why stage 1 owns the tokens that
   later stages need, see "Token ledger").
6. **All copy in string resources**, no sentence over eight words in a control row, no "Nothing was changed" (audit
   decision D19 and the slop audit's voice rules).
7. **Tests drive behaviour.** Audit finding 6 stands: a test that scans `MainActivity` text for substrings proves a
   spelling, not a behaviour. New tests compose the surface and press it (Robolectric UI test, the existing style), or
   test a pure function. A source-scan test is allowed only as a supplement and never as the only gate.
8. **Persistence.** `Tool` enum values, ordinals and `BrushStroke.blendModeOrdinal` never change (strokes persist by
   ordinal). No project format bump in this spec; any new stored field is a setting in `SettingsRepository`, not in the
   `.fux`.

## Owner decisions (19), with the default this spec uses

These are D1 to D19 from the master audit. Each default below is the recommended one; flip it by editing this table and
the stage it names. "Touches" says which stage here depends on it.

| # | Decision | Default used | Touches |
|---|---|---|---|
| D1 | Export and paint resolution: screen-sized or document-sized | Stage it. Now keep screen-sized layers, show the effective export resolution beside the document size, warn above 1.5x the layer size, cap the offered size by device memory. Later, document-sized layers capped by `memoryClass` and GPU max texture with a visible "reduced to N px" notice | Out of scope here. Wall mode (R6) depends on it and is not in this spec |
| D2 | Undo depth (currently 20) | Memory-budget depth, floor 100, ceiling 250, shown as an info row in Settings, no editable number | None. The puck's undo tick (stage 8) reads depth from the existing history state |
| D3 | Update-check policy | Play: Play In-App Updates (flexible). GitHub: one check per 24 h, non-modal banner with Later (3 days) and Skip this version, Settings toggle default ON, line in the privacy policy | None. Not chrome |
| D4 | Play and privacy posture | `play` flavour without the root heatmap and the GitHub self-update check; policy names ML Kit and the update call; Data Safety reconciled; policy linked in-app | None |
| D5 | Crash-report channel | Move to the private relay with a preview-before-send screen and a path allowlist; keep the token route under Developer | None |
| D6 | Withdrawing stroke-data consent | Stop capture immediately, delete un-uploaded sessions after one confirm, add Delete collected data | None |
| D7 | Backup of artwork | Keep cloud backup excluded; add optional periodic `.fux` export to a SAF folder with a first-run reminder | Stage 2 (the first-run canvas may show the reminder later; not built here) |
| D8 | Project deletion | Move to `projects/.trash` for 14 days, purge on launch, Undo snackbar; Recently deleted on the Open screen later | Stage 2 (Recent strip must not list trashed projects) |
| D9 | Save As: copy or rename | Copy semantics; row and dialog say "Save a copy..."; Rename in the gallery card menu | Stage 2 (the New sheet and Recent strip use the copy vocabulary) |
| D10 | Dialog translucency | Keep square bordered styling, raise alpha to 0.97 on text-bearing dialogs and menus | Stages 8, 10, 11 (summoned panels use alpha 0.97, never lower) |
| D11 | Interface theme | Dark-only until colour tokens are consolidated; do not add a theme setting | All stages (no light variant of the puck, bar or sheet) |
| D12 | Palm and stylus policy | Automatic palm rejection while a stylus is in range or seen in the last 30 s; eraser end erases; barrel button defaults to eyedropper; "Finger draws while pen is in range" toggle, off | Stage 4 (the receding trigger is "finger or pen down", after palm rejection has run) |
| D13 | Bottom-edge swipe for shortcuts | Replace with a small visible handle (or start above the gesture-inset zone) and add `systemGestureExclusion` to rails | Stage 8 (the puck's edge handle is that visible handle) |
| D14 | Haptics default | On, light, one Settings toggle | Stage 8 (summon gives one light haptic) |
| D15 | Add-on terminology and English variant | One noun "Add-on", one verb "Get"; sentence case; American spelling in `values/` with a `values-en-rGB` override | All stages (new strings follow it) |
| D16 | Landscape phones | Window-size class on both axes; compact height behaves as phone (bottom sheet or full page) | Stages 7, 8, 10, 11 (no docked side panel on compact height) |
| D17 | Pen tool model | Fix preview width now; defer tap-to-place anchors and continue-path | None |
| D18 | Snapping default | Snap toggle on the rail (long-press), default ON, light haptic on capture, 15 degree rotation detents | None |
| D19 | Localisation scope | Extract all strings and add the lint gate now (English only); pick launch languages and add `localeConfig` later | Ground rule 6 |

## Blocked: engagement and gestures

No stage here starts, designs or pre-empts the following. They are blocked on an owner answer and on the in-flight
engagement and text-on-canvas work, and each is listed so nobody builds around it by accident.

| Blocked item | Why blocked | What the stages assume meanwhile |
|---|---|---|
| **Tap on an already selected object.** What a second tap does (open the layer menu, enter text edit, show handles, toggle the bar) is unanswered | It is the central engagement rule for direct manipulation and it decides how the contextual bar (stage 10) and the layers sheet (stage 11) are re-entered | Today's behaviour is kept untouched: a second tap or long-press on a layer tile opens its menu (`LayersRail.kt`). The contextual bar is a pure function of the current selection and never reads tap count |
| Press-and-hold on canvas for the eyedropper (CV-03) | A new canvas gesture | Not built. The eyedropper stays where it is |
| Reducing gestures to three fixed ones and removing remapping (audit section 6, item 9) | Changes `GestureMapping` defaults | `GestureMapping.kt` and the five slots are untouched |
| Edge size and opacity strips, drag-on-puck for size (R7) | Canvas-adjacent gestures and a second slider system | Not built. The puck is tap and hold only (stage 8) |
| Four-finger hold to summon | A gesture slot | The puck is summoned by touching the puck. The four-finger hold slot keeps its current mapping |
| Palm and stylus engine work (D12) | Input pipeline, not chrome | Stage 4 consumes the existing input-down signal only |
| Wall mode and the GraffitiXR bundle (R6), Daylight contrast (R10), command search (R8), undo timeline (R9), everything-is-an-OpenSurface (R11), accessibility sizing contract (R13) | Not requested in this restructure | Listed under "Not in this spec" |

## Stage overview

| # | Stage | Item | Lane | Depends on |
|---|---|---|---|---|
| 1 | Axis glyph and Selection badge restoration | restoration | THEME | none |
| 2 | Land on the canvas | R4 | APP | none |
| 3 | Resume tool and view | R4 (state half) | VM | none |
| 4 | Chrome recedes while drawing | R12 | APP | 2 |
| 5 | Brush kind model | R3 (state half) | VM | 3 |
| 6 | Tools folded into brush kinds | R3 | APP | 5 |
| 7 | One-hand ladder preset | R2 (interim) | APP | 6 |
| 8 | Summoned puck | R1 | APP | 4, 6 |
| 9 | Selection context model | R5 (state half) | VM | 5 |
| 10 | Selection-driven contextual bar | R5 | APP | 8, 9 |
| 11 | Layers sheet | R14 | APP | 8, 10 |
| 12 | Make the puck the default (gated) | R1 flip | APP | 8, 10, 11 and owner sign-off |

Parallelism the lane rule allows: stage 1 (THEME) with stage 2 (APP) with stage 3 (VM); then stage 4 (APP) with stage 5
(VM); then 6 (APP) with 9 (VM); then 7, 8, 10, 11, 12 are all APP and run one at a time. Merge order is the table order;
stages 7 and 8 may swap if the owner prefers the puck first (the ladder preset then waits for the puck's size contract).

### Token ledger

Only stage 1 touches the THEME lane. It adds every token the later stages use, so no later stage needs a theme PR.

| Token | Value | Used by |
|---|---|---|
| `Gx.Mark.Selection` ring | 2dp `Gx.Strokes.heavy`, `onSurface` ink, offset `Gx.Space.s2` | stage 1, 10, 11 |
| `Gx.Mark.Badge` | 16dp disc (`Gx.Hit` not applied, it is not a target), `Label` type, ink on `Ground` | stage 1, 6, 11 |
| `Gx.Axis` stroke styles | X solid, Y dashed (6dp on, 4dp off), Z dotted (2dp on, 4dp off), all 2dp | stage 1 |
| `Gx.Puck` | `Size` = `Gx.Hit.Min` face 40dp inside `Gx.Hit.Min` target (`Gx.Hit.Large` from `forScale`), `Inset` = `Gx.Space.s16`, `FadeMillis` = 150, `RecedeDelayMillis` = 1500 | stage 4, 8 |
| `Gx.Surface.SummonedAlpha` | 0.97 (decision D10) | stage 8, 10, 11 |

If a later stage finds it needs a token that is not here, it stops, and a one-line THEME PR is opened first.

## Stage 1. Axis glyph and Selection badge restoration (THEME)

Status: implemented in this stage's PR. Tokens added to `Tokens.kt` (`Gx.Mark`, `Gx.Axis`, `Gx.Puck`, `Gx.Surface`); the chip, badge, ring
and gizmo read them. The Robolectric UI and greyscale screenshot checks below are not yet written; unit tests cover the patterns and
badge text.

Interpretation, stated plainly because the audits name these two items without defining them: the monochrome sweep
(#934, `046fb2c`) removed the hot-pink, cyan and green that distinguished the rotation axes and the selection marks, and
replaced them with `Ink`, `AshLight` and `Ash` greys. The axis cycler (`AxisButton` in `ToolRail.kt`, colours from
`RotationAxis.railColor()`) now tells X, Y and Z apart by three greys on near-black, and the selection marks (the Select
group's saved-selection count badge, `RailButtonFace`'s `badge`, and the ring for a linked layer or live selection in
`RailPrimitives.kt`) no longer stand out. "Restoration" here means getting back the **information** those marks carried,
without the neon: shape and stroke instead of hue. If the owner meant something else by these two names, change this
stage only; no other stage depends on its content, only on its tokens.

Target behaviour:

- **Axis glyph.** The letter stays (`X`, `Y`, `Z`, or `3D` on a 2D layer). It gains a stroke pattern under it that is
  unique per axis and readable in greyscale: X solid, Y dashed, Z dotted, matching the rotation gizmo's own legs
  (`RotationGizmo.kt`), so the rail chip and the on-canvas gizmo agree. The three greys remain as a secondary cue. The
  content description keeps "Rotation axis X. Tap to change" and adds nothing new. The armed state (`AXIS_ARMED_FILL`)
  is unchanged.
- **Selection badge.** The count badge on the Select group shows the number of saved selections (as today) and a live
  selection shows a **ring** (`Gx.Mark.Selection`) around the Select button in `onSurface` ink, never amber or lavender.
  A linked layer takes the same ring. The badge is a 16dp disc at the top-right of the face; two digits fit, three show
  `99+`. Both marks work at font scale 2.0 (the chip is held at `MAX_CHIP_FONT_SCALE` 1.3; the badge is not a chip and
  scales with the face).
- No new colour enters the theme. Destructive and warning semantics are not touched.

Affected files:

~~~text
core/design/.../theme/Tokens.kt            add Gx.Mark, Gx.Axis
core/design/.../theme/Color.kt             none expected; use existing Ink, Ash, AshLight, Ground
spec/design-tokens.md                      document the new tokens
app/.../ToolRail.kt                        AxisButton, RotationAxis.railColor(), group(... badge ...)
app/.../RailPrimitives.kt                  RailButtonFace badge, selection ring
app/.../RotationGizmo.kt                   read Gx.Axis so chip and gizmo share one definition
~~~

This stage touches three `app/` files; it is allowed because it changes no layout, no `MainActivity` and no Back
behaviour, and it must not run beside another stage that edits `ToolRail.kt` or `RailPrimitives.kt` (none in the table
does before stage 6).

Test plan:

- Unit: `AxisStrokeTest` asserts X, Y, Z map to three distinct `PathEffect` specs and that `railColor()` is still defined
  for every `RotationAxis` value.
- UI (Robolectric): extend `RailAccessibilitySizingUiTest` to compose the axis chip and a badged Select button at 1.0,
  1.5 and 2.0 font scale and assert the target stays at or above `railTouchFor(fontScale)` and the badge is inside the
  face bounds.
- UI: a badge-count test: 0 saved selections draws no badge, 7 draws "7", 120 draws "99+".
- Greyscale check: a screenshot test that renders the three axes after converting to luminance and asserts the three
  stroke patterns still differ (pixel run-length of the stroke row), so the glyph does not depend on hue.
- Existing tests that must keep passing: `RailClassifiersTest`, `ChoiceChipContrastTest`.

## Stage 2. Land on the canvas (APP)

Item R4, interface half. Source audit findings J1 and J7.

Status: implemented in this stage's PR, with the gaps listed here. Built: the New sheet (`NewProjectSheet`: Recent strip,
a Blank project button, More options to the project form), reached from the logo's New and the Open
window's New; Blank creates through the existing gate state (`blankDue`, then `onProjectGateSave`); the size presets
(Screen, Square, Wall or poster) are removed, because a project has no page to size; `BackOwner.NEW_SHEET`
(Back closes the sheet only); the front door's buttons are now Photo and Blank, both large; `launchPlan` and
`recentProjects` (pure, tested) pin the launch contract and feed the strip. Not built, and why:

- The launch decision still runs in `EditorViewModel` (it reopens the most recent project; a failed load is its to
  notice, and the `SetLoading(true)` leak of audit finding 14 is a VM fix). `launchPlan` is the contract it should adopt;
  doing so is a VM-lane change and waits for stage 3's PR to land.
- The first-run canvas is still the modal door, not a hint over a live empty canvas: that needs a project to exist before
  the user chooses, which is also VM lane. Blank creates the blank project and so is the dismissal.
- Trash (D8) does not exist yet. `recentProjects` and `launchPlan` take the trashed ids; the strip passes none until the
  trash lands, which is the only call site to change.
- "Save a copy..." (D9) is not applied: the menu row text lives in `AppStrings` (`core/design`) and the dialog in
  `feature/editor`, neither in the APP lane. The Recent strip and New sheet use no Save-as wording.
- The default project name is still the VM's `"Untitled N"`; moving it to resources needs the VM's gate state to take it.
- Recent cards show the project's saved thumbnail only (a grey tile when there is none); the Robolectric run covers
  the cards' presses, not the image.
- Wall or poster uses the dialog's own "Poster 18x24 in" template, 5400 x 7200 px, which is a very large layer at
  screen-sized-layer paint (decision D1). Revisit with D1 before it ships on.

Target behaviour:

- **Returning user.** Launch opens the most recent project directly: no Project dialog. The Recent strip (four
  thumbnails, newest first) is reachable from the logo menu's New and Open entry; it never lists a project in
  `projects/.trash` (D8). Tool and view come back in stage 3; until then the project opens at its saved state with the
  default tool.
- **First run (no project exists).** An empty canvas at the default document with one sentence ("Draw. Or pull in a
  photo.") and two large buttons, Photo and Blank, over it. Photo opens the existing import picker; Blank dismisses the
  hint. The sentence is the only onboarding copy in this stage.
- **New project** becomes a short sheet from the logo: the Recent strip and a Blank project button. Stage 2 first shipped
  three size presets (Screen, Square, Wall/Poster); they are removed, as are the size fields in the project form, since
  a new project is an empty, unbounded workspace (the infinite-workspace change). The form (`ProjectGateDialog`) stays,
  behind "More options", asking for a name and optional photos only. Project name defaults to a name the user
  can edit later; the default name string lives in resources.
- The "Save as" vocabulary follows D9 ("Save a copy...").
- The coach (three cards: draw, two-finger undo, hold-for-menu) is **not** built here; the Gestures dialog remains the
  teaching surface. The coach teaches gestures and is therefore in the blocked list.

Affected files:

~~~text
app/.../MainActivity.kt                    launch routing: skip the gate when a recent project exists
app/.../FrontDoor.kt                       first-run canvas hint, Photo and Blank buttons
app/.../ProjectGateDialog.kt               reached through More options; no behavioural change
app/.../ChromeMenu.kt, LogoMenu.kt         New sheet entry, Recent strip
app/src/main/res/values/strings_projects.xml   new strings (D15, D19)
~~~

Test plan:

- Unit: extend `ProjectSwitchPlanTest` with "launch plan": no projects returns FirstRun, one or more returns Open(most
  recent), a trashed project is never chosen, a project that fails to load falls back to FirstRun with the failure
  noticed (audit finding 14: a failed load must not leave `SetLoading(true)` set).
- UI: `FrontDoorUiTest` gains first-run (hint and both buttons visible, Photo calls the import picker, Blank hides the
  hint) and returning (no dialog composed).
- UI: Back on the first-run canvas leaves the app; Back with the New sheet open closes the sheet only (cross-handler
  test with Settings open behind it, per ground rule 4).
- Existing: `FrontDoorPhotoRestoreUiTest`, `BackWiringTest` unchanged and green.

## Stage 3. Resume tool and view (VM)

Item R4, state half.

Target behaviour: reopening a project restores the active tool, brush size and the canvas view (zoom, pan, rotation) as
they were when the project was last closed or backgrounded. Stored per project in app-private settings keyed by project
id, **not** in the `.fux` (ground rule 8). A project with no stored state opens as today. A stored tool that no longer
exists or is not valid for the active layer falls back to the default tool; a stored view is restored as it was, never clamped:
the workspace has no bounds. Nothing is restored for a project opened from a file that has no id.

Affected files:

~~~text
feature/editor/.../EditorViewModel.kt      save session snapshot on pause/close, apply on project load
feature/editor/.../EditorReducer.kt        action RestoreSession(tool, size, view); ClearProject clears it
core/common/.../UiState.kt                 no new persisted fields; reuse existing tool, size, view
app/.../SettingsRepositoryImpl.kt (or data layer)   per-project session snapshot store
~~~

Status: implemented. The snapshot is `ProjectSession` (`core/common/.../model/ProjectSession.kt`: text codec, plus
`resolveSession` for the tool fallback and view clamp), stored by `SettingsRepository.projectSession/setProjectSession`
under `project_session_<id>`. The view model applies it in the project-load path (`applyStoredSession`; a project with
nothing usable stored gets the defaults, so it never inherits the previous one's) and saves it debounced (750 ms) while
the project is open, which covers backgrounding without a host hook. `RestoreSession` is the reducer action;
`ClearProject` resets brush size and view as well as the tool. Not yet wired: deleting a project does not remove its
stored entry.

Note audit finding 10 (`ClearProject` does not reset `projectHasBackground` or `canvasBackground`): this stage must not
add a second field with the same flaw. `ClearProject` resets the session snapshot, and the stage's test asserts it.

Test plan:

- Unit (`EditorViewModelTest`, `EditorReducerTest`): round trip of RestoreSession; invalid tool falls back; out-of-bounds
  view is clamped; `ClearProject` clears it; a second project never inherits the first one's snapshot.
- Unit: the snapshot store ignores a corrupt entry and logs one notice rather than throwing.
- Regression: the existing project-load tests (`ProjectSwitchPlanTest`) and the text-save tests from audit findings 1 to 3
  are not touched; if this stage's change to load order disturbs them, the stage waits.

## Stage 4. Chrome recedes while drawing (APP)

Item R12. Builds on `DrawingUiHidden.kt`, which already hides all chrome on a four-finger tap.

Target behaviour:

- While a finger or pen is down on the canvas with a draw tool, and for `Gx.Puck.RecedeDelayMillis` (1500 ms) after
  it lifts, the rails, top bar, layers rail and history pill fade to zero alpha over `Gx.Puck.FadeMillis` (150 ms) and
  do not intercept touches. Two marks stay: the undo control and the colour dot (today's controls, wherever they are;
  stage 8 moves them into the puck). Reduced motion (system animation scale 0) makes the fade instant.
- The fade never fights an open surface (`OpenSurfaceHost`). If any surface is open, nothing recedes. Opening a surface
  restores the chrome at once. A stroke that starts outside an open surface still closes it first (existing rule), and the
  chrome then recedes as the stroke begins.
- Only draw tools recede. Select, Move, Text, Shape and the 3D tools keep their chrome; they need it.
- A first stroke per session shows the fade once, which is the whole teaching surface; no copy.
- The four-finger hide-UI gesture and its Back layer (`DrawingUiHidden`, `ModeBackLayersTest`) are unchanged. Hidden-by-
  gesture takes priority: if the user hid the UI, the receding logic stays out of it.
- This is a Setting, "Hide controls while drawing", default ON (it is the posture the audit calls for), togglable in
  Settings. It consults the stylus policy of D12 only through "is a pointer down", so it adds no palm logic.

Affected files:

~~~text
app/.../DrawingUiHidden.kt                 the recede state machine (pure) and the alpha
app/.../MainActivity.kt                    read the recede alpha, apply it to the chrome host; one parameter, no new flag layer
app/.../SettingsScreen.kt, strings.xml     one toggle
app/.../RailHost.kt                        accept an alpha and an "interactive" flag
~~~

Test plan:

- Unit: the recede state machine as a pure function of (pointerDown, lastUpMillis, nowMillis, surfaceOpen,
  uiHiddenByGesture, toolIsDraw, setting): table of cases including surface open, tool Select, setting off.
- UI: compose the rails with alpha 0: they pass touches through to the canvas; with alpha 1 they consume them.
- UI: with a `LightDismiss` surface open, press-and-drag on canvas: the surface closes and the chrome recedes only after.
- UI: animation scale 0 gives alpha 0 immediately.
- Existing: `DrawingUiHiddenTest`, `ModeBackLayersTest` green.

## Stage 5. Brush kind model (VM)

Item R3, state half.

Target behaviour: "Draw" becomes one mode with **brush kinds**: Brush, Eraser, Smudge, Blur, Sharpen, Dodge, Burn,
Colorize. A kind is a view over the existing `Tool` values, not a new engine path:

~~~kotlin
// Pure mapping; the Tool enum, its ordinals and the engine are untouched.
enum class BrushKind(val tool: Tool) {
    BRUSH(Tool.BRUSH), ERASER(Tool.ERASER), SMUDGE(Tool.SMUDGE), BLUR(Tool.BLUR),
    SHARPEN(Tool.SHARPEN), DODGE(Tool.DODGE), BURN(Tool.BURN), COLORIZE(Tool.COLOR),
}
~~~

- Choosing a kind calls today's `setActiveTool(kind.tool)`; nothing about stroke persistence changes.
- **One size and opacity pair** across kinds: switching kind keeps the current size and opacity. Per-kind defaults for
  hardness and flow still come from the brush library.
- The view model remembers the **last-used kind**, so tapping the Draw control returns to it. It is part of the stage 3
  session snapshot.
- The eraser as "the pen's other end" (CV-02) is not built here (it is a stylus policy item, D12).
- Heal, Clone and Liquify stay as a separate Retouch group; Pen, Fill, Text, Shape, Select, Move are untouched.

Affected files:

~~~text
core/common/.../UiState.kt                 BrushKind, activeBrushKind (derived where possible)
feature/editor/.../EditorReducer.kt        SetBrushKind(kind)
feature/editor/.../EditorViewModel.kt      onBrushKindSelected, last-kind memory, size/opacity carry-over
~~~

Test plan:

- Unit: every `BrushKind` maps to exactly one `Tool`, all eight `Tool` values it names are distinct, and no `Tool`
  ordinal changed (assert the ordinals of the eight, a guard against reorder).
- Unit: `SetBrushKind` keeps size and opacity; last-used kind survives a switch to Select and back; invalid on a locked
  or hidden layer behaves as `setActiveTool` does today (the paint gate, with its notice, audit finding 13 is not
  made worse: no notice on composition).
- Unit: the stage 3 snapshot round-trips the last kind.

## Stage 6. Tools folded into brush kinds (APP)

Item R3, chrome half.

Target behaviour:

- The tool rail's default content goes from eleven glyphs plus chip and colour to: **Draw** (shows the last-used kind's
  glyph), **Insert** (Text, Shape, Pen), **Select**, **Move**, **Retouch** (Heal, Clone, Liquify), plus the brush size
  chip and the colour dot that exist today, and the axis and grid slots when they apply. Blur, Sharpen, Smudge, Dodge,
  Burn and Colorize no longer have rail-level items.
- A long-press on Draw opens the kind fan (the existing pack wheel, `RailPackWheel.kt`, whose content is now the eight
  kinds). A tap uses the last kind. The Eraser keeps its own long-press fan entry; if the owner wants a dedicated eraser
  glyph on the rail, that is a `RailPresets` entry, not a code change.
- `TOOL_CATALOG` entries, `RailClassifiers` and the tool-group carousel plan stop listing the six retired tools as
  top-level; the enum values stay (strokes persist by ordinal).
- The Select button shows the stage 1 selection badge and ring.
- Users who already arranged rails keep their layout; a rail item referencing a retired tool resolves to Draw with that
  kind preselected, so a saved `RailLayout` never breaks.

Affected files:

~~~text
app/.../RailControls.kt, RailPresets.kt, ToolRail.kt        default content, retired items
app/.../ToolGroupCarouselPlan.kt, CarouselCardPlan.kt       group plan
app/.../RailPackWheel.kt, PackWheelSlots.kt                 kind fan
core/common/.../RailLayout.kt                               migration of retired control ids (additive, no format bump)
~~~

Test plan:

- Unit: `RailClassifiersTest` and `ToolGroupCarouselPlanTest` updated: retired tools are not top-level, kinds are
  reachable through Draw; every retired `RailControls` id in a saved layout migrates to Draw with the matching kind.
- Unit: a `RailLayout` fixture from the previous release loads without loss (golden).
- UI: `RailPackWheelUiTest` shows eight kinds and selecting one calls `onBrushKindSelected`.
- UI: tap Draw returns to the last kind; long-press opens the fan; the fan clears the grown layers rail at 2.0 font scale.
- Count test: the default rail composes no more than seven primary items (the audit's budget), asserted from the preset.
- Existing: the tool-groups UI tests, `MenuAvoidsRails`, `SideRailAnchors` wiring tests stay green.

## Stage 7. One-hand ladder preset (APP)

Item R2, the cheap interim version the audit marks S and compatible now. The full "Ladder mode" skin of the puck is not
built.

Target behaviour:

- A preset in the Rail designer and in `RailPresets.kt` named "Ladder": one rail on the **bottom** edge (the layout model
  already supports a BOTTOM rail), `Gx.Hit.Large` (64dp) targets regardless of font scale, six items in a row: Brush,
  Eraser, Fill, Move, Undo, Redo, with the colour dot and size chip. Mirrored for the left hand using the existing
  handedness setting ("HAND" edge). No text entry, no menus on the rail.
- Selecting the preset does not touch the user's other presets; it is one more named layout in the designer.
- Compact-height landscape behaves as phone (D16): the bottom rail stays at the bottom, it does not become a side panel.
- The preset is the answer to "undo within thumb reach"; two-finger tap undo is unchanged and still unannounced (the
  coach is blocked).

Affected files:

~~~text
app/.../RailPresets.kt                     the Ladder preset
app/.../RailDesigner.kt, strings_rail_designer.xml   list the preset, one name string
core/common/.../RailLayout.kt              only if a bottom-rail item cap needs raising; additive
~~~

Test plan:

- Unit: the preset validates against `RailLayout` rules (item count, edge, no duplicate controls) for both hands.
- UI: composed at 1.0 and 2.0 font scale, every target is at least `Gx.Hit.Large`, the rail fits a 360 x 640 window with
  the system bars, nothing overlaps the layers rail or the canvas safe area (`RailAccessibilitySizingUiTest` pattern).
- UI: mirror test: left-handed puts the rail's primary items at the left edge of the arc.
- Existing: `MenuAvoidsRails`, `ChromeSurfacesUiTest` green with the bottom rail registered as an obstacle.

## Stage 8. Summoned puck (APP)

Item R1, core. This is the structural change and is therefore late, after the receding behaviour and the folded rail
have proved the model.

Target behaviour:

- **Puck.** A `Gx.Puck` control in the thumb corner (the active-hand bottom corner; mirrored by handedness), face 40dp
  inside a 48dp target (64dp at font scale 1.5 or with big controls). It shows the current paint colour as a disc with
  the active kind's glyph. A second small control, the **undo tick**, sits beside it. A 4dp **edge handle** along the
  opposite bottom edge opens the sheet; it is the visible handle that replaces the bottom-edge swipe (D13), and rails get
  `systemGestureExclusion`.
- **Summon.** A tap on the puck opens the colour surface. A press-and-hold on the **puck** (not the canvas) with a light
  haptic (D14) opens a radial of four: Tools, Layers, Colour, More. Tools opens the same kind fan as stage 6; Layers
  opens the stage 11 sheet (until it lands, the existing layers rail toggles into view); Colour opens the paint mixer
  surface; More opens the logo menu. Choosing a radial item or pressing outside closes it.
- The radial and every panel it opens are `OpenSurface`s (`LightDismiss`), alpha `Gx.Surface.SummonedAlpha`, placed by
  `placeDropDown` from the obstacle registry, so they avoid the puck, any rail and any docked panel without knowing which
  exist. They add no `BackHandler` and no `show*` flag; Back closes the top surface through `OpenSurfaceHost`.
- **Pinned mode stays.** A setting "Controls": Pinned (today's rails and bar) or Summoned. Default **Pinned** until
  stage 12. In Summoned mode the top bar, floating toolbox, history pill and layers rail are not composed (the editor
  provides no obstacle for them, so placement adapts). The Rail designer remains available as the power option and the
  puck's More lists "Pinned rails". Nothing is deleted in this stage.
- **Stage 4 interplay.** In Summoned mode the receding chrome is the puck and the undo tick only, so they are exempt from
  the fade (they are the two marks that stay).
- No canvas gesture is added or changed. A touch on the canvas is a canvas touch; a touch that starts on the puck is a
  puck touch.

Affected files:

~~~text
app/.../MainActivity.kt                    compose the puck host, mode switch; no new flag, no new BackHandler layer
app/.../Puck.kt (new)                      puck, undo tick, radial, edge handle
app/.../RailHost.kt                        mode switch, systemGestureExclusion
app/.../LogoMenu.kt                        More entry, Pinned rails entry
app/.../SettingsScreen.kt, strings.xml     "Controls" setting
core/design/.../ChromeObstacles.kt         register the puck and handle as obstacles (reuse chromeObstacle())
~~~

Test plan:

- Unit: radial hit-testing as a pure function (angle to item), including left-handed mirroring and a corner too close to
  the screen edge (the radial rotates to fit the safe area).
- UI: tap opens colour, long-press opens the radial, each radial item opens the right surface, press outside closes.
- UI: with the radial open and Settings composed (the cross-handler case of audit finding 5), Back closes the radial
  first, then Settings; with a running operation, the "Stop this?" layer still wins.
- UI: Summoned mode composes no top bar and no layers rail; Pinned mode composes both, and the stage 6 rail is unchanged
  (golden).
- UI: obstacle test: a drop-down opened from More never overlaps the puck, the undo tick or the edge handle.
- UI: at font scale 2.0 and in landscape compact height (D16) the puck target is at least 64dp and stays on screen.
- Existing: `RailHost*`, `ToolRail*`, `TopBar*` UI tests (about fifteen files) stay green in Pinned mode, which is the
  default.

## Stage 9. Selection context model (VM)

Item R5, state half.

Target behaviour: one pure derived value, `SelectionContext`, answers "what is selected and which verbs apply":

~~~kotlin
sealed interface SelectionContext {
    object None : SelectionContext
    data class Layer(val id: String, val kind: LayerKind, val verbs: Set<ContextVerb>) : SelectionContext
    data class Frame(val id: String, val verbs: Set<ContextVerb>) : SelectionContext
    data class Pixels(val verbs: Set<ContextVerb>) : SelectionContext // a raster selection
}
enum class ContextVerb { OPACITY, BLEND, DUPLICATE, LOCK, DELETE, MORE }
~~~

- It is computed from `UiState` (active layer, `savedSelections`, live selection); it adds **no** stored state and no
  new action. The set of verbs is capped at five visible plus `MORE`, in a fixed order per kind.
- It never reads tap count, gesture state or "was just tapped", so it cannot encode the blocked tap-on-selected rule.
- Locked and hidden layers yield the verbs that still apply (Unlock, Show) and no paint verbs, consistent with the paint
  gate.

Affected files:

~~~text
core/common/.../UiState.kt                 SelectionContext, ContextVerb, the derivation function
feature/editor/.../EditorReducer.kt        no change expected; if one is needed, the stage says why in its description
feature/editor/.../EditorViewModel.kt      expose selectionContext as a StateFlow derived from uiState
~~~

Test plan:

- Unit (pure): derivation for each of None, raster layer, text layer, shape layer, frame, adjustment layer, group,
  locked, hidden, live pixel selection, saved selection only; verbs and order asserted exactly.
- Unit: the derivation is a function of state alone (same state, same result; no clock, no randomness).
- Unit: a text layer mid-edit yields the same context as one not editing (audit findings 1 to 3 are text-save races;
  this stage must not read them).

## Stage 10. Selection-driven contextual bar (APP)

Item R5, chrome half.

Target behaviour:

- When `SelectionContext` is not None, a **contextual bar** shows the verbs (at most five plus More) anchored to the
  selected object's bounds, below it if there is room on the active-hand side of the safe area, else above, never over a
  rail, the puck or a docked panel (`placeDropDown` from the registry). It follows the object while it moves or
  transforms, clamps to the safe area, and hides while a draw stroke is in progress (stage 4).
- **More** opens one inspector: today's `PropertiesPanel`, extended with the photo adjust sections as they exist in the
  photo tabs. The bar and the inspector are `OpenSurface`s (`StaysOverCanvas` for the bar, `LightDismiss` for the
  inspector), alpha `Gx.Surface.SummonedAlpha`.
- The bar appears and disappears **only** as a function of the current selection. What a second tap on the selected
  object does is **blocked** and stays as it is today; this stage adds no tap handling to the canvas or the object.
- This stage deletes nothing. The layer menu's Adjust row, the legacy `AdjustmentsPanel` / `EditorPanel.ADJUST`, the
  layer drop-down and the photo-tab set UI remain until a later, separately approved removal; the bar's More is simply
  the new, preferred entry. (The audit's deletions of those surfaces are listed under "Not in this spec".)
- Destructive verbs (Delete) use `onSurface` ink with a divider, not amber, and the existing undo; no confirm sentence.

Affected files:

~~~text
app/.../ContextualBar.kt (new)             the bar and anchoring
app/.../DesignPanels.kt, DesignSheet.kt    PropertiesPanel reached from More; no new sections here
app/.../MainActivity.kt                    compose the bar host; no new flag
core/design/.../OpenSurfaceHost.kt         only if a bar needs a new kind; prefer StaysOverCanvas
~~~

Test plan:

- UI: select a layer, the bar appears with the verbs from `SelectionContext`; clear selection, it goes; select a second
  object, it moves.
- UI: the bar never overlaps a registered obstacle in portrait, landscape compact height and with a docked panel open;
  an object at the screen edge clamps.
- UI: a second tap on a selected layer does what it does today (layer menu), asserted unchanged; this test exists to fail
  if someone wires the blocked rule in here.
- UI: stroke in progress hides the bar; it returns on the next selection change or after the stroke ends.
- UI: Back with bar and inspector open closes the inspector, then the bar stays (selection unchanged), then Back goes on.
- Existing: `AdjustmentsPanelCloseUiTest`, `LayersRail*UiTest`, `PhotoSheet*UiTest` stay green (nothing removed).

## Stage 11. Layers sheet (APP)

Item R14.

Target behaviour:

- A summoned **Layers** sheet (from the puck radial, and from the layers rail's own entry in Pinned mode) listing
  layers top-first with **real thumbnails**, drag-to-reorder, eye, lock, and the stage 10 verbs for the active layer. The
  active layer is ringed with the stage 1 selection ring; hidden layers are dimmed and badged, locked layers badged
  (`Gx.Mark.Badge`), masked adjustment layers keep their mask badge.
- The sheet is a bottom sheet on phones and compact height (D16) and a side panel only on a wide window; it is an
  `OpenSurface` (`LightDismiss`), alpha `Gx.Surface.SummonedAlpha`, and clears the puck.
- A small **active-layer label** next to the puck replaces the rail's persistence in Summoned mode: the active layer's
  name, one line, truncated, not a target.
- The persistent layers rail stays in Pinned mode, optional through the Rail designer; this stage removes nothing.
  Drag-to-trash (`LayerTrashDropTest`) works inside the sheet with the same drop target semantics.
- Thumbnails come from the existing per-layer thumbnail source in `LayersRail.kt`; a layer without a bitmap yet shows
  its kind glyph, never a flat colour square.

Affected files:

~~~text
app/.../LayersSheet.kt (new)               sheet, rows, drag reorder
app/.../LayersRail.kt, LayerRailPlan.kt    share the row model; no behavioural change to the rail
app/.../Puck.kt                            active-layer label, radial entry
app/.../MainActivity.kt                    compose host; no new flag
~~~

Test plan:

- Unit: `LayerRailPlan` row model is shared; reorder produces the same ordering actions as the rail (golden against the
  rail's output).
- UI: thumbnails render for raster, text, shape and adjustment layers; a layer with no bitmap shows the glyph.
- UI: drag reorder, eye, lock and trash work in the sheet and the resulting state equals the rail's for the same gesture.
- UI: sheet on compact height is a bottom sheet and never a side panel (D16); at 2.0 font scale rows grow, none
  overlaps.
- UI: Back and outside press close the sheet; the sheet and the contextual bar do not both capture one press.
- Existing: `LayersRailGroupsUiTest`, `LayersRailTrashUiTest`, `LayerTrashDropTest` green.

## Stage 12. Make the puck the default (APP, gated)

Not started without the owner's sign-off after living with stages 8, 10 and 11.

Target behaviour: the "Controls" setting defaults to Summoned for **new installs and for users who have never opened the
Rail designer**; every existing user who arranged rails keeps Pinned. A one-time, non-modal line in the puck's More
explains how to go back. Nothing is deleted. Deleting the floating toolbox, the legacy Adjust panel, the top bar and the
Rail designer's general edge model is a separate decision after this stage, and needs usage evidence the audits did not
have.

Test plan: the setting default for new and for rail-designer users; the migration never changes an explicit user choice;
every stage 8 test re-run with the default flipped.

## Not in this spec

Deliberately left out, with the reason, so a reader does not look for them:

- Wall mode and the GraffitiXR hand-off (R6): cross-repo contract, and it depends on D1.
- Daylight and Studio contrast (R10), the accessibility sizing contract (R13), command search and menu sections (R8), the
  visible undo timeline (R9), making every surface an `OpenSurface` and deleting `BackLayer.kt` (R11).
- The audit's deletions (section 6): floating toolbox, legacy `AdjustmentsPanel`, Rail designer generality, retired
  tools' enum values (never; ordinals), Porter-Duff operators from the blend picker (not verified as surfaced).
- Edge sliders, hold-to-eyedrop, the coach and gesture reduction: blocked, see above.
- The correctness findings that are not chrome (text-save races, merge Cancel history, CI notices gate, orphan font, dead
  setting): tracked in their own audit; stages 3 and 5 only avoid worsening them.

## Open questions for the owner

1. Stage 1: are "Axis glyph" and "Selection badge" the marks described there (the rotation axis cycler and the
   saved-selection count and ring)? If the names refer to other controls, only stage 1 changes.
2. Tap on an already selected object: what should it do? Blocks the full form of stages 10 and 11.
3. Stage 12: is the puck meant to become the default, or is Pinned the permanent default with the puck as an option?

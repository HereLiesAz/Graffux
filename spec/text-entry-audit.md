# Text-entry audit

## Policy

Revised owner policy (supersedes the earlier "no fields, use sliders" direction):

- The app should have basically no free text-entry fields; the few exceptions are on thin ice.
- **Sliders, knobs and steppers are also bad.** They are fiddly, they cost screen space, and they hide the value.
  No proposal in this audit uses one.
- **A numeric value is shown as a number.** It is changed primarily by tap-and-drag on the number itself, like an
  invisible slider. This control is a **ScrubField**, defined once in `core/design` (see "ScrubField component").
- **Typing a number stays available as the secondary path.** Tapping a ScrubField (without dragging) opens the numeric
  keyboard with the number selected. So numeric typing is retained, but it is never the primary interaction, and it is
  numeric only.
- Hex colour input, names and credentials are unchanged from the proposals below, unless the value is numeric.
- Everything else (pickers, auto-names, paste buttons, drop) stands as proposed.

This audit inventories every surface on `origin/main` that opens a keyboard or accepts typed text,
says what each edits, whether the same value is already settable another way, and proposes a
replacement (a ScrubField for numeric values, otherwise a picker, auto-name, paste button or removal).
It changes no code.

## ScrubField component

One shared composable in `core/design` (for example `core/design/.../components/ScrubField.kt`), used by every numeric
surface. Callers pass a value and a range; they never build their own drag or keyboard handling. It replaces
`NumberField`, `DesignNumberField` and `PickerNumericChannel`.

Signature (sketch, design only):

```
@Composable
fun ScrubField(
    value: Float,
    onValueChange: (Float) -> Unit,        // live, during drag and on commit
    onValueCommit: () -> Unit = {},        // one undo step per drag or per typed commit
    range: ClosedFloatingPointRange<Float>,// min..max, clamped
    step: Float = 1f,                      // coarse grid; fine mode divides it
    unit: String = "",                     // "px", "deg", "%", shown after the number
    defaultValue: Float? = null,           // long-press reset target, optional
    detents: List<Float> = emptyList(),    // haptic stops, e.g. 0, 45, 90
    label: String,                         // accessibility name, e.g. "Rotate Z"
    modifier: Modifier = Modifier,
)
```

Behaviour:

- **Look.** The value renders as plain text with its unit, no track, thumb or box chrome. A faint affordance (a small
  horizontal-arrows glyph or dotted underline from the design tokens) shows it is draggable. Nothing resembles a slider.
- **Drag.** Tap-and-drag on the number scrubs it. Horizontal travel maps to value change. Sensitivity is
  `step` per `dragStepDp` of travel (default one step per 8dp). Ranges wider than about 200 steps use
  velocity-scaled acceleration so large ranges stay reachable. The platform touch slop separates a tap from a drag.
- **Fine and coarse.** Vertical offset from the touch-down point switches precision while dragging: moving the finger
  up or down into a threshold band selects 1x (default), 0.1x (fine) or 10x (coarse). A small on-field hint shows the
  active mode. Velocity also raises the multiplier for fast flicks; vertical offset wins when the finger is clearly
  off-axis. Fine mode never goes below `step / 10`, and integer fields stay integers.
- **Detents and haptics.** Passing a detent value (and the range ends) gives a short haptic tick and a brief magnetic
  hold, so common values (0, 45, 90 deg, 100 percent) are easy without typing. Coarse mode ticks at each step
  boundary. Haptics honour the system setting.
- **Tap to type.** A tap with no drag opens the numeric keyboard (`KeyboardType.Decimal` or `Number` by `step`) with the
  whole number selected, so the first digit replaces it. This is the secondary path and the only keyboard the component
  can show: digits, a sign (if the range is negative) and a decimal point only.
- **Commit and cancel.** Drag: each change is live; lifting commits one undo step (`onValueCommit`). Typing: the IME
  Done action or tapping away commits, clamped to `range` and snapped to `step`; Back or Escape cancels and restores the
  pre-edit value. An empty or non-numeric entry cancels rather than writing zero. A drag cancelled by the system
  restores the value at touch-down.
- **Reset.** Long-press resets to `defaultValue` when one is given (one undo step), with a haptic tick.
- **Target size.** The tappable and draggable area is at least `Gx.Hit.Min` (48dp) in both dimensions, sized through
  `Gx.Hit.forScale(...)` and the big-controls setting like other controls, even when the number itself is smaller.
  In a dense grid (Design sheet) neighbouring fields keep their 48dp targets without overlapping.
- **Accessibility.** Semantics expose it as an adjustable value, not a text box: the label plus `stateDescription`
  ("45 degrees"), `progressBarRangeInfo` (current, range, steps), `setProgress` so TalkBack and switch access can set
  it, and custom actions "Increase", "Decrease", "Increase by 10x", "Decrease by 10x", "Reset to default" (when
  `defaultValue` is set) and "Edit value" (opens the numeric keyboard). `onClick` also opens the keyboard, so
  screen-reader users always have a typing path. Hardware arrow keys step the value and Enter opens typing.
- **Theming.** Colours, type and motion come from the existing tokens; if a token is missing, a one-line tokens PR
  comes first.
- **Tests.** Unit tests for drag-to-value mapping, fine/coarse bands, detent hold, clamp and snap, commit and cancel;
  an instrumented test for semantics (`setProgress`, custom actions, 48dp target).

### ScrubField as built

Owner decision: the shared ScrubField is Convey's `ConveyScrubField` (`compose.conveyance:convey` by JitPack coordinate
`com.github.HereLiesAz.convey:convey`, pinned in `gradle/libs.versions.toml`; it first ships in 0.5.2), not a Graffux
reimplementation. `core/design/.../components/ScrubField.kt` is a thin wrapper that only themes it: the number in the
label type inside a rounded field of ink on the rail's black, horizontal drag, `Gx.Space.s8` padding. Everything else is
the library's: drag with touch slop, the dot, tap (or Enter, or the accessibility click) to type a number, Enter or
Done to commit, Escape to cancel, arrow and page keys, the refusal shake, `progressBarRangeInfo` and `setProgress`
semantics, and motion from the ambient `LocalConveyGrammar` and `LocalConveyStyle`. Where the sketch above differs from
the library (units drawn after the number, fine and coarse bands, detents and haptics, long-press reset, the 48dp
target extended by Compose rather than sized by `Gx.Hit`, one-undo-per-drag through `onValueCommit`), the library wins
and the sketch is superseded; callers pass `value`, `onValueChange`, `label`, `valueRange`, `step`, `valuePerDp` and an
optional `onValueChangeFinished`. A caller that needs a unit puts it in a caption beside the field.

The wrapper has Robolectric tests (`ScrubFieldUiTest`: name, shown number, `setProgress` clamped and snapped, range
info). Not verified on a device: how the dot and spring feel on a real display, and the on-screen keyboard.

### Audit-to-ScrubField map

Of the 22 audit items, six become ScrubField (item 5 only for its number and slider control types) and sixteen do not:
fifteen are replaced by pickers, auto-names, paste buttons or removal, and one is the kept exception.

| Becomes ScrubField | Items | Value kind |
|--------------------|-------|-----------|
| Transform panel | 1 | rotation X/Y/Z (deg), depth, X, Y (px), scale (%) |
| Colour picker channels | 2 | H, S, B, R, G, B (channel) |
| Extension params, number and slider types | 5 (part) | schema-defined number with min/max/step |
| Shape size | 6 | width, height (size) |
| Design sheet number fields | 7 | X, Y, W, H, rotation, radius, opacity |
| Layer menu frame size | 8 | width, height (size), alongside presets |
| 3D Move and Transform readouts (`spec/3d-plane-layers.md`) | not an audit item | X, Y, Z (px), degrees, scale (%) |

| Stays a picker, auto-name, paste button or drop | Items |
|-------------------------------------------------|-------|
| Hex colour (read-only chip, copy, paste colour) | 3 |
| Mixer "Match hex" (remove, or paste) | 4 |
| Extension colour and text types (picker, `choice` list) | 5 (part) |
| GitHub token (drop from release) | 9 |
| Font name (font picker) | 10 |
| Names: brush, brush set, palette, saved mix, layer, project, project gate | 11, 12, 13, 14, 15, 16, 17 |
| Codes and tokens: restore code, Figma link, Figma token | 18, 19, 20 |
| Store search (category chips; on thin ice) | 21 |
| Kept exception: text layer content | 22 |

Item 5 appears in both tables because its schema has several control types.

## Decision: 3D Move and Transform readouts

`spec/3d-plane-layers.md` used to say every Move and Transform readout was read-only with no typed values. Owner
decision: those readouts become ScrubFields. Drag is the primary path and tap-to-type is the secondary path, the same
as every other number in the app. The primary control there is still the triangle sides and canvas handles; the
ScrubField readout is the precise path beside them. The nudge buttons may be dropped; the 3D spec keeps them as
optional. That spec is updated in the same change.

Status: built (see "ScrubField as built" below). The corner triangle's selection values are ScrubFields; only the live
drag's running total (`X +24 px`) and the edge-on notice stay text, because neither is a value a setter could take.

## Method and scope

Searched every `*.kt`, `*.xml` and `*.java` file in `app`, `feature/editor` and `core/*` for
`TextField`, `OutlinedTextField`, `BasicTextField`, `DecorationBox`, `EditText`, `TextInputLayout`,
`KeyboardOptions`/`KeyboardType`/`ImeAction`, `SearchBar`, `TextFieldState`, `InputType`, and
`AndroidView` (the three `AndroidView` hosts, `LiveStrokeOverlayHost`, `InkBrushCanvas` and `GlHosts`,
are drawing and GL surfaces, not text inputs). Also looked for wrapper composables in `core/design`
and elsewhere.

- Only `app` and `feature/editor` contain text inputs. `core/design`, `core/ui`-style modules, `core/common`,
  `core/data`, `core/engine` and the others contain none. `core/design` has dialog wrappers
  (`GraffuxAlertDialog`, `ConfirmDialog`, `AdaptiveSurfaces`) but no field wrapper.
- The only `BasicTextField` in `core/design` is in `ClickAwayUiTest.kt:380`, a test fixture. Excluded.
- Two shared wrappers fan out: `MenuInput` (via `inputItem`) and `DesignNumberField`. Call sites are
  listed under each.
- Out of Android scope: `figma-plugin/ui.html:30` is a file-type input in the Figma plugin UI, not the app.
- Dialog `AlertDialog`s and pickers without a field (confirm dialogs, `OpenDocument`/`CreateDocument`
  launchers, `PickVisualMedia`) are not text entry and are not counted.

**Total: 25 text-entry call sites** (23 distinct surfaces; `ShapeSizeDialog` has two fields, and the
`ExtensionParamsPanel` three schema-driven types). Several call sites render many runtime instances
(Transform panel 7, colour picker 6 numeric channels plus 1 hex, Design sheet 7 to 8).

## Ranking summary (most removable first)

| # | Surface | Verdict |
|---|---------|---------|
| 1 | Transform panel numeric fields (7) | ScrubField x7 (gestures stay the primary path on canvas) |
| 2 | Colour picker numeric channels H/S/B/R/G/B (6) | ScrubField x6; wheel and brightness stay |
| 3 | Colour picker hex field | Remove (or read-only copy chip) |
| 4 | Palette mixer "Match hex" | Remove |
| 5 | Extension params: number / colour / text | number and slider become ScrubField; colour picker; text becomes preset list |
| 6 | Shape size dialog (width, height) | ScrubField x2 (inline), resize handles stay |
| 7 | Design sheet number fields (X/Y/W/H/rotation/radius/opacity) | ScrubField x7 (same layout) |
| 8 | Layer menu "frame size" input | ScrubField W and H plus size presets; resize handle stays |
| 9 | Settings GitHub token (TEMPORARY) | Remove the feature |
| 10 | Text layer font name | Replace with a font picker |
| 11 | Brush Studio name | Auto-name |
| 12 | Brush-set rename | Auto-name or drop rename |
| 13 | Palette name (create/rename) | Auto-name; drop rename |
| 14 | Saved mix rename | Auto-name; drop rename |
| 15 | Layer rename (menu input) | Auto-name; drop rename |
| 16 | Save project name | Drop; the system picker has its own name box |
| 17 | Project gate name | Auto-name |
| 18 | Store restore code | Replace with paste button / deep link |
| 19 | Figma file link | Replace with paste button / share-target |
| 20 | Figma access token | Replace with OAuth, else paste button |
| 21 | Store search | Thin ice; replace with category chips |
| 22 | Text layer content | **Keep (exception)** |

## Inventory

Path prefixes: `app/` is `app/src/main/java/com/hereliesaz/graffux/`; `ed/` is
`feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/`.

### 1. Transform panel numeric fields

- `ed/TransformPanel.kt:144` (`NumberField`, invoked at lines 63, 70, 77, 88, 100, 114, 120); panel mounted at `ed/EditorUi.kt:117`.
- Flow: editor, Transform panel (`EditorPanel.TRANSFORM`) over the canvas.
- Edits: active layer Rotate X, Rotate Y, Depth, X, Y, Scale %, Rotate Z (degrees, pixels, percent).
- Already settable elsewhere: yes. Drag to move, pinch to scale, two-finger twist to rotate on the canvas;
  the 3D plane layer spec covers X/Y rotation and depth gestures.
- Proposal: **ScrubField** x7 (unit `deg`, `px`, `%`). Replace each `NumberField` with a ScrubField in the same row,
  with long-press to reset and haptic detents at 0, 45, 90 degrees and 100 percent.
  Typing remains as the secondary path via tap-to-type.

### 2. Colour picker numeric channels

- `ed/TouchColorPicker.kt:302` (`PickerNumericChannel`, invoked at 244 to 254: H, S, B, Red, Green, Blue).
- Flow: colour picker sheet, advanced numeric block.
- Edits: the current brush colour by channel value.
- Already settable elsewhere: yes. The wheel, brightness and the same picker's other controls, recents,
  named palettes, mixer and eyedropper all set the same colour.
- Proposal: **ScrubField** x6. Keep the numeric block, with each channel as a ScrubField (H 0..360, S/B 0..100,
  R/G/B 0..255, step 1). The wheel and brightness stay the primary colour interaction; the ScrubFields are the
  precise path. Tap-to-type remains secondary.

### 3. Colour picker hex field

- `ed/TouchColorHex.kt:102` (`HexColourField`, mounted at `ed/TouchColorPicker.kt:256`).
- Flow: colour picker sheet.
- Edits: the current brush colour from `#RGB`, `#RRGGBB` or `#RRGGBBAA` text.
- Already settable elsewhere: yes (same as 2).
- Proposal (unchanged by the ScrubField policy; hex is a colour string, not a number): replace with a read-only hex chip. Tap to copy; optionally a "Paste colour" button that
  reads the clipboard once. Pasting is not a text field, and it covers the reason people type hex
  (brand colours from elsewhere).

### 4. Palette mixer "Match hex"

- `ed/PaletteMixer.kt:567` (state at 207).
- Flow: palette mixer, "Match" row ("impossible with real paint", labelled digital).
- Edits: a hex string to match to the nearest brush mix.
- Already settable elsewhere: yes. The mixer exists to build a colour from paint, and the eyedropper and
  picker already set the colour.
- Proposal: remove the row. If kept at all, "Match from clipboard" button.

### 5. Extension params: number, colour, text

- `ed/ExtensionParamsPanel.kt:151` (number), `:237` (colour hex), `:248` (free text); panel mounted at `ed/EditorUi.kt:145`.
- Flow: editor extension/contribution panel; fields are generated from an extension's schema.
- Edits: arbitrary extension parameters. The code comment on the colour case already says a picker is the
  intended end state.
- Already settable elsewhere: `slider` and `choice` control types exist in the same schema; the number
  field also has a bug-shaped `var text` that is not remembered, so it is likely unreliable today.
- Proposal: render `number` and `slider` control types as a **ScrubField** (min/max/step required, unit optional),
  `color` as the existing colour picker, and `text` as a fixed `choice` list (or remove it). Validate schemas
  at install time so a store extension cannot reintroduce a free text keyboard; the only keyboard a schema can reach
  is the ScrubField's numeric one.

### 6. Shape size dialog

- `ed/ShapeSizeDialog.kt:58` (width or line length) and `:67` (height); opened from `app/MainActivity.kt:1972`.
- Flow: layer options, "Shape size".
- Edits: shape width and height in pixels (digits only, 4 characters).
- Already settable elsewhere: yes. The shape has resize handles on canvas.
- Proposal: **ScrubField** x2 (width, height, unit `px`) with a lock-aspect toggle, shown inline in the layer options
  instead of a dialog. No stepper. Resize handles on canvas stay.

### 7. Design sheet number fields

- `app/DesignControls.kt:250` (`DesignNumberField`, `BasicTextField`); callers `app/DesignSheet.kt:330-338` (X, Y, W, H, rotation, radius, opacity) and `:402` (`PanelGrid`, same fields in the side panel).
- Flow: Design / Properties sheet and tablet side panel, Frame section.
- Edits: selected layer box, rotation, corner radius, opacity percent.
- Already settable elsewhere: yes. Handles and gestures for position, size and rotation. (Opacity slider elsewhere not verified.)
- Proposal: **ScrubField** x7 (X, Y, W, H in `px`; rotation in `deg`; radius in `px`; opacity in `%`, 0..100).
  Replace `DesignNumberField` with the shared ScrubField; same layout. Opacity and radius are ScrubFields too, not
  sliders. Tap-to-type remains secondary, so `DesignNumberField`'s keyboard path is replaced by the ScrubField's,
  not removed.

### 8. Layer menu frame size

- `app/LayerMenu.kt:225` (`inputItem`, rendered by `app/ChromeMenu.kt:286` `MenuInput`).
- Flow: layer long-press menu, Layout section, frame layers only.
- Edits: the frame's "W x H", parsed from free text split on `x`, comma or space.
- Already settable elsewhere: yes. The frame resize handle (the code comment calls this the "numeric twin").
- Proposal: replace the free "W x H" text with **ScrubField** W and H (unit `px`) plus size presets
  (canvas, 1:1, 4:5, 16:9, 9:16) as a menu list. The frame resize handle stays. The free-text parser (split on `x`,
  comma or space) goes away.

### 9. Settings: GitHub token (TEMPORARY)

- `app/SettingsScreen.kt:320` (`PredictionReportsRow`).
- Flow: Settings, prediction reports. Its own KDoc says TEMPORARY.
- Edits: a pasted GitHub personal token (masked) used to file stroke-prediction rankings as issues on
  `HereLiesAz/Graffux`.
- Already settable elsewhere: no, but the feature is a developer diagnostic.
- Proposal: drop the feature from release builds; if it must exist, gate it to debug builds or send
  reports through a server-side relay (the repo has `workers/`) so no user token is needed.

### 10. Text layer font name

- `ed/TextEditDialog.kt:122`.
- Flow: text layer edit sheet.
- Edits: any Google Fonts family name, resolved by `GoogleFontCache`.
- Already settable elsewhere: no, but it is a lookup, not content.
- Proposal: a scrolling font picker rendered in each font (curated list of popular Google Fonts plus
  recents). Typos in this field fail silently today.

### 11. Brush Studio name

- `ed/BrushStudioWindow.kt:124`.
- Flow: Brush Studio window (custom brush authoring).
- Edits: `draft.name` of a custom brush.
- Already settable elsewhere: no.
- Proposal: auto-generate ("Brush 4", or a descriptor from its params). Rename is rarely worth a
  keyboard; if needed, pick from a short adjective list.

### 12. Brush-set rename

- `ed/CustomBrushesWindow.kt:89` (inside an `AlertDialog`, state at 78 to 79).
- Flow: Custom brushes window, imported set menu, "Rename brush set".
- Edits: an imported set's display name (128 characters).
- Already settable elsewhere: the set arrives with its own name from the import.
- Proposal: drop rename; the imported name stands. Duplicate-name collisions get an auto suffix.

### 13. Palette name (create and rename)

- `ed/NamedPalettePanel.kt:123` (`PaletteNameField`; used at 62 for Create and 108 for Rename).
- Flow: colour picker, named palettes.
- Edits: palette name (bounded by `NamedPalette.MAX_NAME`).
- Already settable elsewhere: no.
- Proposal: create immediately as "Palette 3"; drop Rename. The swatches identify a palette, not its name.

### 14. Saved mix rename

- `ed/SavedMixesStrip.kt:245` (`RenameRow`, wired at 164).
- Flow: palette mixer, saved mixes strip.
- Edits: a saved colour recipe's name.
- Already settable elsewhere: mixes already carry a generated colour name (the strip shows
  `r.name`, with an approximation mark).
- Proposal: drop rename; keep the generated colour name.

### 15. Layer rename

- `app/LayerMenu.kt:72` (`inputItem`, `MenuInput` at `app/ChromeMenu.kt:291`, a `BasicTextField`).
- Flow: layer long-press menu, "Rename".
- Edits: the layer's name (`onLayerRenamed`).
- Already settable elsewhere: no, but layers are auto-named on creation.
- Proposal: keep auto-names ("Photo 2", "Text: first words of content", "Shape 3"), drop Rename. If
  ordering matters, drag to reorder. Removing item 8 and this one removes the `MenuRow.Input` type and
  the `BasicTextField` in `ChromeMenu.kt` entirely.

### 16. Save project name

- `ed/SaveProjectDialog.kt:50`; mounted at `app/MainActivity.kt:2141`.
- Flow: Save a copy.
- Edits: file name passed to `CreateDocument` (sanitised by `ProjectFile.sanitizeName`).
- Already settable elsewhere: yes. The system file picker the dialog opens next has its own filename box.
- Proposal: drop the dialog; launch the picker with the current name as the default
  (`ProjectFile.suggestedFileName`).

### 17. Project gate name

- `ed/ProjectGateDialog.kt:112`; mounted at `app/MainActivity.kt:2466`.
- Flow: first-run / new project gate.
- Edits: the new project's name.
- Already settable elsewhere: `gate.defaultName` already exists and the "Draw" path uses it without asking.
- Proposal: remove the field, always use the default (date-based name); keep "Import images" and "Load".

### 18. Store: restore with purchase code

- `ed/StoreWindow.kt:757` (`RestoreCodeDialog`; state at 285).
- Flow: Store, restore a card purchase (`cs_...` code or the success link).
- Edits: a one-off token to prove a purchase.
- Already settable elsewhere: Play restore and "restore purchases" exist alongside.
- Proposal: "Paste code from clipboard" button, or have the success link open the app directly
  (App Link deep link carrying the code). No typing.

### 19. Figma file link

- `ed/FigmaWindow.kt:70`.
- Flow: Figma window, after connecting.
- Edits: a Figma file URL or key.
- Already settable elsewhere: no.
- Proposal: "Paste link" button (clipboard), or accept the link as an Android share target
  (`ACTION_SEND` text) from the Figma app. No field.

### 20. Figma personal access token

- `ed/FigmaWindow.kt:167` (`ConnectSection`, masked).
- Flow: Figma window, connect.
- Edits: a Figma personal access token.
- Already settable elsewhere: no.
- Proposal: use Figma OAuth in a Custom Tab. Interim: "Paste token" button reading the clipboard once.
  If neither is acceptable this is a credential exception, but it is better as paste than as a field.

### 21. Store search

- `ed/StoreWindow.kt:298`.
- Flow: Store catalogue, "Search brushes, colour grades, filters...".
- Edits: the catalogue query.
- Already settable elsewhere: the catalogue also lists results by default.
- Proposal: category and tag chips (Brushes, Colour grades, Filters, Free, Owned) plus sort. This is
  the weakest removal because a large catalogue wants search; if the owner allows one search box, this
  is the one that is easiest to defend.

### 22. Text layer content

- `ed/TextEditDialog.kt:113`; opened from `app/MainActivity.kt:2014` (auto-opens for a new text layer, `autoEditTextLayerId`).
- Flow: text layer edit sheet.
- Edits: the actual words of a text layer.
- Already settable elsewhere: no, and no non-keyboard alternative exists for arbitrary text.
- Proposal: **keep (exception)**: the typed string is the user's content, not a setting.

## Shared wrappers and what deleting them removes

| Wrapper | Defined | Removing its callers deletes |
|---------|---------|------------------------------|
| `MenuRow.Input` / `MenuInput` / `inputItem` | `app/ChromeMenu.kt:63, 97, 286` | item 15 (rename), and item 8 once it moves to ScrubField, then the whole row type |
| `DesignNumberField` | `app/DesignControls.kt:222` | nothing: item 7 migrates to ScrubField; its commit/focus logic moves into ScrubField |
| `HexColourField` | `ed/TouchColorHex.kt:54` | item 3, `parseHexColor`, `hexFieldColor`, the hex rest timers |
| `PickerNumericChannel` | `ed/TouchColorPicker.kt:293` | nothing: item 2 migrates to ScrubField |
| `NumberField` | `ed/TransformPanel.kt:136` | nothing: item 1 migrates to ScrubField |
| `PaletteNameField` | `ed/NamedPalettePanel.kt:122` | item 13 |

## Recommendation

Genuine exceptions, in order of strength:

1. **Text layer content** (item 22). The only field that is user content and cannot be replaced.
2. **Store search** (item 21), only if the catalogue is large enough that chips cannot cover it. On thin ice.
3. **Credentials** (items 18 to 20). Not fields to keep: convert each to a "Paste from clipboard"
   button (or OAuth for Figma) so no keyboard is shown. If the owner refuses that, they are the next
   exceptions, but they are one-time connect flows, not editing surfaces.

Everything else (21 of 22 surfaces, counting the three credential ones as convertible to paste buttons) becomes a
ScrubField (numeric values), a picker, a preset list, a paste button or an auto-generated name, and in most cases the same
value is already settable another way. No slider, knob or stepper is proposed anywhere. Doing items 1 to 8 first
converts about 21 runtime inputs to ScrubFields (items 3 and 4 are removed or reduced to paste) and collapses the
numeric wrappers into one shared component. Items 11 to 17 (names) become auto-generated; if the owner
later wants renaming, a single long-press "rename" using the system's own text UI is the least
invasive thing to reintroduce.

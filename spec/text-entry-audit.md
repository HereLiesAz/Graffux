# Text-entry audit

Owner rule: the app should have basically no text-entry fields; the few exceptions are on thin ice.
This audit inventories every surface on `origin/main` that opens a keyboard or accepts typed text,
says what each edits, whether the same value is already settable another way, and proposes a
replacement. It changes no code.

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
| 1 | Transform panel numeric fields (7) | Remove; sliders and canvas gestures already exist |
| 2 | Colour picker numeric channels H/S/B/R/G/B (6) | Remove; the wheel/sliders set them |
| 3 | Colour picker hex field | Remove (or read-only copy chip) |
| 4 | Palette mixer "Match hex" | Remove |
| 5 | Extension params: number / colour / text | Replace with slider / picker / preset list |
| 6 | Shape size dialog (width, height) | Replace with stepper or resize handles |
| 7 | Design sheet number fields (X/Y/W/H/rotation/radius/opacity) | Replace with scrub-to-adjust values |
| 8 | Layer menu "frame size" input | Remove; resize handle plus presets |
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
- Proposal: delete the numeric fields. Keep the panel as sliders with a "reset" tap per row, and add
  snap detents (0, 45, 90 degrees; 100 percent) so precision does not need a keyboard.

### 2. Colour picker numeric channels

- `ed/TouchColorPicker.kt:302` (`PickerNumericChannel`, invoked at 244 to 254: H, S, B, Red, Green, Blue).
- Flow: colour picker sheet, advanced numeric block.
- Edits: the current brush colour by channel value.
- Already settable elsewhere: yes. The wheel, brightness and the same picker's other controls, recents,
  named palettes, mixer and eyedropper all set the same colour.
- Proposal: drop the numeric block. If channel precision matters, six one-finger sliders with a live
  readout, no keyboard.

### 3. Colour picker hex field

- `ed/TouchColorHex.kt:102` (`HexColourField`, mounted at `ed/TouchColorPicker.kt:256`).
- Flow: colour picker sheet.
- Edits: the current brush colour from `#RGB`, `#RRGGBB` or `#RRGGBBAA` text.
- Already settable elsewhere: yes (same as 2).
- Proposal: replace with a read-only hex chip. Tap to copy; optionally a "Paste colour" button that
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
- Proposal: remove the `number`, `text` and `color` control types from the schema or render them as
  slider (min/max/step required), existing colour picker, and a fixed `choice` list. Validate schemas
  at install time so a store extension cannot reintroduce a keyboard.

### 6. Shape size dialog

- `ed/ShapeSizeDialog.kt:58` (width or line length) and `:67` (height); opened from `app/MainActivity.kt:1972`.
- Flow: layer options, "Shape size".
- Edits: shape width and height in pixels (digits only, 4 characters).
- Already settable elsewhere: yes. The shape has resize handles on canvas.
- Proposal: remove the dialog. Replace with a +/- stepper pair with long-press repeat and a lock-aspect
  toggle, or drop the entry point and rely on handles.

### 7. Design sheet number fields

- `app/DesignControls.kt:250` (`DesignNumberField`, `BasicTextField`); callers `app/DesignSheet.kt:330-338` (X, Y, W, H, rotation, radius, opacity) and `:402` (`PanelGrid`, same fields in the side panel).
- Flow: Design / Properties sheet and tablet side panel, Frame section.
- Edits: selected layer box, rotation, corner radius, opacity percent.
- Already settable elsewhere: yes. Handles and gestures for position, size and rotation. (Opacity slider elsewhere not verified.)
- Proposal: turn each field into a scrub value (drag the label horizontally to change, tap for +/- 1,
  long-press to reset). Same layout, no IME. Opacity and radius become sliders.

### 8. Layer menu frame size

- `app/LayerMenu.kt:225` (`inputItem`, rendered by `app/ChromeMenu.kt:286` `MenuInput`).
- Flow: layer long-press menu, Layout section, frame layers only.
- Edits: the frame's "W x H", parsed from free text split on `x`, comma or space.
- Already settable elsewhere: yes. The frame resize handle (the code comment calls this the "numeric twin").
- Proposal: remove. Offer size presets (canvas, 1:1, 4:5, 16:9, 9:16) as a menu list.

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
| `MenuRow.Input` / `MenuInput` / `inputItem` | `app/ChromeMenu.kt:63, 97, 286` | items 8 and 15, then the whole row type |
| `DesignNumberField` | `app/DesignControls.kt:222` | item 7, plus its commit/focus logic |
| `HexColourField` | `ed/TouchColorHex.kt:54` | item 3, `parseHexColor`, `hexFieldColor`, the hex rest timers |
| `PickerNumericChannel` | `ed/TouchColorPicker.kt:293` | item 2 |
| `NumberField` | `ed/TransformPanel.kt:136` | item 1 |
| `PaletteNameField` | `ed/NamedPalettePanel.kt:122` | item 13 |

## Recommendation

Genuine exceptions, in order of strength:

1. **Text layer content** (item 22). The only field that is user content and cannot be replaced.
2. **Store search** (item 21), only if the catalogue is large enough that chips cannot cover it. On thin ice.
3. **Credentials** (items 18 to 20). Not fields to keep: convert each to a "Paste from clipboard"
   button (or OAuth for Figma) so no keyboard is shown. If the owner refuses that, they are the next
   exceptions, but they are one-time connect flows, not editing surfaces.

Everything else (23 of 25 call sites, counting the three credential ones as convertible to paste buttons) can go with
sliders, scrub values, steppers, pickers, presets or auto-generated names, and in most cases the same value is
already settable another way. Doing items 1 to 8 first removes about 21 runtime inputs and several wrapper
composables with no loss of capability. Items 11 to 17 (names) become auto-generated; if the owner
later wants renaming, a single long-press "rename" using the system's own text UI is the least
invasive thing to reintroduce.

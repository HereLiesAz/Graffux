# Design tokens and selection marks

`core/design/.../theme/Tokens.kt` (`Gx`) holds the only spacing, corner, type, icon, touch-target and stroke values that chrome
draws with. A new number belongs there first.

| Token | Values | Used for |
| --- | --- | --- |
| `Gx.Space` | `s2 s4 s8 s12 s16 s24` | padding, gaps, `Spacer`, stroke-like widths of 2dp |
| `Gx.Hit` | `Min` 48dp, `Large` 64dp | every touch target; `forScale` picks the larger at font scale 1.5 or with big controls |
| `Gx.Type` | `Label` 12sp, `Body` 14sp, `Title` 16sp (+ line heights) | every `fontSize` in chrome |
| `Gx.Corner` | `Panel` (square), `Control` (2dp), `Pill` (50%, fully round) | every rounded shape; `Pill` is for the rails and the top bar only, every other panel and menu is `Panel`; discs and knobs stay `CircleShape` |
| `Gx.Icon` | `Small` 18dp, `Medium` 20dp | inline glyphs |
| `Gx.Strokes` | `hair` 1dp, `heavy` 2dp (3 and 4 in high contrast via `LocalStrokes`) | borders and rules |
| `Gx.Mark.Selection` | ring `width` 2dp, `offset` `Gx.Space.s2`, drawn in `onSurface` ink | live selection and linked layer ring |
| `Gx.Mark.Badge` | `size` 16dp disc, `MAX_COUNT` 99 (`99+` above); `Label` type, `Ink` on `Ground` | rail count badge (not a target, so no `Gx.Hit`) |
| `Gx.Axis` | `X` solid, `Y` dashed 6on/4off, `Z` dotted 2on/4off, all 2dp (`AxisStroke`) | axis chip and rotation gizmo legs |
| `Gx.Puck` | `Size` 40dp face in a `Gx.Hit.Min` target, `Inset` `s16`, `FadeMillis` 150, `RecedeDelayMillis` 1500 | summoned puck (stages 4, 8) |
| `Gx.Surface` | `SummonedAlpha` 0.97 | summoned surfaces (stages 8, 10, 11) |

`Gx.Puck` and `Gx.Surface` are defined ahead of their stages (`spec/chrome-restructure.md`, token ledger) and are not read yet.

## The sweep

Spacing literals on the 4/8 grid map to `Gx.Space`; off-grid padding and gaps (6, 10, 14, 18, 20) snap to the nearest grid value.
Sheet rows that were 44dp or 36dp tall are `Gx.Hit.Min`. Type of 13sp joins 14sp, 15sp joins 14sp, 17 and 18sp join 16sp.
Pill and 6dp corners are `Gx.Corner.Control`; the bottom-sheet shape is square. The ad-hoc `Color(0x...)` literals are now
palette roles with an alpha (`Ink.copy(alpha = ...)`, `Graphite900.copy(alpha = ...)`).

Left as numbers on purpose, because they are geometry and not chrome:

- canvas and gesture math (`.dp.toPx()` hit radii, grab radii, wheel hub/band sizes, the curves grid, drawn knobs and swatches);
- glyph and logo art (`RailIcons`, including the logo mark's two brand colours, `LogoMark`);
- the rail designer preview's 150 x 260dp schematic;
- user-choosable swatches (background colour dialog, text colour list) and the paint-mixing board's paper tone, which are
  content colours, not theme colours;
- typography scale entries in `SettingsTypography` whose line heights are not in `Gx.Type` (20 and 17sp lines), and display
  sizes of 20sp and above (axis glyph, headline);
- `FullWidthButtonHeight` (48dp, `Gx.Hit.Min`): a minimum for inline card actions that `GraffuxButtonUiTest` pins at large font scale.
  The card action rows are the one place a target is below 48dp; it is listed as open work.

## Selected state is never colour alone

Rotation axes and selection marks follow the same rule. The axis chip draws a stroke under its letter and the gizmo legs use the
same pattern (X solid, Y dashed, Z dotted); the three greys are only a secondary cue. A live selection or linked layer takes the
`Gx.Mark.Selection` ring in `onSurface` ink, and the Select group's saved-selection count is a `Gx.Mark.Badge` disc.

Every selected-state fill (`primary.copy(alpha = ...)`) carries a shape:

- list rows, tabs and cards use `Modifier.selectedBar(selected)`, a 4dp leading ink bar;
- choice chips use `GraffuxChoiceChip`: a leading check mark, a heavy border and an `onPrimary` label;
- the pack and set wheels fill the committed wedge and also outline it at `Gx.Strokes.heavy`; a provisional wedge is a
  hairline outline only.

`SelectedMarkUiTest` (core:design) proves the bar and the check render; `PaletteTest` checks that `onSurface` and `primary`
text read at 4.5:1 on every translucent selected fill (alpha 0.16 to 0.28 over each surface role, in both themes).

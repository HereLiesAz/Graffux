# ARCHITECTURE.md

Companion file mandated by `_AGENTS.md` and `AGENTS.jules.md`. Holds what shouldn't live in
a prompt: module boundaries, invariants, current version, and decisions with their reasons.
Read before proposing structural changes. Never recalled — opened.

---

## Current version

- App version: `versionMajor.versionMinor.versionPatch`, computed from `version.properties`
  and bumped by the release workflow, not by the build — do not hardcode a snapshot of it here,
  it drifts on the next release. See `CLAUDE.md`'s "version.properties and versionCode" section
  before touching that file or this one.
- Kotlin, AGP, Compose and the other toolchain versions: `gradle/libs.versions.toml` (not repeated here, so
  they cannot drift); the NDK is `graffux.ndkVersion` in `gradle.properties`.
- `AzNavRail` (`com.github.HereLiesAz.AzNavRail:aznavrail`): pinned in `gradle/libs.versions.toml`
  (`azNavRail`). Used only for its About reader (`app/.../AboutReader.kt`); every rail, menu, sheet
  and window is Graffux's own, so no rail-library version floor applies.

---

## Module boundaries

| Module | Responsibility |
|---|---|
| `:app` | The Graffux application shell — `MainActivity`/`GraffuxApp` host Graffux's own rails (`ToolRail`, `LayersRail`), carousel and the shared editor. Only this module is Graffux-specific (`com.hereliesaz.graffux`). |
| `:feature:editor` | The editor: `EditorReducer`, `EditorViewModel`, canvas, panels, brush/stroke engine, export, dialogs/windows (Curves, Figma, Reference, Gallery, Store, etc.). |
| `:core:common` | Models (`Layer`, `EditorUiState`, `GraffitiProject`), pure ops (`LayerListOps`, `LinkOps`), serialization, the `azphalt` extension format's Android-free types (`AzphaltManifest`, `CubeLut`, `TrustStore`). |
| `:core:domain` | Repository interfaces. |
| `:core:data` | Project + settings persistence, the `azphalt` runtime: `AzpInstaller`, `ExtensionRepository`, `ExtensionStateStore`/`ExtensionStateProvider` (state-reporting persistence and its exported, read-only `ContentProvider` — `spec/state-reporting.md`), and the Chicory-based sandboxes (`JsSandbox`, `WasmSandbox`). |
| `:core:ml` | Host-side ML runtime (ONNX Runtime Android). `DepthEstimator` / `OnnxDepthEstimator`: bitmap (or a region of it) in, `DepthMap` out (raw relative inverse depth; `normalized()` and `resampledTo()` helpers), run off the main thread and cancellable. The letterbox/alpha/tensor math lives in `DepthPipeline` with no `android.*` so it is JVM-tested. Only ever handed weights that `:core:data`'s `ModelAssetCache` verified. |
| `:core:design` | Design system: monochrome theme and `Gx` tokens, `AppStrings`, reusable components (the adaptive tool-surface containers in `AdaptiveSurfaces.kt`, `AdjustmentsPanel`, `ConfirmDialog`, etc.). |
| `:core:nativebridge` | JNI bridge to the native (GLES/wgpu) world used by Liquify (`LiquifyEngine`, `ImageWarper.cpp`), drawing, and GPU compositing. Hosts the GPU stamp engine behind `StampEngine.h`: the adapter over the wgpu engine (the Vulkan and OpenGL ES engines were retired). |
| `core/wgpu-engine` | Not a Gradle module: the Rust crate of the wgpu GPU stamp engine (WGSL compute), built by cargo from `:core:nativebridge` (Android, arm64-v8a and armeabi-v7a) and `:desktop` (host). Exposes a C ABI for the C++ adapter and JNI for `core:engine`'s `WgpuStampEngine`. |
| `:core:engine` | The azphalt stamp-brush engine as pure Kotlin Multiplatform math/data (`BrushStamps`, `AzphaltBrush`, `BrushSensorDynamics`, `TileGrid`, `DirtyRegion`, ...), zero Android dependency, targeting both `androidMain` and `jvm("desktop")`. `:core:common` depends on this under the same package name. Its `jvmShared` source set (Android + desktop) holds the JNI wrapper of the wgpu engine. |
| `:desktop` | The real Graffux desktop app (Linux/Windows, Compose Multiplatform) — not published from this table's other modules, but a third consumer of `:core:engine`'s shared math alongside Android Graffux and GraffitiXR. See `DESKTOP.md`. |

`:core:*` and `:feature:editor` keep the `com.hereliesaz.graffitixr` namespace — they are the
shared single source of truth also consumed by [GraffitiXR](https://github.com/HereLiesAz/GraffitiXR),
which adds AR on top of the same editor stack, AND by `:desktop` in this same repo. A change to
any `:core:*` or `:feature:editor` file is a change to GraffitiXR too, whether or not this repo's
CI can see that — and, for `:core:engine` specifically, a change the desktop app's own `commonTest`
suite in this repo *does* see, since it runs the identical brush-math tests against both targets.

---

### Host ML runtime (depth)

`onnx` assets with `role: "depth"` are consumed on-device by the host. Two pieces, deliberately split:

- `ModelAssetCache` (`:core:data`, owned by `ExtensionRepository.modelAssets`): fetches the manifest's
  `remoteUrl` into `filesDir/models/<ext>/<sha256>.bin`, resumable (`.part` + `Range`), atomic
  (rename after verification), with a `StateFlow` of progress. It refuses to download without a valid
  `sha256-<hex>` `checksum`, checks `byteSize` and the digest before the rename, and `verifiedFile()`
  re-checks the digest before handing a file out. A `files[]` bundle (Depth Anything V3: `model.onnx`
  + `model.onnx_data`) goes to `<ext>/<bundleId>/<name>`: every member validated before any byte is
  fetched, downloaded and verified one by one into `<bundleId>.part/` (Range per member), and the
  directory renamed into place only when all are good, so the visible directory is never partial;
  `verifiedFile()` returns the `.onnx` member. Install paths in `EditorViewModel` kick it off after an
  install, and `retryModelDownloads()` runs on every `ON_START` of the main activity for installs still
  pending (unverified, not known unfetchable, not downloading);
  `ExtensionRepository.depthModelFile(preferredId)` / `readyDepthModel()` are the only ways to obtain weights.
- `OnnxDepthEstimator` (`:core:ml`): takes that file plus a `DepthModelSpec` that
  `DepthModelSpecs.fromAsset` builds from the manifest's `io` block, so nothing is hard-coded to one
  model: input name, rank 4 or 5 (views axis of 1), fixed (letterboxed) or dynamic size (multiple of
  N, long side capped at 518, floor 56, no upscaling), colour order, layout, `mean`/`std` or
  `scale`/`bias`, the depth output among several (only it is requested), and polarity. Output is
  always `DepthMap` = relative inverse depth, larger = nearer, finite; a depth-valued model (V3) is
  inverted (`DepthPipeline.toNearerLarger`). `OnnxDepthEstimator.forAsset(file, asset)` wires the two.
  A float16-input graph is fed half precision. Which spec fields come from the spec and which from
  `decode`/`params` conventions: spec/package-format.md § 2.6.1. ONNX Runtime was chosen over LiteRT
  because the listings ship `.onnx` graphs; LiteRT cannot load ONNX. Cost: about +12.9 MB per-ABI
  download (arm64-v8a), see #726; this change adds no dependency.

Nothing paints or displays depth yet; the relief surface builds on `DepthEstimator`.

## Invariants

1. **MVI, one reducer.** All editor state transitions go through `EditorIntent` →
   `EditorReducer.reduce` (`feature/editor/.../EditorReducer.kt`), a pure function with no
   Android dependencies — it's unit-tested in isolation (`EditorReducerTest.kt`).
   `EditorViewModel` is where every side effect (history, persistence, coroutines)
   lives; the reducer itself must never gain one.
2. **`EditHistory` snapshots layers, not bitmaps.** Undo/redo pushes `EditorUiState.layers`
   with bitmaps stripped; `LayerStore`'s cached base+stroke data is what a restore rebuilds
   pixels from. A destructive async operation (merge, flatten, duplicate) must bracket its
   work in `EditorIntent.SetLoading(true/false)` — the loading state blocks input for the
   duration, closing the window where an Undo tap could race the in-flight composite.
3. **`version.properties` is never reverted, restored, or `git checkout`-ed.** The Gradle
   build never increments it; `HereLiesAz/workflows`' Android release workflows compute
   `versionCode` (highest of the file and every code Play has accepted, + 1) and record it back on
   the default branch with a `[skip ci]` commit. See `CLAUDE.md`.
4. **Rail highlighting has one source of truth.** `activeRailClassifiers()` in
   `MainActivity.kt` is the single place that decides which rail-item ids are "active"; `ToolRail`
   reads it as `lit` (with `secondaryRailClassifiers()` for `secondary`), so the rail and that
   function cannot disagree. Don't inline a second copy of an active-state condition on the item
   that uses it.
5. **`azphalt` extensions are deny-by-default.** A capability (`canvas`, `color`, `time`, …)
   an extension's manifest didn't request is never mapped into its sandbox — not omitted from
   the WASM import list (that breaks module linking outright, since `quickjs.wasm` declares
   `clock_time_get`/`random_get` as mandatory imports), but replaced with a fixed, non-real
   answer. See `JsSandbox.kt`'s `timeDenyHostFunctions()`. A granted `assets` capability reads
   only the invoking extension's own manifest-listed files, via `ExtensionScopedSandboxHost` /
   `ExtensionAssetReader` (path rules shared with `AzpInstaller`, 4 MiB per-read cap;
   `spec/package-format.md` § 5.1.1).
6. **Layer groups are rows of the layers rail, in depth-first order.** `LayersRail` shows
   `layerRailRows` (`LayerRailPlan.kt`): top-first, each `GROUP` layer immediately followed by its
   whole subtree, with rows under a collapsed group left out (`groupExpanded`). A dragged group
   carries its children. Keep that order so a group's subtree stays contiguous. `EditorReducer.selectLayerRange` walks the same order, so a range select spans the rows between
   two taps even after a layer has been reparented.
7. **A design frame is a layer, and saves as a group.** `LayerType.FRAME` layers are written as
   `layerType: GROUP` plus `OverlayLayer.isFrame` (project.json format 4) so older apps still open
   the file. Frame geometry lives in `FrameOps` (pure, `core/common`); the Frame tool and the
   properties act only through it and `EditorIntent.SetDesignLayers`. `Tool.FRAME` is the last
   `Tool`: strokes persist their tool by ordinal, so new tools are only ever appended. The Vector group contains the Shape/Frame tool (`Tool.FRAME`) and its offered
   `ShapeToolMode` choices. There is no separate Shape rail button. The preference
   (never project data) still selects Frame or an ordinary `VECTOR` shape layer (`ShapeOps`). See `spec/design-tools.md` and
   `spec/shape-tool.md`.
- Drop-downs and tool surfaces over the chrome are placed from the live `ChromeObstacles` registry (`core:design`: `placeDropDown` for anything anchored, `ChromeRunLayer` for sheets, cards and docked panels), never from a hard-coded side, width or count (spec/chrome-layout.md).
- **The rails are drawn from a user layout.** `RailLayout` (`core:common`, pure, versioned, serialisable) says how many rails (0..4), where each sits and which controls it holds; `RailHost.kt` (`ConfiguredRails`) renders it and `RailDesigner.kt` edits it, stored through `SettingsRepository.railLayout` (key `rail_layout_v1`). A control no rail holds is in the menu, so none is ever lost; the default layout is the brush-size rail with the 3D tools rail (`tools3d`) stacked under it; a stored layout is never rewritten to match. See spec/rail-designer.md.

---

## Crash reporting

There is no logcat from the field, so the app reports its own deaths. It sends them through the
same channel and opt-in as the stroke-prediction reports: `PredictionReportRepository.fileIssue`,
authenticated by the GitHub token pasted in Settings. With no token nothing is sent, and the
pending files wait on disk.

- **JVM crashes.** `CrashReporter` (core/common) is the default `UncaughtExceptionHandler`, and it
  is installed first in `GraffuxApplication.onCreate`. It synchronously writes
  `cacheDir/last_crash.txt` (build, device, thread, stack trace, breadcrumbs), then appends logcat,
  then chains to the previous handler.
- **Breadcrumbs.** `Breadcrumbs` (core/common) is a 30-entry ring of notable events: app start,
  project gate save pressed, project created, canvas engine init start/end, calibration start/end
  or stopped, carousel first composition, and save/thumbnail failures. It is mirrored to
  `breadcrumbs.txt` on every record. At launch the previous run's copy moves to
  `breadcrumbs_prev.txt`, so a native crash or ANR, which runs no Kotlin on the way down, still has
  them. Record events per action, never per frame or per touch sample.
- **Native crashes / ANRs.** On the next launch `CrashIssueUploader` reads
  `ActivityManager.getHistoricalProcessExitReasons` (API 30+): `REASON_CRASH`, `REASON_CRASH_NATIVE`
  (with the tombstone's readable strings), `REASON_ANR` (with its trace), and foreground low-memory
  kills. It also reads `NativeCrashHandler`'s `native_crash.txt`.
- **Filing.** `CrashReportPlanner` is pure and unit-tested. It pairs a crash file with its exit
  record so one death is one issue, titles it `[crash] <exception or signal> — <device>, <build>`,
  and caps the body under GitHub's 65,536-character limit. It dedupes by stable keys
  (`exit:<time>:<pid>`, `jvm:<sha>`, `native:<sha>`, the last 64 remembered) and an exit-time
  watermark. A file is deleted only after GitHub accepted its issue.

**First save and GPU calibration.** Calibration's wgpu engines and the canvas's must never exist at
the same time. Project dialog Save/Load call `CalibrationCoordinator.stopForCanvas()`, and so does
every canvas engine factory (`GpuTuningController.stopCalibrationForCanvas()`). It cancels the run
and returns once the step in flight has destroyed its engine. Save does not wait for calibration to
finish, because a run can stall in a driver. The measured steps are kept, and the next dialog
resumes from them. `saveProject`, project creation and thumbnail generation catch `Throwable` (not
cancellation). They log it, record a breadcrumb and raise a "Save failed" popup instead of killing
the app.

---

## Known documentation gaps

`spec/package-format.md`, `spec/store-app.md`, and `spec/state-reporting.md` exist now
(reverse-engineered from the code that implements them), but the first two still reference six
more normative documents that are cited throughout the `azphalt` code and still don't exist
anywhere in this repo: `spec/extension-manifest.md`, `spec/pack.md`, `spec/companion-app.md`,
`spec/mcp-server.md`, `spec/ui-schema.md`, `spec/repository-api.md`. Each is a genuine gap, not a
broken link — the code paths they'd document are real and working. Write them the same way: read
every referencing file first, ground every claim in code, mark anything unconfirmable as a TODO
rather than inventing it.

`spec/package-format.md` and `spec/state-reporting.md` also flag three open questions worth
resolving with someone who has product context, not just code-reading: whether the `bitmap`/`audio`
`Capability` wire values (declared but with no sandbox host-function bridge) are an intentional
future reservation or a gap; whether `JsSandbox.eval()` discarding the QuickJS exception's actual
message (in favor of a generic `RuntimeException`) is acceptable or should propagate more detail;
and whether `EXTRA_REPORT_TOKEN` (`spec/state-reporting.md` § 6) not being spent anywhere in this
codebase is deferred scope or a real gap in the install-report flow.

## Decisions

- **Graffux's own chrome, not a rail library.** `ToolRail`, `LayersRail`, `LogoMenu`, the menu
  panel (`MenuPanel`, `buildMenu`; `ChromeMenu.kt`) and the carousel are this repository's composables (`:app`). AzNavRail was replaced (commit
  `5b8abfce`) and now supplies only the About reader (`AboutReader.kt`). Tool surfaces
  (`ToolSurface`, below) hold anything that is not a rail item.
- **No floating windows on phones or tablets; each tool opens in the container its kind calls
  for.** `core:design`'s `AdaptiveSurfaces.kt` holds five containers (`AnchoredValuePopover`,
  `AppBottomSheet`, `CenteredSheet`, `FullScreenPage`, `DockedPanel`) and `ToolSurface(kind, …)`,
  which picks one by `SurfaceKind` and width class (compact, under 600dp, is a phone; medium and
  expanded are a tablet). Each dialog keeps its own content composable; only the wrapper changed.

  | Kind | Dialogs | Phone | Tablet |
  |---|---|---|---|
  | `VALUE` | ShapeSize, CornerRadius, PolygonSides, VectorStroke | popover by the control that opened it | same |
  | `PICKER` | BlendModePicker, BackgroundColor, LayerOptions | bottom sheet | anchored popover |
  | `FORM` | SaveProject, DocumentSize, AddContent, StoreChooser | bottom sheet, 56dp targets | centred sheet |
  | `EDITOR` | BrushStudio, Curves, BrushTipsManager, CustomBrushes, ColorPicker (SketchTools) | full-screen page | panel docked beside the rails, no scrim |
  | `TIMELINE` | AnimationWindow | full-screen page | docked along the bottom |
  | `BROWSER` | Store, OpenProject, Figma | full-screen page | full-screen page |
  | — | ReferenceWindow | pinned 96dp thumbnail, tap expands to a sheet | docked panel (split view) |
  | — | TextEditDialog | bottom sheet (in-place canvas editing deferred) | bottom sheet |

  None is a separate window (no `Popup`/`Dialog`/`ModalBottomSheet`): they lay out in
  MainActivity's overlay box, register their dismiss with `SurfaceBackStack`, and MainActivity's
  single BackHandler closes the most recently opened one through a `BackLayer` — through the same
  dismiss as the close button, so apply-on-close dialogs still apply. The popover anchor is the
  last press (screen pixels), recorded by `trackSurfaceAnchor` on the Initial pass without consuming or writing
  Compose state, so the stroke path is untouched; every container keeps clear of the chrome registered in
  `LocalChromeObstacles`. Docked panels overlay the canvas edge rather
  than resizing the viewport, so canvas geometry is unchanged. The desktop build keeps its own
  `FloatingWindow` (`desktop/.../FloatingWindow.kt`).
- **Primary toolbar and swipe card.** The editor splits its rail presentation into a fixed top
  row (Colour, menu, 3D/Grid, Eraser, Brush, logo) and the existing handed side rails.
  Colour uses the same 22dp visual footprint as the other glyphs and keeps the 48dp touch target.
  Rail selection faces and layer tiles are 34dp; both pills are 52dp wide, with 48dp touch targets.
  The sheet's drop-down and its settings draw above the rails; the rotation gizmo, windows and
  blocking progress overlay retain their higher priority.
  There is one drop-down, the menu (`SheetDropDown`, hamburger `SheetMenuButton`): it hangs from the menu button next to
  the colour dot, reported through `menuButtonAnchor` into `SideRailAnchors`, and `AnchoredDropDown` places it clear of
  the rails and the top bar. The old Adjust drop-down (`AdjustMenu`, `AdjustState`, `AdjustHost`) and its sliders button are
  gone; its contents are pages and rows of the menu (the mapping is in `spec/chrome-layout.md`). The logo menu opens from
  the fixed right slot.
  **The handed tool rail keeps only the brush-size chip** (`ToolRailSection.SIDE`); every other control it held
  (Fill, Text, the Vector/Selection/Transform/Retouch groups, the complementary grid or axis action, Fit and the 3D
  View pad) is a set or a row of the menu (`menuControlEntries`, `MenuControls`, same labels, highlight, long-presses
  and drags). The rail pill shrinks to the chip, still registers as an obstacle and still reports
  `SideRailAnchors.tools`, so the menus that open beside it (brush, wire-mesh, surface drawings) resolve as before. Picking
  a tool shuts the menu (`afterToolPicked`); a press anywhere outside it shuts it on the first pointer-down
  (an open surface, `LightDismiss` with the menu button as its trigger; `Persistent` for the brush sheet in hand). `COMBINED` (standalone previews) still draws everything on one pill.
  The active layer's 3D state selects the primary slot: flat layers expose 3D setup; 3D layers
  expose the applicable grid. The complementary grid or axis/surface-view action is a row of the menu's View page. The existing reducer and active classifiers remain authoritative. Both side rails
  start below the top row. Brush-pack navigation moves into the bottom swipe card, with
  independently scrolling set and brush columns at compact and expanded heights. The in-hand
  Brush/Eraser toggles that card instead of the radial wheel. Tool Options retains the existing
  hero settings editor via the brush-size pad, and choosing a set does not select a brush. The card has a solid
  rounded surface and drag handle but remains non-modal, preserving the original reason for
  avoiding full-screen tap catchers: touches outside the card must still reach the canvas.
  Existing actions remain in place. The same two-column swipe library now serves effects, options,
  selection, vector and transform groups. More and the brush-size pad open the existing grouped
  settings in a full-width vertical list within the sheet, without scroll-to-select or a carousel.
  Short/half/full detents change the list height, not its presentation. Photo and design retain
  their own bodies. The original carousel implementation below is retained for standalone regression
  fixtures only; it is no longer reachable through the Android editor's sheet.

- **The bottom carousel is an additive quick-pick surface, not a new chrome framework.**
  `BottomCarousel.kt` (`:app`) runs on a **fork of M3's carousel**: material3 `1.5.0-alpha29`'s
  `androidx.compose.material3.carousel` sources, copied into `com.hereliesaz.graffux.carousel`
  with `internal` visibility. Its `NOTICE.md` lists the files, the source and every change. The
  reason for the fork: stock `HorizontalCenteredHeroCarousel` has no medium keyline slot, and it
  shifts its keylines at the list ends. The API for custom keylines (`Carousel(keylineList = …)`,
  `keylineListOf`) is `internal` to material3. With the fork, the strip passes its own centred,
  symmetric keylines (`centredHeroKeylineList` in `CarouselKeylines.kt`): small · medium · HERO ·
  medium · small, in M3's hero proportions. Small is a third of the hero, clamped to 40–56dp;
  medium sits halfway between small and hero. At 411dp that gives 43 · 86 · 129 · 86 · 43dp with
  6dp gaps. The fork's one behavioural change is `pinFocalRange`: no edge shift steps, with the
  pager padded instead, so the first and last items also rest centred. **Re-sync the fork whenever
  material3 is bumped** (see its `NOTICE.md`); detekt excludes that package. Otherwise the strip
  works as it did on stock M3. `maskClip`/`maskBorder` go on each card, and
  `CarouselDefaults.singleAdvanceFlingBehavior` does the snapping: one item per fling, and a slow
  release springs to the nearest item. A haptic `SegmentTick` fires each time a new item takes the
  hero slot under the finger. The row's continuous position comes from the widths the carousel
  gives the composed items (`carouselHeroPosition` in `CarouselKeylines.kt`). Each width is
  weighed from the medium keyline up, so the position is exact at rest. Each card's content is
  inset to its visible mask, which keeps a medium card's star on screen and makes the whole
  visible side card a tap target. **Heights:** small 104dp · medium 136dp · hero 200dp, interpolated
  from each item's laid-out width between the keylines (`carouselCardHeight`), so nothing jumps
  mid-scroll. The row is the hero's height and every card is centred on its middle line; the
  stroke preview sits above and the tabs below. The hero is compact: tip beside name (star in the
  corner) and details on top, then 28dp slider rows, then More at the foot. Card content that
  overflows scrolls vertically, starting at its foot; leftover vertical scroll drags the
  `SheetDropDown` (nested scroll). The card tier comes from the
  laid-out width (`carouselItemDrawInfo` into `carouselTier`), never from the item's index. All of
  these are pure and tested. Tip visuals: installed brushes show their bundled tip
  bitmap (`EditorViewModel.installedBrushTips`, or a rendered round tip if none is bundled); built-in and
  Brush Studio brushes (no tip bitmap) a round dab rendered with the engine's hardness falloff; Ink
  utensils their tip glyph; effects and options their icon. The stroke preview (`BrushPreview`)
  above the hero card always shows the entry in the hero slot, crossfading with its neighbour by
  the row's continuous position (`carouselHeroBlend`, `carouselPreviewAlpha`). Brush stroke
  samples (including installed brush images) sit on a rounded, 72%-opaque `surfaceVariant` backdrop:
  the drawing remains visible over photographs and the backdrop stays translucent. Built-in
  effect tools with no stroke sample remain empty. This is the same preview in the expanded hero.
  **Effect layer previews (`CarouselEffectPreviews.kt`).** `effectPreviewKind`
  sorts each entry: installed LUTs (`LAYER`) show a thumbnail of the active layer with the LUT
  applied; installed azphalt filters and tools (`FALLBACK`) show their card icon or manifest preview
  image, because `AzphaltSandboxHost` gives a contribution no pixel read or write, so it cannot run
  against an off-layer bitmap; the built-in effect tools (Blur, Sharpen, Smudge, Liquify, Dodge,
  Burn, Heal, Clone, Color) are painted strokes and stay on the stroke path (`STROKE`), like
  brushes and Ink. The pipeline is `EffectPreviewEngine`, created by the host and passed in
  `CarouselContent.effectPreviews`. The host re-snapshots the active layer 250ms after its id, bitmap,
  undo/redo counts or loading flag last changed (`updateSource`: downscaled on `Dispatchers.Default` to
  256px on the long edge, owned copy, generation bumped, older thumbnails dropped). `HeroPreview`
  renders LAYER entries within ±1 of the hero ahead of time; each render runs on the background
  dispatcher through `EditorViewModel.previewInstalledLut`, which is `applyInstalledLut`'s own
  `gradeWithInstalledLut` with no commit. Results sit in an LRU of 12 (`LruBitmapCache`) keyed by
  `EffectPreviewKey` (entry key, the entry's `CarouselItemSettings`, snapshot generation) and are
  recycled on eviction, deferred while on screen. `EffectLayerPreview` shows the plain snapshot while
  rendering and crossfades to the result; a settings change re-renders after 100ms. The thumbnail
  is 72dp tall (`EffectPreviewHeight`), aspect-fit with rounded corners, bottom-aligned in the 40dp
  preview slot and growing upward, so the 48dp `PreviewGap` to the card is unchanged. Nothing here
  touches the stroke path. Whatever settles in the hero slot becomes the selection: a drag or fling runs
  the entry's action only for brushes, Ink utensils and effect tools (`carouselAutoActivates`);
  stabilizer, smudge and shape stops need a tap. Tapping a non-hero card scrolls
  it into the hero slot and then runs it. Selection changed elsewhere (rail, undo) re-centres the
  row; a settle never re-runs the already-selected entry (`carouselSettleSelects`), so no loop.
  A section/set/option table (`CarouselTabList`) sits **above** the non-brush
  carousels and runs the same actions as their cards. Undo and Redo are actions in
  a non-scrolling history pill **below the layers rail**, not part of the tool rail. Brushes is stamp brushes only; Ink is `INK_UTENSIL_CATALOG`. Favorites are toggled by
  the star on hero and medium cards and stored as entry keys, in starring order, in
  `SettingsRepository.carouselFavorites` (DataStore key `carousel_favorites`, newline-separated).
  Pages are picked by hand, never inferred from the tool. Everything each page shows is derived in
  `BottomCarouselPlan.kt` (pure, tested).
  **Brush packs** are picked on the tool rail, not in the sheet: the pack wheel (`RailPackWheel.kt`,
  experimental). The rail has the Eraser directly below the Brush; tapping either while it is
  already in hand toggles the wheel, a long-press on either opens it (arming that tool), and
  picking either up from another tool does not (the Brush still opens its sheet). The wheel is a
  half disc whose flat side lies on the rail's edge, centred on the Brush/Eraser pair and opening
  toward the canvas (mirrored when `isRightHanded` is false). Pack names lie radially on spokes
  `PACK_WEDGE_DEGREES` (24°) apart, drawn with `drawText` on a Canvas; the spoke pointing straight out
  from the rail, marked by a pointer, is the active pack. Favorites is the first entry. Drag or fling
  turns it (tick per spoke, bounded ends); a tap commits at once; after a drag the pick commits after
  `WHEEL_DWELL_MS` (1s) at rest; Next pack / Previous pack accessibility actions commit at once. It
  shuts `PACK_WHEEL_CLOSE_MS` (600ms) after a tap or dwell commit, when a stroke starts
  (`StrokeGate.strokeActive`), and on any press off it (`closesPackWheelOutside` on the root, initial
  pass, consumes nothing). Radius `PackWheelMaxRadius` (156dp), shrinking to keep clear of the layers
  rail and the safe area down to `PackWheelMinRadius` (128dp), past which the hub slides along the
  rail. Only the half disc takes touches (the box is clipped to the outline, which hit testing
  follows). A pick sets the sheet's tab (`CarouselUi.withSet`) and opens the brush sheet on it; the
  Eraser erases with the brush in hand, so it shares those packs. After the last pack the ring has a
  tail (`packWheelSlots`, `PackWheelSlots.kt`): an empty place, **Get More**, an empty place
  (`GET_MORE_EMPTY_NEIGHBOURS` per side), then Favorites again. The packs keep their places and
  angles. Empty places draw nothing, have no accessibility node and ignore taps; a drag still turns
  through them. Get More has its own node ("Get more brushes", button, same size as a pack's) and a
  tap or click on it (`routePackSlot`, explicit only: resting on it after a fling just points at it)
  calls `onGetMore` (`openAzphaltStore`, the Browse tab of `StoreWindow`) and hides the wheel with
  `PackWheelState.hideForStore()` (it stays pinned while the brush sheet is up and reopens when the
  Add-ons closes, or on a tap of the tool); the current brush and pack are untouched. Next/Previous pack skip the
  tail. Rotation is a float state read only
  in draw and placement. The brush page therefore has no picker strip: its cards sit at the sheet's
  foot (`CarouselPickerPositionUiTest`), it always shows its cards when open, and a step down from
  the carousel shuts it (`steppedDown(tabListStage = false)`).
  The photo, design, effects and tool-group pages use a scrolling section/set/option
  table (`CarouselTabList`) **above** their controls or cards. Group cells open the
  appropriate set; option cells call existing carousel actions without a wheel dwell.
  `CarouselSetWheel.kt` is retained but unused by the current picker. The Favorites
  and previous-set quick buttons remain gone.
  **Placement and container.** The sheet is a left drop-down, not a bottom sheet. `SheetDropDown` (`SheetDropDown.kt`,
  formerly `CarouselSheet.kt`) hangs from `SheetMenuButton` (the start of the top bar, the mirror of the logo; the
  bar reserves its slot with `EditorTopBar(sheetButtonSlot)`). The button reports its screen bounds into `sheetAnchor`
  and the card is placed by `AnchoredDropDown` / `placeDropDown` from the `ChromeObstacles` registry alone, preferring below
  the button, so it avoids every rail, the top bar, docked panels, toolboxes and any registered rail whatever the layout.
  The body is laid out against the screen's height as before (its detents are fractions of it); the card shows as much
  as the room allows and scrolls the rest. There is no drag handle, scrim or inset: it shuts by its stage controls, the
  button, a press outside it (the root open-surface observer; see spec/chrome-layout.md) or back. It is composed only while open: it opens from the rail (Brush,
  the Retouch group, Tool Options) or the button, never from a pill or strip left along an edge. The sheet's
  open state lives in `CarouselUi`, held by `remember`. Only the card's own pixels take touches, so the canvas keeps its
  strokes while it is open. It is the only drop-down of its kind: opening another menu makes its mode pages make way (`otherMenuOpen`, `afterOtherMenuOpened`). `SheetDropDownUiTest`, `MenuControlsUiTest`, `MenuPhotoPageUiTest` and `SheetDropDownWiringTest` cover it. The `properties_placement`
  preference's old `bottom_sheet` value reads as the drop-down.
  The areas dropdown's "Carousel" toggle still removes it entirely.
  **More grows the hero (`CarouselHeroExpanded.kt`).** "More" grows the card; there is no Tool Options window. The
  hero card grows in place (M3 Expressive `defaultSpatialSpec`), from its own size to 1.5x as wide
  and up over where the stroke preview rests. The preview is always `PreviewGap` (48dp) above the
  hero card: at rest in the carousel column, and, while the card is grown or growing, lifted onto
  the expanded card's page. There it is placed in the same layout pass as the card, from the one
  animation's progress, so it rides above the card frame by frame and is never hidden behind it or
  the neighbours. The carousel's own copy hides while `HeroExpansion.progress > 0`, and the lifted
  copy still crossfades and draws each item at its own settings. It shows `heroSections` (`CarouselHeroSections.kt`): every setting
  of that item, under small section headers, with segmented buttons for enums, compact sliders, and
  switches. Brush (Size, Flow/Opacity, Softness); Smudge (mode, Strength, Load, Smudge opacity, and
  Sample radius in Dulling); Wet mix (charge decay, dilution, pickup, pigment mixing); Sampling
  (carry alpha, sample merged); Stabilizer (level, and the algorithm while it is on); Selection
  (threshold for Automatic, and feather while a selection exists). Per-item fields edit the item's
  own settings; the rest edit their one global value. The card scrolls if it overflows. It is drawn by
  `ExpandedHeroLayer`, composed right after the carousel's `Box`, inside the same `if (carouselOnScreen && sheetOpen)` block (`MainActivity.kt:1308`), so it draws in front of the sheet and overlaps the neighbouring cards without the carousel reflowing, and
  never pushes the tabs. `HeroExpansion` is shared by both pages: the carousel publishes its content
  and the hero's anchor to it. It closes on Less, on a second More, on Back, when another card takes
  the hero slot, when a stroke starts, or when the carousel leaves the screen.
  **Tool Options is the card.** The Tool Options window (`ToolOptionsWindow`) and the brush-size
  pad's `SizePickerDialog` are gone. A tap on the brush-size pad calls `openToolOptionsCard`. That takes `toolOptionsTarget`: the page and key of the item in hand
  (Brushes, Ink or Effects), or else the lit option stop (a selection shape, a stabilizer stop). It
  shows the carousel, opens the sheet, switches to that page, and calls `HeroExpansion.request`,
  which grows that card once it rests in the hero slot. Pressed again, it shrinks the card. The
  Options page's old "All options" card is removed,
  since every card's More now shows all of its settings.
  **Collapse while drawing.** `SheetDropDown(hiddenForDrawing = { drawingUiHidden })` reads the
  "UI hidden for drawing" flag (see the rails entry below) in the sheet, not in the page, so a stroke
  does not recompose the carousel. While it is true the sheet is shown shut
  (`carouselSheetShownOpen(userOpen, hiddenForDrawing)`): it disappears with no animation. It stays
  shut for `DRAWING_UI_RETURN_DELAY_MS` (750ms) after the stroke ends or is cancelled, then comes
  back (`REOPEN_MS`, 120ms). The stroke never writes
  `CarouselUi.sheetOpen`, so a sheet the user had shut stays shut. Unlike the rails, it reopens.
  **Per-item settings (`CarouselItemSettingsPlan.kt`).** Each stamp brush, Ink utensil and effect
  tool owns a `CarouselItemSettings` (Size, Flow, Opacity, Softness and, for Smudge only, Strength).
  These are kept by entry key in `SettingsRepository.carouselItemSettings` (DataStore key
  `carousel_item_settings`, tab/newline records). `EditorViewModel` holds them in memory, loads them
  lazily, and writes them back after a 300ms debounce. The live `EditorUiState` fields are only the
  settings of the item in hand. `activeCarouselSettingsKey` derives that item from editor state, so a
  pick from the rail counts too. `CarouselItemSettingsSync` (pure) then does
  two things. When the key changes it *applies* the item's saved settings, or its preset from
  `carouselItemDefaults`; `applyCarouselItemSettings` shows no size HUD. When the live values change
  under the same key (a hero slider, Tool Options, the size HUD) it *saves* them as that item's.
  A hero slider on an item not in hand writes only that item's stored settings. Hero sliders and the
  stroke preview read each entry's own settings (`CarouselContent.itemSettings`). Smudge-mode cards
  edit Smudge's Strength. Options (stabilizer, wand threshold) remain global. Migration: the first
  item in hand this session with nothing saved *adopts* the live (formerly global) values. Every
  other item starts from its preset. So the brush in hand does not change on upgrade, and the
  presets are not flattened into one value.
  **Rail.** The old Undo · Fit · Redo row is gone. Fit is a row of the menu's View page
  (`ctl.view.fit`) that is present only while the view has moved or the 3D camera is off its default. Undo and Redo live only at the ends of the tab
  row; with the sheet shut there is no undo/redo button (gestures only).
- **The rails get out of the way while a stroke is painted (`DrawingUiHidden.kt`, `:app`).** The
  source is `StrokeGate.strokeActive`, the snapshot-state flag the drawing surfaces already set on
  stroke start and clear on end, cancel (second finger) and dispose; pan/zoom never set it. Nothing
  reads it directly: `rememberDrawingUiHidden` (`DrawingUiHidden.kt`) derives the "UI hidden for
  drawing" flag from it, true during a stroke and for `DRAWING_UI_RETURN_DELAY_MS` (750ms, the one
  constant to tune) after it ends. A stroke that starts inside that hold cancels the pending return
  (`collectLatest` drops the `delay`), so nothing flickers back between strokes. The rails and the
  carousel sheet read only that flag. The rails and menus are ghosted by `ShownWhenNotDrawing`
  (below); the four-finger `hideUiForCapture` gate (`MainActivity.kt:1340`) skips the whole chrome block (tool rail, layers rail, logo menu and the rest of it), and a small button, or system Back, brings it back.
  Nothing is added to the pointer path; the UI just observes the flag.
  **Ghosted, not gone.** The chrome MainActivity wraps in `ShownWhenNotDrawing` (rails, rail menus,
  logo menu) and the editor's `HiddenWhileDrawing` (nib-angle dial) go through `GhostWhileDrawing`
  (`feature/editor/ChromeHidden.kt`): while hidden they fade in `CHROME_FADE_OUT_MS` (150ms) to a
  `CHROME_GHOST_ALPHA` (0.08) silhouette and fade back in `CHROME_FADE_IN_MS` (200ms). Only the
  `graphicsLayer` alpha animates, so no fade frame recomposes or relays out. While ghosted the content
  stays composed but is *placed* far off screen and *drawn* back in place, with its semantics cleared,
  so hit testing finds nothing there and a stroke over a ghosted rail reaches the canvas. Captures
  (`hideUiForCapture`) still drop the chrome entirely, and exports render the layers, not the screen,
  so the ghost never appears in either. The carousel sheet keeps its own snap-shut / slide-back.
- **Curves, per-channel LUT extensions, and the ColorMatrix adjustments are three separate
  pixel-transform paths on purpose.** `ColorMatrixUtils.createColorMatrix` (opacity/
  brightness/contrast/balance) is a 4×5 affine transform applied live via a `ColorFilter` —
  cheap, reversible, non-destructive until export. `CurvesUtil.calculateAdjustmentCurve` (a
  monotone cubic spline LUT, identical across R/G/B) and `CubeLut` (a full 3D `.cube` grade,
  trilinearly sampled) are both destructive bitmap bakes pushed through `pushHistory()` —
  neither can be expressed as a `ColorMatrix`, which is why they exist as their own code
  paths rather than extra knobs on the existing one.
- **Every frame resize is one `EditorIntent.ResizeFrame`, and constraints run inside it.** A frame
  is a `GROUP` layer; its box is `layoutWidth` × `layoutHeight`, in its children's space and
  centred on the group origin (`LayoutOps.localFrameRect`), because the group renderer draws its
  children inside the group's own transform. The reducer sets the new size and, in the same
  transition, runs `LayoutOps.applyResize` over the direct children — so the frame and everything
  its constraints moved are one undo step. Entry points: Hug Contents, the "Frame Size (W x H)"
  row in the layer's hidden menu, and the resize handle of a sized frame (a group with a declared
  box gets an outline and handles; its handle resizes the box instead of scaling the group).
  Precedence: a frame with auto-layout re-runs `applyAutoLayout` and ignores its children's
  constraints (Figma does the same, and the constraint menu hides under an auto-layout parent).
  Constraint geometry treats a child's offset as the centre of its box (that is how layers
  render); STRETCH and SCALE resize on each axis independently — a vector layer's shape
  width/height (and a path's points), a frame's layout size, and for a raster layer, which only
  has a uniform `scale`, the smaller changed factor. A nested frame whose box changes passes the
  resize down. Transforming a group — the TransformPanel's Scale field, rotation, moving it, or
  scaling a group with no declared box — is not a resize: it scales the whole subtree as a unit
  through the group's `graphicsLayer`, so constraints do not apply. Co-op: a resize emits
  `Op.LayerGeometry` (shapes + layout size) and `Op.LayerTransform` for every layer whose geometry
  changed, not only the active one. Known wart: auto-layout still positions from the frame's
  offset and treats a child's offset as its top-left, which predates this convention.
- **Extension acquisition is delegated, not built in.** Graffux is a host, not a marketplace:
  browsing/searching/purchasing an azphalt extension happens in a separate Add-ons app, reached
  via an intent (`spec/store-app.md` § Discovery) or an `azphalt://` deep link. The deep-link
  install path requires an explicit user confirmation dialog before `installExtensionFromUrl`
  runs — added after an earlier audit found it firing on nothing but tapping the link.
- **The sandbox bounds memory and execution time, not just capabilities.** `MAX_GUEST_MEMORY_PAGES`
  (256 MiB) caps a `JsSandbox`/`WasmSandbox` instance regardless of what the guest module
  itself declares as its maximum; `runSandboxBounded` (`SandboxExecution.kt`) runs guest code
  on a daemon thread with a 15s timeout and interrupts it on expiry, verified against
  Chicory's own interpreter honoring `Thread.isInterrupted()` mid-execution. Both exist
  because a capability grant (e.g. `canvas`) says nothing about how much memory or CPU time a
  misbehaving or malicious extension can consume once it's running.
- **`GraffitiProject`/layer persistence favors "never silently drop the user's concurrent
  edit" over simplicity.** The project-load bitmap-decode path merges decoded bitmaps into
  whatever the *live* layer list is when decoding finishes, rather than replacing the whole
  list with the stale pre-decode snapshot — decoding a full-screen bitmap can take long enough
  for the user to have added, removed, or edited a layer in the meantime.
- **wgpu is the single GPU brush engine, for Android and desktop.** On Android, `GpuStampEngine`
  drives the wgpu engine (`core/wgpu-engine`, Rust + WGSL) through the `WgpuStampEngine` C++
  adapter; there is no backend choice. Where wgpu cannot start (no adapter, no Vulkan, or a build
  without `libgraffux_wgpu.so`; the library is built for both arm64-v8a and armeabi-v7a, so
  32-bit devices keep GPU painting), `init()` returns
  false and the stroke is not painted (there is no CPU renderer; `HardwareFloorNotice` tells the
  user). Direct display
  is the wgpu engine presenting into the overlay SurfaceView through a wgpu swapchain
  (`core/wgpu-engine/src/direct.rs`; design doc §3, "wgpu direct display"). wgpu was chosen over
  consolidating on Vulkan because of the desktop app (one engine on Vulkan, DX12, Metal or GL,
  where the NDK engines cannot run at all), its automatic synchronization (no hand-written
  barriers between the ordered smudge phases), one shader language (WGSL, compiled by naga,
  instead of two GLSL dialects and a port script), and a path to WebGPU in the browser.
  `tools/stamp-engine-diff` checks the engine on Mesa across wgpu's Vulkan and GL backends. See
  `docs/Native Rendering Engine Design.md` §2b.
- **Retired: the Vulkan and OpenGL ES 3.1 stamp engines (2026-09).** Until then the GPU stamp
  engine existed three times: `VulkanStampEngine` and `GlesStampEngine` (C++ compute, GLSL shaders
  embedded by glslc / a port script, Android only) beside wgpu, picked in Settings → GPU engine
  with Vulkan the default, plus `LiveStrokeOverlay`, a Vulkan SurfaceControl direct display that
  imported their AHardwareBuffer layer, and `AzphaltGpuDisplay`, a zero-copy hardware-bitmap
  preview of the same layer. They were kept for comparison and as fallbacks while wgpu matured
  (`tools/stamp-engine-diff` measured wgpu within 1-2 levels of them). Once the owner confirmed
  wgpu on their devices, all of it was deleted: three engines' worth of shader parity, sync code
  and interop was upkeep with no remaining user. A device wgpu can't run on cannot draw (there is
  no CPU renderer). `RetiredGpuBackendMigration` (`:app`) deletes the stale `backend` key from the
  `gpu_engine` preferences. The code is in git history before the retirement commit; the design
  doc's "Retired backends" section keeps what was learned.
- **wgpu keeps layers resident on the GPU across strokes** (§2b of the design doc). The engine
  holds each recently painted layer keyed by layer and content generation, under an LRU memory
  budget. A stroke that starts on an unchanged layer binds it with no upload. The commit then
  refreshes only what changed. `GpuLayerResidency` (feature/editor) owns the generations: any
  swapped layer bitmap is a new generation, and every non-stroke mutation path invalidates
  explicitly. When unsure, invalidate: that costs one upload, never wrong pixels. Readback copies
  only the dirty rectangle, and waits for the GPU at most `gpu_wait::READBACK_TIMEOUT` (5 s): a
  GPU that never answers fails the call and marks the engine failed (like a lost device), so the
  caller falls back to its CPU path rather than hanging the thread that holds the engine's lock.
  Every wgpu native call runs on `GpuRenderThread`, one FIFO thread,
  so batches, commit refreshes and invalidations stay in order and teardown never blocks the main
  thread. `StampEngine.h`'s optional methods default to no residency and whole-layer readback,
  for a wgpu library that predates them.
- **Graffux's hardware floor is Android 10 + Vulkan 1.1, and the brush engine tunes itself within
  it.** `:app` minSdk went from 26 to 29, and the manifest requires `android.hardware.vulkan.version`
  0x401000, so Play offers the app only to devices whose GPU can run the wgpu engine (on Vulkan). The shared
  library modules stay at 26 for GraffitiXR. Inside the floor, a short calibration picks a tier from
  one table (`GpuTierTable`). It runs behind the mandatory project dialog (`ProjectGateDialog`: no
  project, nothing to do, so the dialog has no cancel path; with no project open its face is the first-run front door,
  `FrontDoor`: one line and two large ways in, Photo or Blank, both going through the same gate state, so the
  calibration is unchanged; a launch with a project on disk reopens the most recent one and shows neither; New from the logo is first the short `NewProjectSheet`: Recent, three presets, and More options for the form), capped at 2 s beyond Save/Load. Its
  result is stored per GPU+driver+app version. Thermal state scales the tier through
  `GpuBudgetProvider`, the hook the multipass scheduler consumes. Per-family and per-driver knobs
  change only where documented (Mali's 8x8 workgroup, from Arm's guide) or evidenced (the driver
  workaround table starts empty). GraffitiXR keeps the old silent "Untitled" bootstrap:
  `EditorViewModel.projectGateEnabled` is set only by `GraffuxApplication`. See §2b of the design doc.
- **Jetpack Ink is a set of art utensils, not a mode of the round brush.** `androidx.ink`'s public
  stock families (pinned Ink 1.0.0: `pressurePen`, `marker`, `highlighter`, `dashedLine`, each only
  `V1`) are listed on the carousel's Ink page as Ink Pen, Ink Marker, Ink Highlighter and Ink Dashed Line,
  beside the bundled, custom and installed brushes. The catalogue is `InkUtensil` (`:core:common`,
  no Ink import) and its rail entries `INK_UTENSIL_CATALOG` (`:app`); any other brush list should
  read those rather than naming the utensils again. Picking one sets
  `EditorViewModel.activeInkUtensil` and drops the stamp brush; picking any other brush clears it,
  so exactly one of the two is ever in hand. There is no Settings toggle (the old
  `jetpack_ink_brush` key is deleted by `RetiredSettingsMigration`), and the utensils take size,
  colour, opacity and the stabilizer but not softness. Ink's `pencilUnstable` (restricted API,
  needs a client texture) and `emojiHighlighter` (needs an emoji texture) are not offered. See
  `docs/Native Rendering Engine Design.md`, "Jetpack Ink utensils".
- **Multipass drying is an experiment in the wgpu engine, on by default on Android (`GraffuxApplication`; the Settings switch turns it off)** (design doc §2b,
  "Multipass drying"). Each stamp call renders a low-resolution draft of the same stamp at once and
  its full-quality dab later, in whatever time is left of each frame; the display eases between
  them per tile. The draft is a hard guarantee, never behind refinement. The committed layer is the
  final queue run strictly in submission order, split only in exact ways, so it is byte-identical
  to multipass off: never let a reordering or an approximation reach the layer. The scheduler lives
  in the Rust engine (`scheduler.rs`, pure and unit-tested) because batching and exact chunking need
  the engine's pipelines, and one copy serves Android and desktop. It follows the device's
  `GpuBudget` (collected, since the tier can change mid-session). On Android nothing waits for
  refinement (the CPU commit is the committed layer; the stroke-end refresh drops queued work); on
  desktop stroke end lands it before committing the GPU frame.
- **Photo adjustments are layers rendered from what is below them, on their own wgpu device.**
  Each photo tab (Light, Color, HSL, Curves, Detail, Effects, Heal, Red-eye) edits its own
  `Layer.adjustment` layer. The layer's bitmap is a render of the layers below it in its parent,
  adjusted and masked. `AdjustmentLayerRenderer` keeps it current: a CPU composite of the layers
  below only when those change, then one wgpu compute pass and a readback per slider move
  (`core/wgpu-engine/src/adjust.rs`). Because the result is an ordinary bitmap, hiding, reordering,
  grouping, opacity, export and the rails need no new code. The alternatives were rejected. A
  Compose `ColorFilter` cannot express curves, HSL, detail or masks. AGSL needs API 33, above the
  minSdk of 29. Baking would be destructive. The adjuster has its own device so that a drag never
  queues behind a stroke on the canvas engine's thread (`GpuRenderThread`). The CPU reference
  `PhotoAdjustMath` is the fallback and the test oracle. Details: `spec/photo-adjustments.md`.
- **Zoomed-in layers get a transient crisp re-render, not a bigger bitmap.** A layer bitmap is
  screen x `canvasRenderScale`, so zooming the viewport only magnifies it (bilinear, soft).
  `HighResOverlayController` (`:feature:editor`) fixes that for the common case: once the zoom is above
  `HighResOverlayConfig.TRIGGER_ZOOM` (1.5) and the editor has been quiet for `DEBOUNCE_MS` (250 ms), it
  replays the layer's recorded strokes through `GpuReplaySession` / `GpuStampCommit` / `GpuBasicStroke`
  into a bitmap of the visible region (plus a margin) at an integer 2-4x scale, off the main thread.
  EditorScreen's `drawLayerBitmap` then draws it instead of the base inside that region, in the same
  transform. The strokes' dabs are generated exactly as for the base (same mapped path), with the path
  shifted by the region origin and path and brush size multiplied by the scale.

  ~~~
  inputs (zoom, viewport, layer keys, live stroke)
    -> drop overlays whose OverlayContentKey no longer matches the layer (immediately)
    -> zoom <= 1.5 / wrap-around / animation: clear      live stroke: build nothing
    -> debounce 250 ms (a new input cancels the render in flight)
    -> per eligible layer: planRegion(visible, budget) -> GPU replay -> publish if still current
  ~~~

  Rules that keep it safe: the base bitmap remains the source of truth for save/export and is never
  touched; at zoom <= 1.5 nothing differs from before (no overlay, same draw call). A layer qualifies
  only if its base is fully transparent and every retained stroke is a plain stamp, Basic Brush or Eraser
  stroke (`HighResOverlayPlan.strokeReplayable`: no selection, warp, fill, Ink, smudge, liquify, clone,
  impasto, grain, dual tip, substrate or wrap-around). That excludes imported rasters and filters, and,
  because strokes beyond what undo still covers (`HISTORY_DEPTH` undo steps, a step being a stroke or a
  chunk of up to 5) are baked into the base at base resolution, layers with more strokes than that (their
  base is then no longer blank). Everything else silently keeps the bilinear
  path. All overlays together are capped at 4096 x 4096 pixels (split evenly per layer, 4096 on a side).
  Any change to a layer's bitmap (new stroke, undo/redo, edit; keyed by identity and
  `Bitmap.generationId`) drops its overlay; `onTrimMemory` drops them all until the view zooms out. A GPU
  failure keeps the base path and is logged once. Switch the whole feature off with
  `HighResOverlayConfig.ENABLED = false`.
- **Identical alerts merge into one.** The top-of-screen alerts (`MessageController` in
  `app/.../ChromeMessages.kt`, fed by `EditorViewModel.notices` and the save-error flow) do not stack
  a message that is already showing: same kind, title, text and action label raises a count on the
  existing alert instead, which shows "×n" from 2 up and is announced as "<text> n times" (a polite
  live region, so each change is spoken once). A merged NOTICE restarts its 4 s auto-dismiss; a
  WARNING still waits for OK, and OK clears the merged alert whole. Different messages stack as before,
  newest last, capped at three.


## One 3D space: layers as planes, a scene camera, 3D strokes layers (project format v7)

Full design: `spec/3d-space.md`. Puppetry (joints, rigidity, soft bodies, keyframes; design only, project format: the next free number at the time): `spec/3d-puppetry.md`. Stroke thickness (a per-pixel thickness channel on a paint plane, a brush z-depth, render-time extrusion, and a fresh camera-facing plane for the first stroke after a rotation; design only, project format: the next free number at the time): `spec/3d-thickness.md`. Guided surface drawing (first, second and third surface on an empty project; phase 1 built: `SurfaceProfile.base/front/solid`, project format 15, `SurfaceGuide` and `SurfaceGuideState` in `:core:common`, `EditorViewModel.onOpenSurfaceGuide` and `onSurfaceGuide*`; the panel, overlay and tool removal are later phases): `spec/guided-surface.md`. Smart stroke (with the "#" grid off, a stroke is attributed to the surface it most plausibly belongs to, possibly split across several; design only, no format change): `spec/smart-stroke.md`. In short:

- **Model.** Scene coordinates are the canvas box's pixels (x right, y down, z away). A layer is a
  plane: its 2D transform plus `Layer.positionZ` and its X/Y rotation; groups compose. A layer is "in
  3D" exactly when it has a depth or an X/Y tilt (`Layer.isPlacedIn3D`); there is no toggle, and
  the old `is3D` flag is ignored. The orbit point (`OrbitPivot`, spec/3d-space.md "The orbit point") is the centre of the content's
  box MEASURED AT REST, ignoring every pose (the canvas's assumed box, D/2 behind it, until a surface exists); Move-tool
  twist, rotation-triangle turns, view orbit and view-plane adoption all revolve about it. `EditorUiState.sceneCamera` (`SceneCamera`, saved with the
  project) is the one camera; its default projects depth 0 onto the canvas pixel for pixel.
  `SceneMath` (`:core:common`, pure, unit-tested) holds the camera, plane, homography and ray-plane
  maths.
- **Render path, and why it is not a wgpu pass.** `SceneRenderPath.sceneLayerIds` picks the layers
  that draw through the scene; for a flat document it is empty and every layer takes the original
  `graphicsLayer` path with no extra work. A scene-path layer keeps its `graphicsLayer` for alpha,
  blend and offscreen compositing and draws through its 3x3 homography (`Modifier.scenePlane`,
  relative to its parent's so groups nest exactly), clipped to the part in front of the near plane.
  That is a GPU perspective draw by HWUI of the texture it already holds for the layer bitmap.
  The wgpu engine paints into layers but does not composite the stack, so a wgpu compositor would
  mean uploading every layer and re-implementing blend modes, clipping, colour filters and groups,
  and adding cost to the identity path. The wgpu direct-display overlay and the crisp zoom overlay
  stay fast-path only.
- **Gestures.** No 3D mode (map in `spec/3d-space.md`). The root's two-finger navigation
  (`Modifier.canvasNavigation`, keyed on `Unit` so it never restarts mid-gesture) calls
  `EditorViewModel.onTwoFingerStart`/`onTwoFingerGesture`/`onTwoFingerEnd`: on the view, pan/pinch
  move the 2D view and a twist rotates it about `activeRotationAxis` (Z: the 2D rotation; X/Y: the
  camera's orbit); with the Transform panel open, the same gestures move, push and rotate the active
  layer (or, on a group surface, its group) as one undo step. Only on a 3D layer
  (`Layer.is3DIn`: paint on a group surface, 3D strokes or a model; the per-layer `plane3D` flag is
  retired and old projects load such layers flat); on a 2D layer a twist only rotates the canvas.
  The rail's axis slot reads "3D" while the active layer's group is flat; `onAxisSlotTapped` only
  arms "Draw surface" (`surfaceDrawGroupId`, or `surfaceDrawWrapLayerId` for a layer in no group,
  which `onSurfaceProfileDrawn` wraps in a new group in the same undo step as the profile) and
  every refusal sets `surfaceDrawNotice`; `SurfacePromptChip` (`:app`) words both, from
  `SurfaceStrings`. When the stroke ends, `onSurfaceProfileDrawn` commits the raw profile, then (setting
  `surfaceOutlineAssist`, default on) a second undo step with the stroke cleaned by `OutlineAssist`
  (`:core:common`, pure Kotlin: shape snapping, corner-preserving smoothing, mirror symmetry; every threshold in
  `OutlineAssist.Config`; spec/3d-space.md, "Outline assist"). On a 3D layer that is not on a surface group the slot and a double-tap step the axis; on a
  surface group's layer the slot opens the "Surface drawings" chooser (`surfaceViewsMenuOpen`,
  `surfaceViewChoices`, `onPickSurfaceView`; entries reuse `onArmSurfaceDraw` / `onArmSurfaceView`) and the rotation
  slider gives way to the rotation triangle (below). The layers rail's 3D
  outlines follow groups; its group rows are open unless the user collapsed them
  (`groupExpanded`: nothing recorded means open).
  `Scene3DCanvas` is mounted only for the brush or eraser on a 3D strokes layer. The brush,
  fill and clone surfaces map each touch through `SceneMath.worldToLayerFlat` (ray-plane hit, then
  the layer's own flat 2D transform), so every tool works unchanged on a tilted plane.
- **3D strokes layers.** `Layer.spatial` (`SpatialLayerContent`: strokes + guide) on a RASTER layer
  with no bitmap. Drawn as the glTF tube mesh in the GPU depth pass (below), with the clip matrix
  `SceneMath.clipMatrix`. One stroke unit is `focal / 3` px, so the old sketch's default view is the
  scene's default view. Guide hits use `SpatialGuideSurface.intersectRay` with the scene
  camera's ray cast into stroke units. Strokes are layer data, so the editor's undo covers them.
  The full-screen Spatial Sketch workspace and its separate history are gone; format 6 -> 7 moves a
  project's `spatialStrokes`/`spatialGuide` into a "3D strokes" layer on top.
- **Export.** `SceneGltfExporter`: paint layers as unlit textured quads (PNG), strokes layers as
  tube meshes, optionally the camera; y up, metres = stroke units, origin at the canvas centre.

- **Per-pixel depth.** `DepthComposite.plan` puts every 3D strokes layer, and every scene-path
  layer that composites normally, into one GLES depth pass (`DepthCompositor` in a TextureView at
  the first member's stack position; `DepthPass` in `Scene3DCanvas.kt`). Crossing planes and ink
  occlude per pixel there. Blend-mode, clipping-mask, adjustment and frame-clipped layers stay in
  the HWUI stack, with opacity, blend and frame clip applied after the homography
  (`ScenePaint`), so they follow the plane. Textures upload only when a layer's pixels change.
  A profiled group below full opacity is composited as a unit (`DepthComposite.isolatedGroups`): its
  layers render into one reused offscreen colour + depth target, which is then drawn into the scene
  at the group's opacity with its own per-pixel depth (the translucent members' pass, so it
  depth-tests against the rest). Opaque groups take no offscreen pass. A straight profile's group blend
  draws in the stack; on a curved one it is ignored. glTF cannot isolate a group.
- **Inactive-layer cache.** While a stroke is in progress the layers behind and in front of the
  active one are drawn from at most two GPU renders (`InactiveLayerCache.kt` in `:core:common`):
  in 2D by stack order (`StackLayerCache`: offscreen `GraphicsLayer`s recorded in screen space,
  plain source-over sides only), in 3D by depth order from the view (`DepthCompositor`: RGBA8
  textures, split by the active plane, uncached if a member crosses it). Dumped when another layer
  becomes active or anything in them, or the view, changes; bypassed while the view moves; scaled,
  not rebuilt, on resize. An isolated group is one unit of the split, and its opacity and blend are in
  the cache keys. Details in `spec/3d-space.md`.
- **Tilted layers.** Lasso, magic wand, selection moves (`ActivePlaneMapping`) and tap-select
  (`CanvasHitTest` with the camera, nearest hit first) go through the planes.
- **Export.** PNG/PDF/share/thumbnail render from the current camera (`SceneExport`, with the
  depth pass rendered off screen by `OffscreenDepthRender`); a flat document renders exactly as
  before. glTF includes vector layers, rasterized by the canvas's shape code (`VectorRaster`).
- **View-plane adoption.** An empty paint layer's first stroke under a moved camera gives it the
  plane facing the camera through the orbit target (`SceneMath.viewPlanePose`), in the same undo
  entry as the stroke (`EditCommand.Draw.plane`).
- **Co-op.** `LayerTransformCodec`: depth in slot 6 of the unchanged 16-float transform.
- **Rotation triangle.** `RotationTriangle` (`:core:common`, pure maths: nearest-edge hit test by distance to the
  segment, edge lock, angle = displacement along the edge / edge length x 180, band outline) and `RotationGizmo` /
  `RotationGizmoDock` (`:app`). Shown only while `EditorViewModel.rotationGizmoVisible` (the active layer is on a
  group surface, not locked). The bottom leg is X, the vertical leg Y, the hypotenuse Z; right / up / up-right is
  positive. The input box is clipped to the union of the three 48dp bands (`Modifier.clip` with an
  `Outline.Generic`; Compose hit-tests the clip), so the interior lets strokes through to the canvas. Each
  increment goes to `onRotationGizmoTurn(axis, delta)`, which turns the VIEW (camera) about the orbit pivot through
  `OrbitRig` exactly as the two-finger drag does (X leg pitch, Y leg yaw, Z leg a canvas twist about the pivot's screen
  position; no layer pose is written, no undo step; yaw accumulates with no end stop, pitch stops at the clamp); the
  pivot is held per drag and `onRotationGizmoEnd` saves the camera. Placement: the dock rides the
  bottom safe area (`gizmoBottomY`); the gizmo registers as a chrome obstacle.
- **Body-fixed rotation axes.** A layer's or group's X/Y/Z are lines of the object. `SceneMath.rotatePoseAbout`
  (used by the rotation slider, the Move tool's twist and the layer handle; the rotation triangle turns the view instead) composes `R' = R * Ra(delta)` and stores the
  result as the same `rotationX/Y/Z` (`Rz * Ry * Rx`, `SceneMath.eulerOf`), so every renderer, the glTF export and saved
  projects (format unchanged) read what they always did. See spec/3d-space.md, "Body-fixed axes".
- **The default surface (format 14).** "Use a flat sheet" on the Draw-surface chip gives an empty layer's group a flat
  sheet sized from the visible screen (`DefaultSurface`, `:core:common`). It is an ordinary flat `SurfaceProfile` plus
  `reach`, how far its sweep goes; `SurfaceProfile.sweepLimit` is read by the mesh, the ray hit, the footprint, the
  rendered reach, the visibility box, the grid and the pivot box, so the sheet is exactly width x reach. New optional
  field, hence format 14. A layer WITH art gets the same kind of sheet sized to its art (`ArtSheet`, `ArtScan`; the layer
  moves by the sheet's corner; the orbit point is derived, `n` behind a flat sheet's centre, no new field). See `spec/3d-space.md`,
  "The default surface" and "The art-sized sheet".
- **Text box (format 16).** A text layer is a box: `TextLayerParams.boxWidthDp` (null = auto, no wrap) and `.align`; `TextMetrics` measures and lays out, `TextRasterizer` draws a tight bitmap placed in a canvas-sized frame (`TextMetrics.frameFor`), and `CanvasHitTest.localBox` uses that bitmap as the box. Full design: `spec/text-box.md`.
- **Base perspective and solid (format 15).** `SurfaceProfile.base` says which perspective the root outline is (null: the
  front, as before), `front` holds the Z-view outline when the root is another perspective, and `solid` makes a closed
  root a hull of one prism (a cylinder, not an unbounded tube). `SurfaceHull.of` labels the root `baseView`, so any
  subset of the three perspectives combines. None of the three is written while unset. The guided flow that makes them
  (`SurfaceGuide`, `SurfaceGuideState`, `EditorViewModel.onSurfaceGuide*`) holds drafts in `EditorUiState.surfaceGuide`
  and commits on Done through `setSurface`, one history entry per surface. `spec/guided-surface.md`.
- **The orbit point (derived).** `OrbitPivot` (`:core:common`) is the point everything revolves about: the centre of the box
  holding every defined surface (`ofSurfaces`, from `SurfaceMath.localBounds`; a flat bounded sheet counts as a slab `2n`
  deep behind its face, `n = ((w + h) / 2) / 2`, so the point is `n` behind its centre), else the canvas's assumed box
  `(W/2, H/2, max(W, H)/2)`. It is measured at REST: each surface's box in its group's own box space and each content plane
  as the canvas rectangle, with no pose read, so the rotation slider, the Move tool and the layer handles cannot move it.
  Only a structural change re-derives it (a surface added, removed or redrawn; the first or last content layer beside the
  surfaces added or removed), recomputed at every use and held per gesture (`gesturePivot`, `gizmoPivot`); painting does
  not (a sheet is measured once, when it is made). For a project in which nothing was moved the result is identical to
  the old posed measurement; one whose layers were moved after they were made loads with a different pivot (the old one
  followed the pose). A surface first made on an already posed group is rebased first (`SurfaceRebase.forCreation`: the
  group takes the inverse of its parents' chain, its direct children a flat scale by the old chain's total scale), so the
  stored profile is where the sheet was seen and paint on it is placed (through `flatSurfaceModel`) as before; declined
  for a group that holds another surface, a chain that cannot be inverted, or a rebuild off by more than 0.25 px. Nothing is stored: the hand-placed
  point (`manualPivot`, saved as `GraffitiProject.orbitPivot` in format 13) was removed; the key is still read, ignored
  and no longer written. The wire mesh (`surfaceGridVisible`) is off by default (an explicit guide); it was never persisted. See spec/3d-space.md.
- **Ready-made surfaces (add-on packs).** A `type: "surface"` asset of an installed azphalt pack is profile-only JSON
  (front/side/top outlines in the unit box). `SurfacePayload` (`:core:common`, scene) is the strict parser and
  `toProfile` the mapping into a group's `SurfaceProfile`; `ExtensionRepository.installedSurfaceAssets()` and
  `loadSurface()` (`:core:data`) discover and read them; `EditorViewModel.onInsertSurface` adds a new surface
  group as one undo step; `SurfacePicker` (`:feature:editor`) is the picker, opened from the 3D toolbox in
  `MainActivity`. No relief and no pixels are carried; `exportTriangles` feeds `SceneGltfExporter`. See
  spec/3d-space.md, "Ready-made surfaces".
- **Relief surfaces (format 12).** `SurfaceProfile.relief` (`ReliefSurface`, `ReliefMath` in `:core:common`) is a photo's depth map
  as a grid of heights over the photo's plane; the relief group's first child, a copy of the photo (the skin), is the single paint image and its pixels are the paint space. The original photo stays on a hidden flat-surface group ("The photo is duplicated"). It is a group
  surface like any other: `SurfaceMath.hit`/`mesh`/`gridLines`/`SurfaceFootprint` dispatch on it, so painting, ownership and undo are
  the group-surface path. Built from a depth map by `ReliefSurface.build` (vertex cap 64k, quantile clamp, bilateral smoothing).
  The editor action is `EditorViewModel.onBuildSurfaceFromImage` (`ReliefBuild` plans and assembles, `ReliefDepthSource` /
  `InstalledDepthSource` runs the installed depth model through `:core:ml`'s `OnnxDepthEstimator` off the main thread; progress
  and Cancel on `ReliefChip`); strength and near/far edit the stored relief. Painting reuses the single-image footprint path.
  Rendering is the ordinary surface path (`DepthScene.surfaceMeshForPass` shares one mesh per relief; `DepthCompositor.surfaceVbo` keeps big
  surface meshes on the GPU); glTF indexes surface meshes. See spec/3d-space.md, "Relief surfaces".
- **Group surfaces (format 9; format 10 adds side/top views).** A group owns an optional `Layer.surface` (`SurfaceProfile`,
  `SurfaceMath` in `:core:common`): a profile curve, drawn by "Draw surface" in the current view,
  swept without bound along the view direction. Its layers are paint on it: brushes map through
  `SurfaceMath.hit` (ray against one planar strip per segment) to unrolled, arc-length coordinates;
  misses are skipped. The depth pass draws them as strip meshes in stack order; the Move tool
  acts on the group; the rotation triangle turns the view, not the group. No profile = flat 2D, unchanged. "Flatten surface" clears it.
  A toggle shows every visible group's wire mesh (`SurfaceMath.gridLines`, overlay only).
  Format 10: `SurfaceProfile.side`/`.top` hold outlines drawn from the other views; `SurfaceHull`
  intersects the swept outlines (silhouette carving) and offers a ray hit and a per-view mesh.
  Shipped: data, maths, persistence, and the per-view drawing UI (`EditorViewModel.onArmSurfaceView`,
  `SurfacePromptChip`, camera presets). Format 11 adds a paint image per view: each is a hidden raster layer
  (`Layer.surfaceViewOf` / `.surfaceView`) beside its paint layer, so bitmap files, stroke log and undo are
  the ordinary per-layer ones. `ActivePlaneMapping.toViewFlatByFootprint` (`SurfaceFootprint.worldToViewFlat`)
  picks the view, and every sample/join must pass `SurfaceStrokeGuard` (`sampleOk`/`joinOk` of the feeds, required constructor parameters with no permissive default, pinned by `StrokeFeedGuardsRequiredTest`: within the footprint of its
  touch, and no straight stroke across a gap of surface between touches, else dropped or cut) and be in direct view of the camera (`SurfaceVisibility`, the tap pick's eye ray over every drawn group; an occluded sample is dropped like a miss and the stroke resumes as a new segment, per sample, see spec/3d-space.md, "Paint reaches only what the camera sees"); `ViewStrokeFeed` cuts a stroke at the crease (`SurfaceViewStroke.crossing`) into segments
  that `EditorViewModel.onViewStrokeStart` paints into the right image, chained (`EditCommand.Draw.chainedToPrevious`)
  into one undo step. Format 10 shipped in 1.63.0, hence 11. The hull renders (`DepthScene.hullPlanes`, `SurfaceHullMesh`: a plane per view image on its patch, depth-correct, opacity and isolated groups as for a sheet) and exports to glTF (`hullQuads`). GPU path untested off-device (see spec/3d-space.md).
  Caps and the rest of the per-view layer: `SurfaceHull.capMeshByView` tessellates the box faces no drawn outline
  bounds (the same slab scan as a sheet, with no skipped prism) into the image of the view that looks at them
  squarely, in a region right of its sheet (`PaintTarget.region`, `regionRect`); `ViewFlat.region` and
  `ViewSample.region` make `ViewStrokeFeed` cut a stroke between faces of one image. `SurfaceViewImages`
  holds the layer rules (duplicate a paint layer's images; carry sheet paint onto the front image when the
  first second view is drawn, in `EditorViewModel.setSurface`'s undo step). `SurfaceViewSelection` cuts a
  world-space lasso to each image's faces (triangle clipping), used by strokes (`viewClip`), and bounds a
  fill to its face; `onViewFillTap` and the view-aware clone source (`EditorUiState.cloneSourceView`) route
  Fill and Clone per image. A fill continues across creases (`SurfaceHull.creaseLinks`, `facesAt`,
  `SurfaceViewFlood.plan` over the pixels of `ViewFloodOracle`, one gesture), the lasso skips faces turned
  away (`SurfaceViewSelection.facesViewer`), and the clone reticle uses `SurfaceHull.pointAt`. The wand
  (`EditorViewModel.onViewAutoSelect`) floods across creases and stores its regions per view image (`Selection.surface`, `SurfaceSelection`) and derives the on-screen footprint
  from them for the current camera (`SurfaceViewSelection.footprint`/`fromView`, via `SurfaceProjection`), re-derived on every camera or surface change so the selection follows the surface (`SurfaceViewSelection.compose` mixes a lasso in, `rebind` after a move). A plain lasso drawn on a multi-view surface is stored the same way: `onSelectionEnd` → `SurfaceViewSelection.composeLasso` cuts it into the view images with the lasso-to-view cut when it is drawn (`fromLasso`; faces turned away dropped), and an inverted selection is the facing area with the recipe complemented (`forView`/`viewCut`), never a miss;
  moving selected pixels (`onSurfaceSelectionMove`, `SurfaceViewMove`) slides paint over the surface, resampling
  across creases into a self-contained per-image `StrokeCommand.movePatch`, one undo step (spec/3d-space.md,
  "Selection on a multi-view surface"). Hit attribution on a plane two views share uses a tolerance (`SurfaceHull.tie`).

**Limitations:** blend-mode, clipping-mask, adjustment and frame-clipped layers do not take part
in per-pixel depth. Crossing semi-transparent edges occlude rather than blend. Onion-skin fading
does not apply to depth-pass members. Full detail: `spec/3d-space.md`, "Limits".

## Painterly realism (partly built)

`spec/painterly.md` audits how closely the stroke-program, wet-paint, impasto and Color Smudge systems
reproduce a loaded paintbrush, and specifies the extensions, a painter's brush set (as azphalt asset
packs) and a physical palette that would close the gaps. It is partly built: see its "Build status" for what is and is not on `main`. It extends the
contract in `spec/stroke-program.md` and keeps the "colour is not medium" and "renderers consume
resolved geometry" rules.

## Editor async/gesture rules (GLEE slice 3, Tier B)

- A destructive async edit pushes its history entry where the result lands, never up front; pixel-replacing ops drop that layer's Draw entries (`EditHistory.dropLayerDraws`).
- A cancelled Move/Transform drag restores the redo stack it set aside (`pushPropertyAside` / `PoseDragSession`).
- Gesture begin/end pairs sit in try/finally (`gestureBracket` where the start is unconditional).
- Clamps that can receive NaN use `coerceInFinite`.
- Region export crops are measured against the region rectangle, not the padded raster. The display-sized PNG world vs the design-canvas world is intentional.
- Color Smudge charge decay follows arc length; typing in text edit coalesces into one undo step per burst.
- `LayerStore.initStrokes` clears the stroke list in place (a racing `addStroke` must not write to an orphan); `GpuCalibration.stopForCanvas` joins a cancelled run (`isCompleted`, not `isActive`) so its native engine never overlaps the canvas's.
- `ensureProjectId` waits for the new project to publish with a timeout (it holds `ensureProjectMutex`); tests that start with no project must let `createProject` publish it.
- `CanvasHitTest.allHits` folds parent transforms and hidden parents for flat layers like `topHit`; the reducer ignores non-finite pan/offset/rotation/transform values.

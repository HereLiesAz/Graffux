@file:Suppress("MaxLineLength")

package com.hereliesaz.graffitixr.domain.repository

import com.hereliesaz.graffitixr.common.util.NamedPaletteBook
import com.hereliesaz.graffitixr.common.util.PaletteEdit
import com.hereliesaz.graffitixr.common.model.GestureAction
import com.hereliesaz.graffitixr.common.model.GestureSlot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Interface for managing application-wide settings.
 */
interface SettingsRepository {
    /**
     * A flow emitting the current user preference for handedness.
     * True for right-handed (default), False for left-handed.
     */
    val isRightHanded: Flow<Boolean>

    /**
     * Updates the user's handedness preference.
     *
     * @param isRight True for right-handed, False for left-handed.
     */
    suspend fun setRightHanded(isRight: Boolean)

    /** Whether distances are displayed in imperial (ft) rather than metric (m/cm). */
    val isImperialUnits: Flow<Boolean>

    suspend fun setImperialUnits(imperial: Boolean)

    /**
     * Where a tablet or desktop shows the design properties: `"side_panel"` or `"drop_down"`
     * (`"bottom_sheet"` in older installs), null until the user picks (the side panel).
     * Phones always use the sheet and ignore it.
     */
    val propertiesPlacement: Flow<String?>

    suspend fun setPropertiesPlacement(placement: String)

    /**
     * What the Shape tool draws, as a `ShapeToolMode` name; null until the user picks (the Frame tool as it
     * was). A preference only: nothing about it is written to a project.
     */
    val shapeToolMode: Flow<String?>

    suspend fun setShapeToolMode(mode: String)

    /**
     * Whether the brush size slider is a document-space footprint (off, default -- the same slider
     * value paints the same real mark on the artwork at any zoom, matching Photoshop/Procreate) or an
     * on-screen footprint (on -- the brush looks the same size on screen at any zoom, so the real
     * mark it leaves shrinks zoomed in and grows zoomed out instead).
     */
    val brushSizeFixedOnScreen: Flow<Boolean>

    suspend fun setBrushSizeFixedOnScreen(fixed: Boolean)

    /**
     * Whether a freehand surface outline is cleaned up when the finger lifts (straight lines straightened,
     * squares and circles made exact, symmetric shapes mirrored; `OutlineAssist`). On by default.
     */
    val surfaceOutlineAssist: Flow<Boolean>

    suspend fun setSurfaceOutlineAssist(enabled: Boolean)

    /**
     * Installed brush-tip ids the user has hidden from pickers (the brush rail, the brush group) --
     * an extension can bundle many brushes, and not every one belongs in a strip reached for
     * mid-painting. Each id is `"<extensionId>::<assetIndex>"`, matching
     * `ExtensionRepository.InstalledBrushAsset`. Hiding is presentation-only: a hidden brush still
     * loads and paints fine if selected some other way (Brush Studio editing it, say); it just
     * doesn't show up in a picker. Empty by default -- nothing is hidden until the user hides it.
     */
    val hiddenBrushTipIds: Flow<Set<String>>

    suspend fun setBrushTipHidden(compositeId: String, hidden: Boolean)

    /**
     * The default page colour (ARGB) for a project that has none of its own. Defaults to
     * [com.hereliesaz.graffitixr.common.model.DEFAULT_CANVAS_BACKGROUND]. Written by the Settings default-colour
     * control ([setBackgroundColor]).
     */
    val backgroundColor: Flow<Int>

    /** Stores [argb] as the default page colour: it applies to new projects and to any project that has no colour of its own. */
    suspend fun setBackgroundColor(argb: Int)

    /**
     * The user's saved colour swatches, as ARGB ints, in the order they arranged them. Ordered, so
     * it is stored as one encoded string rather than on a string-set preference.
     */
    val savedPalette: Flow<List<Int>>

    /** Named digital palettes; null means unreadable. The legacy saved palette remains independent. */
    val namedPalettes: Flow<NamedPaletteBook?> get() = kotlinx.coroutines.flow.flowOf(NamedPaletteBook())

    /** Atomically apply an identity-based edit; false if invalid, unavailable or not persisted. */
    suspend fun editNamedPalettes(action: PaletteEdit): Boolean = false

    suspend fun setSavedPalette(colors: List<Int>)

    /**
     * The saved swatches as really stored, or null if the store could not be read (unlike [savedPalette], which shows
     * an empty list then): for work that must not treat a failed read as "no swatches" (the swatch migration).
     */
    suspend fun readSavedPalette(): List<Int>? = runCatching { savedPalette.first() }.getOrNull()

    /**
     * Adds [argb] to the saved palette (a no-op if it is there), as ONE atomic read-modify-write so two saves at once
     * cannot lose one. The default is for fakes; the real store does it inside a single DataStore edit.
     */
    suspend fun addSavedSwatch(argb: Int) {
        val current = savedPalette.first()
        val next = com.hereliesaz.graffitixr.common.util.PaletteCodec.add(current, argb)
        if (next !== current) setSavedPalette(next)
    }

    /** Removes every swatch equal to [argb], atomically (see [addSavedSwatch]). */
    suspend fun removeSavedSwatch(argb: Int) {
        val current = savedPalette.first()
        val next = current.filterNot { it == argb }
        if (next.size != current.size) setSavedPalette(next)
    }

    /**
     * Ceiling on how many touch samples per second a stroke records and previews, in Hz.
     * Modern panels report touch at 120-240 Hz and the editor previously rendered a frame per
     * sample, so this is the main lever on drawing's power draw. 0 means unthrottled.
     */
    val inputSampleRateHz: Flow<Int>
    suspend fun setInputSampleRateHz(hz: Int)

    /**
     * Fraction of the screen resolution new layers are allocated at, in (0, 1]. Every layer costs a
     * full ARGB_8888 bitmap, so this is the main lever on memory: halving it quarters the bytes.
     */
    val canvasRenderScale: Flow<Float>
    suspend fun setCanvasRenderScale(scale: Float)

    /**
     * Which action each customizable multi-finger gesture triggers (see [GestureSlot]);
     * [GestureAction.NONE] disables that gesture. Missing entries fall back to the slot's own
     * [GestureSlot.defaultAction] — the historical hardcoded behaviour.
     */
    val gestureMapping: Flow<Map<GestureSlot, GestureAction>>
    suspend fun setGestureAction(slot: GestureSlot, action: GestureAction)

    /**
     * The user's rail layout (the rail designer, spec/rail-designer.md): how many rails, where they sit and which
     * controls each holds. Nothing stored, or stored text this build cannot read, is [RailLayout.DEFAULT], the
     * layout the editor shipped with. A store that cannot be read at all (an I/O error) emits nothing, so the
     * default is never mistaken for a stored layout. Default (fakes): the default layout.
     */
    val railLayout: Flow<com.hereliesaz.graffitixr.common.model.RailLayout>
        get() = kotlinx.coroutines.flow.flowOf(com.hereliesaz.graffitixr.common.model.RailLayout.DEFAULT)

    /** Stores [layout]; true only if it was really persisted. No-op (false) by default (fakes). */
    suspend fun setRailLayout(layout: com.hereliesaz.graffitixr.common.model.RailLayout): Boolean = false

    /** Forgets the stored layout, so the editor's default applies again; true only if it was really persisted. */
    suspend fun resetRailLayout(): Boolean = false

    /**
     * The user's saved guide sets as stored text (decode with `GuideLibrary.decode`), or null for none
     * (spec/drawing-guides.md, "Library"). Default (fakes): none.
     */
    val guideLibrary: Flow<String?> get() = kotlinx.coroutines.flow.flowOf(null)

    /**
     * Rewrites the stored guide library in one read-modify-write: [transform] gets the stored text (null for none) and
     * returns the text to store, or null to store nothing. True only if it was really persisted. Default (fakes):
     * false.
     */
    suspend fun updateGuideLibrary(transform: (String?) -> String?): Boolean = false

    /**
     * The bottom carousel's starred entries, as the entries' stable keys (`builtin.<name>`,
     * `custom.<id>`, `ink.<id>`, a tool id, `stabilizer.<level>`, ...), in the order they were
     * starred. A list rather than a set, because the order *is* the arrangement: a favourites
     * page the app re-sorts is one you have to read every time instead of reaching for the position
     * you remember.
     */
    val carouselFavorites: Flow<List<String>>

    /** Stars [key], or un-stars it if already starred. Un-starring keeps the rest in place. */
    suspend fun toggleCarouselFavorite(key: String)

    /**
     * The Colour sheet's recent colours, newest first, as the text [setRecentColors] stored (comma-separated
     * `AARRGGBB`), or null when none were stored. Empty by default (fakes).
     */
    val recentColors: Flow<String?> get() = kotlinx.coroutines.flow.flowOf(null)

    /** Replaces the stored recent colours with [encoded] (an empty string clears them). No-op by default (fakes). */
    suspend fun setRecentColors(encoded: String) {}

    /** The app-level saved mixes (spec/painterly.md 6.4) as the recipe-book JSON, or null when there are none. */
    val savedRecipes: Flow<String?> get() = kotlinx.coroutines.flow.flowOf(null)

    /**
     * Changes the app-level recipe book in ONE atomic DataStore edit: [transform] gets the stored text (null: none) and
     * returns the new text, or null to leave it exactly as it is (for example when the stored text could not be read:
     * it is never replaced by a book built from nothing). True only if a new text was really persisted: a write that
     * failed (disk full, an unreadable store) is false, so the caller never reports a save that did not happen.
     * No-op (false) by default (fakes).
     */
    suspend fun updateSavedRecipes(transform: (String?) -> String?): Boolean = false

    /** Keeps [original] (an app recipe book some of whose recipes could not be read) once, before it is repaired. */
    suspend fun backupSavedRecipes(original: String): Boolean = false

    /** Whether the old saved swatches were turned into recipes once (they are left in place, so it can be undone). */
    val swatchesMigrated: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)

    suspend fun setSwatchesMigrated() {}

    /**
     * The stored session of project [projectId] (tool, brush size, canvas view; see `ProjectSessionCodec`), or null
     * when none is stored. App-private, never in the `.fux`. Null by default (fakes).
     */
    suspend fun projectSession(projectId: String): String? = null

    /** Stores [encoded] as project [projectId]'s session. No-op by default (fakes). */
    suspend fun setProjectSession(projectId: String, encoded: String) {}

    /**
     * Renames carousel keys ([renames]: old key to new key) in the favourites (keeping order, dropping a duplicate)
     * and in the per-item settings (an existing entry of the new key wins), as one atomic edit. No-op by default.
     */
    suspend fun renameCarouselKeys(renames: Map<String, String>) {}

    /**
     * Each bottom-carousel item's own paint settings, by the same stable keys as
     * [carouselFavorites]. An item with no entry has never been adjusted and uses its defaults.
     */
    val carouselItemSettings: Flow<Map<String, com.hereliesaz.graffitixr.common.model.CarouselItemSettings>>

    /** Replaces the whole per-item settings map. */
    suspend fun setCarouselItemSettings(
        settings: Map<String, com.hereliesaz.graffitixr.common.model.CarouselItemSettings>,
    )
}

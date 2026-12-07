package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.components.selectedBar
import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes
import com.hereliesaz.graffitixr.common.model.Tool

/**
 * What the sheet is offering: brushes while you paint, or the tool group the rail asked for (the
 * Vector group with the effect packs and tool options after it). Arming the brush or eraser puts it
 * on brushes, and with the brush in hand the tab list holds nothing that isn't a brush.
 */
internal enum class CarouselContext { BRUSHES, EFFECTS, TOOL_GROUP, PHOTO }

internal fun carouselContextOf(category: CarouselCategory): CarouselContext = when {
    category.isToolGroup -> CarouselContext.TOOL_GROUP
    category == CarouselCategory.PHOTO -> CarouselContext.PHOTO
    category == CarouselCategory.EFFECTS || category == CarouselCategory.OPTIONS -> CarouselContext.EFFECTS
    else -> CarouselContext.BRUSHES
}

/** Tools whose strokes lay paint with the brush: arming one puts the sheet on its brushes. */
internal val BRUSH_CONTEXT_TOOLS: Set<Tool> = setOf(Tool.BRUSH, Tool.ERASER)

/**
 * One tab in the tab list: a pack or grouping of carousel entries. Tapping it opens the carousel
 * on [entries]. [category] is the carousel page the entries come from, so the sheet keeps working
 * in terms of pages for everything that already does (favourites, auto-select rules, hero cards).
 */
internal data class CarouselTabGroup(
    val key: String,
    val label: String,
    val category: CarouselCategory,
    val entries: List<CarouselEntry>,
)

/** A type heading (Favorites, Basic, Installed …) and the tabs that sit after it in the list. */
internal data class CarouselTabSection(val type: String, val groups: List<CarouselTabGroup>)

/**
 * The tab list for [context]: type headings with their packs between them. An empty pack is left
 * out, and a type with no packs left is left out with it, so the list never offers a tab that opens
 * an empty carousel. An entry may sit in more than one tab (a starred brush is in its pack too).
 *
 * [packNames] maps an installed extension id to its display name; installed brushes are grouped by
 * the extension that installed them, one tab per pack.
 */
internal fun carouselTabSections(
    context: CarouselContext,
    category: CarouselCategory,
    input: CarouselInputs,
    packNames: Map<String, String> = emptyMap(),
): List<CarouselTabSection> = when (context) {
    CarouselContext.BRUSHES -> brushSections(input, packNames)
    CarouselContext.EFFECTS -> effectSections(input)
    // The Vector group is where the effect tools live on the rail, so its list carries the effect
    // packs (installed filters and LUTs) and tool options after the group's own tab.
    CarouselContext.TOOL_GROUP -> listOf(
        CarouselTabSection(
            category.label.uppercase(),
            listOf(
                CarouselTabGroup("group.${category.name}", category.label, category, carouselEntries(category, input)),
            ),
        ),
    ) + if (category == CarouselCategory.VECTOR) effectSections(input) else emptyList()
    CarouselContext.PHOTO -> photoTabSections()
}.map { section ->
    // Favorites stays even when empty: it is always the pack wheel's first entry, and the empty set
    // says how to star something.
    section.copy(
        groups = section.groups.filter {
            it.entries.isNotEmpty() || it.key == FAVORITES_SET_KEY || it.category == CarouselCategory.PHOTO
        },
    )
}
    .filter { it.groups.isNotEmpty() }

internal fun brushSections(input: CarouselInputs, packNames: Map<String, String>): List<CarouselTabSection> {
    val brushes = carouselEntries(CarouselCategory.BRUSHES, input)
    val ink = carouselEntries(CarouselCategory.INK, input)
    val brushKeys = (brushes + ink).map { it.key }.toSet()
    // The brush list's Favorites tab holds starred brushes and utensils only. A star on anything else (a tool, an
    // effect, an option) is not lost: it lists on the Favorites page, which reads every page ([favoriteEntries]).
    val starred = carouselEntries(CarouselCategory.FAVORITES, input).filter { it.key in brushKeys }
    val installed = brushes.filter { it.set == INSTALLED_SET }
        .groupBy { it.key.removePrefix("ext.").substringBefore(EXTENSION_ASSET_SEPARATOR) }
    val studio = brushes.filter { it.action is CarouselAction.CustomBrush }
    // Repository ordering already reflects the source library, set and member order.
    val imported = studio.mapNotNull { entry ->
        val id = (entry.action as CarouselAction.CustomBrush).id
        input.customBrushSets[id]?.let { it to entry }
    }.groupBy { it.first.id }
    return listOf(
        CarouselTabSection(
            "FAVORITES",
            listOf(CarouselTabGroup(FAVORITES_SET_KEY, "Favorites", CarouselCategory.FAVORITES, starred)),
        ),
        CarouselTabSection(
            "BASIC",
            BuiltInBrushes.sets.map { set ->
                CarouselTabGroup(
                    "basic.${set.name}", set.name, CarouselCategory.BRUSHES,
                    brushes.filter { it.set == set.name },
                )
            },
        ),
        CarouselTabSection(
            "INK",
            listOf(CarouselTabGroup("ink", "Ink", CarouselCategory.INK, ink)),
        ),
        CarouselTabSection(
            "STUDIO",
            listOf(
                CarouselTabGroup(
                    "studio", "My Brushes", CarouselCategory.BRUSHES,
                    studio.filter { (it.action as CarouselAction.CustomBrush).id !in input.customBrushSets },
                ),
            ),
        ),
        CarouselTabSection(
            "IMPORTED",
            imported.map { (id, members) ->
                CarouselTabGroup("imported.$id", members.first().first.name, CarouselCategory.BRUSHES,
                    members.map { it.second })
            },
        ),
        CarouselTabSection(
            "INSTALLED",
            installed.map { (extensionId, entries) ->
                CarouselTabGroup(
                    "pack.$extensionId", packNames[extensionId] ?: extensionId, CarouselCategory.BRUSHES, entries,
                )
            }.sortedBy { it.label.lowercase() },
        ),
    )
}

private fun effectSections(input: CarouselInputs): List<CarouselTabSection> {
    val effects = carouselEntries(CarouselCategory.EFFECTS, input)
    return listOf(
        CarouselTabSection(
            "EFFECTS",
            listOf(
                CarouselTabGroup(
                    "fx.tools", "Retouch", CarouselCategory.EFFECTS,
                    effects.filter { it.action is CarouselAction.PickTool },
                ),
            ),
        ),
        CarouselTabSection(
            "INSTALLED",
            listOf(
                CarouselTabGroup(
                    "fx.filters", "Filters", CarouselCategory.EFFECTS,
                    effects.filter { it.action is CarouselAction.ExtensionContribution },
                ),
                CarouselTabGroup(
                    "fx.luts", "Colour looks", CarouselCategory.EFFECTS,
                    effects.filter { it.action is CarouselAction.ExtensionLut },
                ),
            ),
        ),
        CarouselTabSection(
            "OPTIONS",
            listOf(
                CarouselTabGroup(
                    "options", "Options", CarouselCategory.OPTIONS, carouselEntries(CarouselCategory.OPTIONS, input),
                ),
            ),
        ),
    )
}

/** Joins an installed brush's extension id and asset index (`EditorViewModel.installedBrushes`). */
private const val EXTENSION_ASSET_SEPARATOR = "::"

/**
 * The tab to show: [requested] when it is still in the list, else the tab holding the current
 * selection, else the first with anything in it. Null only when the list is empty.
 */
internal fun selectedTabGroup(
    sections: List<CarouselTabSection>,
    requested: String?,
    category: CarouselCategory? = null,
): CarouselTabGroup? {
    val all = sections.flatMap { it.groups }
    // The menu lists every page at once, so with no tab asked for the choice is made among the sets of the page
    // [category] names: a tool group or the photo page by itself, the brush and effect pages by their context.
    val groups = category?.let { page ->
        all.filter {
            if (page.keepsMenu) it.category == page else carouselContextOf(it.category) == carouselContextOf(page)
        }
    }.orEmpty().ifEmpty { all }
    return all.firstOrNull { it.key == requested }
        ?: groups.firstOrNull { group ->
            group.category != CarouselCategory.FAVORITES && group.entries.any { it.selected }
        }
        ?: groups.firstOrNull { it.entries.isNotEmpty() }
        ?: groups.firstOrNull()
}

/** The one Favorites set (starred entries): the pack wheel's first entry. */
internal const val FAVORITES_SET_KEY = "fav.starred"

/**
 * Every set the picker offers, once each, in list order: a type with a single set (Ink, My Brushes)
 * is that one set, and a type with several (Basic's sets, installed packs) offers each. The type
 * heading is not a set of its own, so nothing is listed twice.
 */
internal fun carouselSets(sections: List<CarouselTabSection>): List<CarouselTabGroup> =
    sections.flatMap { it.groups }.distinctBy { it.key }

/**
 * The roller's label for each of [sets], by key, unique: a label two sets share is told apart by
 * its type ("Gravity · INSTALLED"), and any clash left after that by a count.
 */
internal fun carouselSetLabels(sections: List<CarouselTabSection>): Map<String, String> {
    val typed = sections.flatMap { section -> section.groups.map { it to section.type } }.distinctBy { it.first.key }
    val counts = typed.groupingBy { it.first.label }.eachCount()
    val seen = mutableMapOf<String, Int>()
    return typed.associate { (group, type) ->
        val base = if ((counts[group.label] ?: 0) > 1) "${group.label} · $type" else group.label
        val n = seen.merge(base, 1, Int::plus) ?: 1
        group.key to if (n > 1) "$base ($n)" else base
    }
}

/**
 * The set to go back to after picking [picked]: the one showing until now ([current]), or, when the
 * same set is picked again, the remembered [previous]. Favorites is never the set to go back to:
 * leaving it keeps the [previous] set. Kept in [CarouselUi.previousTab].
 */
internal fun previousSetAfter(picked: String, current: String?, previous: String?): String? =
    if (current != null && current != picked && current != FAVORITES_SET_KEY) current else previous

/**
 * The set/option table shared by Photo, Design and the effect/tool-group carousels.
 *
 * Every section and group is visible in one scrollable table: its left cell selects the set,
 * while the right cell lists that set's individual options (when the caller supplies [onEntryClick]).
 * There is no wheel, hidden dwell selection or gesture-only navigation. The sheet places this
 * above its controls/cards, so a set change cannot push its picker below the working area.
 *
 * [onSelect] still switches the sheet to the group's carousel; an option click then executes
 * the very same [CarouselEntry] action as its original card. The brush swipe library uses the
 * same section/group model, but places its sets and brush rows in independent columns.
 */
@Suppress("FunctionNaming", "LongMethod", "LongParameterList")
@Composable
internal fun CarouselTabList(
    sections: List<CarouselTabSection>,
    selectedKey: String?,
    onSelect: (CarouselTabGroup) -> Unit,
    modifier: Modifier = Modifier,
    onEntryClick: ((CarouselEntry) -> Unit)? = null,
    /** Space kept above the rows for the sheet's stage buttons; none where the table has no stage buttons over it. */
    topClearance: Dp = StageControlClearance,
) {
    if (sections.none { it.groups.isNotEmpty() }) return
    val ink = MaterialTheme.colorScheme.onSurface
    // The rotation gizmo still uses this shared avoidance state; it now tracks the table, not a wheel.
    val avoidance = LocalSetWheelBounds.current
    DisposableEffect(avoidance) { onDispose { avoidance?.value = null } }
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(max = 208.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), Gx.Corner.Panel)
            .onGloballyPositioned { avoidance?.value = it.boundsInRoot() }
            // Fixed space outside scrolling content keeps the sheet's stage buttons off the set rows.
            .padding(top = topClearance)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Gx.Space.s8, vertical = Gx.Space.s4)
            .testTag("carousel.tabs"),
        verticalArrangement = Arrangement.spacedBy(Gx.Space.s2),
    ) {
        sections.forEach { section ->
            Text(
                section.type,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = Gx.Space.s12, top = Gx.Space.s8, bottom = Gx.Space.s2),
            )
            section.groups.forEach { group ->
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = Gx.Hit.Min),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { onSelect(group) },
                        colors = ButtonDefaults.textButtonColors(
                            containerColor = if (group.key == selectedKey)
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        ),
                        modifier = Modifier.widthIn(min = 94.dp, max = 152.dp).heightIn(min = Gx.Hit.Min)
                            .semantics { role = Role.Tab; selected = group.key == selectedKey }
                            .selectedBar(group.key == selectedKey)
                            .testTag("carousel.set.${group.key}"),
                    ) {
                        Text(
                            group.label,
                            color = ink,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (onEntryClick != null && group.entries.isNotEmpty()) {
                        Row(
                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(Gx.Space.s2),
                        ) {
                            group.entries.forEach { entry ->
                                TextButton(
                                    onClick = {
                                        onSelect(group)
                                        onEntryClick(entry)
                                    },
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = if (entry.selected)
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                        else MaterialTheme.colorScheme.surface,
                                    ),
                                    modifier = Modifier
                                        .selectedBar(entry.selected)
                                        .semantics {
                                            selected = entry.selected
                                            if (entry.action is CarouselAction.ShapeMode ||
                                                entry.action is CarouselAction.SelectShape
                                            ) role = Role.RadioButton
                                        }
                                        .testTag("carousel.option.${group.key}.${entry.key}"),
                                ) {
                                    Text(
                                        entry.label,
                                        color = ink,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The one menu's left column: every page as a set, in one list, so nothing is reached through a second menu. Brush
 * packs, then the menu's tools (the rail controls no rail holds), Vector, Selection, Transform, Retouch with the
 * installed filters, LUTs and options, the view controls, and the photo pages. [groups] holds each tool group's rows
 * ([toolGroupCarouselEntries], or the control rows for Tools and View). A row appears in one set only: Vector keeps
 * the retouch tools off its own list because Retouch lists them. An empty set is left out, as ever.
 */
internal fun carouselMenuSections(
    input: CarouselInputs,
    groups: Map<CarouselCategory, List<CarouselEntry>>,
    packNames: Map<String, String> = emptyMap(),
    photoTabs: List<PhotoTab> = PHOTO_TABS,
): List<CarouselTabSection> {
    fun entries(category: CarouselCategory) =
        carouselEntries(category, input.copy(groupEntries = groups[category].orEmpty()))
    val retouchKeys = EFFECT_TOOLS.mapNotNull { TOOL_IDS[it] }.toSet()
    fun group(category: CarouselCategory, rows: List<CarouselEntry> = entries(category)) = CarouselTabSection(
        category.label.uppercase(),
        listOf(CarouselTabGroup("group.${category.name}", category.label, category, rows)),
    )
    return (
        brushSections(input, packNames) +
            group(CarouselCategory.TOOLS) +
            group(CarouselCategory.VECTOR, entries(CarouselCategory.VECTOR).filter { it.key !in retouchKeys }) +
            group(CarouselCategory.SELECTION) +
            group(CarouselCategory.TRANSFORM) +
            effectSections(input) +
            group(CarouselCategory.VIEW) +
            photoTabSections(photoTabs)
        ).map { section ->
        section.copy(
            groups = section.groups.filter {
                it.entries.isNotEmpty() || it.key == FAVORITES_SET_KEY || it.category == CarouselCategory.PHOTO
            },
        )
    }.filter { it.groups.isNotEmpty() }
}

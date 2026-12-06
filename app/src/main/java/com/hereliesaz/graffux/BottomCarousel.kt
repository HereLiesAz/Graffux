package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.components.selectedBar
import com.hereliesaz.graffitixr.design.theme.Gx
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.BoxWithConstraints
import com.hereliesaz.graffux.carousel.Carousel
import com.hereliesaz.graffux.carousel.CarouselDefaults
import com.hereliesaz.graffux.carousel.CarouselState
import com.hereliesaz.graffux.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.hereliesaz.graffitixr.design.components.surfaceTrigger
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import kotlin.math.roundToInt
import com.hereliesaz.graffitixr.common.model.CarouselItemSettings
import com.hereliesaz.graffitixr.feature.editor.BrushPreview
import com.hereliesaz.graffitixr.design.GraffuxIcons

/**
 * Card heights at the small, medium and hero keylines (see [carouselCardHeight]). The hero is about
 * 1.5x a medium card; the row is as tall as the hero, and every card is centred on its middle.
 */
/** The sets column is at least this wide: the longest set label fits in a line, whatever room the card has. */
private val SetsColumnMinWidth = 92.dp
private val SetLabelPadding = Gx.Space.s4
private val SmallCardHeight = 104.dp
private val MediumCardHeight = 136.dp
private val HeroCardHeight = 200.dp
private val CarouselHeight = HeroCardHeight
private val HeroItemWidth = 168.dp
private val SmallItemMinWidth = 40.dp
private val SmallItemMaxWidth = 56.dp
/** M3's `CarouselDefaults.AnchorSize`: the off-screen keylines items shrink into. */
private val AnchorWidth = 10.dp
private val ItemSpacing = 6.dp
private val TipSize = 36.dp
private val HeroTipSize = Gx.Hit.Min
internal val StarTouchSize = 32.dp
internal val StarSize = 18.dp
internal val MaxCarouselWidth = 560.dp
private val PreviewHeight = 40.dp

private const val EXPANDED_WIDTH_FACTOR = 1.5f

/**
 * Clear space between the stroke preview and the top of the hero card — at rest, while the card
 * grows, and grown (ExpandedHeroLayer keeps the lifted preview exactly this far above the card).
 */
internal val PreviewGap = Gx.Hit.Min

/** The carousel column's spacing between its children (see [BottomCarousel]). */
private val ColumnSpacing = Gx.Space.s4

/** The preview's height, for the expanded layer that lifts it. */
internal val HeroPreviewHeight = PreviewHeight

/** The hero card's size at rest: what the expanded card grows from. */
internal val HeroRestSize = androidx.compose.ui.unit.DpSize(HeroItemWidth, HeroCardHeight)

/** The expanded ("More") card: wider, over the neighbours, and up to where the preview's top rests. */
internal val HeroExpandedSize = androidx.compose.ui.unit.DpSize(
    HeroItemWidth * EXPANDED_WIDTH_FACTOR,
    HeroCardHeight + PreviewHeight + PreviewGap,
)

internal val CardShape = Gx.Corner.Panel

/**
 * Which page is showing and how much of the sheet is up — host-owned, so it survives recomposition.
 *
 * [sheetOpen] false: the sheet is shut. Open with [showingCarousel] false: only the tab list.
 * Open with it true: the carousel for [tab] (a [CarouselTabGroup.key]; null = the whole [category])
 * above the tab list. "Show more" from the tab list brings back that same carousel.
 */
internal data class CarouselUi(
    val category: CarouselCategory,
    val sheetOpen: Boolean,
    val tab: String? = null,
    val showingCarousel: Boolean = true,
    /** The set showing before [tab] (see [previousSetAfter]). */
    val previousTab: String? = null,
    /** How far up the carousel stage is pulled: the strip, or the set as a grid at half or full. */
    val detent: CarouselDetent = CarouselDetent.SHORT,
) {
    internal companion object {
        /** Keeps the open sheet, its tab and mode across rotation and process death. */
        val Saver: androidx.compose.runtime.saveable.Saver<CarouselUi, Any> =
            androidx.compose.runtime.saveable.listSaver(
                save = {
                    listOf(
                        it.category.name, it.sheetOpen, it.tab, it.showingCarousel, it.previousTab,
                        it.detent.name,
                    )
                },
                restore = {
                    CarouselUi(
                        category = CarouselCategory.entries.firstOrNull { c -> c.name == it[0] }
                            ?: CarouselCategory.BRUSHES,
                        sheetOpen = it[1] as Boolean,
                        tab = it[2] as String?,
                        showingCarousel = it[3] as Boolean,
                        previousTab = it.getOrNull(4) as String?,
                        detent = CarouselDetent.entries.firstOrNull { d -> d.name == it.getOrNull(5) }
                            ?: CarouselDetent.SHORT,
                    )
                },
            )
    }
}

/** The sheet on [group], from a set picker (the sheet's own, or the rail's pack wheel). */
internal fun CarouselUi.withSet(group: CarouselTabGroup): CarouselUi = copy(
    category = group.category,
    tab = group.key,
    previousTab = previousSetAfter(group.key, tab, previousTab),
    showingCarousel = true,
)

/** What the strip draws: its items plus what the brush previews need to render them. */
internal data class CarouselContent(
    val entries: List<CarouselEntry>,
    val brushColor: Color,
    val secondaryColor: Color,
    val extensionPreviews: Map<String, Bitmap>,
    /** Installed brushes' tip thumbnails (`EditorViewModel.installedBrushTips`), by composite id. */
    val extensionTips: Map<String, Bitmap> = emptyMap(),
    /** Installed extensions' manifest `preview.image` thumbnails, by extension id. */
    val extensionIcons: Map<String, Bitmap> = emptyMap(),
    /** What the hero card's inline sliders read; null shows no sliders (see [heroAdjustments]). */
    val heroState: HeroAdjustmentState? = null,
    /**
     * An entry's own settings (see CarouselItemSettingsPlan), or null for one that owns none. They
     * replace [heroState]'s Size/Flow/Opacity/Softness/Strength on that entry's card and preview.
     */
    val itemSettings: (CarouselEntry) -> CarouselItemSettings? = { null },
    /** A hero slider on [CarouselEntry] moved: its setter and new value. */
    val onAdjust: (CarouselEntry, HeroSetter, Float) -> Unit = { _, _, _ -> },
    /**
     * Whether the hero offers "More", and what to tell the host when it is pressed. Pressing it
     * grows the hero card in place to that item's full adjustments; this runs as the card opens.
     * Null hides the button.
     */
    val onMore: ((CarouselEntry) -> Unit)? = null,
    /** A segmented choice on the expanded card moved: a global enum setting and its new index. */
    val onChoose: (CarouselEntry, HeroChoiceSetter, Int) -> Unit = { _, _, _ -> },
    /** A switch on the expanded card flipped: a global on/off setting. */
    val onToggle: (CarouselEntry, HeroToggleSetter, Boolean) -> Unit = { _, _, _ -> },
    /** Read (not observed by the host) to close an expanded card when a stroke starts. */
    val strokeActive: () -> Boolean = { false },
    /**
     * Renders effect cards' layer thumbnails for the hero preview (CarouselEffectPreviews.kt).
     * Null: effect cards show their icon there instead.
     */
    val effectPreviews: EffectPreviewEngine? = null,
    /** A brush card's edit button: opens Brush Studio on that brush. Null hides the button. */
    val onEdit: ((CarouselEntry) -> Unit)? = null,
    /** Real-engine stroke thumbnails of textured custom brushes, keyed by brush id. */
    val customBrushPreviews: Map<String, Bitmap> = emptyMap(),
    /**
     * Gestures and semantics a row has beyond its tap (a control row's drag, its slider semantics); read inside the
     * row's composition.
     */
    val rowModifier: @Composable (CarouselEntry) -> Modifier = { Modifier },
    /** A long-press on a row; returns whether it was handled. Null leaves rows with a tap only. */
    val onLongClick: ((CarouselEntry) -> Boolean)? = null,
)

/**
 * The photo page of the menu ([CarouselCategory.PHOTO]): [panel] draws the open tab's controls ([PhotoPanel]) in the
 * pane the rows take on other pages, and [drag] says whether a slider is being dragged, while which the rest of the
 * menu is drawn away (every set and the card) so only the dragged row's pill shows.
 */
internal class PhotoPage(val drag: PhotoDrag, val panel: @Composable (PhotoTab) -> Unit)

/** The tallest the photo page's controls need above the stage controls: header, body and the gaps. */
private val PhotoPageMinHeight = 360.dp

/**
 * M3 Expressive hero carousel of brushes, Ink utensils, effect tools and tool options.
 *
 * Top to bottom: the hero entry's stroke preview (drawn *above* the hero card, not inside it, and
 * crossfading as the row scrolls), M3's [HorizontalCenteredHeroCarousel] — one large item in the
 * centre between two small ones, snapping one item per fling (`singleAdvanceFlingBehavior`),
 * the selection snapped into the centre and whatever settles there selected (see
 * [carouselSettleSelects]) — and, off the brush page, the tab list (see [CarouselTabList]). With the
 * sheet showing only its tab list ([CarouselUi.showingCarousel] false) the carousel is not composed
 * at all. The brush page has no tab list (its packs are on the rail, [RailPackWheel]), so it always
 * shows its cards.
 * The host places this across the full window width (an AzNavRail `background` page), so "centre"
 * means the centre of the screen, not of the strip beside the rail.
 *
 * Cards come in three tiers, read off the width M3's keylines give each item (see [carouselTier]).
 * At rest M3 lays out small · HERO · small; the medium tier shows only mid-scroll. The hero
 * shows the tip visual, name and details; medium cards the tip and name; small cards the tip alone.
 * Hero and medium cards carry a star toggle ([onToggleFavorite]) — outlined, or filled when starred.
 */
// Composable naming, as in SettingsScreen.kt.
@Suppress("FunctionNaming", "LongParameterList", "LongMethod", "CyclomaticComplexMethod")
@Composable
internal fun BottomCarousel(
    ui: CarouselUi,
    onUiChange: (CarouselUi) -> Unit,
    content: CarouselContent,
    onEntryClick: (CarouselEntry) -> Unit,
    onToggleFavorite: (CarouselEntry) -> Unit,
    modifier: Modifier = Modifier,
    expansion: HeroExpansion = remember { HeroExpansion() },
    tabs: List<CarouselTabSection> = emptyList(),
    selectedTab: String? = null,
    /** The editor uses the swipe library for every tool group and its settings; legacy previews use the strip. */
    inSheetSets: Boolean = false,
    onGetMore: (() -> Unit)? = null,
    photo: PhotoPage? = null,
) {
    // Crash breadcrumb: when the carousel first composed, relative to a save or engine start.
    LaunchedEffect(Unit) { com.hereliesaz.graffitixr.common.crash.Breadcrumbs.record("carousel first composition") }
    // With no tab list to fall back to, the brush page shows its cards whenever the sheet is open.
    val brushPage = carouselContextOf(ui.category) == CarouselContext.BRUSHES
    // The production sheet never creates a horizontal carousel, including when Tool Options opens.
    if (inSheetSets) {
        BrushSwipeLibrary(ui, tabs, selectedTab, content, onUiChange, onEntryClick, onToggleFavorite,
            onGetMore.takeIf { brushPage }, modifier, expansion, photo)
        return
    }
    Column(
        modifier = modifier.widthIn(max = MaxCarouselWidth).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ColumnSpacing),
    ) {
        // Non-brush tools keep their existing set/option table. Brush settings keep the compact hero.
        if (!brushPage) {
            CarouselTabList(
                tabs,
                selectedTab,
                onSelect = { group -> onUiChange(ui.withSet(group)) },
                onEntryClick = if (brushPage) null else onEntryClick,
            )
        }
        if (!ui.showingCarousel && !(brushPage && ui.sheetOpen)) {
            Unit
        } else if (content.entries.isNotEmpty() && ui.detent.showsGrid) {
            // Half and full detents: the set as a grid of the same cards, ending with the set.
            key(ui.tab ?: ui.category.name) {
                CarouselSetGrid(ui.detent, content, onEntryClick, onToggleFavorite)
            }
        } else if (content.entries.isNotEmpty()) {
            key(ui.tab ?: ui.category.name) {
                val count = content.entries.size
                val state = rememberCarouselState(initialItem = selectedCarouselIndex(content.entries) ?: 0) {
                    count
                }
                // The row's continuous scroll position, shared by the strip and the hero preview:
                // read off the widths the forked carousel gives its items (see carouselHeroPosition).
                val widths = remember { mutableStateMapOf<Int, Float>() }
                val smallMaxPx = with(LocalDensity.current) { SmallItemMaxWidth.toPx() }
                val position = remember(state, smallMaxPx) {
                    derivedStateOf { carouselStripPosition(widths, smallMaxPx, state.currentItem) }
                }
                // "More" grows the hero card in place (CarouselHeroExpanded.kt) instead of opening
                // the Tool Options window. Keyed by entry, so it belongs to one card.
                HeroExpansionEffects(expansion, position, content)
                val stripContent = content.copy(
                    onMore = content.onMore?.let { hostMore ->
                        { entry: CarouselEntry -> if (expansion.toggle(entry.key)) hostMore(entry) }
                    },
                )
                // The grown card is drawn by ExpandedHeroLayer on its own AzNavRail page, in front
                // of this one; publish what it draws and where the hero sits.
                SideEffect {
                    expansion.content = stripContent
                    expansion.position = position
                    expansion.onToggleFavorite = onToggleFavorite
                }
                // While the card is grown (or growing), ExpandedHeroLayer draws this same preview
                // riding above the card, so this one steps aside.
                HeroPreview(position, content) { expansion.progress > 0f }
                // The column spaces each side of this spacer too; together they make PreviewGap.
                Spacer(Modifier.height(PreviewGap - ColumnSpacing * 2))
                Box(
                    Modifier.onGloballyPositioned { row ->
                        val r = row.boundsInWindow()
                        // The hero is centred in the row, as tall as it, HeroItemWidth wide.
                        expansion.anchor = HeroAnchor(r.center.x, r.bottom, r.width)
                    },
                ) {
                    CarouselStrip(state, widths, position, stripContent, onEntryClick, onToggleFavorite, expansion)
                }
            }
        } else {
            // The populated path has one extra ColumnSpacing between preview/gap/strip. Subtract
            // it here so the tabs land on the exact same baseline in empty categories.
            Box(Modifier.fillMaxWidth().height(PreviewHeight + PreviewGap - ColumnSpacing))
            if (ui.category == CarouselCategory.FAVORITES) {
                EmptyHint(stringResource(R.string.carousel_empty_favorites))
            } else if (ui.category == CarouselCategory.OPTIONS) {
                EmptyHint(stringResource(R.string.carousel_empty_options))
            }
        }
    }
}

/**
 * The editor swipe card: independent, bounded scrolling columns for sets and entries on every
 * tool page. Scrolling never activates an entry. Its More action opens the same item settings in
 * a full-width vertically scrolling page without constructing a carousel or selecting the item.
 */
@OptIn(ExperimentalFoundationApi::class)
@Suppress("FunctionNaming", "LongParameterList", "LongMethod", "MagicNumber", "CyclomaticComplexMethod")
@Composable
private fun BrushSwipeLibrary(
    ui: CarouselUi,
    tabs: List<CarouselTabSection>,
    selectedTab: String?,
    content: CarouselContent,
    onUiChange: (CarouselUi) -> Unit,
    onEntryClick: (CarouselEntry) -> Unit,
    onToggleFavorite: (CarouselEntry) -> Unit,
    onGetMore: (() -> Unit)?,
    modifier: Modifier,
    expansion: HeroExpansion,
    photo: PhotoPage? = null,
) {
    val colors = MaterialTheme.colorScheme
    val sets = carouselSets(tabs)
    val photoTab = sets.firstOrNull { it.key == selectedTab && it.category == CarouselCategory.PHOTO }
        ?.let { PhotoTab.ofKey(it.key) }.takeIf { photo != null }
    val dragging = photo?.drag?.active == true
    val labels = carouselSetLabels(tabs)
    val brushPage = carouselContextOf(ui.category) == CarouselContext.BRUSHES
    val prefix = if (brushPage) "brush.swipeLibrary" else "tool.swipeLibrary"
    val keys = content.entries.map { it.key }
    val pending = expansion.pendingKey
    LaunchedEffect(pending, keys) {
        if (pending != null && pending in keys) expansion.openPending(pending)
        else if (expansion.expandedKey != null && expansion.expandedKey !in keys) expansion.collapse()
    }
    val strokeActive by rememberUpdatedState(content.strokeActive)
    LaunchedEffect(expansion) {
        snapshotFlow { strokeActive() }.collect { if (it) expansion.collapse() }
    }
    OwnedBackHandler(BackOwner.HERO_CARD, enabled = expansion.expandedKey != null) { expansion.collapse() }
    val expanded = content.entries.firstOrNull { it.key == expansion.expandedKey }
    val heroState = content.heroState
    BoxWithConstraints(modifier.widthIn(max = MaxCarouselWidth).fillMaxWidth()) {
        // Use the actual remaining constraints, not a screen-height guess. The handle and
        // accessible stage controls fit above the two bounded LazyColumns.
        val detentHeight = maxHeight * when (ui.detent) {
            CarouselDetent.SHORT -> 0.36f
            CarouselDetent.HALF -> 0.55f
            CarouselDetent.FULL -> 0.78f
        }
        // The photo page's controls have a height of their own: never shorter than they need.
        val height = if (photoTab != null) maxOf(detentHeight, minOf(PhotoPageMinHeight, maxHeight)) else detentHeight
        Column(Modifier.fillMaxWidth().height(height).testTag(prefix)) {
            Spacer(Modifier.height(StageControlClearance))
            if (expanded != null && heroState != null) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f).testTag("swipeLibrary.settings"),
                    contentPadding = PaddingValues(Gx.Space.s8),
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                expanded.label,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            TextButton(
                                onClick = { expansion.collapse() },
                                modifier = Modifier.testTag("carousel.expanded.less"),
                            ) {
                                Text(stringResource(R.string.hero_less))
                            }
                        }
                        StrokePreview(expanded, content)
                        HeroSectionsView(
                            expanded,
                            heroSections(expanded, heroState.withItem(content.itemSettings(expanded))),
                            content, colors.onSurface,
                        )
                    }
                }
            } else BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
              // The sets column is a share of the card, but never narrower than the longest set label needs: between
              // two rails the card is about 250dp and a third of it breaks "Colour" and "Curves" mid-word.
              val share = if (photoTab != null) 0.3f else 0.35f
              val setsWidth = maxOf(maxWidth * share, SetsColumnMinWidth).coerceAtMost(maxWidth * 0.5f)
              Row(Modifier.fillMaxSize()) {
                // The sets, under a heading for each type that has more than its own name to say. The sets
                // column scrolls to the open set, which can be far down a menu that lists every page.
                val rows = remember(tabs) {
                    val seen = HashSet<String>()
                    tabs.flatMap { section ->
                        val groups = section.groups.filter { seen.add(it.key) }
                        val heading = groups.isNotEmpty() &&
                            !(groups.size == 1 && groups[0].label.equals(section.type, ignoreCase = true))
                        (if (heading) listOf<Any>(section.type) else emptyList()) + groups
                    }
                }
                val listState = rememberLazyListState()
                LaunchedEffect(selectedTab, rows) {
                    val index = rows.indexOfFirst { it is CarouselTabGroup && it.key == selectedTab }
                    if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                        listState.scrollToItem(index)
                    }
                }
                LazyColumn(
                    state = listState,
                    userScrollEnabled = !dragging,
                    modifier = Modifier.width(setsWidth).fillMaxHeight()
                        .alpha(if (dragging) 0f else 1f)
                        .background(colors.surfaceVariant.copy(alpha = 0.45f))
                        .testTag("$prefix.sets"),
                    contentPadding = PaddingValues(Gx.Space.s4),
                    verticalArrangement = Arrangement.spacedBy(Gx.Space.s2),
                ) {
                    itemsIndexed(rows, key = { index, row -> carouselRowKey(index, row) }) { _, row ->
                        if (row !is CarouselTabGroup) {
                            Text(
                                row.toString(),
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                modifier = Modifier.padding(start = Gx.Space.s8, top = Gx.Space.s8, bottom = Gx.Space.s2)
                                    .testTag("carousel.section.$row"),
                            )
                            return@itemsIndexed
                        }
                        val group = row
                        TextButton(
                            onClick = { expansion.collapse(); onUiChange(ui.withSet(group)) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = Gx.Hit.Min)
                                .semantics { selected = group.key == selectedTab }
                                .selectedBar(group.key == selectedTab)
                                .testTag("carousel.set.${group.key}"),
                            contentPadding = PaddingValues(horizontal = SetLabelPadding),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = if (group.key == selectedTab) colors.primary.copy(alpha = 0.22f)
                                    else Color.Transparent,
                            ),
                        ) {
                            Text(labels[group.key] ?: group.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (onGetMore != null) {
                        item(key = "get-more") {
                            TextButton(
                                onClick = onGetMore,
                                modifier = Modifier.fillMaxWidth().testTag("brush.swipeLibrary.getMore"),
                            ) {
                                Text(stringResource(R.string.wheel_get_more))
                            }
                        }
                    }
                }
                if (photoTab != null && photo != null) {
                    // The photo page: the open tab's controls take the pane the rows take elsewhere.
                    Column(
                        Modifier.weight(0.7f).fillMaxSize()
                            .verticalScroll(rememberScrollState(), enabled = !dragging)
                            .testTag("photo.pane"),
                    ) { photo.panel(photoTab) }
                } else LazyColumn(
                    modifier = Modifier.weight(0.65f).fillMaxSize().testTag("$prefix.brushes"),
                    contentPadding = PaddingValues(Gx.Space.s4),
                    verticalArrangement = Arrangement.spacedBy(Gx.Space.s4),
                ) {
                    items(content.entries, key = { it.key }) { entry ->
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(Gx.Corner.Control)
                                .background(
                                    if (entry.selected) colors.primary.copy(alpha = 0.18f) else colors.surfaceVariant,
                                )
                                .selectedBar(entry.selected)
                                .combinedClickable(
                                    role = entry.clickRole(),
                                    onLongClick = content.onLongClick?.let { handle -> { handle(entry) } },
                                    onClick = { onEntryClick(entry) },
                                )
                                .then(content.rowModifier(entry))
                                .semantics { selected = entry.selected }
                                .testTag("$prefix.entry.${entry.key}")
                                .padding(Gx.Space.s4),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!isBrushCard(entry)) {
                                    TipVisual(carouselTip(entry), content, colors.onSurface, RailGlyphSize)
                                }
                                Text(entry.label, modifier = Modifier.weight(1f).padding(start = Gx.Space.s4),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                // A control row is not a favourite: it comes and goes with the editor's state.
                                if (!entry.isControlRow) {
                                    FavoriteToggle(entry, colors.onSurface, onToggleFavorite, Modifier)
                                }
                                content.onEdit?.takeIf { brushEditPlan(entry) != null }?.let { edit ->
                                    IconButton(onClick = { edit(entry) }) {
                                        Icon(painterResource(GraffuxIcons.Settings),
                                            contentDescription = stringResource(R.string.brush_edit))
                                    }
                                }
                            }
                            when (effectPreviewKind(entry)) {
                                EffectPreviewKind.STROKE -> StrokePreview(entry, content)
                                EffectPreviewKind.FALLBACK -> EffectFallbackPreview(entry, content)
                                EffectPreviewKind.LAYER -> {
                                    val engine = content.effectPreviews
                                    if (engine != null) {
                                        Box(Modifier.fillMaxWidth().height(PreviewHeight)) {
                                            EffectLayerPreview(entry, content, engine) {
                                                EffectFallbackPreview(entry, content)
                                            }
                                        }
                                    } else EffectFallbackPreview(entry, content)
                                }
                            }
                            if (heroState != null && content.onMore != null && heroHasMore(entry)) {
                                TextButton(
                                    onClick = { expansion.toggle(entry.key); content.onMore.invoke(entry) },
                                    modifier = Modifier.align(Alignment.End).surfaceTrigger()
                                        .testTag("swipeLibrary.more.${entry.key}"),
                                ) { Text(stringResource(R.string.hero_more)) }
                            }
                        }
                    }
                    if (content.entries.isEmpty()) {
                        item {
                            EmptyHint(
                                stringResource(
                                    if (ui.category == CarouselCategory.FAVORITES) {
                                        R.string.carousel_empty_favorites_short
                                    } else {
                                        R.string.carousel_empty_items
                                    },
                                ),
                            )
                        }
                    }
                }
            }
              }
        }
    }
}

/**
 * The stroke of whichever entry is in the hero slot right now, above the hero card, crossfading
 * with its neighbour as the row scrolls ([carouselHeroBlend]). Which entries are composed changes
 * only when the row crosses an item ([derivedStateOf]); their opacity is read in the draw phase
 * ([graphicsLayer]), so scrolling does not recompose this every frame. Fixed height, so the strip
 * never jumps. Effect cards show the active layer with the effect applied, or their icon
 * ([effectPreviewKind], CarouselEffectPreviews.kt); entries with no preview at all (options, the
 * brush-like effect tools) draw nothing, so the preview fades out.
 */
@Suppress("FunctionNaming")
@Composable
internal fun HeroPreview(position: State<Float>, content: CarouselContent, hidden: () -> Boolean = { false }) {
    val count = content.entries.size
    val shown by remember(count) {
        derivedStateOf {
            carouselHeroBlend(position.value, count)?.let { listOfNotNull(it.heroIndex, it.neighborIndex) }.orEmpty()
        }
    }
    // Effect thumbnails render ahead for the cards within one of the hero (and cache), so a swipe
    // lands on a finished render.
    val engine = content.effectPreviews
    if (engine != null) {
        val near by remember(count) {
            derivedStateOf { position.value.roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0)) }
        }
        val snap = engine.snapshot
        LaunchedEffect(near, snap?.generation, content.entries) {
            if (snap == null) return@LaunchedEffect
            for (i in near - 1..near + 1) {
                val e = content.entries.getOrNull(i) ?: continue
                if (effectPreviewKind(e) == EffectPreviewKind.LAYER) engine.thumbnail(e, content.itemSettings(e))
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(PreviewHeight), contentAlignment = Alignment.BottomCenter) {
        shown.forEach { index ->
            val entry = content.entries[index]
            key(entry.key) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = if (hidden()) 0f else carouselPreviewAlpha(position.value, index) },
                    contentAlignment = Alignment.Center,
                ) {
                    when (effectPreviewKind(entry)) {
                        EffectPreviewKind.STROKE -> StrokePreview(entry, content)
                        EffectPreviewKind.FALLBACK -> EffectFallbackPreview(entry, content)
                        EffectPreviewKind.LAYER -> Box(
                            Modifier.matchParentSize().testTag("carousel.preview.${entry.key}"),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            if (engine != null) {
                                EffectLayerPreview(entry, content, engine) { EffectFallbackPreview(entry, content) }
                            } else {
                                EffectFallbackPreview(entry, content)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The selected brush's stroke sample on a translucent surface, so it remains legible over a
 * photograph without concealing the canvas. Effect tools without a brush preview remain blank.
 * The same composable is reused by the expanded hero, so both positions have the same backing.
 */
@Suppress("FunctionNaming")
@Composable
private fun StrokePreview(entry: CarouselEntry, content: CarouselContent) {
    val bitmap = (entry.action as? CarouselAction.ExtensionBrush)?.let { content.extensionPreviews[it.id] }
    val customBitmap = (entry.action as? CarouselAction.CustomBrush)?.let { content.customBrushPreviews[it.id] }
    val textured = entry.brush?.let { it.shapePath != null || it.grainPath != null } == true
    if (entry.brush == null && bitmap == null) return
    // Keep the exact preview bounds: adding a permanent gutter or extra stroke padding would
    // shift its placement relative to the hero card and the expanded overlay.
    Box(
        Modifier
            .testTag("carousel.preview.${entry.key}")
            .widthIn(max = HeroItemWidth * 2)
            .fillMaxWidth()
            .height(PreviewHeight)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f), Gx.Corner.Panel),
        contentAlignment = Alignment.Center,
    ) {
        // Every brush previews at its own Size and Flow, including brushes not currently in hand.
        val own = content.itemSettings(entry)
        if (customBitmap != null) {
            Image(customBitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.height(PreviewHeight),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(content.brushColor))
        } else if (entry.brush != null && !textured) {
            BrushPreview(
                entry.brush, content.brushColor, content.secondaryColor, height = PreviewHeight,
                flow = own?.flow ?: 1f,
                sizeOverridePx = own?.size,
            )
        } else if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.height(PreviewHeight))
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().height(CarouselHeight), contentAlignment = Alignment.Center) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f), CardShape)
                .padding(horizontal = Gx.Space.s16, vertical = Gx.Space.s8),
        )
    }
}


@Suppress("FunctionNaming", "LongMethod", "LongParameterList", "CyclomaticComplexMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CarouselStrip(
    state: CarouselState,
    widths: SnapshotStateMap<Int, Float>,
    position: State<Float>,
    content: CarouselContent,
    onEntryClick: (CarouselEntry) -> Unit,
    onToggleFavorite: (CarouselEntry) -> Unit,
    expansion: HeroExpansion,
) {
    val entries = content.entries
    val selected = selectedCarouselIndex(entries)
    val scope = rememberCoroutineScope()
    val currentEntries by rememberUpdatedState(entries)
    val click by rememberUpdatedState(onEntryClick)
    val programmatic = remember { ProgrammaticScrolls() }
    // Whatever comes to rest in the hero slot becomes the selection (see carouselSettleSelects).
    fun settle(index: Int, byTap: Boolean) {
        val entry = currentEntries.getOrNull(index) ?: return
        if (carouselSettleSelects(entry, byTap)) click(entry)
    }
    // The hero slot follows the current selection, whichever surface changed it (this strip, the
    // rail or the Tool Options window). A settle selects the item it already
    // rests on, so this animates nowhere and nothing loops.
    LaunchedEffect(selected, entries.size) {
        if (selected != null && selected != state.currentItem) programmatic.centre(state, selected)
    }
    // One settle per user drag or fling, and a haptic tick per item crossed under the finger.
    CarouselGestureEffects(state, programmatic) { settle(it, byTap = false) }
    val smallMaxPx = with(LocalDensity.current) { SmallItemMaxWidth.toPx() }
    // The row is as tall as the hero card; every card is centred on the row's middle, its height
    // interpolated from its laid-out width (carouselCardHeight), so small < medium < hero.
    val density = LocalDensity.current
    val keylines = rememberCentredKeylines(SmallItemMinWidth, SmallItemMaxWidth, AnchorWidth)
    val cardHeights = CarouselCardHeights(SmallCardHeight.value, MediumCardHeight.value, HeroCardHeight.value)
    BoxWithConstraints(Modifier.fillMaxWidth().height(CarouselHeight)) {
        // Index 1, 2, 3 of anchor · small · medium · HERO · … are the small, medium and hero
        // keylines. The medium width also floors the hero position's weights (carouselStripPosition).
        val lines = keylines(constraints.maxWidth.toFloat(), with(density) { ItemSpacing.toPx() })
        val small = lines.getOrNull(1)?.size
        val medium = lines.getOrNull(2)?.size
        SideEffect { if (medium != null) widths[MEDIUM_WIDTH_KEY] = medium else widths.remove(MEDIUM_WIDTH_KEY) }
    // The fork of M3's Carousel with custom, centred keylines: small · medium · HERO · medium ·
    // small, the focal range pinned so the first and last items rest centred too.
    Carousel(
        state = state,
        orientation = Orientation.Horizontal,
        keylineList = keylines,
        contentPadding = PaddingValues(0.dp),
        // One medium and one small item on each side of the hero.
        maxNonFocalVisibleItemCount = 2,
        modifier = Modifier.fillMaxSize().testTag("carousel.row"),
        itemSpacing = ItemSpacing,
        flingBehavior = CarouselDefaults.singleAdvanceFlingBehavior(state),
        pinFocalRange = true,
    ) { index ->
        // The tier is read off the width M3's keylines gave this item right now, never its index.
        val info = carouselItemDrawInfo
        val tier = carouselTier(info.size, info.maxSize, smallMaxPx)
        val cardHeight = if (small != null && medium != null) {
            carouselCardHeight(info.size, small, medium, info.maxSize, cardHeights).dp
        } else {
            MediumCardHeight
        }
        SideEffect {
            widths[index] = info.size
            // The hero position weighs each width against the hero keyline's, so it needs that too.
            widths[HERO_WIDTH_KEY] = info.maxSize
        }
        DisposableEffect(index) { onDispose { widths.remove(index) } }
        val entry = entries[index]
        // Every item is laid out at the hero width and masked down about its centre: keep the
        // name, tip and star inside the visible part (a medium card's star would sit off-mask).
        val maskInset = with(density) { info.maskRect.left.coerceAtLeast(0f).toDp() }
        CarouselItem(
            entry,
            tier,
            cardHeight,
            maskInset,
            content,
            { tapped ->
                // The hero runs its action (a second tap on a tool puts it down); any other card
                // scrolls into the hero slot first, and the settle then selects it.
                if (position.value == index.toFloat()) {
                    click(tapped)
                } else {
                    scope.launch {
                        programmatic.centre(state, index)
                        // A deliberate tap, unlike a passive settle, always acts even on a selected side card.
                        click(tapped)
                    }
                }
            },
            onToggleFavorite,
            { swiped ->
                // A vertical swipe may expand only the card physically occupying the focal slot.
                // Side cards are selected by tapping or horizontal scrolling, never by swiping up.
                if (tier == CarouselTier.HERO && position.value == index.toFloat() &&
                    heroHasMore(swiped)
                ) {
                    expansion.toggle(swiped.key)
                }
            },
            Modifier
                .maskClip(CardShape)
                .then(
                    if (entry.selected) {
                        Modifier
                    } else {
                        Modifier.maskBorder(BorderStroke(Gx.Strokes.hair, MaterialTheme.colorScheme.outline), CardShape)
                    },
                )
                .testTag("carousel.card.${tier.name}"),
        )
    }
    }
}

/**
 * Scrolls the strip starts itself (re-centring on an outside selection, tap-to-centre). Their end
 * is not a user settle, and crossing items during them does not tick.
 */
internal class ProgrammaticScrolls {
    var count = 0
        private set

    /** Animates [state] to [index] with M3's own item animation, marked as the strip's own scroll. */
    suspend fun centre(state: CarouselState, index: Int) {
        count++
        try {
            state.animateScrollToItem(index)
        } finally {
            count--
        }
    }
}

@Suppress("FunctionNaming", "LongParameterList", "LongMethod")
@Composable
private fun CarouselItem(
    entry: CarouselEntry,
    tier: CarouselTier,
    height: androidx.compose.ui.unit.Dp,
    maskInset: androidx.compose.ui.unit.Dp,
    content: CarouselContent,
    onEntryClick: (CarouselEntry) -> Unit,
    onToggleFavorite: (CarouselEntry) -> Unit,
    onSwipeUp: (CarouselEntry) -> Unit,
    clip: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isHero = tier == CarouselTier.HERO
    val brushFace = tier != CarouselTier.SMALL && isBrushCard(entry)
    val nestedScope = rememberCoroutineScope()
    val nestedDispatcher = remember { NestedScrollDispatcher() }
    val nestedConnection = remember { object : NestedScrollConnection {} }
    // Every card is centred on the row's middle line, so all tiers share one vertical centre.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(height)) {
            BoxWithConstraints(
                modifier = clip
                    .fillMaxSize()
                    .then(
                        // Side cards do not intercept vertical gestures. The sheet owns their
                        // downward drags; only the centred hero handles swipe-up expansion.
                        if (isHero) Modifier
                            .nestedScroll(nestedConnection, nestedDispatcher)
                            .pointerInput(entry.key, tier) {
                                var travel = 0f
                                val velocityTracker = VelocityTracker()
                                detectVerticalDragGestures(
                                    onDragStart = { travel = 0f; velocityTracker.resetTracking() },
                                    onVerticalDrag = { change, amount ->
                                        travel += amount
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        if (amount > 0f) {
                                            nestedDispatcher.dispatchPostScroll(
                                                Offset.Zero, Offset(0f, amount), NestedScrollSource.UserInput,
                                            )
                                        }
                                        change.consume()
                                    },
                                    onDragEnd = {
                                        when {
                                            travel <= -Gx.Hit.Min.toPx() -> onSwipeUp(entry)
                                            travel > 0f -> {
                                                // A quick downward flick should close the sheet even
                                                // before the halfway detent; don't discard velocity.
                                                val releaseY = velocityTracker.calculateVelocity().y
                                                nestedScope.launch {
                                                    nestedDispatcher.dispatchPostFling(
                                                        Velocity.Zero, Velocity(0f, releaseY),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                )
                            } else Modifier,
                    )
                    // A brush face keeps the dark card when selected (the highlight marks it): its
                    // live stroke is in the brush colour, which a light fill would swallow.
                    .background(if (entry.selected && !brushFace) colors.onSurface else colors.surfaceVariant)
                    .semantics {
                        this.selected = entry.selected
                        contentDescription = entry.label
                        if (entry.favorite) stateDescription = "Favorite"
                    },
            ) {
                val cardHeight = maxHeight
                Column(
                    Modifier
                        .fillMaxWidth()
                        .testTag("carousel.card.scroll"),
                ) {
                    val tint = if (entry.selected && !brushFace) colors.surface else colors.onSurface
                    val onMore = content.onMore?.takeIf { heroHasMore(entry) }
                    if (brushFace) {
                        // Every brush card, hero or not, selected or not: one arrangement.
                        Box(Modifier.fillMaxWidth().height(cardHeight)) {
                            BrushCardFace(
                                entry, content, tint, onEntryClick, onToggleFavorite,
                                horizontalInset = maskInset,
                            )
                        }
                    } else if (isHero) {
                        CompactHero(
                            entry, onMore, content, tint, maskInset, cardHeight, onEntryClick,
                            onToggleFavorite,
                        )
                    } else {
                        // On a side card the whole visible card is the click target.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = cardHeight)
                                .clickable(role = entry.clickRole()) { onEntryClick(entry) }
                                .padding(horizontal = maskInset),
                            contentAlignment = Alignment.Center,
                        ) {
                            CardIdentity(entry, tier, content, tint, onToggleFavorite)
                        }
                    }
                }
            }
            ActiveHighlight(carouselHeroHighlighted(entry, tier))
        }
    }
}

/**
 * The hero with controls, kept short: the tip beside the name (the star in the corner) and the
 * details on top, the compact sliders and "More" at the foot. At least [minHeight] tall, so the
 * controls sit on the card's bottom edge; taller content scrolls (see [CarouselItem]). The click
 * target is the tip, name and details, never the sliders or More.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun CompactHero(
    entry: CarouselEntry,
    onMore: ((CarouselEntry) -> Unit)?,
    content: CarouselContent,
    tint: Color,
    maskInset: androidx.compose.ui.unit.Dp,
    minHeight: androidx.compose.ui.unit.Dp,
    onEntryClick: (CarouselEntry) -> Unit,
    onToggleFavorite: (CarouselEntry) -> Unit,
) {
    val details = carouselCardContent(entry, CarouselTier.HERO).details
    Column(
        Modifier.fillMaxWidth().heightIn(min = minHeight),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clickable(role = entry.clickRole()) { onEntryClick(entry) }
                .padding(horizontal = maskInset)
                .padding(top = Gx.Space.s8)
                .testTag("carousel.hero.identity"),
        ) {
            Column(Modifier.padding(start = Gx.Space.s8, end = Gx.Space.s8)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = StarTouchSize - Gx.Space.s8),
                ) {
                    TipVisual(carouselTip(entry), content, tint, TipSize)
                    Text(
                        entry.label,
                        color = tint,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = Gx.Space.s8),
                    )
                }
                details.forEach {
                    Text(
                        it,
                        color = tint.copy(alpha = DETAIL_ALPHA),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!entry.isControlRow) FavoriteToggle(entry, tint, onToggleFavorite, Modifier.align(Alignment.TopEnd))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = maskInset).padding(bottom = Gx.Space.s2)) {
            // All adjustments live in the swipe-up expanded card, never in the compact card.
            if (onMore != null) {
                Box(Modifier.fillMaxWidth().padding(end = Gx.Space.s2), contentAlignment = Alignment.CenterEnd) {
                    HeroMoreButton(entry, onMore, tint)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.CardIdentity(
    entry: CarouselEntry,
    tier: CarouselTier,
    content: CarouselContent,
    tint: Color,
    onToggleFavorite: (CarouselEntry) -> Unit,
) {
    val card = carouselCardContent(entry, tier)
    run {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = Gx.Space.s8),
        ) {
            TipVisual(carouselTip(entry), content, tint, if (tier == CarouselTier.HERO) HeroTipSize else TipSize)
            card.name?.let {
                Text(
                    it,
                    color = tint,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            card.details.forEach {
                Text(
                    it,
                    color = tint.copy(alpha = DETAIL_ALPHA),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (tier != CarouselTier.SMALL && !entry.isControlRow) {
            FavoriteToggle(entry, tint, onToggleFavorite, Modifier.align(Alignment.TopEnd))
        }
    }
}

/**
 * LazyColumn key for a set-list row. Heading rows are not deduped (only group keys are), and two
 * sections can share a name (`INSTALLED` in brushes and effects), so a heading's key carries its
 * position; a repeated key throws on composition.
 */
internal fun carouselRowKey(index: Int, row: Any): String =
    if (row is CarouselTabGroup) row.key else "section.$index.$row"

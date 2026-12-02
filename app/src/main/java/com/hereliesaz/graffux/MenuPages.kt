package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.Tool

/*
 * The pure rules of the one menu's photo page and mode pages: which photo tab shows, what opens the photo page,
 * and what shuts the pages that are modes of their own. MainActivity applies them to its `CarouselUi`, and
 * MenuPagesTest drives them as it does.
 */

/** Whether the menu is open on the photo page. */
internal val CarouselUi.onPhotoPage: Boolean get() = sheetOpen && category == CarouselCategory.PHOTO

/** The photo tab the open menu shows: what the host reads to arm the eyedropper, the crop frame and the histogram. */
internal val CarouselUi.photoTabShown: PhotoTab? get() = if (onPhotoPage) PhotoTab.ofKey(tab) else null

/**
 * The menu on the photo page's [tab] ([lastTab], the tab last shown, when null; the first tab the first time). An
 * adjustment layer's tile opens it on that layer's tab; the "A" key and the Adjust row of the layer menu open it on
 * the last one.
 */
internal fun CarouselUi.openPhoto(tab: PhotoTab?, lastTab: PhotoTab? = null): CarouselUi = copy(
    category = CarouselCategory.PHOTO,
    sheetOpen = true,
    tab = (tab ?: lastTab ?: PHOTO_TABS.first()).key,
    showingCarousel = false,
)

/** "A": shuts the menu while it is on the photo page, else opens it there ([openPhoto]). */
internal fun CarouselUi.togglePhoto(lastTab: PhotoTab?): CarouselUi =
    if (onPhotoPage) copy(sheetOpen = false, showingCarousel = false) else openPhoto(null, lastTab)

/** The pages that are a mode of their own: a tool picked from them, or in hand over them, shuts the menu. */
private val CarouselCategory.isModePage: Boolean get() =
    this == CarouselCategory.PHOTO || this == CarouselCategory.TOOLS

/**
 * The menu after the tool in hand changed to [tool]: a tool picked while the photo page or the Tools page is up shuts
 * the menu (the photo page is a mode of its own, and Fill or Text are picked to be used).
 * The other pages (Vector, Selection, Retouch, the brushes) stay up, as the sheet always did.
 */
internal fun CarouselUi.afterToolPicked(tool: Tool): CarouselUi =
    if (tool != Tool.NONE && sheetOpen && category.isModePage) {
        copy(sheetOpen = false, showingCarousel = false)
    } else {
        this
    }

/** The menu after another menu opened: the pages that are a mode of their own make way for it. */
internal fun CarouselUi.afterOtherMenuOpened(): CarouselUi =
    if (sheetOpen && category.isModePage) copy(sheetOpen = false, showingCarousel = false) else this

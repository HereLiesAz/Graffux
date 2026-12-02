@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import androidx.compose.runtime.saveable.SaverScope
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one menu's pure page rules ([MenuPages.kt]): what opens the photo page and on which tab, what shuts the pages that
 * are a mode of their own, and that the menu's state survives rotation and process death with the new pages in it.
 * MainActivity applies exactly these functions (`SheetDropDownWiringTest` fails if it stops).
 */
class MenuPagesTest {
    private val closed = CarouselUi(CarouselCategory.BRUSHES, sheetOpen = false, showingCarousel = false)
    private fun on(category: CarouselCategory, tab: String? = null) =
        CarouselUi(category, sheetOpen = true, tab = tab, showingCarousel = true)

    @Test
    fun `opening the photo page without a tab goes to the first, and to the last one shown when there is one`() {
        assertEquals(PhotoTab.LIGHT.key, closed.openPhoto(null).tab)
        assertEquals(PHOTO_TABS.first().key, closed.openPhoto(null).tab)
        assertEquals(PhotoTab.CURVES.key, closed.openPhoto(null, lastTab = PhotoTab.CURVES).tab)
        val open = closed.openPhoto(null)
        assertTrue(open.onPhotoPage)
        assertEquals(CarouselCategory.PHOTO, open.category)
        assertFalse("the page opens on its controls, not the peek", open.showingCarousel)
    }

    @Test
    fun `an adjustment tile opens its own tab whatever was last shown`() {
        val ui = closed.openPhoto(PhotoTab.HSL, lastTab = PhotoTab.CURVES)
        assertEquals(PhotoTab.HSL, ui.photoTabShown)
    }

    @Test
    fun `A toggles the photo page and the page is only the photo tab while it is open`() {
        val open = closed.togglePhoto(PhotoTab.COLOR)
        assertEquals(PhotoTab.COLOR, open.photoTabShown)
        val shut = open.togglePhoto(PhotoTab.COLOR)
        assertFalse(shut.sheetOpen)
        assertNull("a shut menu shows no photo tab (the eyedropper and crop frame go away)", shut.photoTabShown)
        assertNull("another page shows none either", on(CarouselCategory.VECTOR, "group.VECTOR").photoTabShown)
    }

    @Test
    fun `a tool picked over the photo or Tools page shuts the menu, over the other pages it stays`() {
        assertFalse(on(CarouselCategory.PHOTO, PhotoTab.LIGHT.key).afterToolPicked(Tool.FILL).sheetOpen)
        assertFalse(on(CarouselCategory.TOOLS, "group.TOOLS").afterToolPicked(Tool.TEXT).sheetOpen)
        for (page in listOf(CarouselCategory.VECTOR, CarouselCategory.SELECTION, CarouselCategory.TRANSFORM, CarouselCategory.EFFECTS, CarouselCategory.BRUSHES, CarouselCategory.VIEW)) {
            assertTrue("$page stays up", on(page).afterToolPicked(Tool.FILL).sheetOpen)
        }
        // Putting the tool down (NONE) is not a pick.
        assertTrue(on(CarouselCategory.PHOTO, PhotoTab.LIGHT.key).afterToolPicked(Tool.NONE).sheetOpen)
    }

    @Test
    fun `another menu opening makes the sheet make way on every page`() {
        assertFalse(on(CarouselCategory.PHOTO, PhotoTab.LIGHT.key).afterOtherMenuOpened().sheetOpen)
        for (page in CarouselCategory.entries) assertFalse("$page makes way", on(page).afterOtherMenuOpened().sheetOpen)
        // A shut sheet stays as it is.
        val shut = on(CarouselCategory.VECTOR).copy(sheetOpen = false)
        assertEquals(shut, shut.afterOtherMenuOpened())
    }

    @Test
    fun `a canvas touch or outside press shuts every page but the brush sheet in hand`() {
        for (page in listOf(CarouselCategory.PHOTO, CarouselCategory.TOOLS, CarouselCategory.VIEW, CarouselCategory.VECTOR)) {
            assertEquals("$page shuts", OpenSurfaceKind.LightDismiss, on(page).menuSurfaceKind(Tool.FILL))
        }
        assertEquals(
            "the brush sheet only hides while drawing",
            OpenSurfaceKind.StaysOverCanvas, on(CarouselCategory.BRUSHES).menuSurfaceKind(Tool.BRUSH),
        )
    }

    @Test
    fun `the new pages survive rotation and process death`() {
        val scope = SaverScope { true }
        for (ui in listOf(
            on(CarouselCategory.PHOTO, PhotoTab.LAYER.key), on(CarouselCategory.TOOLS, "group.TOOLS"),
            on(CarouselCategory.VIEW, "group.VIEW"),
        )) {
            val saved = with(CarouselUi.Saver) { scope.save(ui) }!!
            assertEquals(ui, CarouselUi.Saver.restore(saved))
        }
    }
}

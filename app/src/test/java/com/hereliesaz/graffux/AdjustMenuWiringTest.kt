package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `AdjustMenuUiTest` composes [AdjustMenu] wired through [adjustButtonAnchor] as MainActivity does; this fails if the
 * production call site stops doing the same: the Adjust button reports its bounds through the shared modifier, the
 * menu is composed once from that anchor, back and the canvas touch close it, the rail button lights while it is
 * open, and the old sheet container for the photo tabs is gone.
 */
class AdjustMenuWiringTest {
    private fun source(name: String): String =
        listOf(
            File("src/main/java/com/hereliesaz/graffux/$name"),
            File("app/src/main/java/com/hereliesaz/graffux/$name"),
        ).first { it.isFile }.readText()
            .replace(Regex("(?s)/\\*.*?\\*/"), "")
            .replace(Regex("(?m)(?<!:)//.*$"), "")

    private val main get() = source("MainActivity.kt")

    @Test
    fun `the top bar Adjust button reports its bounds through the shared modifier`() {
        assertEquals(1, Regex("""adjustAnchor = Modifier\.adjustButtonAnchor\(railAnchors\)""").findAll(main).count())
        assertEquals(1, Regex("""fun Modifier\.adjustButtonAnchor\(""").findAll(source("SideRailAnchors.kt")).count())
        // The rail hands that modifier to the button itself, at both places the button can sit.
        assertEquals(2, Regex("""modifier = callbacks\.adjustAnchor""").findAll(source("ToolRail.kt")).count())
    }

    @Test
    fun `the drop-down is composed once, anchored to that button and placed by the shared host`() {
        assertEquals(1, Regex("""\bAdjustMenu\(""").findAll(main).count())
        assertEquals(1, Regex("""anchor = railAnchors\.adjust,""").findAll(main).count())
        val menu = source("AdjustMenu.kt")
        assertEquals(1, Regex("""\bAnchoredDropDown\(""").findAll(menu).count())
        assertTrue(menu.contains("PhotoSheetBody("))
    }

    @Test
    fun `back and a canvas touch close it and the button toggles it`() {
        assertEquals(1, Regex("""BackLayer\(adjustOpen\)\s*\{\s*adjustOpen = false\s*\}""").findAll(main).count())
        val onTouch = main.substringAfter("rememberChromeVisibility(").substringBefore("carouselUi.afterCanvasTouch")
        assertTrue("the canvas touch closes it", onTouch.contains("adjustOpen = false"))
        val open = main.substringAfter("val openAdjust").substringBefore("val otherMenuOpen")
        assertTrue("a second press shuts it", open.contains("if (adjustOpen)") && open.contains("adjustOpen = false"))
        assertTrue("it opens", open.contains("adjustOpen = true"))
        val otherMenu = "LaunchedEffect(otherMenuOpen) { if (otherMenuOpen) adjustOpen = false }"
        assertTrue("another menu closes it", main.contains(otherMenu))
    }

    @Test
    fun `the rail button is lit while it is open and the keyboard shortcut drives the same state`() {
        assertTrue(main.contains("if (adjustOpen) add(PHOTO_RAIL_ID)"))
        assertTrue(main.contains("photoShortcut(e, photoOpen = adjustOpen, openAdjust = openAdjust"))
        assertTrue(main.contains("onAdjust = openAdjust"))
    }

    @Test
    fun `the photo tabs are no longer hosted in the carousel sheet`() {
        assertFalse(main.contains("PhotoSheetBody"))
        assertFalse(Regex("""\bphoto\s*=""").containsMatchIn(source("BottomCarousel.kt")))
        assertFalse(Regex("""val photo\b""").containsMatchIn(source("BottomCarousel.kt")))
        assertFalse(source("CarouselSheet.kt").contains("PhotoSheetBody"))
        assertFalse(source("BrushSheet.kt").contains("photo"))
    }

    @Test
    fun `the menu hosts the controls unchanged`() {
        val menu = source("AdjustMenu.kt")
        assertTrue(menu.contains("verticalScroll(rememberScrollState(), enabled = !drag.active)"))
        assertTrue(menu.contains("""testTag("adjust.menu")"""))
        assertTrue(main.contains("photoActions"))
        assertTrue(main.contains("drag = photoDrag"))
    }
}

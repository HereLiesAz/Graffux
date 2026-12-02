package com.hereliesaz.graffux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * System Back from the editor's modes used to reach the Activity and close the app: a running export or merge, hidden
 * UI (full-screen art), Animation Assist and a Warp/Distort session had no Back layer. These pin the layers
 * MainActivity registers for them (BackWiringTest pins that it does), and the Settings round trip.
 */
class ModeBackLayersTest {
    private val log = mutableListOf<String>()
    private val actions = ModeBackActions(
        onLoading = { log += "loading" },
        restoreUi = { log += "restore" },
        closeAnimation = { log += "animation" },
        askWarp = { log += "warp" },
    )

    private fun back(state: ModeBackState, middle: List<BackLayer> = emptyList()) {
        val layers = modeBackLayersAbove(state, actions) + middle + modeBackLayersBelow(state, actions)
        layers.topmost()?.close?.invoke()
    }

    @Test fun `with no mode open Back is left to the Activity`() {
        val layers = modeBackLayersAbove(ModeBackState(), actions) + modeBackLayersBelow(ModeBackState(), actions)
        assertNull(layers.topmost())
    }

    @Test fun `Back during an export or merge asks about it instead of leaving`() {
        back(ModeBackState(loading = true))
        assertEquals(listOf("loading"), log)
    }

    @Test fun `Back with the interface hidden brings it back`() {
        back(ModeBackState(uiHidden = true))
        assertEquals(listOf("restore"), log)
    }

    @Test fun `Back in Animation Assist closes it`() {
        back(ModeBackState(animationOpen = true))
        assertEquals(listOf("animation"), log)
    }

    @Test fun `Back inside a Warp or Distort session asks to apply or discard`() {
        back(ModeBackState(warpSession = true))
        assertEquals(listOf("warp"), log)
    }

    @Test fun `a running operation outranks everything, hidden UI outranks the rest`() {
        back(ModeBackState(loading = true, uiHidden = true, animationOpen = true, warpSession = true))
        assertEquals(listOf("loading"), log)
        log.clear()
        back(ModeBackState(uiHidden = true, animationOpen = true, warpSession = true))
        assertEquals(listOf("restore"), log)
    }

    @Test fun `an open menu closes before the warp prompt or Animation Assist`() {
        val menu = BackLayer(true) { log += "menu" }
        back(ModeBackState(animationOpen = true, warpSession = true), listOf(menu))
        assertEquals(listOf("menu"), log)
        log.clear()
        back(ModeBackState(animationOpen = true, warpSession = true))
        assertEquals(listOf("animation"), log)
    }

    // Crop editing is the photo menu's Crop tab being up, and that menu is the sheet Back layer: closing it ends the
    // mode, so crop needs no layer of its own (the audit's E-06 listed it; it was already covered).
    @Test fun `Back from crop editing is the sheet closing, which ends crop editing`() {
        val crop = CarouselUi(CarouselCategory.PHOTO, sheetOpen = true, tab = PhotoTab.CROP.key)
        assertEquals(PhotoTab.CROP, crop.photoTabShown)
        val afterBack = crop.copy(sheetOpen = false, showingCarousel = false)
        assertNull(afterBack.photoTabShown)
    }

    /** One MainActivity frame: the flags the click set, then the effect that resolves them. */
    private fun frame(nav: SettingsNav, pageOpen: Boolean) = nav.settle(pageOpen)

    @Test fun `a page opened from Settings returns to Settings when it closes`() {
        // onRailDesigner = { showSettings = false; showRailDesigner = true }
        var nav = SettingsNav().set(true).set(false)
        nav = frame(nav, pageOpen = true)
        assertFalse(nav.visible(pageOpen = true))
        // the page closes
        assertTrue(nav.visible(pageOpen = false))
        nav = frame(nav, pageOpen = false)
        assertEquals(SettingsNav(settingsOpen = true), nav)
    }

    @Test fun `a page opened from elsewhere does not open Settings when it closes`() {
        // The View menu's Rail designer: Settings was never open, so showSettings is never set.
        var nav = frame(SettingsNav(), pageOpen = true)
        nav = frame(nav, pageOpen = false)
        assertFalse(nav.visible(pageOpen = false))
    }

    @Test fun `closing Settings with no page up is a plain close`() {
        // onClose = { showSettings = false }
        val nav = frame(SettingsNav().set(true).set(false), pageOpen = false)
        assertEquals(SettingsNav(), nav)
        assertFalse(nav.visible(pageOpen = false))
    }

    @Test fun `Settings stays open while no page is involved`() {
        val nav = frame(SettingsNav().set(true), pageOpen = false)
        assertTrue(nav.visible(pageOpen = false))
    }

    @Test fun `the round trip leaves no stale return`() {
        var nav = frame(SettingsNav().set(true).set(false), pageOpen = true)
        nav = frame(frame(nav, pageOpen = false), pageOpen = false).set(false)
        assertEquals(SettingsNav(), frame(nav, pageOpen = false))
    }
}

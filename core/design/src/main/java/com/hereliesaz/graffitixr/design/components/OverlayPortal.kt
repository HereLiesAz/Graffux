@file:Suppress("FunctionNaming")

package com.hereliesaz.graffitixr.design.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/*
 * A layer at the root that anything can post a surface to, so a pop-up that used to be a platform window (its own
 * window, which the root press observer cannot see and which swallowed the outside press) is an ordinary node of the
 * main window instead: registered in [OpenSurfaceHost], closed by the same rule, and its outside press reaches
 * whatever is beneath. Contract: spec/chrome-layout.md, "Open surfaces".
 */

/** What is posted to the root layer, in the order it was posted (later is drawn above). */
@Stable
class OverlayPortal {
    internal class Entry(var content: @Composable () -> Unit)

    internal val entries = mutableStateListOf<Entry>()

    /** How many surfaces are posted. */
    val size: Int get() = entries.size
}

/** The root layer a host provides; null in a standalone screen or preview, where [InOverlay] draws in place. */
val LocalOverlayPortal = staticCompositionLocalOf<OverlayPortal?> { null }

/**
 * Draws what has been posted, over the whole parent. It takes no touch of its own: only what is posted does, so a
 * press on the empty layer reaches whatever is under it. Compose it once, above the chrome, inside the
 * providers the posted content reads (the registry, the chrome obstacles).
 */
@Composable
fun OverlayPortalHost(portal: OverlayPortal, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        portal.entries.forEach { entry -> key(entry) { entry.content() } }
    }
}

/**
 * Draws [content] in the root layer ([OverlayPortalHost]) while it is composed, or in place when no host provides
 * one. [content] is its own full-size layer: it places itself (as [AnchoredDropDown] does).
 */
@Composable
fun InOverlay(content: @Composable () -> Unit) {
    val portal = LocalOverlayPortal.current
    if (portal == null) {
        content()
        return
    }
    val latest = rememberUpdatedState(content)
    // The host composes the entry, so the surface it was posted from is carried over by hand.
    val parent = LocalOpenSurfaceParent.current
    val latestParent = rememberUpdatedState(parent)
    val entry = remember(portal) {
        OverlayPortal.Entry {
            CompositionLocalProvider(LocalOpenSurfaceParent provides latestParent.value) { latest.value() }
        }
    }
    DisposableEffect(portal, entry) {
        portal.entries.add(entry)
        onDispose { portal.entries.remove(entry) }
    }
}

/**
 * [content] with a root layer behind it: provides an [OverlayPortal] to everything in [content] and draws what is
 * posted over it. What an app root, a preview or a test uses when it has no layer of its own.
 */
@Composable
fun OverlayRoot(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val portal = remember { OverlayPortal() }
    Box(modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalOverlayPortal provides portal) { content() }
        OverlayPortalHost(portal)
    }
}

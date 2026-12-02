package com.hereliesaz.graffux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.hereliesaz.graffitixr.design.components.LocalChromeObstacles
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind
import com.hereliesaz.graffitixr.design.components.OpenSurfaceScope
import com.hereliesaz.graffitixr.design.components.openSurface
import com.hereliesaz.graffitixr.design.components.subtractRects

/**
 * Wraps a photo overlay (the Crop frame, Heal's spots, Red-eye's circles, the Local mask brush, HSL's eyedropper).
 *
 * Each of those claims every press on the photo and is composed only while its photo tab is up. A press on one is
 * therefore a press in the menu that holds the tab ([menuId], the sheet's registry id): without this the root
 * outside-press observer would shut the menu on the first press, the overlay would leave the composition mid-gesture
 * and the gesture would be cut. The overlay registers as a [OpenSurfaceKind.Persistent] child of the menu: it never
 * closes, and a press in it keeps its parent open. Its region is the window less the chrome drawn over it, so a press
 * on a rail, the top bar or a docked panel is outside it and shuts the menu (and the overlay with it, as it is
 * composed only while its tab is up) and takes the keyboard off a text field; only a press on the photo is "inside".
 */
@Composable
@Suppress("FunctionNaming")
internal fun PhotoOverlaySurface(menuId: Any, content: @Composable () -> Unit) {
    val obstacles = LocalChromeObstacles.current
    OpenSurfaceScope(menuId) {
        Box(
            Modifier.fillMaxSize().openSurface(
                OpenSurfaceKind.Persistent, dismiss = {}, backCloses = false,
                // The overlay fills the window, but a rail, the top bar or a docked panel drawn over it is not a
                // press on the photo: it shuts the menu and takes the keyboard off a field like any press outside.
                region = { own -> subtractRects(own, obstacles?.snapshot().orEmpty()) },
            ),
        ) {
            content()
        }
    }
}

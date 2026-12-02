package com.hereliesaz.graffux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind
import com.hereliesaz.graffitixr.design.components.OpenSurfaceScope
import com.hereliesaz.graffitixr.design.components.openSurface

/**
 * Wraps a photo overlay (the Crop frame, Heal's spots, Red-eye's circles, the Local mask brush, HSL's eyedropper).
 *
 * Each of those claims every press on the photo and is composed only while its photo tab is up. A press on one is
 * therefore a press in the menu that holds the tab ([menuId], the sheet's registry id): without this the root
 * outside-press observer would shut the menu on the first press, the overlay would leave the composition mid-gesture
 * and the gesture would be cut. The overlay registers as a [OpenSurfaceKind.Persistent] child of the menu: it never
 * closes, and a press in it keeps its parent open (a press outside the menu and outside the overlay still closes
 * both, so an overlay that is not up leaves the canvas as free to click away as before).
 */
@Composable
@Suppress("FunctionNaming")
internal fun PhotoOverlaySurface(menuId: Any, content: @Composable () -> Unit) {
    OpenSurfaceScope(menuId) {
        Box(Modifier.fillMaxSize().openSurface(OpenSurfaceKind.Persistent, dismiss = {}, backCloses = false)) {
            content()
        }
    }
}

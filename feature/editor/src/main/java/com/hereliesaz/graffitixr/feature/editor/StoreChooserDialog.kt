package com.hereliesaz.graffitixr.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.hereliesaz.graffitixr.design.theme.Gx
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape
import com.hereliesaz.graffitixr.design.components.SurfaceKind
import com.hereliesaz.graffitixr.design.components.ToolSurface

/**
 * Where to get extensions from.
 *
 * Acquisition is delegated — Graffux is a host, not a marketplace (azphalt spec/store-app.md) — and
 * there are two ways to reach one, which are not interchangeable. The Android store app hands
 * verified bytes straight back to this app through an Intent, so an install is one round trip. The
 * web storefront is a browser: it can show and sell anything in the catalogue, but getting a package
 * from it back into the app goes through the `azphalt://install` deep link rather than a direct
 * hand-off.
 *
 * Only one of those is guaranteed to exist. A host with no store app installed is "a host with no
 * *browse* affordance, not a broken one" (spec § Discovery), so this asks rather than assuming, and
 * says which route is actually available before the user picks.
 *
 * [storeAppInstalled] decides what **Android** does, not whether it is offered: with no store app it
 * leads to installing one instead of dead-ending, which is the more useful answer to "I chose Android
 * and there is no Android store".
 */
@Composable
fun StoreChooserDialog(
    storeAppInstalled: Boolean,
    onWeb: () -> Unit,
    onAndroid: () -> Unit,
    onCancel: () -> Unit,
) {
    // A ToolSurface quick form, not AlertDialog: this is a non-destructive "where do you want to
    // browse from" choice, not a gate on an irreversible action, so it opens like the other quick
    // forms (AddContentDialog, SaveProjectDialog): a bottom sheet on a phone, a centred sheet on a
    // tablet. Contrast ConfirmDialog, which stays a real AlertDialog on
    // purpose: it gates an action that can't be undone, and needs the canvas actually blocked.
    ToolSurface(kind = SurfaceKind.FORM, title = stringResource(R.string.chooser_title), onDismiss = onCancel) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Gx.Space.s8)) {
            GraffuxButton(
                text = stringResource(R.string.chooser_web),
                onClick = onWeb,
                shape = GraffuxButtonShape.RECTANGLE,
                modifier = Modifier.fillMaxWidth(),
            )
            GraffuxButton(
                text = stringResource(if (storeAppInstalled) R.string.chooser_app else R.string.chooser_get_app),
                onClick = onAndroid,
                shape = GraffuxButtonShape.RECTANGLE,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

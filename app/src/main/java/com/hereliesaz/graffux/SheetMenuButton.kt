package com.hereliesaz.graffux

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.GraffuxIcons
import com.hereliesaz.graffitixr.design.theme.Gx

/**
 * The menu's button, in the top bar's second slot right after Colour. The menu ([SheetDropDown]: the sheet, which
 * holds every tool, view control and photo page) hangs from it and it opens and closes the menu. The host reports
 * where it is on screen with `Modifier.menuButtonAnchor` (screen pixels, the same space as the chrome registry), so
 * the drop-down follows it wherever the bar puts it. Its 48dp target is the bar's own slot.
 */
@Suppress("FunctionNaming")
@Composable
internal fun SheetMenuButton(
    open: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.sheet_menu_description)
    val label = stringResource(if (open) R.string.sheet_close else R.string.sheet_menu_open)
    val state = stringResource(if (open) R.string.logo_menu_state_open else R.string.logo_menu_state_closed)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(rememberRailTouch())
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onToggle)
            .semantics {
                contentDescription = description
                stateDescription = state
            }
            .testTag("sheet.menu"),
    ) {
        if (open) {
            Box(
                Modifier.size(RailButtonSize).clip(CircleShape).background(SheetOpenFill)
                    .border(Gx.Strokes.hair, RailInk, CircleShape),
            )
        }
        Icon(
            painterResource(GraffuxIcons.Menu),
            contentDescription = null,
            tint = RailInk,
            modifier = Modifier.size(MenuGlyphSize),
        )
    }
}

@Suppress("MagicNumber")
private val SheetOpenFill = com.hereliesaz.graffitixr.design.theme.Graphite900
private val MenuGlyphSize = 22.dp

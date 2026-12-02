@file:Suppress("MagicNumber", "MaxLineLength", "LongParameterList", "CyclomaticComplexMethod", "MatchingDeclarationName", "FunctionNaming", "LongMethod", "TooManyFunctions")

package com.hereliesaz.graffux

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.design.RailIcons
import com.hereliesaz.graffitixr.design.components.AnchoredDropDown
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.DropSide
import com.hereliesaz.graffitixr.design.components.screenBounds

/**
 * The logo menu: the Graffux mark at the top-right of the editor. Its drop-down is placed by
 * [AnchoredDropDown], clear of every rail and panel. [fixedTopSlot] keeps the
 * toolbar mark in the same slot when the menu opens; standalone previews retain their insets.
 * [rows] is whatever page the menu is on (the top level, or View…); a [MenuRow.Page] row swaps
 * pages without closing it, anything else closes it.
 */
@Suppress("FunctionNaming")
@Composable
internal fun LogoMenu(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    rows: List<MenuRow>,
    modifier: Modifier = Modifier,
    fixedTopSlot: Boolean = false,
    /** The top bar's end padding the fixed slot sits inside ([TopBarLayout.pillPadding]). */
    pillPadding: Dp = RailPillPadding,
) {
    val description = stringResource(R.string.logo_menu_description)
    val openLabel = stringResource(R.string.logo_menu_open)
    val closeLabel = stringResource(R.string.logo_menu_close)
    val state = stringResource(if (open) R.string.logo_menu_state_open else R.string.logo_menu_state_closed)
    var anchor by remember { mutableStateOf<DropRect?>(null) }
    // The host fills the parent but draws and hit-tests only the mark and the menu, so the drop-down
    // can go anywhere in the chrome's frame, clear of the rails ([AnchoredDropDown]).
    Box(modifier.fillMaxSize()) {
        // The editor's rightmost slot uses the same touch-target inset as the other top controls.
        // Standalone menu previews retain their original corner measurements.
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.align(Alignment.TopEnd).padding(
                top = if (fixedTopSlot) TopBarButtonTop + LogoTouchPad else RailTopInset,
                end = if (fixedTopSlot) {
                    RailSideInset + pillPadding
                } else {
                    (if (open) RailSideInset else LogoShutEndInset) - LogoTouchPad
                },
            ),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    // A 48dp target around the mockup's 44dp button; the 2dp each side comes out of the
                    // corner insets so the drawn button stays where the mockup puts it.
                    .offset(y = -LogoTouchPad)
                    .size(RailTouchSize)
                    .onGloballyPositioned { anchor = it.screenBounds() }
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = if (open) closeLabel else openLabel) {
                        onOpenChange(!open)
                    }
                    // The button says what it is and whether its menu is showing: the same node
                    // announces "Graffux menu, open" and offers "close menu", rather than only a label.
                    .semantics {
                        contentDescription = description
                        stateDescription = state
                    }
                    .testTag("logo.menu"),
            ) {
                if (open) {
                    Box(
                        Modifier.size(RailButtonSize).clip(CircleShape).background(LogoOpenFill)
                            .border(1.dp, RailInk, CircleShape),
                    )
                }
                Image(RailIcons.LogoMark, contentDescription = null, modifier = Modifier.size(26.dp))
            }
        }
        if (open) {
            AnchoredMenuPanel(
                anchor = anchor, rows = rows, onDismiss = { onOpenChange(false) }, preferredSide = DropSide.BELOW,
            )
        }
    }
}

private val LogoShutEndInset = 18.dp
private val LogoTouchPad = 2.dp
private val LogoOpenFill = Color(0xFF161618)

package com.hereliesaz.graffux

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.photo.PhotoAdjustment
import com.hereliesaz.graffitixr.design.components.AnchoredDropDown
import com.hereliesaz.graffitixr.design.components.DropRect
import com.hereliesaz.graffitixr.design.components.DropSide
import com.hereliesaz.graffitixr.design.R as DesignR

/**
 * The Adjust drop-down: the photo tabs and the open tab's controls ([PhotoSheetBody]) as a drop-down from the top
 * bar's Adjust button, placed by [AnchoredDropDown] clear of every rail, the top bar and any docked panel, like the
 * logo menu. It is placed as if [AdjustMenuMinWidth] wide, then widened into the room the chrome leaves beside that
 * spot, up to the slider column's width; a menu that came out taller than its room scrolls inside it. While a slider
 * is dragged ([PhotoDrag]) everything but that row's pill is drawn away, this card included, and the menu does not
 * scroll, so the row stays where the finger is. [tools] is the left rail's tools (everything but the brush size),
 * drawn above the tabs.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun AdjustMenu(
    anchor: DropRect?,
    tab: PhotoTab?,
    adjustment: PhotoAdjustment?,
    actions: PhotoActions,
    drag: PhotoDrag,
    state: PhotoSheetState,
    crop: CropContext?,
    retouch: RetouchContext?,
    onSelectTab: (PhotoTab) -> Unit,
    tools: (@Composable () -> Unit)? = null,
) {
    val name = stringResource(DesignR.string.rail_adjust_photo)
    AnchoredDropDown(
        anchor,
        preferredSide = DropSide.BELOW,
        fillWidth = PhotoSheetStyle.ColumnMaxWidth,
        gap = RailEdgeGap,
        minWidth = AdjustMenuMinWidth,
    ) {
        Column(
            Modifier
                .widthIn(max = PhotoSheetStyle.ColumnMaxWidth)
                .then(
                    if (drag.active) {
                        Modifier
                    } else {
                        Modifier
                            .clip(MenuShape)
                            .background(RailFill.copy(alpha = 0.97f))
                            .border(1.dp, RailBorder, MenuShape)
                    },
                )
                .verticalScroll(rememberScrollState(), enabled = !drag.active)
                .semantics { paneTitle = name; isTraversalGroup = true }
                .testTag("adjust.menu"),
        ) {
            // The tools the side rail gave up (ToolRailSection.MENU_TOOLS), above the tabs. Drawn away, still laid
            // out, while a slider is dragged, like the tab list, so the dragged row does not move.
            if (tools != null) {
                Box(Modifier.alpha(if (drag.active) 0f else 1f).testTag("adjust.tools")) { tools() }
            }
            PhotoSheetBody(
                tab = tab,
                adjustment = adjustment,
                actions = actions,
                drag = drag,
                onSelectTab = onSelectTab,
                state = state,
                crop = crop,
                retouch = retouch,
            )
        }
    }
}

/** The narrowest the drop-down is placed at, before it is widened into the room beside its spot. */
internal val AdjustMenuMinWidth = 240.dp

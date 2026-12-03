@file:Suppress("MagicNumber", "MaxLineLength", "LongParameterList", "CyclomaticComplexMethod", "MatchingDeclarationName", "FunctionNaming", "LongMethod", "TooManyFunctions")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.theme.Gx
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One row of a chrome menu (the logo menu, a layer's menu, the brush's long-press menu). */
internal sealed interface MenuRow {
    /** A tap that does something and closes the menu. */
    data class Action(val text: String, val onClick: () -> Unit, val destructive: Boolean = false) : MenuRow

    /** An on/off property that acts and closes, read to TalkBack as a checkbox with its state. */
    data class Check(val label: String, val checked: Boolean, val onClick: () -> Unit) : MenuRow

    /** A section's heading: not tappable, read as a heading. */
    data class Header(val text: String) : MenuRow

    /** A text field, applied on Done; closes the menu. */
    data class Input(val hint: String, val initialValue: String, val onSubmit: (String) -> Unit) : MenuRow

    /** An on/off that stays open so several can be flipped in one visit. */
    data class Toggle(val label: String, val checked: Boolean, val onToggle: (Boolean) -> Unit) : MenuRow

    /** A tap that changes what the menu shows and keeps it open (View…, ‹ Back). */
    data class Page(val text: String, val onClick: () -> Unit) : MenuRow

    data object Divider : MenuRow
}

/** Collects [MenuRow]s; the receiver of every menu-building function in the app. */
internal class MenuBuilder {
    val rows = mutableListOf<MenuRow>()

    fun listItem(text: String, onClick: () -> Unit) {
        rows += MenuRow.Action(text, onClick)
    }

    /** An action that removes or wipes something: drawn apart, in the warning colour. */
    fun destructiveItem(text: String, onClick: () -> Unit) {
        rows += MenuRow.Action(text, onClick, destructive = true)
    }

    fun check(label: String, checked: Boolean, onClick: () -> Unit) {
        rows += MenuRow.Check(label, checked, onClick)
    }

    /** Starts a section: a divider (unless it is the first row) and a heading. */
    fun section(title: String) {
        if (rows.isNotEmpty()) rows += MenuRow.Divider
        rows += MenuRow.Header(title)
    }

    fun inputItem(hint: String, initialValue: String, onSubmit: (String) -> Unit) {
        rows += MenuRow.Input(hint, initialValue, onSubmit)
    }

    fun toggle(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
        rows += MenuRow.Toggle(label, checked, onToggle)
    }

    fun page(text: String, onClick: () -> Unit) {
        rows += MenuRow.Page(text, onClick)
    }

    fun divider() {
        rows += MenuRow.Divider
    }
}

/** The top of the logo menu: New first, then the View… page. */
internal fun MenuBuilder.mainMenuLead(newLabel: String, viewLabel: String, onNew: () -> Unit, onView: () -> Unit) {
    listItem(newLabel, onNew)
    page(viewLabel, onView)
}

internal fun buildMenu(block: MenuBuilder.() -> Unit): List<MenuRow> = MenuBuilder().apply(block).rows

internal val MenuShape = Gx.Corner.Panel

/** A menu panel's widest size; its rows fill it, so it is also the width a menu asks for when placed. */
internal val MenuPanelMaxWidth = 280.dp

/**
 * A menu panel: [rows] under an optional [title], scrolling past [maxHeight]. No scrim and no
 * tap-catcher: a touch on the canvas closes it (see [CanvasTouch]), and so does any row that acts.
 */
@Suppress("FunctionNaming", "LongMethod")
@Composable
internal fun MenuPanel(
    rows: List<MenuRow>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    maxHeight: Dp = 520.dp,
    /** What a screen reader calls this panel when it has no visible [title]. */
    paneLabel: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val paneName = title ?: paneLabel ?: stringResource(R.string.menu_pane_title)
    Column(
        modifier = modifier
            .widthIn(min = 200.dp, max = MenuPanelMaxWidth)
            .heightIn(max = maxHeight)
            .clip(MenuShape)
            .background(RailFill.copy(alpha = 0.97f))
            .border(Gx.Strokes.hair, RailBorder, MenuShape)
            .verticalScroll(rememberScrollState())
            .padding(vertical = Gx.Space.s8)
            // Announced as it opens, named by its title (else just "Menu"), and read as one group.
            .semantics { paneTitle = paneName; isTraversalGroup = true }
            .testTag("chrome.menu"),
    ) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurface.copy(alpha = 0.6f),
                maxLines = 1,
                modifier = Modifier.padding(horizontal = Gx.Space.s16, vertical = Gx.Space.s8),
            )
        }
        rows.forEach { row ->
            when (row) {
                is MenuRow.Action -> MenuText(
                    row.text,
                    color = null,
                ) { onDismiss(); row.onClick() }
                is MenuRow.Check -> MenuCheck(row) { onDismiss(); row.onClick() }
                is MenuRow.Header -> Text(
                    row.text,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurface.copy(alpha = 0.6f),
                    maxLines = 1,
                    modifier = Modifier
                        .padding(horizontal = Gx.Space.s16, vertical = Gx.Space.s4)
                        .semantics { heading() },
                )
                is MenuRow.Page -> MenuText(row.text, onClick = row.onClick)
                is MenuRow.Toggle -> MenuToggle(row)
                is MenuRow.Input -> MenuInput(row) { onDismiss() }
                MenuRow.Divider -> Box(
                    Modifier
                        .padding(vertical = Gx.Space.s4)
                        .fillMaxWidth()
                        .height(Gx.Strokes.hair)
                        .background(RailBorder),
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun MenuText(text: String, trailing: String? = null, color: Color? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            // The touch-target minimum (larger at large text), and room for the text at larger font scales.
            .heightIn(min = menuRowHeight())
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Gx.Space.s16, vertical = Gx.Space.s8),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = color ?: MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = Gx.Space.s8))
        }
    }
}

/**
 * An on/off row that stays open. The drawn row says "label: shown" with a dot; a screen reader gets a
 * checkbox with its state, named by that same visible text (so a voice-control user can say what they see),
 * and the dot is left out rather than read as "black circle".
 */
@Suppress("FunctionNaming")
@Composable
private fun MenuToggle(row: MenuRow.Toggle) {
    val visible = stringResource(if (row.checked) R.string.menu_toggle_shown else R.string.menu_toggle_hidden, row.label)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = menuRowHeight())
            .toggleable(value = row.checked, role = Role.Checkbox, onValueChange = { row.onToggle(it) })
            .padding(horizontal = Gx.Space.s16, vertical = Gx.Space.s8)
            .clearAndSetSemantics { contentDescription = visible },
    ) {
        Text(
            visible,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            if (row.checked) "●" else "○",
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = Gx.Space.s8),
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun MenuCheck(row: MenuRow.Check, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = menuRowHeight())
            .toggleable(value = row.checked, role = Role.Checkbox, onValueChange = { onClick() })
            .padding(horizontal = Gx.Space.s16, vertical = Gx.Space.s8),
    ) {
        Text(
            row.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        // Drawn only; TalkBack reads the checkbox state from toggleable.
        Text(
            stringResource(if (row.checked) R.string.settings_on else R.string.settings_off),
            style = MaterialTheme.typography.labelMedium,
            color = if (row.checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.padding(start = Gx.Space.s8).clearAndSetSemantics { },
        )
    }
}

/** A menu row's least height: the 48dp touch minimum, the large target once the font scale reaches [Gx.Hit.LARGE_FONT_SCALE]. */
@Composable
internal fun menuRowHeight(): Dp = Gx.Hit.forScale(LocalDensity.current.fontScale)

@Suppress("FunctionNaming")
@Composable
private fun MenuInput(row: MenuRow.Input, onDone: () -> Unit) {
    var value by remember(row.initialValue) { mutableStateOf(row.initialValue) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = Gx.Space.s16, vertical = Gx.Space.s8)) {
        Text(row.hint, style = MaterialTheme.typography.labelSmall, color = colors.onSurface.copy(alpha = 0.6f))
        BasicTextField(
            value = value,
            onValueChange = { value = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { row.onSubmit(value); onDone() }),
            modifier = Modifier
                .padding(top = Gx.Space.s4)
                .width(240.dp)
                .border(Gx.Strokes.hair, RailBorder, Gx.Corner.Control)
                .background(Color.Black.copy(alpha = 0.3f))
                .padding(horizontal = Gx.Space.s8, vertical = Gx.Space.s8),
        )
    }
}

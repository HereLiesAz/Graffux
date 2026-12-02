package com.hereliesaz.graffux

import androidx.compose.ui.res.stringResource
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.hereliesaz.graffitixr.design.components.GraffuxAlertDialog
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape
import kotlinx.coroutines.launch

/** Saves an available update across recreation (rotation, theme change). */
private val AvailableSaver = listSaver<UpdateStatus.Available?, String>(
    save = { it?.let { u -> listOf(u.channel.name, u.version, u.uri.toString()) }.orEmpty() },
    restore = { UpdateStatus.Available(UpdateChannel.valueOf(it[0]), it[1], Uri.parse(it[2])) },
)

/**
 * The quiet launch check: once per launch (not per recreation), and only an available update
 * speaks. Up to date and failures (offline, rate-limited) say nothing. The check and its result
 * both survive recreation, so a rotation mid-check neither loses nor repeats it.
 */
@Suppress("FunctionNaming")
@Composable
fun LaunchUpdatePrompt() {
    val context = LocalContext.current
    var done by rememberSaveable { mutableStateOf(false) }
    var update by rememberSaveable(stateSaver = AvailableSaver) { mutableStateOf<UpdateStatus.Available?>(null) }
    LaunchedEffect(Unit) {
        if (done) return@LaunchedEffect
        // Off in Settings, or snoozed by Later: no network call and no dialog.
        if (PrivacyConsent.shouldCheckForUpdateOnLaunch(context.applicationContext)) {
            update = AppUpdateCheck.check(context.applicationContext) as? UpdateStatus.Available
        }
        done = true
    }
    update?.let { available -> LaunchUpdateDialog(available, onClosed = { update = null }) }
}

/**
 * The launch prompt's dialog with its two ways out wired as the privacy policy describes them: Back or a tap outside
 * only close it (it asks again next launch, so an accidental tap cannot hide an update for a week), and only Later
 * holds the launch check back for a week.
 */
@Suppress("FunctionNaming")
@Composable
internal fun LaunchUpdateDialog(available: UpdateStatus.Available, onClosed: () -> Unit) {
    val context = LocalContext.current
    UpdateDialog(
        available,
        onDismiss = onClosed,
        onLater = { PrivacyConsent.snoozeUpdatePrompt(context.applicationContext); onClosed() },
    )
}

/**
 * The update modal: Update opens the channel, Later closes it and holds the launch prompt back ([onLater]). Back and a
 * tap outside only close it ([onDismiss], with no snooze): an accidental tap must not hide an update for a week.
 */
@Suppress("FunctionNaming")
@Composable
fun UpdateDialog(update: UpdateStatus.Available, onDismiss: () -> Unit, onLater: () -> Unit = onDismiss) {
    val context = LocalContext.current
    GraffuxAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_available)) },
        text = {
            Text(stringResource(R.string.update_available_message, update.version, update.channel.label))
        },
        confirmButton = {
            GraffuxButton(
                text = stringResource(R.string.update_open_channel, update.channel.label),
                onClick = { onDismiss(); AppUpdateCheck.open(context, update) },
                shape = GraffuxButtonShape.RECTANGLE,
                modifier = Modifier.testTag("update.open"),
            )
        },
        dismissButton = {
            GraffuxButton(
                text = stringResource(R.string.update_later),
                onClick = onLater,
                shape = GraffuxButtonShape.RECTANGLE,
                modifier = Modifier.testTag("update.later"),
            )
        },
    )
}

/** Settings row: checks on tap, reports the result, and opens the update when there is one. */
@Suppress("FunctionNaming")
@Composable
fun CheckForUpdatesRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<UpdateStatus?>(null) }
    var prompt by remember { mutableStateOf<UpdateStatus.Available?>(null) }
    prompt?.let { UpdateDialog(it, onDismiss = { prompt = null }) }

    val channel = remember { AppUpdateCheck.channel(context) }
    val subtitle = when (val s = status) {
        null -> if (channel == UpdateChannel.OTHER) {
            stringResource(R.string.update_store_handles)
        } else {
            stringResource(R.string.update_from_channel, channel.label)
        }
        is UpdateStatus.UpToDate -> if (s.channel == UpdateChannel.OTHER) {
            stringResource(R.string.update_store_handles)
        } else {
            stringResource(R.string.update_up_to_date, s.channel.label)
        }
        is UpdateStatus.Available -> stringResource(R.string.update_is_on, s.version, s.channel.label)
        is UpdateStatus.Failed -> stringResource(R.string.update_failed, s.channel.label, s.reason)
    }
    ActionRow(
        title = stringResource(if (checking) R.string.update_checking else R.string.update_check),
        subtitle = subtitle,
        onClick = {
            val current = status
            if (current is UpdateStatus.Available) {
                AppUpdateCheck.open(context, current)
            } else if (!checking) {
                checking = true
                scope.launch {
                    val result = AppUpdateCheck.check(context.applicationContext)
                    status = result
                    if (result is UpdateStatus.Available) prompt = result
                    checking = false
                }
            }
        },
    )
}

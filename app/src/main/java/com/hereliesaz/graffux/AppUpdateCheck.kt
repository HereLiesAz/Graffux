package com.hereliesaz.graffux

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.hereliesaz.aznavrail.updates.AzUpdateChecker
import com.hereliesaz.aznavrail.updates.AzUpdateChannel
import com.hereliesaz.aznavrail.updates.AzUpdateResult
import com.hereliesaz.aznavrail.updates.play.AzPlayUpdates
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Where an update for this install comes from. It follows the install source and never crosses
 * channels: a Play install is signed by Play App Signing and a GitHub APK by the upload key, so
 * Android refuses to install one over the other.
 */
enum class UpdateChannel(val label: String) {
    PLAY("Google Play"),
    GITHUB("GitHub"),

    /** Another store (Galaxy Store, Amazon, F-Droid...): it signs and updates its own builds. */
    OTHER("your app store"),
}

sealed interface UpdateStatus {
    data class UpToDate(val channel: UpdateChannel) : UpdateStatus
    data class Available(val channel: UpdateChannel, val version: String, val uri: Uri) : UpdateStatus
    data class Failed(val channel: UpdateChannel, val reason: String) : UpdateStatus
}

/** Delegates to AzNavRail while preserving Graffux's consent, snooze and manual UI. */
object AppUpdateCheck {
    fun channel(context: Context): UpdateChannel = UpdateChannel.valueOf(AzUpdateChecker.channel(context).name)

    suspend fun check(context: Context): UpdateStatus = suspendCancellableCoroutine { continuation ->
        AzUpdateChecker.query(context, "HereLiesAz/Graffux", playSource = AzPlayUpdates) { result ->
            if (continuation.isActive) continuation.resume(mapResult(result, context.packageName))
        }
    }

    /** Never turn a failure or skipped supported-channel check into an up-to-date claim. */
    internal fun mapResult(result: AzUpdateResult, packageName: String): UpdateStatus {
        val channel = UpdateChannel.valueOf(result.channel.name)
        return when (result) {
            is AzUpdateResult.Available -> when (result.channel) {
                AzUpdateChannel.OTHER -> UpdateStatus.UpToDate(channel)
                AzUpdateChannel.PLAY -> UpdateStatus.Available(
                    channel,
                    result.offer.version,
                    Uri.parse("market://details?id=$packageName")
                )
                AzUpdateChannel.GITHUB -> UpdateStatus.Available(channel, result.offer.version, Uri.parse(result.url))
            }
            is AzUpdateResult.UpToDate -> UpdateStatus.UpToDate(channel)
            is AzUpdateResult.Failed -> UpdateStatus.Failed(channel, result.reason)
            is AzUpdateResult.Skipped -> if (channel == UpdateChannel.OTHER) UpdateStatus.UpToDate(channel)
                else UpdateStatus.Failed(channel, "update checking is unavailable for this build")
        }
    }

    /** Takes the user to the update: the Play listing (app, else web) or the GitHub release page. */
    fun open(context: Context, update: UpdateStatus.Available) {
        val view = { uri: Uri ->
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        try {
            view(update.uri)
        } catch (_: ActivityNotFoundException) {
            if (update.channel == UpdateChannel.PLAY) {
                view(Uri.parse("https://play.google.com/store/apps/details?id=${context.packageName}"))
            }
        }
    }

}

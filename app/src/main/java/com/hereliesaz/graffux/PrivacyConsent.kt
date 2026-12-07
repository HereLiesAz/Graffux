@file:Suppress("TooManyFunctions")

package com.hereliesaz.graffux

import android.content.Context
import com.google.firebase.analytics.FirebaseAnalytics
import com.hereliesaz.graffitixr.common.privacy.ReportConsent

/**
 * The two data-sharing choices that are off until the user turns them on in Settings → Privacy.
 *
 * - Usage analytics: Firebase Analytics' automatic events. Collection is disabled in the manifest
 *   (`firebase_analytics_collection_enabled=false`), so nothing is collected before [apply] reads
 *   an opt-in.
 * - Crash reports: crash and ANR reports are filed as **public** GitHub issues on
 *   HereLiesAz/Graffux. Only deaths recorded after the moment of opt-in are sent, so turning it on
 *   never uploads older reports.
 */
object PrivacyConsent {
    private const val PREFS = ReportConsent.PREFS
    private const val KEY_ANALYTICS = "analytics_enabled"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun analyticsEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ANALYTICS, false)

    fun setAnalyticsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ANALYTICS, enabled).apply()
        apply(context)
    }

    // The launch update check is a network call (GitHub or Google Play): on by default as it always was, but with
    // an off switch (Settings > Privacy) and a snooze (the update dialog's Later). Kept in the consent file, so a
    // restore onto another device does not carry the choice over (see data_extraction_rules.xml).
    private const val KEY_UPDATE_CHECK = "update_check_enabled"
    private const val KEY_UPDATE_SNOOZE_UNTIL = "update_snooze_until"

    /** How long Later holds the launch check and prompt back. */
    const val UPDATE_SNOOZE_MS = 7L * 24 * 60 * 60 * 1000

    fun updateCheckEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_UPDATE_CHECK, true)

    fun setUpdateCheckEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_UPDATE_CHECK, enabled).apply()
    }

    /** Later on the update dialog: no launch check (so no network call, no dialog) until [UPDATE_SNOOZE_MS] passes. */
    fun snoozeUpdatePrompt(context: Context, now: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(KEY_UPDATE_SNOOZE_UNTIL, now + UPDATE_SNOOZE_MS).apply()
    }

    /** Whether the launch should ask GitHub or Play for a newer build: switched on, and not snoozed. */
    fun shouldCheckForUpdateOnLaunch(context: Context, now: Long = System.currentTimeMillis()): Boolean =
        updateCheckEnabled(context) && now >= prefs(context).getLong(KEY_UPDATE_SNOOZE_UNTIL, 0L)

    fun crashReportsEnabled(context: Context): Boolean = ReportConsent.crashReportsEnabled(context)

    /** Wall-clock time of the opt-in; reports older than this are never uploaded. */
    fun crashReportsSince(context: Context): Long = ReportConsent.crashReportsSince(context)

    fun setCrashReportsEnabled(context: Context, enabled: Boolean) =
        ReportConsent.setCrashReportsEnabled(context, enabled)

    /** Pushes the analytics choice to Firebase. A build without google-services.json has no app. */
    fun apply(context: Context) {
        runCatching { FirebaseAnalytics.getInstance(context).setAnalyticsCollectionEnabled(analyticsEnabled(context)) }
    }
}

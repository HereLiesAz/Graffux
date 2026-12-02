package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.R as DesignR
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import com.hereliesaz.graffitixr.design.components.GraffuxAlertDialog
import com.hereliesaz.graffitixr.design.components.GraffuxButton
import com.hereliesaz.graffitixr.design.components.GraffuxButtonShape

/** The intent that opens [url] in the user's browser, from a context that may not be an Activity. */
internal fun privacyPolicyIntent(url: String): Intent =
    Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** Opens the privacy policy; false when nothing on the device can open a web page. */
internal fun openPrivacyPolicy(context: Context, url: String): Boolean = try {
    context.startActivity(privacyPolicyIntent(url))
    true
} catch (_: ActivityNotFoundException) {
    false
}

/**
 * Settings → Privacy → "Privacy policy": the policy must be reachable from inside the app (Play's User Data
 * policy), not only from the store listing. It opens the hosted copy (`docs/PRIVACY_POLICY.md`, served with the
 * site: README, "Privacy policy and Terms"). Where no browser exists the address is shown instead, so the row
 * is never a silent dead end.
 */
@Suppress("FunctionNaming")
@Composable
internal fun PrivacyPolicyRow() {
    val context = LocalContext.current
    val url = stringResource(R.string.privacy_policy_url)
    var noBrowser by remember { mutableStateOf(false) }
    Column(Modifier.testTag("settings.privacy_policy")) {
        ActionRow(
            title = stringResource(R.string.settings_privacy_policy),
            subtitle = stringResource(R.string.settings_privacy_policy_hint),
            onClick = { noBrowser = !openPrivacyPolicy(context, url) },
        )
    }
    if (noBrowser) {
        GraffuxAlertDialog(
            onDismissRequest = { noBrowser = false },
            title = { Text(stringResource(R.string.settings_privacy_policy)) },
            text = { Text(stringResource(R.string.privacy_policy_no_browser, url)) },
            confirmButton = {
                GraffuxButton(
                    text = stringResource(DesignR.string.close_button),
                    onClick = { noBrowser = false },
                    shape = GraffuxButtonShape.RECTANGLE,
                )
            },
        )
    }
}

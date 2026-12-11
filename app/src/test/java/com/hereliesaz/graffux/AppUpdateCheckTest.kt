package com.hereliesaz.graffux

import com.hereliesaz.aznavrail.updates.AzUpdateChannel
import com.hereliesaz.aznavrail.updates.AzUpdateResult
import org.junit.Assert.assertEquals
import org.junit.Test

/** Version ordering is tested by the shared AzNavRail updater; test the real UI adapter here. */
class AppUpdateCheckTest {
    @Test fun upToDateKeepsInstallChannel() {
        assertEquals(UpdateStatus.UpToDate(UpdateChannel.GITHUB),
            AppUpdateCheck.mapResult(AzUpdateResult.UpToDate(AzUpdateChannel.GITHUB), "app"))
    }

    @Test fun failureIsNotUpToDate() {
        assertEquals(UpdateStatus.Failed(UpdateChannel.PLAY, "offline"),
            AppUpdateCheck.mapResult(AzUpdateResult.Failed(AzUpdateChannel.PLAY, "offline"), "app"))
    }

    @Test fun skippedSupportedChannelIsNotUpToDate() {
        assertEquals(UpdateStatus.Failed(UpdateChannel.PLAY, "update checking is unavailable for this build"),
            AppUpdateCheck.mapResult(AzUpdateResult.Skipped(AzUpdateChannel.PLAY), "app"))
    }

    @Test fun unrelatedStoresKeepTheirOwnUpdatePolicy() {
        assertEquals(UpdateStatus.UpToDate(UpdateChannel.OTHER),
            AppUpdateCheck.mapResult(AzUpdateResult.Skipped(AzUpdateChannel.OTHER), "app"))
    }
}

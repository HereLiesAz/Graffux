package com.hereliesaz.graffux

import android.net.Uri
import androidx.compose.runtime.saveable.SaverScope
import com.hereliesaz.graffitixr.data.azphalt.AzphaltStoreHandoff.StoreResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Regression: a pending store install confirmation survives rotation (it was `remember`, not saveable). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class StoreHandoffSaverTest {
    private val scope = SaverScope { true }

    private fun roundTrip(v: StoreHandoffInstall?): StoreHandoffInstall? =
        with(StoreHandoffInstallSaver) { scope.save(v) }?.let { StoreHandoffInstallSaver.restore(it) }

    @Test fun `packages and metadata survive`() {
        val v = StoreHandoffInstall(
            listOf(Uri.parse("content://store/a.azp")),
            StoreResult(id = "x", version = "1", signed = true, reportToken = "t"),
        )
        assertEquals(v, roundTrip(v))
    }

    @Test fun `no metadata and several packages survive`() {
        val v = StoreHandoffInstall(listOf(Uri.parse("content://s/a"), Uri.parse("content://s/b")), null)
        assertEquals(v, roundTrip(v))
    }

    @Test fun `nothing pending saves nothing`() = assertNull(with(StoreHandoffInstallSaver) { scope.save(null) })
}

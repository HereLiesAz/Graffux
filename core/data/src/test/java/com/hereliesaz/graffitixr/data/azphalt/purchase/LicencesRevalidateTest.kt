package com.hereliesaz.graffitixr.data.azphalt.purchase

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LicencesRevalidateTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `a valid replacement stored after the snapshot is not removed for the old token's failure`() = runTest {
        val store = EntitlementStore(File(tmp.root, EntitlementStore.FILE_NAME))
        store.put(StoredEntitlement("pkg", "old", EntitlementSource.STRIPE))
        val verifier = mockk<EntitlementVerifier>()
        every { verifier.verify(any(), any(), any()) } returns
            EntitlementCheck.Invalid(EntitlementVerifier.SIGNATURE_FAILS)
        val hooks = PurchaseHooks({ _, _ -> }, { _, _ -> }, { false })
        val licences = Licences(verifier, store, hooks, PurchaseTuning(), { _, s -> s })

        val removed = licences.revalidate { id, body ->
            // A restore lands between the snapshot and the lock.
            store.put(StoredEntitlement(id, "new", EntitlementSource.STRIPE))
            body()
        }

        assertEquals(0, removed)
        assertEquals("new", store.get("pkg")?.token)
    }
}

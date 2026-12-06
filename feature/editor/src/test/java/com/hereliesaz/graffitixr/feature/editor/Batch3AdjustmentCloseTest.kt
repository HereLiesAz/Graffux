package com.hereliesaz.graffitixr.feature.editor

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tier B batch 3: close() must tear down even when its owning scope is already cancelled. */
class Batch3AdjustmentCloseTest {

    @Test
    fun `close runs its teardown when the owner scope is already cancelled`() {
        // onCleared runs after viewModelScope is cancelled; a launch into it never ran the body.
        val cancelled = CoroutineScope(Job()).also { it.cancel() }
        val renderer = AdjustmentLayerRenderer(
            scope = cancelled,
            composite = { _, _, _ -> error("not rendered") },
            publish = { _, _ -> },
        )
        renderer.close()
        val deadline = System.nanoTime() + 5_000_000_000L
        while (!renderer.tornDown && System.nanoTime() < deadline) Thread.sleep(10)
        assertTrue("teardown never ran on the render thread", renderer.tornDown)
    }
}

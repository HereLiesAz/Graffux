package com.hereliesaz.graffitixr.feature.editor.gpu

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tier B batch 2: a rerun never starts a second calibration engine while the cancelled run's is still alive. */
@OptIn(ExperimentalCoroutinesApi::class)
class Batch2CalibrationTest {
    private val info =
        GpuInfo(engine = "vulkan", renderer = "Adreno (TM) 740", vendorId = GpuInfo.VENDOR_QUALCOMM, driver = "0x1")

    /** Like a native call: the engine lives for the whole step and ignores cancellation. */
    private inner class EngineProbe : CalibrationProbe {
        var alive = 0
        var maxAlive = 0
        override suspend fun identity(): GpuInfo = info
        override suspend fun measure(step: CalibrationStep): StepOutcome =
            withContext(NonCancellable) {
                alive += 1
                maxAlive = maxOf(maxAlive, alive)
                try {
                    delay(1_000)
                    StepOutcome.Measured(1.0)
                } finally {
                    alive -= 1
                }
            }
    }

    private fun coordinator(scope: kotlinx.coroutines.test.TestScope, probe: CalibrationProbe) =
        CalibrationCoordinator(
            scope = CoroutineScope(StandardTestDispatcher(scope.testScheduler) + SupervisorJob()),
            probe = probe,
            store = GpuTierStore(MapKeyValueStore(), appVersion = 1),
            onTuning = { _, _ -> },
        )

    @Test
    fun `rerun while a step is in flight never overlaps two engines`() = runTest {
        val probe = EngineProbe()
        val c = coordinator(this, probe)
        c.onProjectDialogShown()
        advanceTimeBy(300)
        assertEquals(1, probe.alive)
        c.rerun() // cancels the run in flight, whose native step is still alive, and starts another
        advanceUntilIdle()
        assertEquals("two calibration engines coexisted", 1, probe.maxAlive)
        assertEquals(0, probe.alive)
        assertTrue(c.state.value != CalibrationState.RUNNING)
    }

    @Test
    fun `stopForCanvas after a rerun waits for the first run's engine too`() = runTest {
        val probe = EngineProbe()
        val c = coordinator(this, probe)
        c.onProjectDialogShown()
        advanceTimeBy(300)
        c.rerun()
        val stopped = async { c.stopForCanvas() }
        advanceTimeBy(100)
        assertTrue("the old engine is still alive", probe.alive == 1)
        assertTrue("stopForCanvas must not return while it is", !stopped.isCompleted)
        advanceUntilIdle()
        assertTrue(stopped.isCompleted)
        assertEquals(0, probe.alive)
        assertEquals(1, probe.maxAlive)
    }

    @Test
    fun `stopForCanvas after onUserDrawing waits for the cancelled run's engine`() = runTest {
        val probe = EngineProbe()
        val c = coordinator(this, probe)
        c.onProjectDialogShown()
        advanceTimeBy(300)
        c.onUserDrawing() // cancels the job: inactive at once, native step still holds its engine
        val stopped = async { c.stopForCanvas() }
        advanceTimeBy(100)
        assertTrue("the cancelled run's engine is still alive", probe.alive == 1)
        assertTrue("stopForCanvas must not return while it is", !stopped.isCompleted)
        advanceUntilIdle()
        assertTrue(stopped.isCompleted)
        assertEquals(0, probe.alive)
    }
}

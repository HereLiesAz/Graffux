@file:Suppress("MaxLineLength", "UseCheckOrError")

package com.hereliesaz.graffitixr.feature.editor

import com.hereliesaz.graffitixr.common.azphalt.AzphaltBrush
import com.hereliesaz.graffitixr.common.azphalt.BrushSampleBuilder
import com.hereliesaz.graffitixr.common.azphalt.StampStrokeRecord
import com.hereliesaz.graffitixr.common.azphalt.StrokeRecording
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tier B batch 2: a restore that dies on a non-cancellation failure must not wedge the project unloaded. */
@OptIn(ExperimentalCoroutinesApi::class)
class Batch2StrokeRecordSyncTest {
    @Before
    fun resetQueue() = StrokeWriteQueue.reset()

    private fun stroke(seed: Long) = StampStrokeRecord(
        brush = AzphaltBrush(name = "t"), seed = seed, diameterPx = 10f, colorArgb = 0,
        samples = BrushSampleBuilder().let { b -> (0..3).map { b.add(it * 3f, 4f, it * 8L, 0.5f) } },
    )

    @Test
    fun `a restore whose error handler throws is retried on reopen`() = runTest {
        val saved = StrokeRecording(canvasWidth = 100, canvasHeight = 100, strokes = listOf(stroke(1), stroke(2))).toJson()
        var failRead = true
        var errors = 0
        val sync = StrokeRecordSync(
            io = StandardTestDispatcher(testScheduler),
            store = object : StrokeRecordSync.Store {
                override fun isReadOnly(projectId: String) = false
                override fun onError(error: Throwable) {
                    errors++
                    throw IllegalStateException("the handler itself failed")
                }
                override suspend fun write(projectId: String, file: String, bytes: ByteArray) = Unit
                override suspend fun read(projectId: String, file: String): ArtifactRead {
                    if (failRead) throw java.io.IOException("disk")
                    return ArtifactRead.Found(saved.toByteArray())
                }
            },
            limits = StrokeRecordSync.Limits(maxStrokes = 5, maxSamples = 1_000),
        )
        sync.open("A")
        advanceUntilIdle()
        assertTrue("the failed read was reported", errors >= 1)
        assertTrue(sync.current().isEmpty())

        failRead = false
        sync.open("A") // reopen: before the fix restoreJob stayed set to the dead job and nothing ever retried
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L), sync.current().map { it.seed })
    }
}

package com.hereliesaz.graffitixr.feature.editor.strokedata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Tier B batch 2: the end of a stopped run must not overwrite the status of the run that replaced it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Batch2HeatmapCaptureTest {
    /** A helper process whose output stays open until [release]; [waited] fires once its reader reaches waitFor. */
    private class HeldProcess : Process() {
        val release = CountDownLatch(1)
        val waited = CountDownLatch(1)
        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = object : InputStream() {
            override fun read(): Int {
                release.await(10, TimeUnit.SECONDS)
                return -1
            }
        }
        override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun waitFor(): Int {
            waited.countDown()
            return 1
        }
        override fun exitValue(): Int = 1
        override fun destroy() = Unit
    }

    @Test
    fun `a restart is not clobbered by the previous run winding down`() {
        val first = HeldProcess()
        val second = HeldProcess()
        val queue = ArrayDeque(listOf(first, second))
        val c = HeatmapCapture(launcher = { queue.removeFirst() }, nowUptimeNs = { 0L })
        c.start()
        c.stop()
        c.start() // the second run is STARTING; the first run's reader thread is still blocked
        assertEquals(HeatmapStatus.STARTING, c.status().state)

        first.release.countDown()
        assertTrue("the first reader reached its end", first.waited.await(5, TimeUnit.SECONDS))
        Thread.sleep(300) // its end-of-run status code runs right after waitFor and the stderr join
        // Before the fix the shared stop flag had been reset by the restart, so this read "denied: exit 1".
        assertEquals(HeatmapStatus.STARTING, c.status().state)

        second.release.countDown()
        c.stop()
    }
}

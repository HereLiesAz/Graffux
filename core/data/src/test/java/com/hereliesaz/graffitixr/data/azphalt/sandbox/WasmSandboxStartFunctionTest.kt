package com.hereliesaz.graffitixr.data.azphalt.sandbox

import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeoutException

class WasmSandboxStartFunctionTest {

    private class NullHost : AzphaltSandboxHost {
        override fun requestRedraw() = Unit
        override fun canvasWidth(): Int = 0
        override fun canvasHeight(): Int = 0
        override fun canvasDpi(): Int = 160
        override fun paramNumber(key: String): Double? = null
        override fun paramBool(key: String): Boolean? = null
        override fun paramString(key: String): String? = null
        override fun colorActive(): Int = 0
        override fun colorSetActive(rgba: Int) = Unit
        override fun assetRead(path: String): ByteArray? = null
        override fun selectionSize(): Int = 0
        override fun selectionRead(): ByteArray = ByteArray(0)
        override fun layerCount(): Int = 0
    }

    /** `(module (func $f (loop (br 0))) (start $f))`: a start function that never returns. */
    private val spinningStart = byteArrayOf(
        0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00, // magic, version
        0x01, 0x04, 0x01, 0x60, 0x00, 0x00,             // type section: () -> ()
        0x03, 0x02, 0x01, 0x00,                         // function section: one function of type 0
        0x08, 0x01, 0x00,                               // start section: function 0
        0x0a, 0x09, 0x01, 0x07, 0x00, 0x03, 0x40, 0x0c, 0x00, 0x0b, 0x0b, // code: loop { br 0 }
    )

    @Test(timeout = 20_000)
    fun `a start function that never returns is cut off instead of pinning the constructor`() {
        try {
            WasmSandbox(ByteArrayInputStream(spinningStart), NullHost(), emptySet(), executionTimeoutMs = 300L)
            fail("expected the start function to time out")
        } catch (_: TimeoutException) {
            // expected
        }
    }
}

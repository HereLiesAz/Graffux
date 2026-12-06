package com.hereliesaz.graffitixr.design.theme

import java.io.File
import java.security.MessageDigest
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the GMS font-provider certificates. A cert array that is not valid base64, or is not
 * Google's certificate, makes the provider reject the request and Roboto Condensed/Mono silently
 * fall back. Regression: the arrays once held fabricated, undecodable data.
 */
class FontCertsTest {
    private val files = listOf(
        "src/main/res/values/font_certs.xml",
        "../../feature/editor/src/main/res/values/font_certs.xml",
    )

    private fun items(xml: String, array: String): List<String> {
        val body = Regex("""<string-array name="$array">(.*?)</string-array>""", RegexOption.DOT_MATCHES_ALL)
            .find(xml)!!.groupValues[1]
        return Regex("""<item>(.*?)</item>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(body).map { it.groupValues[1].filterNot(Char::isWhitespace) }.toList()
    }

    private fun sha256(b64: String): String =
        MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(b64))
            .joinToString("") { "%02x".format(it) }

    @Test
    fun certsDecodeAndMatchGoogleProvider() {
        for (path in files) {
            val xml = File(path).readText()
            val prod = items(xml, "com_google_android_gms_fonts_certs_prod")
            val dev = items(xml, "com_google_android_gms_fonts_certs_dev")
            assertEquals(path, 1, prod.size)
            assertEquals(path, 1, dev.size)
            // Decoding throws on bad padding / alphabet.
            assertEquals(path, "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83", sha256(prod[0]))
            assertEquals(path, "1975b2f17177bc89a5dff31f9e64a6cae281a53dc1d1d59b1d147fe1c82afa00", sha256(dev[0]))
        }
    }

    @Test
    fun bothCopiesAreIdentical() {
        assertTrue(File(files[0]).readText() == File(files[1]).readText())
    }
}

package com.hereliesaz.graffitixr.data.strokedata

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends one finished stroke-data session file to the stroke relay (workers/stroke-relay), which
 * stores it in a private bucket. The app carries no secret and the user needs none.
 * Callers delete a local file only after [upload] succeeds.
 *
 * Succeeds only when the relay itself says it stored the file or already had it: HTTP 200 or 201
 * with a JSON body whose `status` is `stored` or `exists`. A bare 200 is not enough, because a login
 * wall or captive portal in front of the relay answers 200 with a page. Redirects are never followed.
 * Anything else, from a rate limit to a missing branch to no network, is a failure and the file
 * stays on the device for the next attempt. See tools/stroke-model/README.md.
 */
class StrokeRelayClient(
    private val baseUrl: String = DEFAULT_URL,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun upload(device: String, fileName: String, bytes: ByteArray): Result<Unit> =
        withContext(io) {
            runCatching {
                val connection = URL("$baseUrl/v1/stroke-data/$device/$fileName").openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "PUT"
                    connection.connectTimeout = TIMEOUT_MS
                    connection.readTimeout = TIMEOUT_MS
                    connection.instanceFollowRedirects = false
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/gzip")
                    // Sent only for uploads the person declared 16+ for (the caller gates on that); the relay
                    // refuses uploads without it, so app versions older than the declaration stop being stored.
                    connection.setRequestProperty(DECLARATION_HEADER, DECLARATION_VALUE)
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }
                    val code = connection.responseCode
                    if (code in PERMANENT) throw RejectedException(fileName, code)
                    check(code == HTTP_OK || code == HTTP_CREATED) { "The stroke relay refused $fileName (HTTP $code)" }
                    val body = connection.inputStream.use { readCapped(it) }.decodeToString()
                    check(ACCEPTED.containsMatchIn(body)) {
                        "HTTP $code for $fileName did not come from the stroke relay"
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }

    /** The relay will never accept this file (bad name, too large, not stroke data): don't retry it. */
    class RejectedException(fileName: String, val code: Int) :
        IllegalStateException("The stroke relay rejected $fileName for good (HTTP $code)")

    companion object {
        /** The relay's acknowledgement is a few dozen bytes; a body past this is not it (and is never held whole). */
        private const val MAX_REPLY_BYTES = 4 * 1024
        private const val CHUNK_BYTES = 1024

        internal fun readCapped(input: java.io.InputStream, max: Int = MAX_REPLY_BYTES): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(max.coerceAtMost(CHUNK_BYTES))
            while (out.size() < max) {
                val n = input.read(buf, 0, minOf(buf.size, max - out.size()))
                if (n < 0) break
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        /** 400 bad name, 413 too large, 415 not stroke data: retrying the same bytes cannot succeed. */
        private val PERMANENT = setOf(400, 413, 415)
        const val DECLARATION_HEADER = "X-Graffux-Age-Declaration"
        const val DECLARATION_VALUE = "16+"
        const val DEFAULT_URL = "https://graffux.hereliesaz.workers.dev"
        private const val TIMEOUT_MS = 60_000
        private const val HTTP_OK = 200
        private const val HTTP_CREATED = 201
        private val ACCEPTED = Regex(""""status"\s*:\s*"(stored|exists)"""")
    }
}

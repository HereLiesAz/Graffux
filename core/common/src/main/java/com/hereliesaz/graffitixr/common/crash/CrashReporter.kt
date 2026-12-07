package com.hereliesaz.graffitixr.common.crash

import android.content.Context
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * Intercepts uncaught exceptions and dumps logs to a file for reporting on next launch.
 */
class CrashReporter internal constructor(
    private val cacheDir: () -> File,
    private val versionName: () -> String,
    private val logcat: () -> String,
    private val isMainThread: (Thread) -> Boolean,
) : Thread.UncaughtExceptionHandler {

    constructor(context: Context) : this(
        cacheDir = { context.cacheDir },
        versionName = {
            runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                "${info.versionName} (${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)})"
            }.getOrDefault("?")
        },
        logcat = ::collectLogcat,
        isMainThread = { it === Looper.getMainLooper().thread },
    )

    private var defaultHandler: Thread.UncaughtExceptionHandler? = null

    /** Installs this as the default handler, chaining to whatever was installed before. */
    fun initialize() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous === this) return
        defaultHandler = previous
        Thread.setDefaultUncaughtExceptionHandler(this)
    }

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        // ARCore drives its camera through an internal CameraX "camera pipe" (logcat tag CXCP) on its
        // own worker threads. On some devices (e.g. Samsung SM-A236U) a long run of ERROR_CAMERA_DEVICE
        // makes the OEM camera HAL drop the device, and ARCore's pipe then throws
        // "Failed to load metadata for CameraId-N" / "Unable to retrieve camera characteristics"
        // out of getCameraCharacteristics while the session is already tearing down. This lands on an
        // ARCore-managed background thread we cannot wrap in try/catch, so it reaches the default
        // handler and kills the whole app — even though the user has just left AR and nothing in the
        // foreground is broken. Record it for diagnostics, but let the process keep running instead of
        // crashing to a full-screen report. The faulting worker thread is already unwinding; not
        // delegating to the default handler simply restores plain-JVM "only that thread dies" semantics.
        if (!isMainThread(thread) && isRecoverableArCameraCrash(throwable)) {
            runCatching {
                // fatal = false indicates a recovered event, not a force-close.
                saveReport(buildReport(thread, throwable, fatal = false))
            }
            runCatching {
                Log.w("CrashReporter", "Swallowed recoverable ARCore camera-pipe crash on ${thread.name}", throwable)
            }
            return
        }
        try {
            // Written in two steps, synchronously, before chaining: the trace and breadcrumbs first
            // (cheap, no subprocess), then logcat appended. If collecting logcat hangs or dies, the
            // file on disk already says what crashed.
            val report = buildReport(thread, throwable, fatal = true)
            saveReport(report)
            runCatching { appendToReport("\n\nLOGCAT:\n" + redactSensitive(logcat())) }
        } catch (@Suppress("TooGenericExceptionCaught") t: Throwable) {
            runCatching { Log.e("CrashReporter", "Failed to save crash report", t) }
        } finally {
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun buildReport(thread: Thread, throwable: Throwable, fatal: Boolean): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val stackTrace = throwable.stackTraceToString()
        val crumbs = Breadcrumbs.snapshot().joinToString("\n").ifEmpty { "(none)" }
        // FATAL is the first line: true = the process was killed, false = the exception was caught
        val report = buildString {
            appendLine("FATAL: $fatal")
            appendLine("TIMESTAMP: $timestamp")
            appendLine("DEVICE: ${deviceLabel()}")
            appendLine("VERSION: ${runCatching(versionName).getOrDefault("?")}")
            appendLine("THREAD: ${thread.name}")
            appendLine()
            appendLine("STACK TRACE:")
            appendLine(stackTrace)
            appendLine("BREADCRUMBS (oldest first):")
            append(crumbs)
        }
        // Scrub known-sensitive shapes before saving crash report to disk; this is defense-in-depth,
        // not a substitute for not logging secrets in the first place.
        return redactSensitive(report)
    }

    private fun appendToReport(text: String) {
        File(cacheDir(), CRASH_FILE).appendText(text)
    }

    private fun saveReport(report: String) {
        val file = File(cacheDir(), CRASH_FILE)
        if (file.exists() && isFatalFlag(report, false)) {
            try {
                val existing = file.readText()
                if (isFatalFlag(existing, true)) return
            } catch (_: Exception) {}
        }
        FileOutputStream(file).use {
            it.write(report.toByteArray())
        }
    }

    companion object {
        /** Whether [report]'s first line is `FATAL: [fatal]`; the stack trace and breadcrumbs may say anything. */
        internal fun isFatalFlag(report: String, fatal: Boolean): Boolean =
            report.lineSequence().firstOrNull()?.trim() == "FATAL: $fatal"

        /** In the cache dir; CrashIssueUploader files it on the next launch. */
        const val CRASH_FILE = "last_crash.txt"

        /** "Google Pixel 5, Android 16" (null-safe: JVM unit tests have no Build values). */
        fun deviceLabel(): String =
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}"

        /** How long the crashing thread waits for logcat before chaining to the default handler. */
        private const val LOGCAT_TIMEOUT_MS = 3_000L

        private fun collectLogcat(): String {
            var process: Process? = null
            return try {
                // stderr merged into stdout so an error message can't fill an undrained pipe.
                val started = ProcessBuilder("logcat", "-d", "-t", "1000", "--pid=${android.os.Process.myPid()}")
                    .redirectErrorStream(true)
                    .start()
                process = started
                // Read on a daemon thread with a deadline: the crashing thread blocks here, and the
                // chained default handler (the actual process kill) must not wait on a hung logcat.
                val output = AtomicReference<String?>(null)
                val reader = thread(isDaemon = true, name = "crash-logcat") {
                    runCatching { InputStreamReader(started.inputStream).use { output.set(it.readText()) } }
                }
                reader.join(LOGCAT_TIMEOUT_MS)
                output.get() ?: "Logcat timed out after $LOGCAT_TIMEOUT_MS ms"
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                "Failed to collect Logcat: ${e.message}"
            } finally {
                // Release the subprocess's pipes/FDs, and unblock the reader if it timed out.
                process?.destroy()
            }
        }

        // Best-effort scrub of shapes that are sensitive if they end up in a public crash report:
        // GPS coordinates, bearer/basic/session/API tokens and passwords, cookies, IP addresses and
        // email addresses. Not exhaustive (there is
        // no reliable way to redact arbitrary PII from free-form log text), but it removes the
        // concrete categories this app's own logs and libraries are known to emit.
        private val REDACTION_PATTERNS: List<Pair<Regex, String>> = listOf(
            // Decimal-degree coordinate pairs, e.g. "37.421998,-122.084000" or "37.421998, -122.084".
            Regex("""-?\d{1,3}\.\d{4,}\s*,\s*-?\d{1,3}\.\d{4,}""") to "[REDACTED_COORDS]",
            // key=value / key: value latitude / longitude fields.
            Regex("""(?i)\b(lat(?:itude)?)\s*[=:]\s*-?\d{1,3}\.\d+""") to "$1=[REDACTED]",
            Regex("""(?i)\b(l(?:on(?:g(?:itude)?)?|ng))\s*[=:]\s*-?\d{1,3}\.\d+""") to "$1=[REDACTED]",
            // Bearer/auth headers and token-/secret-/key-/session-shaped key=value pairs.
            Regex("""(?i)\bBearer\s+[A-Za-z0-9\-_.=]{8,}""") to "Bearer [REDACTED]",
            // Basic credentials and whole Cookie / Set-Cookie headers (session cookies are bearer credentials).
            Regex("""(?i)\bBasic\s+[A-Za-z0-9+/=]{8,}""") to "Basic [REDACTED]",
            Regex("""(?i)\b(set-cookie|cookie)\s*:\s*[^\r\n]+""") to "$1: [REDACTED]",
            // The whole Authorization header, in any scheme but Bearer and Basic (their own patterns keep the scheme).
            Regex("""(?i)\bauthorization\s*:(?!\s*(?:bearer|basic)\b)\s*[^\r\n]+""") to "Authorization: [REDACTED]",
            // Prefixed names count too: access_*, client_*, x-api-key, id_*, ...
            Regex(
                """(?i)\b([\w-]*(?:token|secret|api[_-]?key|session[_-]?id|auth|password|passwd|pwd))""" +
                    """\s*[=:]\s*[^\s&,;"']{3,}""",
            ) to
                "$1=[REDACTED]",
            // The same keys as JSON: "token":"value".
            Regex("""(?i)"([\w-]*(?:token|secret|api[_-]?key|session[_-]?id|auth|password))"\s*:\s*"[^"]*"""") to
                "\"$1\":\"[REDACTED]\"",
            // Bare GitHub, Figma and similar prefixed tokens.
            Regex("""\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_\w{20,}|figd_[\w\-]{20,})""") to
                "[REDACTED_TOKEN]",
            // JWTs, and other prefixed provider keys that turn up in URLs and messages.
            Regex("""\beyJ[\w-]{8,}\.[\w-]{8,}\.[\w-]*""") to "[REDACTED_TOKEN]",
            Regex(
                """\bAIza[\w-]{30,}|\b(?:AKIA|ASIA)[A-Z0-9]{16}\b|\b[sr]k_(?:live|test)_[A-Za-z0-9]{16,}""" +
                    """|\bxox[abprs]-[A-Za-z0-9-]{10,}""",
            ) to "[REDACTED_TOKEN]",
            // Content and file URIs and app-private paths name the user's own files.
            Regex("""\b(?:content|file)://\S+""") to "[REDACTED_URI]",
            Regex("""/(?:data/(?:user/\d+|data)|storage/emulated/\d+|sdcard)/\S+""") to "[REDACTED_PATH]",
            // Removable storage (/storage/<volume-id>/...), and a person's home directory on any OS.
            Regex("""/storage/[^/\s]+/\S+""") to "[REDACTED_PATH]",
            Regex("""/(?:home|Users)/[^/\s]+(?:/\S*)?""") to "[REDACTED_PATH]",
            Regex("""(?i)\b[A-Z]:\\Users\\[^\\\s]+(?:\\\S*)?""") to "[REDACTED_PATH]",
            // IPv4 and IPv6 addresses (a client address identifies a user's network).
            // Not a four-part version: "1.53.2.1 (140010150)" is this app's build label, and "v1.2.3.4" a version.
            Regex(
                """(?<![\w.])(?:25[0-5]|2[0-4]\d|1?\d?\d)(?:\.(?:25[0-5]|2[0-4]\d|1?\d?\d)){3}""" +
                    """(?![\w.])(?!\s\(\d+\))""",
            ) to
                "[REDACTED_IP]",
            Regex(
                """(?i)\b(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}\b""" +
                    """|\b(?:[0-9a-f]{1,4}:){1,6}:(?:[0-9a-f]{1,4}:?){1,6}\b""",
            ) to
                "[REDACTED_IP]",
            // MAC / BSSID addresses identify a device or the network it is on.
            Regex("""(?i)(?<![\w:])(?:[0-9a-f]{2}(?::|-)){5}[0-9a-f]{2}(?![\w:])""") to "[REDACTED_MAC]",
            // Email addresses.
            Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""") to "[REDACTED_EMAIL]",
        )

        /** Scrubs known-sensitive substrings (see [REDACTION_PATTERNS]) from free-form report text. */
        fun redactSensitive(text: String): String =
            REDACTION_PATTERNS.fold(text) { acc, (pattern, replacement) -> pattern.replace(acc, replacement) }

        // Substrings that uniquely identify ARCore's camera-pipe "the camera device vanished while we
        // were still using it" failure. Stored lowercase so matching only has to lowercase the
        // message; checked against every message in the throwable's cause + suppressed chain.
        private val CAMERA_PIPE_MESSAGE_SIGNATURES = listOf(
            "failed to load metadata for cameraid",
            "unable to retrieve camera characteristics",
            // CameraX fires this SecurityException on its own worker thread when ARCore evicts it
            // mid-capture: "Attempt to use camera from a different process than original client".
            // The faulting CameraX thread is already dying; no foreground state is broken.
            "attempt to use camera from a different process",
        )

        /**
         * True if [throwable] (or anything in its cause/suppressed chain) is the known ARCore
         * camera-pipe teardown crash — a camera-metadata load failure raised from
         * [android.hardware.camera2.CameraManager.getCameraCharacteristics]. Pure and Android-free so
         * it can be unit-tested. The caller is responsible for restricting recovery to background
         * threads.
         */
        fun isRecoverableArCameraCrash(throwable: Throwable): Boolean {
            val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
            var matchedMessage = false
            var matchedFrame = false

            fun visit(t: Throwable?) {
                if (t == null || !seen.add(t)) return
                val message = t.message
                if (message != null) {
                    val lower = message.lowercase(Locale.US)
                    if (CAMERA_PIPE_MESSAGE_SIGNATURES.any { lower.contains(it) }) {
                        matchedMessage = true
                    }
                }
                if (t.stackTrace.any {
                        (it.className == "android.hardware.camera2.CameraManager" &&
                            it.methodName == "getCameraCharacteristics") ||
                        // CameraX capture-session teardown path — the SecurityException variant
                        // surfaces from Camera2's CaptureSession or CameraDeviceImpl when ARCore
                        // evicts CameraX mid-pipeline.
                        (it.className.startsWith("android.hardware.camera2.") &&
                            (it.methodName == "submitCaptureRequest" ||
                             it.methodName == "close" ||
                             it.methodName == "checkIfCameraClosedOrInError"))
                    }) {
                    matchedFrame = true
                }
                visit(t.cause)
                t.suppressed?.forEach { visit(it) }
            }

            visit(throwable)
            // Require BOTH a camera-pipe message AND a camera2 stack frame so an unrelated crash
            // that merely mentions one of these strings is never silently swallowed.
            return matchedMessage && matchedFrame
        }
    }
}

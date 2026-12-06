package com.hereliesaz.graffitixr.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.hereliesaz.graffitixr.common.model.ProjectFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A `.fux` file found on the device, with enough read out of it to show a card for it.
 *
 * [thumbnail] is PNG bytes lifted from the archive without extracting the rest of it — a project
 * can be hundreds of megabytes of layer data, and the Open screen only needs the preview.
 */
data class DiscoveredProjectFile(
    val uri: Uri,
    val fileName: String,
    val projectName: String,
    val location: String,
    val lastModified: Long,
    val thumbnail: ByteArray?,
) {
    override fun equals(other: Any?): Boolean = other is DiscoveredProjectFile && other.uri == uri
    override fun hashCode(): Int = uri.hashCode()
}

/**
 * Finds `.fux` project files in the places they plausibly are.
 *
 * "Known locations" is doing real work here, because on modern Android there is no such thing as
 * looking through the whole device. Scoped storage means an app can freely read its own directories
 * and can ask MediaStore about the rest — where it will reliably see the files it wrote itself and
 * may or may not see anyone else's. A project saved to a cloud provider or an SD card through the
 * document picker is not on any filesystem path this can walk.
 *
 * So the scan is best-effort by design, and the Open screen pairs it with a "choose a location"
 * escape hatch rather than pretending an empty result means the user has no projects.
 */
@Singleton
class ProjectFileScanner @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    /**
     * Every project file the scan can see, newest first.
     *
     * Bounded on both axes: at most [MAX_RESULTS] files, and each one's preview read out with a
     * byte cap. The Open screen is a browsing surface — being fast and approximately complete beats
     * being exhaustive and stalling on a folder full of large archives.
     */
    suspend fun scan(): List<DiscoveredProjectFile> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, DiscoveredProjectFile>()

        // App-owned directories first: always readable, no permission, and where the app's own
        // exports land. These are the results most likely to be what the user is looking for.
        appDirectories().forEach { dir ->
            walk(dir, depth = 0).forEach { file ->
                if (found.size >= MAX_RESULTS) return@forEach
                val entry = read(file) ?: return@forEach
                found[entry.uri.toString()] = entry
            }
        }

        // Then whatever MediaStore is willing to admit to. Deliberately second: a file reachable
        // both ways is better represented by its real path.
        if (found.size < MAX_RESULTS) {
            scanMediaStore().forEach { entry ->
                if (found.size >= MAX_RESULTS) return@forEach
                found.putIfAbsent(entry.uri.toString(), entry)
            }
        }

        found.values.sortedByDescending { it.lastModified }
    }

    /**
     * The directories this app can always read: its own external files area (including the
     * Downloads folder inside it, where the app's own exports go).
     */
    private fun appDirectories(): List<File> = buildList {
        context.getExternalFilesDir(null)?.let { add(it) }
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { add(it) }
        context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)?.let { add(it) }
        // Before scoped storage the public directories were directly readable, and a project saved
        // by an older build of the app is sitting in one of them.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            listOf(Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DOCUMENTS).forEach {
                runCatching { Environment.getExternalStoragePublicDirectory(it) }
                    .getOrNull()?.let { dir -> add(dir) }
            }
        }
    }.filter { it.isDirectory }

    /** Project files under [dir], recursing to [MAX_DEPTH] so a deep tree can't stall the scan. */
    private fun walk(dir: File, depth: Int): List<File> {
        if (depth > MAX_DEPTH) return emptyList()
        val children = try {
            dir.listFiles() ?: return emptyList()
        } catch (e: SecurityException) {
            return emptyList()
        }
        return children.flatMap { child ->
            when {
                child.isDirectory -> walk(child, depth + 1)
                ProjectFile.isProjectFile(child.name) -> listOf(child)
                else -> emptyList()
            }
        }
    }

    private fun read(file: File): DiscoveredProjectFile? = try {
        val peeked = file.inputStream().use { peek(it) }
        DiscoveredProjectFile(
            uri = Uri.fromFile(file),
            fileName = file.name,
            projectName = peeked.name ?: ProjectFile.projectNameFrom(file.name),
            location = file.parentFile?.name.orEmpty().ifBlank { "Device" },
            lastModified = file.lastModified(),
            thumbnail = peeked.thumbnail,
        )
    } catch (e: Exception) {
        // A file that can't be read is one the user can't open either; leaving it off the screen is
        // more honest than showing a card that fails on tap.
        Log.w("ProjectFileScanner", "Skipping unreadable ${file.name}", e)
        null
    }

    private fun scanMediaStore(): List<DiscoveredProjectFile> = try {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Files.getContentUri("external")
        }
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
        )
        val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ? OR " +
            "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%${ProjectFile.DOT_EXTENSION}", "%.${ProjectFile.LEGACY_EXTENSION}")

        val results = mutableListOf<DiscoveredProjectFile>()
        context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
            while (cursor.moveToNext() && results.size < MAX_RESULTS) {
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                val name = cursor.getString(nameColumn) ?: continue
                val peeked = try {
                    context.contentResolver.openInputStream(uri)?.use { peek(it) }
                } catch (e: Exception) {
                    null
                } ?: continue
                results += DiscoveredProjectFile(
                    uri = uri,
                    fileName = name,
                    projectName = peeked.name ?: ProjectFile.projectNameFrom(name),
                    // DATE_MODIFIED is seconds since the epoch, unlike File.lastModified().
                    lastModified = cursor.getLong(dateColumn) * 1000L,
                    location = "Device storage",
                    thumbnail = peeked.thumbnail,
                )
            }
        }
        results
    } catch (e: Exception) {
        // A device or OS version that won't answer this query is a reason to show fewer results,
        // never a reason for the Open screen to fail to appear.
        Log.w("ProjectFileScanner", "MediaStore scan unavailable", e)
        emptyList()
    }

    internal data class Peeked(val name: String?, val thumbnail: ByteArray?)

    /**
     * Pulls the preview and project name out of an archive without extracting it.
     *
     * Reads entries until it has visited both the thumbnail and the manifest, then stops, whether
     * or not each yielded anything: an archive with no thumbnail (it is a best-effort write), or
     * one over the size cap, must not make the scan decompress every layer behind it. The thumbnail
     * is usually near the front, and the layer data behind it can be enormous. Each entry read is
     * capped, and so is the number of entries walked, so a hostile or corrupt archive can't be used
     * to exhaust memory or time from the Open screen, which runs against files the app never wrote.
     */
    internal fun peek(stream: InputStream): Peeked {
        val state = PeekState()
        ZipInputStream(stream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null && state.wantsMore()) {
                peekEntry(zis, entry, state)
                // Not closeEntry(): it inflates whatever is left of the entry with no bound, so a deflate bomb
                // would stall the scan. Drain the rest in chunks against the inflate budget instead.
                if (!state.drain(zis)) break
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return Peeked(state.name, state.thumbnail)
    }

    private class PeekState {
        var name: String? = null
        var thumbnail: ByteArray? = null
        var visitedThumbnail = false
        var visitedManifest = false
        var walked = 0
        var skippedBytes = 0L
        var inflatedBytes = 0L

        /** Skips up to the inflate budget of the current entry; the bytes skipped. */
        fun skip(zis: ZipInputStream): Long {
            var total = 0L
            while (true) {
                val n = zis.skip(SKIP_CHUNK).coerceAtLeast(0L)
                if (n == 0L) return total
                total += n
                inflatedBytes += n
                if (inflatedBytes > MAX_PEEK_INFLATE_BYTES) return total
            }
        }

        /**
         * Skips the rest of the current entry, counting it against [MAX_PEEK_INFLATE_BYTES]. False once that budget is
         * spent mid-entry: the scan stops there, with whatever it already has, rather than inflate a bomb.
         */
        fun drain(zis: ZipInputStream): Boolean {
            while (true) {
                val n = zis.skip(SKIP_CHUNK).coerceAtLeast(0L)
                if (n == 0L) return true // ZipInputStream.skip returns 0 at the end of the entry
                inflatedBytes += n
                if (inflatedBytes > MAX_PEEK_INFLATE_BYTES) return false
            }
        }

        fun wantsMore(): Boolean {
            val done = visitedThumbnail && visitedManifest
            // Decompressing an unwanted entry is the expensive part; give up on a thumbnail that
            // isn't there once the manifest is in hand and the archive has made us wade through
            // more than the budget.
            val overBudget = visitedManifest && skippedBytes > MAX_PEEK_SKIP_BYTES
            return !done && !overBudget && inflatedBytes <= MAX_PEEK_INFLATE_BYTES && walked++ < MAX_PEEK_ENTRIES
        }
    }

    private fun peekEntry(zis: ZipInputStream, entry: java.util.zip.ZipEntry, state: PeekState) {
        val entryName = entry.name.substringAfterLast('/')
        when {
            !entry.isDirectory && entryName == "thumbnail.png" -> {
                state.thumbnail = readCapped(zis, MAX_THUMBNAIL_BYTES)
                state.visitedThumbnail = true
            }
            !entry.isDirectory && entryName == "project.json" -> {
                state.name = readCapped(zis, MAX_MANIFEST_BYTES)
                    ?.decodeToString()
                    ?.let(::projectNameFromJson)
                state.visitedManifest = true
            }
            else -> state.skippedBytes += state.skip(zis)
        }
    }

    /** Reads the current entry, giving up (null) rather than allocating past [limit]. */
    private fun readCapped(zis: ZipInputStream, limit: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(32 * 1024)
        while (true) {
            val n = zis.read(chunk)
            if (n < 0) break
            if (out.size() + n > limit) return null
            out.write(chunk, 0, n)
        }
        return out.toByteArray()
    }

    /**
     * The project's `name` field, without deserialising the whole manifest — which would mean
     * parsing an untrusted document into the app's model classes just to put a word on a card, and
     * would fail outright on a manifest from a newer or older schema.
     */
    private fun projectNameFromJson(json: String): String? =
        Regex("\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)
            ?.groupValues?.get(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\\\", "\\")
            ?.takeIf { it.isNotBlank() }

    private companion object {
        const val MAX_RESULTS = 60
        const val MAX_DEPTH = 4
        const val MAX_PEEK_ENTRIES = 2_000
        const val MAX_PEEK_SKIP_BYTES = 4L * 1024 * 1024
        /** The most the whole scan inflates and throws away; one deflate bomb costs this, not its full size. */
        const val MAX_PEEK_INFLATE_BYTES = 256L * 1024 * 1024
        private const val SKIP_CHUNK = 64L * 1024
        const val MAX_THUMBNAIL_BYTES = 4 * 1024 * 1024
        const val MAX_MANIFEST_BYTES = 8 * 1024 * 1024
    }
}

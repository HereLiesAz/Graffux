@file:Suppress("ReturnCount")

package com.hereliesaz.graffitixr.common.guides

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One named set of guides the user saved to reuse (spec/drawing-guides.md, "Library"). */
@Serializable
data class SavedGuideSet(val id: String, val name: String, val guides: List<DrawingGuide>)

/**
 * The user's saved guide sets: kept across projects in the app's settings, not in a project. Pure and immutable; every
 * change returns a new library, and nothing here throws on damaged text ([decode] reads it as empty), so a bad store
 * can never stop the editor from opening.
 */
@Serializable
data class GuideLibrary(val sets: List<SavedGuideSet> = emptyList()) {
    /**
     * This library with [guides] saved as a set called [name] (trimmed, at most [MAX_NAME] characters, blank is
     * [DEFAULT_NAME]). Unchanged when [guides] is empty, the id is taken, or the library is at [MAX_SETS]: the user's
     * saved sets are never dropped to make room.
     */
    fun saved(id: String, name: String, guides: List<DrawingGuide>): GuideLibrary {
        val kept = GuideOps.sanitized(guides)
        if (kept.isEmpty() || sets.size >= MAX_SETS || sets.any { it.id == id }) return this
        return copy(sets = sets + SavedGuideSet(id, cleanName(name), kept))
    }

    /** This library without the set [id]; unchanged when there is none. */
    fun removed(id: String): GuideLibrary = copy(sets = sets.filterNot { it.id == id })

    /** This library with the set [id] renamed (trimmed, bounded as in [saved]); unchanged when there is none. */
    fun renamed(id: String, name: String): GuideLibrary =
        copy(sets = sets.map { if (it.id == id) it.copy(name = cleanName(name)) else it })

    /**
     * [existing] with the guides of set [id] added, each under a fresh id from [newId], as many as fit under
     * [DrawingGuide.MAX_GUIDES]. [existing] itself when there is no such set or no room.
     */
    fun reused(id: String, existing: List<DrawingGuide>, newId: () -> String): List<DrawingGuide> {
        val set = sets.firstOrNull { it.id == id } ?: return existing
        val taken = existing.mapTo(HashSet()) { it.id }
        var out = existing
        for (g in set.guides) {
            if (out.size >= DrawingGuide.MAX_GUIDES) break
            var fresh = newId()
            while (!taken.add(fresh)) fresh = newId()
            out = out + g.copy(id = fresh, visible = true)
        }
        return out
    }

    /** The stored text of this library. */
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        /** The most sets kept. */
        const val MAX_SETS = 20

        /** The longest set name kept. */
        const val MAX_NAME = 40

        /** The name of a set saved without one. */
        const val DEFAULT_NAME = "Guides"

        private fun cleanName(name: String): String = name.trim().take(MAX_NAME).ifBlank { DEFAULT_NAME }

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /**
         * The library stored as [raw]: empty for nothing stored or text that cannot be read; at most [MAX_SETS] sets,
         * repeated ids dropped (the first kept), each set's guides [GuideOps.sanitized], a set left with none dropped.
         */
        fun decode(raw: String?): GuideLibrary {
            if (raw.isNullOrBlank()) return GuideLibrary()
            val parsed = try {
                json.decodeFromString(serializer(), raw)
            } catch (_: SerializationException) {
                return GuideLibrary()
            } catch (_: IllegalArgumentException) {
                return GuideLibrary()
            }
            val seen = HashSet<String>()
            val sets = parsed.sets.filter { seen.add(it.id) }.take(MAX_SETS).mapNotNull { s ->
                val g = GuideOps.sanitized(s.guides)
                if (g.isEmpty()) null else s.copy(name = cleanName(s.name), guides = g)
            }
            return GuideLibrary(sets)
        }
    }
}

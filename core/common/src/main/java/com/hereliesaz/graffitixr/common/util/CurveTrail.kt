package com.hereliesaz.graffitixr.common.util

/**
 * The trail of recently drawn curves that curve copy reads from. Deliberately a small interface-shaped store, not the
 * layers' own data: strokes are pixels once committed, so this keeps the last [capacity] finished curves (as the
 * caller's own replayable [T], e.g. a stroke command) with the layer each was drawn on. If layers ever retain their
 * curves, a store that reads them can replace this one without touching the copy flow.
 *
 * A copy session calls [begin]; [since] then answers with the curves recorded on a layer from that point on, oldest
 * first. Pure and unsynchronised: the view model calls it on one thread.
 */
class CurveTrail<T>(private val capacity: Int = DEFAULT_CAPACITY) {
    private class Entry<T>(val seq: Long, val layerId: String, val curve: T)

    private val entries = ArrayDeque<Entry<T>>()
    private var next = 0L
    private var mark = 0L

    /** Records a finished [curve] drawn on [layerId], dropping the oldest past the capacity. */
    fun record(layerId: String, curve: T) {
        entries.addLast(Entry(next++, layerId, curve))
        while (entries.size > capacity) entries.removeFirst()
    }

    /** Takes back [curve] (undone or erased) so it is not copied. Matches by identity. */
    fun forget(curve: T) {
        entries.removeAll { it.curve === curve }
    }

    /** Starts a copy session: only curves recorded from now on count. */
    fun begin() {
        mark = next
    }

    /** The curves recorded on [layerId] since the last [begin], oldest first. */
    fun since(layerId: String): List<T> =
        entries.filter { it.seq >= mark && it.layerId == layerId }.map { it.curve }

    /** Empties the trail (a project change). */
    fun clear() {
        entries.clear()
        mark = next
    }

    companion object {
        const val DEFAULT_CAPACITY = 200
    }
}

package com.onesay.sdk.rtc.core

/**
 * Tracks which published local tracks still encrypt with an earlier sender key index.
 *
 * LiveKit Android reads the sender's key index only when it creates a local track's frame cryptor (at publish), and no
 * public API moves a live cryptor to another index. So after a sender rotation that changes the active index, every local
 * track published before it must be published again to encrypt with the new key. This class holds that bookkeeping and
 * uses no LiveKit type: the caller passes the ids (for example the track SIDs) of the local tracks that are published at
 * the moment of the activation, after the new index has been made visible to LiveKit.
 *
 * A re-key to the same index needs no new publish (the frame cryptor reads the key bytes at its index per frame), so only
 * an index change marks tracks stale. The first activation marks nothing: tracks published after it already use its index.
 * All methods are thread-safe.
 */
class OneSaySenderKeyIndexTracker {
    private val lock = Any()
    private var activatedIndex: Int? = null
    private val stale = LinkedHashSet<String>()

    /** The sender key index of the last activation, or null before the first one (and after [clear]). */
    val lastActivatedIndex: Int?
        get() = synchronized(lock) { activatedIndex }

    /**
     * Records an activation of [keyIndex]. When it differs from the previous activation's index, every id returned by
     * [publishedTrackIds] is marked stale. Returns true when any track is stale after the call.
     */
    fun onSenderKeyIndexActivated(keyIndex: Int, publishedTrackIds: () -> Collection<String>): Boolean {
        val changed = synchronized(lock) {
            val previous = activatedIndex
            activatedIndex = keyIndex
            previous != null && previous != keyIndex
        }
        if (changed) {
            val ids = publishedTrackIds()
            synchronized(lock) { stale.addAll(ids) }
        }
        return synchronized(lock) { stale.isNotEmpty() }
    }

    /** The stale track ids, in the order they were marked. */
    fun staleTrackIds(): List<String> = synchronized(lock) { stale.toList() }

    fun isStale(trackId: String): Boolean = synchronized(lock) { trackId in stale }

    /** Drops [trackId]: it was published again, removed from the Room, or replaced by a new publication. */
    fun forget(trackId: String) {
        synchronized(lock) { stale.remove(trackId) }
    }

    /** Forgets every stale id and the last activated index. */
    fun clear() {
        synchronized(lock) {
            stale.clear()
            activatedIndex = null
        }
    }
}

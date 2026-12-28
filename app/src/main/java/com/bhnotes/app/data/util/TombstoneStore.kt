package com.bhnotes.app.data.util

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Bounded, in-memory tombstone store holding numeric `noteId`s only (ADR-010).
 *
 * Never stores note titles, bodies, or metadata. Prevents late debounced
 * autosaves or lifecycle flushes from recreating or updating a deleted note.
 *
 * Bounds enforced:
 * - Hard cap of [maxEntries] (default 256); oldest entries are evicted first.
 * - TTL expiry of [ttlMillis] (default 30 minutes); expired entries are pruned.
 * - Must be cleared completely if backup/import/restore is ever introduced.
 */
class TombstoneStore(
    private val clock: Clock,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
) {
    private val mutex = Mutex()
    private val deletedAtById = LinkedHashMap<Long, Long>()

    suspend fun markDeleted(noteId: Long) {
        mutex.withLock {
            val now = clock.nowMillis()
            pruneExpiredLocked(now)
            deletedAtById.remove(noteId)
            deletedAtById[noteId] = now
            while (deletedAtById.size > maxEntries) {
                val iterator = deletedAtById.entries.iterator()
                if (iterator.hasNext()) {
                    iterator.next()
                    iterator.remove()
                }
            }
        }
    }

    suspend fun isDeleted(noteId: Long): Boolean = mutex.withLock {
        val now = clock.nowMillis()
        pruneExpiredLocked(now)
        deletedAtById.containsKey(noteId)
    }

    suspend fun pruneExpired(): Int = mutex.withLock {
        pruneExpiredLocked(clock.nowMillis())
    }

    suspend fun clear() {
        mutex.withLock {
            deletedAtById.clear()
        }
    }

    suspend fun size(): Int = mutex.withLock {
        pruneExpiredLocked(clock.nowMillis())
        deletedAtById.size
    }

    private fun pruneExpiredLocked(nowMillis: Long): Int {
        var removed = 0
        val iterator = deletedAtById.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (nowMillis - entry.value >= ttlMillis) {
                iterator.remove()
                removed++
            }
        }
        return removed
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 256
        const val DEFAULT_TTL_MILLIS = 30L * 60L * 1_000L
    }
}

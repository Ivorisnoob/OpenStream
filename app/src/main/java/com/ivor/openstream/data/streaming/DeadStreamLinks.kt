package com.ivor.openstream.data.streaming

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stream links that answered and turned out dead (an error status or page, or failed to play),
 * remembered for as long as a search answer is reused ([TTL_MS], the same window as
 * ResolvedStreamCache), so the next open of that episode does not start on one.
 *
 * Only ever used to order: a known-dead link goes after every other one, never out of the list,
 * so if everything else fails too it is still tried. Memory only; a restart forgets it, as it
 * forgets the search answers the links came from.
 */
@Singleton
class DeadStreamLinks @Inject constructor() {
    private val dead = ConcurrentHashMap<String, Long>()

    fun markDead(url: String) {
        val now = System.currentTimeMillis()
        if (dead.size >= MAX_ENTRIES) dead.entries.removeIf { now - it.value > TTL_MS }
        if (dead.size >= MAX_ENTRIES) dead.clear()
        dead[url] = now
    }

    fun isDead(url: String): Boolean {
        val at = dead[url] ?: return false
        if (System.currentTimeMillis() - at <= TTL_MS) return true
        dead.remove(url)
        return false
    }

    private companion object {
        const val TTL_MS = 10 * 60 * 1000L
        const val MAX_ENTRIES = 500
    }
}

package org.schabi.newpipe.player.sponsorblock

import androidx.collection.LruCache
import java.util.concurrent.TimeUnit

class SponsorBlockCache internal constructor(
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val lruCache = LruCache<String, CacheEntry>(MAX_ITEMS_ON_CACHE)

    private data class CacheEntry(
        val segments: List<SponsorBlockSegment>,
        val expireTimestampMillis: Long
    ) {
        fun isExpired(nowMillis: Long): Boolean = nowMillis >= expireTimestampMillis
    }

    fun get(baseUrl: String, videoId: String): List<SponsorBlockSegment>? {
        val key = keyOf(baseUrl, videoId)
        val now = clock()
        synchronized(lruCache) {
            val entry = lruCache[key] ?: return null
            if (entry.isExpired(now)) {
                lruCache.remove(key)
                return null
            }
            return entry.segments
        }
    }

    fun put(baseUrl: String, videoId: String, segments: List<SponsorBlockSegment>) {
        val key = keyOf(baseUrl, videoId)
        val expireAt = clock() + TTL_MILLIS
        synchronized(lruCache) {
            lruCache.put(key, CacheEntry(segments.toList(), expireAt))
        }
    }

    fun removeStaleEntries() {
        val now = clock()
        synchronized(lruCache) {
            for ((key, entry) in lruCache.snapshot()) {
                if (entry.isExpired(now)) {
                    lruCache.remove(key)
                }
            }
        }
    }

    fun trimCache() {
        synchronized(lruCache) {
            removeStaleEntries()
            lruCache.trimToSize(TRIM_CACHE_TO)
        }
    }

    fun clearCache() {
        synchronized(lruCache) {
            lruCache.evictAll()
        }
    }

    fun size(): Int = synchronized(lruCache) {
        lruCache.size()
    }

    companion object {
        const val MAX_ITEMS_ON_CACHE = 64
        const val TRIM_CACHE_TO = 32
        val TTL_MILLIS: Long = TimeUnit.HOURS.toMillis(1)

        private val INSTANCE = SponsorBlockCache()

        @JvmStatic
        fun getInstance(): SponsorBlockCache = INSTANCE

        private fun keyOf(baseUrl: String, videoId: String): String = "${baseUrl.trim().trimEnd('/')}|$videoId"
    }
}

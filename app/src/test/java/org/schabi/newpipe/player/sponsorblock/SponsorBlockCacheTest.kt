package org.schabi.newpipe.player.sponsorblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SponsorBlockCacheTest {
    private val baseUrl = "https://sponsor.ajay.app"

    private fun sampleSegment(id: String): SponsorBlockSegment = SponsorBlockSegment(
        uuid = "uuid-$id",
        category = SponsorBlockCategory.SPONSOR,
        startMs = 10_000L,
        endMs = 25_000L
    )

    @Test
    fun enforcesMax64Entries() {
        var now = 1_000L
        val cache = SponsorBlockCache { now }

        for (i in 0 until 70) {
            cache.put(baseUrl, "video-$i", listOf(sampleSegment("$i")))
        }

        assertEquals(SponsorBlockCache.MAX_ITEMS_ON_CACHE, cache.size())
        assertNull(cache.get(baseUrl, "video-0"))
        assertNull(cache.get(baseUrl, "video-5"))
        assertNotNull(cache.get(baseUrl, "video-6"))
        assertNotNull(cache.get(baseUrl, "video-69"))
    }

    @Test
    fun expiresEntriesAfterOneHourTtl() {
        var now = 10_000L
        val cache = SponsorBlockCache { now }
        val segments = listOf(sampleSegment("1"))

        cache.put(baseUrl, "dQw4w9WgXcQ", segments)

        now += SponsorBlockCache.TTL_MILLIS - 1L
        assertEquals(segments, cache.get(baseUrl, "dQw4w9WgXcQ"))

        now += 1L
        assertNull(cache.get(baseUrl, "dQw4w9WgXcQ"))
    }

    @Test
    fun trimCacheRemovesStaleEntriesAndBoundsSize() {
        var now = 1_000L
        val cache = SponsorBlockCache { now }

        for (i in 0 until 20) {
            cache.put(baseUrl, "stale-$i", listOf(sampleSegment("s$i")))
        }

        now += SponsorBlockCache.TTL_MILLIS + 100L
        for (i in 0 until 40) {
            cache.put(baseUrl, "fresh-$i", listOf(sampleSegment("f$i")))
        }

        cache.trimCache()

        assertEquals(SponsorBlockCache.TRIM_CACHE_TO, cache.size())
        assertNull(cache.get(baseUrl, "stale-0"))
        assertNotNull(cache.get(baseUrl, "fresh-39"))
    }

    @Test
    fun isolatesEntriesByBaseUrl() {
        val cache = SponsorBlockCache { 1_000L }
        val seg1 = listOf(sampleSegment("a"))
        val seg2 = listOf(sampleSegment("b"))

        cache.put("https://sponsor.ajay.app/", "abc12345678", seg1)
        cache.put("https://sb.example.org", "abc12345678", seg2)

        assertEquals(seg1, cache.get("https://sponsor.ajay.app", "abc12345678"))
        assertEquals(seg2, cache.get("https://sb.example.org/", "abc12345678"))
    }
}

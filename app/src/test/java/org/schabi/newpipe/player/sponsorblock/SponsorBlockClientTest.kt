package org.schabi.newpipe.player.sponsorblock

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockClientTest {
    @Test
    fun sha256HashPrefixComputesFourLowercaseHexChars() {
        val prefix = SponsorBlockClient.sha256HashPrefix("dQw4w9WgXcQ")
        assertEquals(4, prefix.length)
        assertEquals("5f6b", prefix)
        assertEquals(prefix.lowercase(), prefix)
    }

    @Test
    fun buildRequestUrlNeverContainsRawVideoId() {
        val videoId = "dQw4w9WgXcQ"
        val prefix = SponsorBlockClient.sha256HashPrefix(videoId)
        val url = SponsorBlockClient.buildRequestUrl("https://sponsor.ajay.app/", prefix)

        assertNotNull(url)
        val urlStr = url.toString()
        assertFalse(urlStr.contains(videoId))
        assertTrue(urlStr.startsWith("https://sponsor.ajay.app/api/skipSegments/$prefix?"))
        assertEquals("skip", url!!.queryParameter("actionType"))
        assertEquals(
            listOf("sponsor", "music_offtopic", "intro", "outro"),
            url.queryParameterValues("category")
        )
    }

    @Test
    fun buildRequestUrlRejectsInvalidBaseUrl() {
        assertNull(SponsorBlockClient.buildRequestUrl("not a url", "6432"))
        assertNull(SponsorBlockClient.buildRequestUrl("https://sponsor.ajay.app", "abc"))
    }

    @Test
    fun parserFiltersExactVideoIdAndValidSkipSegments() {
        val body = """
            [
              {
                "videoID": "otherVideo1",
                "segments": [
                  {"segment": [5.0, 20.0], "UUID": "other-uuid", "category": "sponsor", "actionType": "skip"}
                ]
              },
              {
                "videoID": "dQw4w9WgXcQ",
                "segments": [
                  {"segment": [50.5, 80.25], "UUID": "u-sponsor", "category": "sponsor", "actionType": "skip", "extra": 123},
                  {"segment": [0.0, 12.0], "UUID": "u-music", "category": "music_offtopic", "actionType": "skip"},
                  {"segment": [15.0, 25.0], "UUID": "u-mute", "category": "sponsor", "actionType": "mute"},
                  {"segment": [30.0, 30.0], "UUID": "u-empty", "category": "intro", "actionType": "skip"},
                  {"segment": [90.0, 100.0], "UUID": "u-unknown", "category": "selfpromo", "actionType": "skip"}
                ]
              }
            ]
        """.trimIndent()

        val parsed = SponsorBlockParser.parseHashPrefixResponse(body, "dQw4w9WgXcQ")
        assertEquals(2, parsed.size)
        assertEquals(
            SponsorBlockSegment("u-music", SponsorBlockCategory.MUSIC_OFFTOPIC, 0L, 12_000L),
            parsed[0]
        )
        assertEquals(
            SponsorBlockSegment("u-sponsor", SponsorBlockCategory.SPONSOR, 50_500L, 80_250L),
            parsed[1]
        )
    }

    @Test
    fun fetchSegmentsUsesHashPrefixAndCachesReplayWithinOneHour() {
        val videoId = "dQw4w9WgXcQ"
        val expectedPrefix = SponsorBlockClient.sha256HashPrefix(videoId)
        val receivedPaths = CopyOnWriteArrayList<String>()
        val requestCount = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            requestCount.incrementAndGet()
            receivedPaths.add(exchange.requestURI.toString())
            val payload = """
                [
                  {
                    "videoID": "$videoId",
                    "segments": [
                      {"segment": [10.0, 25.0], "UUID": "uuid-1", "category": "sponsor", "actionType": "skip"}
                    ]
                  }
                ]
            """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.start()

        try {
            var now = 1_000L
            val cache = SponsorBlockCache { now }
            val httpClient = OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build()
            val client = SponsorBlockClient({ httpClient }, cache)
            val baseUrl = "http://127.0.0.1:${server.address.port}"

            val first = client.fetchSegments(videoId, baseUrl)
            assertEquals(1, first.size)
            assertEquals("uuid-1", first[0].uuid)
            assertEquals(1, requestCount.get())
            assertTrue(receivedPaths[0].startsWith("/api/skipSegments/$expectedPrefix?"))
            assertFalse(receivedPaths[0].contains(videoId))

            // Replay within 1 hour reuses cache without second HTTP request.
            now += TimeUnit.MINUTES.toMillis(30)
            val second = client.fetchSegments(videoId, baseUrl)
            assertEquals(first, second)
            assertEquals(1, requestCount.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun fetchSegmentsCachesHttp404AndFailsSilentlyOnServerError() {
        val statusCode = AtomicInteger(404)
        val requestCount = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            requestCount.incrementAndGet()
            exchange.sendResponseHeaders(statusCode.get(), -1)
            exchange.close()
        }
        server.start()

        try {
            val cache = SponsorBlockCache { 1_000L }
            val httpClient = OkHttpClient.Builder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .build()
            val client = SponsorBlockClient({ httpClient }, cache)
            val baseUrl = "http://127.0.0.1:${server.address.port}"

            // 404 is cached as empty list.
            assertTrue(client.fetchSegments("noSegs12345", baseUrl).isEmpty())
            assertTrue(client.fetchSegments("noSegs12345", baseUrl).isEmpty())
            assertEquals(1, requestCount.get())

            // 500 fails silently and is not cached.
            statusCode.set(500)
            assertTrue(client.fetchSegments("errVid12345", baseUrl).isEmpty())
            assertTrue(client.fetchSegments("errVid12345", baseUrl).isEmpty())
            assertEquals(3, requestCount.get())
        } finally {
            server.stop(0)
        }
    }
}

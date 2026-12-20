/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.local.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.database.stream.dao.StreamStateDAO
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

class StreamStateBatchLoaderTest {

    @Test
    fun filtersLiveNonPositiveAndNonStreamItems() {
        val vod = streamItem(serviceId = 0, url = "https://example.com/vod", duration = 120)
        val live = streamItem(
            serviceId = 0,
            url = "https://example.com/live",
            duration = 120,
            streamType = StreamType.LIVE_STREAM
        )
        val audioLive = streamItem(
            serviceId = 0,
            url = "https://example.com/audiolive",
            duration = 120,
            streamType = StreamType.AUDIO_LIVE_STREAM
        )
        val zeroDuration = streamItem(serviceId = 0, url = "https://example.com/zero", duration = 0)
        val negativeDuration =
            streamItem(serviceId = 0, url = "https://example.com/neg", duration = -1)
        val channel = ChannelInfoItem(0, "https://example.com/ch", "Channel")

        val queried = mutableListOf<Pair<Int, List<String>>>()
        val result = HistoryRecordManager.loadStreamStateBatchInternal(
            listOf(vod, live, audioLive, zeroDuration, negativeDuration, channel)
        ) { serviceId, urls ->
            queried.add(serviceId to urls)
            listOf(
                StreamStateDAO.StreamStateJoinEntry(
                    serviceId = 0,
                    url = "https://example.com/vod",
                    streamUid = 42L,
                    progressMillis = 1000L // < 5000ms; must NOT be filtered by isValid()
                )
            )
        }

        assertEquals(1, queried.size)
        assertEquals(0, queried[0].first)
        assertEquals(listOf("https://example.com/vod"), queried[0].second)
        assertEquals(
            mapOf(StreamStateKey(0, "https://example.com/vod") to StreamStateEntity(42L, 1000L)),
            result
        )
    }

    @Test
    fun groupsByServiceDeduplicatesAndChunksAt500() {
        val items = mutableListOf<InfoItem>()
        for (i in 0 until 600) {
            items.add(streamItem(serviceId = 0, url = "https://example.com/v$i", duration = 300))
        }
        // Add a duplicate URL in service 0 and two items in service 1
        items.add(streamItem(serviceId = 0, url = "https://example.com/v0", duration = 300))
        items.add(streamItem(serviceId = 1, url = "https://other.com/a", duration = 60))
        items.add(streamItem(serviceId = 1, url = "https://other.com/b", duration = 90))

        val chunkCalls = mutableListOf<Pair<Int, Int>>()
        val result = HistoryRecordManager.loadStreamStateBatchInternal(items) { serviceId, urls ->
            chunkCalls.add(serviceId to urls.size)
            urls.mapIndexed { idx, url ->
                StreamStateDAO.StreamStateJoinEntry(
                    serviceId = serviceId,
                    url = url,
                    streamUid = (serviceId * 10_000L) + idx,
                    progressMillis = 15_000L
                )
            }
        }

        assertEquals(listOf(0 to 500, 0 to 100, 1 to 2), chunkCalls)
        assertEquals(602, result.size)
        assertEquals(15_000L, result[StreamStateKey(0, "https://example.com/v599")]?.progressMillis)
        assertEquals(15_000L, result[StreamStateKey(1, "https://other.com/b")]?.progressMillis)
    }

    @Test
    fun emptyOrIneligibleItemsTriggerZeroQueries() {
        var queryCount = 0
        val liveOnly = listOf(
            streamItem(
                serviceId = 0,
                url = "https://example.com/live",
                duration = -1,
                streamType = StreamType.LIVE_STREAM
            )
        )
        val result = HistoryRecordManager.loadStreamStateBatchInternal(liveOnly) { _, _ ->
            queryCount++
            emptyList()
        }

        assertTrue(result.isEmpty())
        assertEquals(0, queryCount)
    }

    private fun streamItem(
        serviceId: Int,
        url: String,
        duration: Long,
        streamType: StreamType = StreamType.VIDEO_STREAM
    ): StreamInfoItem {
        return StreamInfoItem(serviceId, url, "Title", streamType).apply {
            this.duration = duration
        }
    }
}

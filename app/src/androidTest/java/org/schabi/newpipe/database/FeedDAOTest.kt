package org.schabi.newpipe.database

import android.content.Context
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import io.reactivex.rxjava3.core.Single
import java.io.IOException
import java.time.OffsetDateTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.schabi.newpipe.database.feed.dao.FeedDAO
import org.schabi.newpipe.database.feed.dao.FeedGroupDAO
import org.schabi.newpipe.database.feed.model.FeedEntity
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.history.dao.StreamHistoryDAO
import org.schabi.newpipe.database.history.model.StreamHistoryEntity
import org.schabi.newpipe.database.stream.StreamWithState
import org.schabi.newpipe.database.stream.dao.StreamDAO
import org.schabi.newpipe.database.stream.dao.StreamStateDAO
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.database.subscription.SubscriptionDAO
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.subscription.FeedGroupIcon

class FeedDAOTest {
    private lateinit var db: AppDatabase
    private lateinit var feedDAO: FeedDAO
    private lateinit var feedGroupDAO: FeedGroupDAO
    private lateinit var streamDAO: StreamDAO
    private lateinit var streamHistoryDAO: StreamHistoryDAO
    private lateinit var streamStateDAO: StreamStateDAO
    private lateinit var subscriptionDAO: SubscriptionDAO

    private val serviceId = ServiceList.YouTube.serviceId

    private val stream1 = StreamEntity(1, serviceId, "https://youtube.com/watch?v=1", "stream 1", StreamType.VIDEO_STREAM, 1000, "channel-1", "https://youtube.com/channel/1", "https://i.ytimg.com/vi/1/hqdefault.jpg", 100, "2023-01-01", OffsetDateTime.parse("2023-01-01T00:00:00Z"))
    private val stream2 = StreamEntity(2, serviceId, "https://youtube.com/watch?v=2", "stream 2", StreamType.VIDEO_STREAM, 1000, "channel-1", "https://youtube.com/channel/1", "https://i.ytimg.com/vi/1/hqdefault.jpg", 100, "2023-01-02", OffsetDateTime.parse("2023-01-02T00:00:00Z"))
    private val stream3 = StreamEntity(3, serviceId, "https://youtube.com/watch?v=3", "stream 3", StreamType.LIVE_STREAM, 1000, "channel-1", "https://youtube.com/channel/1", "https://i.ytimg.com/vi/1/hqdefault.jpg", 100, "2023-01-03", OffsetDateTime.parse("2023-01-03T00:00:00Z"))
    private val stream4 = StreamEntity(4, serviceId, "https://youtube.com/watch?v=4", "stream 4", StreamType.VIDEO_STREAM, 1000, "channel-2", "https://youtube.com/channel/2", "https://i.ytimg.com/vi/1/hqdefault.jpg", 100, "2023-08-10", OffsetDateTime.parse("2023-08-10T00:00:00Z"))
    private val stream5 = StreamEntity(5, serviceId, "https://youtube.com/watch?v=5", "stream 5", StreamType.VIDEO_STREAM, 1000, "channel-2", "https://youtube.com/channel/2", "https://i.ytimg.com/vi/1/hqdefault.jpg", 100, "2023-08-20", OffsetDateTime.parse("2023-08-20T00:00:00Z"))
    private val stream6 = StreamEntity(6, serviceId, "https://youtube.com/watch?v=6", "stream 6", StreamType.VIDEO_STREAM, 1000, "channel-3", "https://youtube.com/channel/3", "https://i.ytimg.com/vi/1/hqdefault.jpg", 100, "2023-09-01", OffsetDateTime.parse("2023-09-01T00:00:00Z"))
    private val stream7 = StreamEntity(7, serviceId, "https://youtube.com/watch?v=7", "stream 7", StreamType.VIDEO_STREAM, 1000, "channel-4", "https://youtube.com/channel/4", "https://i.ytimg.com/vi/1/hqdefault.jpg", 100, "2023-08-10", OffsetDateTime.parse("2023-08-10T00:00:00Z"))

    private val allStreams = listOf(
        stream1,
        stream2,
        stream3,
        stream4,
        stream5,
        stream6,
        stream7
    )

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).build()
        feedDAO = db.feedDAO()
        feedGroupDAO = db.feedGroupDAO()
        streamDAO = db.streamDAO()
        streamHistoryDAO = db.streamHistoryDAO()
        streamStateDAO = db.streamStateDAO()
        subscriptionDAO = db.subscriptionDAO()
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun testUnlinkStreamsOlderThan_KeepOne() = runTest {
        setupUnlinkDelete("2023-08-15T00:00:00Z")
        val streams = feedDAO.getStreams(
            FeedGroupEntity.GROUP_ALL_ID,
            includePlayed = true,
            includePartiallyPlayed = true,
            null
        )
            .blockingGet()
        val allowedStreams = listOf(stream3, stream5, stream6, stream7)
        assertEqual(streams, allowedStreams)
    }

    @Test
    fun testUnlinkStreamsOlderThan_KeepMultiple() = runTest {
        setupUnlinkDelete("2023-08-01T00:00:00Z")
        val streams = feedDAO.getStreams(
            FeedGroupEntity.GROUP_ALL_ID,
            includePlayed = true,
            includePartiallyPlayed = true,
            null
        )
            .blockingGet()
        val allowedStreams = listOf(stream3, stream4, stream5, stream6, stream7)
        assertEqual(streams, allowedStreams)
    }

    @Test
    fun testGetStreams_MultipleHistoryEntriesDoNotDuplicate() = runTest {
        clearAndFillTables()
        val groupId = feedGroupDAO.insert(FeedGroupEntity(0, "Group 1", FeedGroupIcon.ALL))
        feedGroupDAO.updateSubscriptionsForGroup(groupId, listOf(1L, 2L))

        // Add multiple stream_history entries for stream1 (unplayed/no state) and stream2 (played)
        streamHistoryDAO.insertAll(
            listOf(
                StreamHistoryEntity(stream1.uid, OffsetDateTime.parse("2023-01-01T10:00:00Z"), 1),
                StreamHistoryEntity(stream1.uid, OffsetDateTime.parse("2023-01-02T10:00:00Z"), 2),
                StreamHistoryEntity(stream1.uid, OffsetDateTime.parse("2023-01-03T10:00:00Z"), 3),
                StreamHistoryEntity(stream2.uid, OffsetDateTime.parse("2023-01-02T12:00:00Z"), 1),
                StreamHistoryEntity(stream2.uid, OffsetDateTime.parse("2023-01-03T12:00:00Z"), 2)
            )
        )
        // Mark stream2 as finished (duration = 1000s = 1_000_000ms)
        streamStateDAO.upsert(StreamStateEntity(stream2.uid, 990_000L))

        val allStreamsResult = feedDAO.getStreamsFromAll(
            includePlayed = true,
            includePartiallyPlayed = true,
            uploadDateBefore = null
        ).blockingGet()
        assertEqual(allStreamsResult, allStreams)

        val allUnplayedResult = feedDAO.getStreamsFromAll(
            includePlayed = false,
            includePartiallyPlayed = true,
            uploadDateBefore = null
        ).blockingGet()
        assertEqual(allUnplayedResult, listOf(stream1, stream3, stream4, stream5, stream6, stream7))

        val groupStreamsResult = feedDAO.getStreamsForGroup(
            groupId = groupId,
            includePlayed = false,
            includePartiallyPlayed = true,
            uploadDateBefore = null
        ).blockingGet()
        assertEqual(groupStreamsResult, listOf(stream1, stream3, stream4, stream5))
    }

    @Test
    fun testGetStreams_SingleGroupFiltering() = runTest {
        clearAndFillTables()
        val group1Id = feedGroupDAO.insert(FeedGroupEntity(0, "Group 1", FeedGroupIcon.ALL))
        val group2Id = feedGroupDAO.insert(FeedGroupEntity(0, "Group 2", FeedGroupIcon.ALL))
        feedGroupDAO.updateSubscriptionsForGroup(group1Id, listOf(2L))
        feedGroupDAO.updateSubscriptionsForGroup(group2Id, listOf(3L, 4L))

        val group1Streams = feedDAO.getStreams(
            groupId = group1Id,
            includePlayed = true,
            includePartiallyPlayed = true,
            uploadDateBefore = null
        ).blockingGet()
        assertEqual(group1Streams, listOf(stream4, stream5))

        val group2Streams = feedDAO.getStreamsForGroup(
            groupId = group2Id,
            includePlayed = true,
            includePartiallyPlayed = true,
            uploadDateBefore = null
        ).blockingGet()
        assertEqual(group2Streams, listOf(stream6, stream7))
    }

    @Test
    fun testNullUploadDateHandling() = runTest {
        clearAndFillTables()
        val nullDateLivestream = StreamEntity(
            8,
            serviceId,
            "https://youtube.com/watch?v=8",
            "live stream null date",
            StreamType.LIVE_STREAM,
            0,
            "channel-1",
            "https://youtube.com/channel/1",
            "https://i.ytimg.com/vi/8/hqdefault.jpg",
            100,
            null,
            null
        )
        streamDAO.insert(nullDateLivestream)
        feedDAO.insert(FeedEntity(nullDateLivestream.uid, 1))

        val streamsBeforeCutoff = feedDAO.getStreamsFromAll(
            includePlayed = true,
            includePartiallyPlayed = true,
            uploadDateBefore = OffsetDateTime.parse("2023-01-02T00:00:00Z")
        ).blockingGet()
        assertNotNull(streamsBeforeCutoff)
        // Null upload_date streams are sorted first and not excluded by uploadDateBefore
        assertEquals(nullDateLivestream, streamsBeforeCutoff!![0].stream)
        assertEqual(streamsBeforeCutoff, listOf(stream1, nullDateLivestream))

        // Null upload_date streams are not deleted by unlinkStreamsOlderThan
        Single.fromCallable {
            feedDAO.unlinkStreamsOlderThan(OffsetDateTime.parse("2023-08-15T00:00:00Z"))
        }.blockingSubscribe()
        val remainingStreams = feedDAO.getStreamsFromAll(
            includePlayed = true,
            includePartiallyPlayed = true,
            uploadDateBefore = null
        ).blockingGet()
        assertEqual(remainingStreams, listOf(stream3, stream5, stream6, stream7, nullDateLivestream))
    }

    @Test
    fun testUnlinkStreamsOlderThan_RetainsTiedMaxUploadDate() = runTest {
        clearAndFillTables()
        val tiedLatestStream = StreamEntity(
            9,
            serviceId,
            "https://youtube.com/watch?v=9",
            "stream 9 tied latest",
            StreamType.VIDEO_STREAM,
            1000,
            "channel-1",
            "https://youtube.com/channel/1",
            "https://i.ytimg.com/vi/9/hqdefault.jpg",
            100,
            "2023-01-03",
            OffsetDateTime.parse("2023-01-03T00:00:00Z")
        )
        streamDAO.insert(tiedLatestStream)
        feedDAO.insert(FeedEntity(tiedLatestStream.uid, 1))

        Single.fromCallable {
            feedDAO.unlinkStreamsOlderThan(OffsetDateTime.parse("2023-08-15T00:00:00Z"))
        }.blockingSubscribe()
        Single.fromCallable {
            streamDAO.deleteOrphans()
        }.blockingSubscribe()

        val remainingStreams = feedDAO.getStreamsFromAll(
            includePlayed = true,
            includePartiallyPlayed = true,
            uploadDateBefore = null
        ).blockingGet()
        assertEqual(remainingStreams, listOf(stream3, stream5, stream6, stream7, tiedLatestStream))
    }

    private fun assertEqual(streams: List<StreamWithState>?, allowedStreams: List<StreamEntity>) {
        assertNotNull(streams)
        assertEquals(
            allowedStreams,
            streams!!
                .map { it.stream }
                .sortedBy { it.uid }
                .toList()
        )
    }

    private suspend fun setupUnlinkDelete(time: String) {
        clearAndFillTables()
        Single.fromCallable {
            feedDAO.unlinkStreamsOlderThan(OffsetDateTime.parse(time))
        }.blockingSubscribe()
        Single.fromCallable {
            streamDAO.deleteOrphans()
        }.blockingSubscribe()
    }

    private suspend fun clearAndFillTables() {
        db.clearAllTables()
        streamDAO.insertAll(allStreams)
        subscriptionDAO.insertAll(
            listOf(
                SubscriptionEntity.from(ChannelInfo(serviceId, "1", "https://youtube.com/channel/1", "https://youtube.com/channel/1", "channel-1")),
                SubscriptionEntity.from(ChannelInfo(serviceId, "2", "https://youtube.com/channel/2", "https://youtube.com/channel/2", "channel-2")),
                SubscriptionEntity.from(ChannelInfo(serviceId, "3", "https://youtube.com/channel/3", "https://youtube.com/channel/3", "channel-3")),
                SubscriptionEntity.from(ChannelInfo(serviceId, "4", "https://youtube.com/channel/4", "https://youtube.com/channel/4", "channel-4"))
            )
        )
        feedDAO.insertAll(
            listOf(
                FeedEntity(1, 1),
                FeedEntity(2, 1),
                FeedEntity(3, 1),
                FeedEntity(4, 2),
                FeedEntity(5, 2),
                FeedEntity(6, 3),
                FeedEntity(7, 4)
            )
        )
    }
}

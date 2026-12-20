package org.schabi.newpipe.database

import android.content.Context
import androidx.room3.Room
import androidx.room3.withWriteTransaction
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import io.reactivex.rxjava3.core.Single
import java.io.IOException
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Collections
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import org.schabi.newpipe.local.subscription.FeedGroupIcon

class FeedDAOTest {
    private lateinit var db: AppDatabase
    private lateinit var feedDAO: FeedDAO
    private lateinit var feedGroupDAO: FeedGroupDAO
    private lateinit var streamDAO: StreamDAO
    private lateinit var streamHistoryDAO: StreamHistoryDAO
    private lateinit var streamStateDAO: StreamStateDAO
    private lateinit var subscriptionDAO: SubscriptionDAO
    private lateinit var feedDatabaseManager: FeedDatabaseManager
    private lateinit var recordingDriver: RecordingSQLiteDriver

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
        recordingDriver = RecordingSQLiteDriver(BundledSQLiteDriver())
        db = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        )
            .setDriver(recordingDriver)
            .build()
        feedDAO = db.feedDAO()
        feedGroupDAO = db.feedGroupDAO()
        streamDAO = db.streamDAO()
        streamHistoryDAO = db.streamHistoryDAO()
        streamStateDAO = db.streamStateDAO()
        subscriptionDAO = db.subscriptionDAO()
        feedDatabaseManager = FeedDatabaseManager(db)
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
    fun testUnlinkOldLivestreams_ScopedToSubscription() = runTest {
        db.clearAllTables()
        val sub1Video = StreamEntity(1, serviceId, "https://youtube.com/watch?v=v1", "v1", StreamType.VIDEO_STREAM, 100, "c1", null, null, 10, "2024-01-01", OffsetDateTime.parse("2024-01-01T00:00:00Z"))
        val sub1Live = StreamEntity(2, serviceId, "https://youtube.com/watch?v=l1", "l1", StreamType.LIVE_STREAM, -1, "c1", null, null, 10, "2024-01-02", OffsetDateTime.parse("2024-01-02T00:00:00Z"))
        val sub1AudioLive = StreamEntity(3, serviceId, "https://youtube.com/watch?v=al1", "al1", StreamType.AUDIO_LIVE_STREAM, -1, "c1", null, null, 10, "2024-01-03", OffsetDateTime.parse("2024-01-03T00:00:00Z"))
        val sub2Live = StreamEntity(4, serviceId, "https://youtube.com/watch?v=l2", "l2", StreamType.LIVE_STREAM, -1, "c2", null, null, 10, "2024-01-04", OffsetDateTime.parse("2024-01-04T00:00:00Z"))
        val sub2AudioLive = StreamEntity(5, serviceId, "https://youtube.com/watch?v=al2", "al2", StreamType.AUDIO_LIVE_STREAM, -1, "c2", null, null, 10, "2024-01-05", OffsetDateTime.parse("2024-01-05T00:00:00Z"))

        streamDAO.insertAll(listOf(sub1Video, sub1Live, sub1AudioLive, sub2Live, sub2AudioLive))
        val subIds = subscriptionDAO.insertAll(
            listOf(
                SubscriptionEntity(serviceId = serviceId, url = "https://youtube.com/channel/1", name = "c1"),
                SubscriptionEntity(serviceId = serviceId, url = "https://youtube.com/channel/2", name = "c2")
            )
        )
        feedDAO.insertAll(
            listOf(
                FeedEntity(sub1Video.uid, subIds[0]),
                FeedEntity(sub1Live.uid, subIds[0]),
                FeedEntity(sub1AudioLive.uid, subIds[0]),
                FeedEntity(sub2Live.uid, subIds[1]),
                FeedEntity(sub2AudioLive.uid, subIds[1])
            )
        )

        feedDAO.unlinkOldLivestreams(subIds[0])

        val remaining = feedDAO.getStreams(
            FeedGroupEntity.GROUP_ALL_ID,
            includePlayed = true,
            includePartiallyPlayed = true,
            null
        ).blockingGet()
        assertEqual(remaining, listOf(sub1Video, sub2Live, sub2AudioLive))
    }

    @Test
    fun testStreamDaoUpsertAll_MergeSemantics() = runTest {
        db.clearAllTables()
        val exactDate = OffsetDateTime.parse("2024-05-01T12:00:00Z")
        val approxDate = OffsetDateTime.parse("2024-05-02T00:00:00Z")
        val newerExactDate = OffsetDateTime.parse("2024-05-03T15:30:00Z")

        val initial = listOf(
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=exact", "exact", StreamType.VIDEO_STREAM, 300, "c1", null, null, 10, "2024-05-01", exactDate, false),
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=approx", "approx", StreamType.VIDEO_STREAM, 200, "c1", null, null, 10, "2 days ago", approxDate, true),
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=live", "live old", StreamType.LIVE_STREAM, 500, "c1", null, null, 10, "2024-05-01", exactDate, false)
        )
        val initialIds = streamDAO.upsertAll(initial)
        assertEquals(3, initialIds.size)

        val incoming = listOf(
            // Approximate date and negative duration should preserve existing exact date and positive duration
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=exact", "exact updated", StreamType.VIDEO_STREAM, -1, "c1", null, null, 20, "1 day ago", approxDate, true),
            // Non-approximate date should overwrite approximate date
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=approx", "approx", StreamType.VIDEO_STREAM, 250, "c1", null, null, 10, "2024-05-03", newerExactDate, false),
            // Live stream should overwrite directly (including negative duration & approximate date)
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=live", "live new", StreamType.LIVE_STREAM, -1, "c1", null, null, 99, "now", approxDate, true)
        )
        val updatedIds = streamDAO.upsertAll(incoming)
        assertEquals(initialIds, updatedIds)

        val storedByUrl = streamDAO.getAll().blockingFirst().associateBy { it.url }

        val storedExact = storedByUrl["https://youtube.com/watch?v=exact"]!!
        assertEquals("exact updated", storedExact.title)
        assertEquals(exactDate, storedExact.uploadDate)
        assertEquals("2024-05-01", storedExact.textualUploadDate)
        assertEquals(false, storedExact.isUploadDateApproximation)
        assertEquals(300L, storedExact.duration)

        val storedApprox = storedByUrl["https://youtube.com/watch?v=approx"]!!
        assertEquals(newerExactDate, storedApprox.uploadDate)
        assertEquals("2024-05-03", storedApprox.textualUploadDate)
        assertEquals(false, storedApprox.isUploadDateApproximation)
        assertEquals(250L, storedApprox.duration)

        val storedLive = storedByUrl["https://youtube.com/watch?v=live"]!!
        assertEquals("live new", storedLive.title)
        assertEquals(-1L, storedLive.duration)
        assertEquals(approxDate, storedLive.uploadDate)
        assertEquals(true, storedLive.isUploadDateApproximation)
    }

    @Test
    fun testStreamDaoUpsertAll_SkipsUpdateWhenUnchanged() = runTest {
        db.clearAllTables()
        val uploadDate = OffsetDateTime.parse("2024-06-01T10:00:00Z")
        val initial = listOf(
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=u1", "title 1", StreamType.VIDEO_STREAM, 120, "c1", null, null, 50, "2024-06-01", uploadDate, false),
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=u2", "title 2", StreamType.VIDEO_STREAM, 240, "c1", null, null, 60, "2024-06-01", uploadDate, false)
        )
        streamDAO.upsertAll(initial)

        // Re-upsert identical rows (including equivalent OffsetDateTime with non-UTC offset)
        recordingDriver.clear()
        val identical = listOf(
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=u1", "title 1", StreamType.VIDEO_STREAM, 120, "c1", null, null, 50, "2024-06-01", uploadDate.withOffsetSameInstant(ZoneOffset.ofHours(2)), false),
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=u2", "title 2", StreamType.VIDEO_STREAM, 240, "c1", null, null, 60, "2024-06-01", uploadDate, false)
        )
        streamDAO.upsertAll(identical)
        assertFalse(
            "Expected no UPDATE on streams for unchanged rows, got: ${recordingDriver.recordedSql}",
            recordingDriver.recordedSql.any { it.trimStart().startsWith("UPDATE", ignoreCase = true) }
        )

        // Modify one field on one row -> should execute UPDATE
        recordingDriver.clear()
        val modified = listOf(
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=u1", "title 1 changed", StreamType.VIDEO_STREAM, 120, "c1", null, null, 50, "2024-06-01", uploadDate, false),
            StreamEntity(0, serviceId, "https://youtube.com/watch?v=u2", "title 2", StreamType.VIDEO_STREAM, 240, "c1", null, null, 60, "2024-06-01", uploadDate, false)
        )
        streamDAO.upsertAll(modified)
        assertTrue(
            "Expected UPDATE on streams when a field changed",
            recordingDriver.recordedSql.any { it.trimStart().startsWith("UPDATE", ignoreCase = true) }
        )
        assertEquals(
            "title 1 changed",
            streamDAO.getAll().blockingFirst().first { it.url == "https://youtube.com/watch?v=u1" }.title
        )
    }

    @Test
    fun testSubscriptionDaoUpsertAll_BatchedExactLookupAndUpdate() = runTest {
        db.clearAllTables()
        val initial = listOf(
            SubscriptionEntity(serviceId = serviceId, url = "https://youtube.com/channel/a_1", name = "Old A"),
            SubscriptionEntity(serviceId = serviceId, url = "https://youtube.com/channel/b_2", name = "Old B")
        )
        val inserted = subscriptionDAO.upsertAll(initial)
        assertTrue(inserted.all { it.uid > 0 })

        recordingDriver.clear()
        val updatedInput = listOf(
            SubscriptionEntity(serviceId = serviceId, url = "https://youtube.com/channel/a_1", name = "New A"),
            SubscriptionEntity(serviceId = serviceId, url = "https://youtube.com/channel/b_2", name = "New B"),
            SubscriptionEntity(serviceId = serviceId, url = "https://youtube.com/channel/c_3", name = "New C")
        )
        val result = subscriptionDAO.upsertAll(updatedInput)
        assertEquals(inserted[0].uid, result[0].uid)
        assertEquals(inserted[1].uid, result[1].uid)
        assertTrue(result[2].uid > 0)

        val updateSqlCount = recordingDriver.recordedSql.count {
            it.trimStart().startsWith("UPDATE", ignoreCase = true)
        }
        assertEquals("Expected single batched UPDATE statement", 1, updateSqlCount)
        assertEquals("New A", subscriptionDAO.getSubscription(inserted[0].uid).name)
        assertEquals("New B", subscriptionDAO.getSubscription(inserted[1].uid).name)
    }

    @Test
    fun testFeedDatabaseManagerUpsertAll_NewStreamsDetection() = runTest {
        db.clearAllTables()
        val subId = subscriptionDAO.insert(
            SubscriptionEntity(serviceId = serviceId, url = "https://youtube.com/channel/1", name = "c1")
        )
        val cutoff = OffsetDateTime.parse("2025-01-01T00:00:00Z")
        val existingItem = makeStreamItem("https://youtube.com/watch?v=existing", "existing", cutoff.plusDays(1))
        val freshItem = makeStreamItem("https://youtube.com/watch?v=fresh", "fresh", cutoff.plusDays(2))
        val oldItem = makeStreamItem("https://youtube.com/watch?v=old", "old", cutoff.minusDays(1))
        val boundaryItem = makeStreamItem("https://youtube.com/watch?v=boundary", "boundary", cutoff)
        val liveNoDateItem = StreamInfoItem(serviceId, "https://youtube.com/watch?v=live", "live", StreamType.LIVE_STREAM).apply {
            uploaderName = "c1"
            duration = -1
        }

        // Seed existingItem with returnNewStreams = false
        val firstRun = feedDatabaseManager.upsertAll(
            subId,
            listOf(existingItem),
            oldestAllowedDate = cutoff,
            returnNewStreams = false
        )
        assertTrue(firstRun.isEmpty())

        // Run with returnNewStreams = true
        recordingDriver.clear()
        val detected = feedDatabaseManager.upsertAll(
            subId,
            listOf(existingItem, freshItem, oldItem, boundaryItem, liveNoDateItem),
            oldestAllowedDate = cutoff,
            returnNewStreams = true
        )
        assertEquals(listOf(freshItem.url), detected.map { it.url })
        assertFalse(
            "StreamDAO.exists must not execute during feed refresh",
            recordingDriver.recordedSql.any { it.contains("COUNT(*) != 0", ignoreCase = true) }
        )
    }

    @Test
    fun testExplainQueryPlansAndSteadyStateBatchSqlCount() = runTest {
        db.clearAllTables()

        // Seed 100 subscriptions x 30 streams = 3,000 feed rows
        val cutoff = OffsetDateTime.parse("2025-01-01T00:00:00Z")
        val subscriptions = (1..100).map { i ->
            SubscriptionEntity(serviceId = serviceId, url = "https://youtube.com/channel/$i", name = "channel-$i")
        }
        val subIds = subscriptionDAO.insertAll(subscriptions)

        val channelItems = HashMap<Long, List<StreamInfoItem>>(100)
        db.withWriteTransaction {
            subIds.forEachIndexed { idx, subId ->
                val items = (1..30).map { s ->
                    makeStreamItem(
                        "https://youtube.com/watch?v=c${idx}_s$s",
                        "Video $idx-$s",
                        cutoff.plusHours(s.toLong())
                    )
                }
                channelItems[subId] = items
                feedDatabaseManager.upsertAll(subId, items, oldestAllowedDate = cutoff)
            }
        }

        // Verify EXPLAIN QUERY PLAN for all optimized queries
        val connection = recordingDriver.latestConnection
        assertNotNull(connection)

        val unlinkPlan = explainQueryPlan(
            connection!!,
            """
            DELETE FROM feed
            WHERE feed.subscription_id = 1
            AND EXISTS (
                SELECT 1 FROM streams s
                WHERE s.uid = feed.stream_id
                AND (s.stream_type = 'LIVE_STREAM' OR s.stream_type = 'AUDIO_LIVE_STREAM')
            )
            """.trimIndent()
        )
        assertTrue(
            "Expected index_feed_subscription_id in unlinkOldLivestreams plan, got: $unlinkPlan",
            unlinkPlan.any { it.contains("SEARCH feed USING INDEX index_feed_subscription_id") }
        )
        assertFalse(
            "unlinkOldLivestreams must not scan feed table: $unlinkPlan",
            unlinkPlan.any { it.contains("SCAN f") }
        )

        val streamsLookupPlan = explainQueryPlan(
            connection,
            "SELECT * FROM streams WHERE service_id = 0 AND url IN ('a', 'b')"
        )
        assertTrue(
            "Expected index_streams_service_id_url in streams lookup plan, got: $streamsLookupPlan",
            streamsLookupPlan.any { it.contains("SEARCH streams USING INDEX index_streams_service_id_url") }
        )

        val subscriptionsLookupPlan = explainQueryPlan(
            connection,
            "SELECT uid, url FROM subscriptions WHERE service_id = 0 AND url IN ('a', 'b')"
        )
        assertTrue(
            "Expected covering index in subscriptions lookup plan, got: $subscriptionsLookupPlan",
            subscriptionsLookupPlan.any {
                it.contains("SEARCH subscriptions USING COVERING INDEX index_subscriptions_service_id_url")
            }
        )

        // Benchmark steady-state 20-channel write transaction
        recordingDriver.clear()
        db.withWriteTransaction {
            for (subId in subIds.take(20)) {
                feedDatabaseManager.upsertAll(
                    subId,
                    channelItems[subId]!!,
                    oldestAllowedDate = cutoff,
                    returnNewStreams = false
                )
            }
        }

        val coreStatements = recordingDriver.recordedSql.filterNot { sql ->
            val trimmed = sql.trimStart()
            trimmed.startsWith("BEGIN", ignoreCase = true) ||
                trimmed.startsWith("COMMIT", ignoreCase = true) ||
                trimmed.startsWith("SAVEPOINT", ignoreCase = true) ||
                trimmed.startsWith("RELEASE", ignoreCase = true) ||
                trimmed.startsWith("PRAGMA", ignoreCase = true)
        }
        assertFalse(
            "StreamDAO.exists must not execute during steady-state refresh",
            coreStatements.any { it.contains("COUNT(*) != 0", ignoreCase = true) }
        )
        assertTrue(
            "Expected < 180 core SQL statements for 20-channel batch, got ${coreStatements.size}",
            coreStatements.size < 180
        )
    }

    private fun explainQueryPlan(connection: SQLiteConnection, sql: String): List<String> {
        val details = ArrayList<String>()
        connection.prepare("EXPLAIN QUERY PLAN $sql").use { stmt ->
            while (stmt.step()) {
                details.add(stmt.getText(3))
            }
        }
        return details
    }

    private fun makeStreamItem(
        url: String,
        title: String,
        uploadDate: OffsetDateTime
    ): StreamInfoItem {
        return StreamInfoItem(serviceId, url, title, StreamType.VIDEO_STREAM).apply {
            uploaderName = "channel"
            duration = 120
            viewCount = 100
            textualUploadDate = uploadDate.toString()
            this.uploadDate = DateWrapper(uploadDate, false)
        }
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

    private class RecordingSQLiteDriver(private val delegate: SQLiteDriver) : SQLiteDriver {
        private val sqlList = Collections.synchronizedList(ArrayList<String>())

        @Volatile
        var latestConnection: SQLiteConnection? = null
            private set

        val recordedSql: List<String>
            get() = synchronized(sqlList) { sqlList.toList() }

        fun clear() {
            sqlList.clear()
        }

        override fun open(fileName: String): SQLiteConnection {
            val connection = delegate.open(fileName)
            latestConnection = connection
            return object : SQLiteConnection by connection {
                override fun prepare(sql: String): SQLiteStatement {
                    sqlList.add(sql)
                    return connection.prepare(sql)
                }
            }
        }
    }
}

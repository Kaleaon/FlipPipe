package org.schabi.newpipe.database

import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Maybe
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import org.schabi.newpipe.database.feed.dao.FeedDAO
import org.schabi.newpipe.database.feed.dao.FeedGroupDAO
import org.schabi.newpipe.database.feed.model.FeedEntity
import org.schabi.newpipe.database.feed.model.FeedLastUpdatedEntity
import org.schabi.newpipe.database.stream.dao.StreamDAO
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.subscription.SubscriptionDAO
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.feed.FeedDatabaseManager

class BatchDaoUpsertTest {

    @Test
    fun streamDaoUpsertAll_chunksOver900AndSkipsUnchangedRows() {
        val dao = FakeStreamDAO()
        val uploadDate = OffsetDateTime.parse("2025-02-01T12:00:00Z")

        val initial = (1..950).map { i ->
            StreamEntity(
                serviceId = 0,
                url = "https://example.com/v/$i",
                title = "Title $i",
                streamType = StreamType.VIDEO_STREAM,
                duration = 120,
                uploader = "Channel",
                textualUploadDate = "2025-02-01",
                uploadDate = uploadDate,
                isUploadDateApproximation = false
            )
        }
        val firstIds = dao.upsertAll(initial)
        assertEquals(950, firstIds.size)
        assertEquals(0, dao.lookupBatchSizes.size)
        assertEquals(0, dao.updateBatchCalls.size)

        // Second upsert with identical rows (different offset on same instant) -> 0 updates, 2 chunks (900 + 50)
        val unchanged = (1..950).map { i ->
            StreamEntity(
                serviceId = 0,
                url = "https://example.com/v/$i",
                title = "Title $i",
                streamType = StreamType.VIDEO_STREAM,
                duration = 120,
                uploader = "Channel",
                textualUploadDate = "2025-02-01",
                uploadDate = uploadDate.withOffsetSameInstant(ZoneOffset.ofHours(3)),
                isUploadDateApproximation = false
            )
        }
        val secondIds = dao.upsertAll(unchanged)
        assertEquals(firstIds, secondIds)
        assertEquals(listOf(900, 50), dao.lookupBatchSizes)
        assertEquals(0, dao.updateBatchCalls.size)
    }

    @Test
    fun streamDaoUpsertAll_appliesExactMergeRulesAndUpdatesOnlyDirtyRows() {
        val dao = FakeStreamDAO()
        val exactDate = OffsetDateTime.parse("2025-02-01T12:00:00Z")
        val approxDate = OffsetDateTime.parse("2025-02-02T00:00:00Z")
        val newerExactDate = OffsetDateTime.parse("2025-02-03T08:00:00Z")

        dao.upsertAll(
            listOf(
                StreamEntity(0, 0, "u1", "unchanged", StreamType.VIDEO_STREAM, 300, "ch", null, null, 10, "2025-02-01", exactDate, false),
                StreamEntity(0, 0, "u2", "keep-exact", StreamType.VIDEO_STREAM, 300, "ch", null, null, 10, "2025-02-01", exactDate, false),
                StreamEntity(0, 0, "u3", "upgrade-date", StreamType.VIDEO_STREAM, 300, "ch", null, null, 10, "1 day ago", approxDate, true),
                StreamEntity(0, 0, "u4", "live", StreamType.LIVE_STREAM, 300, "ch", null, null, 10, "2025-02-01", exactDate, false)
            )
        )

        dao.upsertAll(
            listOf(
                // u1: approximate date + negative duration resolves to exact stored row -> skipped from update!
                StreamEntity(0, 0, "u1", "unchanged", StreamType.VIDEO_STREAM, -1, "ch", null, null, 10, "1 day ago", approxDate, true),
                // u2: title changed, approximate date & negative duration preserved from existing
                StreamEntity(0, 0, "u2", "keep-exact-new-title", StreamType.VIDEO_STREAM, -1, "ch", null, null, 10, "1 day ago", approxDate, true),
                // u3: exact date replaces approximate date
                StreamEntity(0, 0, "u3", "upgrade-date", StreamType.VIDEO_STREAM, 300, "ch", null, null, 10, "2025-02-03", newerExactDate, false),
                // u4: live stream overwrites directly
                StreamEntity(0, 0, "u4", "live-updated", StreamType.LIVE_STREAM, -1, "ch", null, null, 55, "live", approxDate, true)
            )
        )

        assertEquals(1, dao.updateBatchCalls.size)
        assertEquals(listOf("u2", "u3", "u4"), dao.updateBatchCalls.single().map { it.url })

        val u2 = dao.byKey[0 to "u2"]!!
        assertEquals("keep-exact-new-title", u2.title)
        assertEquals(exactDate, u2.uploadDate)
        assertEquals(false, u2.isUploadDateApproximation)
        assertEquals(300L, u2.duration)

        val u3 = dao.byKey[0 to "u3"]!!
        assertEquals(newerExactDate, u3.uploadDate)
        assertEquals(false, u3.isUploadDateApproximation)

        val u4 = dao.byKey[0 to "u4"]!!
        assertEquals("live-updated", u4.title)
        assertEquals(-1L, u4.duration)
        assertEquals(approxDate, u4.uploadDate)
    }

    @Test
    fun subscriptionDaoUpsertAll_chunksOver900AndBatchesUpdate() {
        val dao = FakeSubscriptionDAO()
        val initial = (1..950).map { i ->
            SubscriptionEntity(serviceId = 0, url = "https://example.com/c/$i", name = "Old $i")
        }
        val inserted = dao.upsertAll(initial)
        assertEquals(950, inserted.size)
        assertEquals(0, dao.updateBatchCalls.size)

        val updated = (1..950).map { i ->
            SubscriptionEntity(serviceId = 0, url = "https://example.com/c/$i", name = "New $i")
        }
        val res = dao.upsertAll(updated)
        assertEquals(inserted.map { it.uid }, res.map { it.uid })
        assertEquals(listOf(900, 50), dao.lookupBatchSizes)
        assertEquals(1, dao.updateBatchCalls.size)
        assertEquals(950, dao.updateBatchCalls.single().size)
    }

    @Test
    fun feedDatabaseManagerUpsertAll_detectsNewStreamsWithoutCallingExists() {
        val fakeStreamDAO = FakeStreamDAO()
        val mockFeedDAO = Mockito.mock(FeedDAO::class.java)
        val mockFeedGroupDAO = Mockito.mock(FeedGroupDAO::class.java)
        val mockDb = Mockito.mock(AppDatabase::class.java)
        Mockito.`when`(mockDb.streamDAO()).thenReturn(fakeStreamDAO)
        Mockito.`when`(mockDb.feedDAO()).thenReturn(mockFeedDAO)
        Mockito.`when`(mockDb.feedGroupDAO()).thenReturn(mockFeedGroupDAO)

        val manager = FeedDatabaseManager(mockDb)
        val cutoff = OffsetDateTime.parse("2025-01-01T00:00:00Z")

        val existingItem = StreamInfoItem(0, "https://example.com/existing", "Existing", StreamType.VIDEO_STREAM).apply {
            uploaderName = "ch"
            duration = 100
            uploadDate = DateWrapper(cutoff.plusDays(1), false)
        }
        val freshItem = StreamInfoItem(0, "https://example.com/fresh", "Fresh", StreamType.VIDEO_STREAM).apply {
            uploaderName = "ch"
            duration = 100
            uploadDate = DateWrapper(cutoff.plusDays(2), false)
        }
        val oldItem = StreamInfoItem(0, "https://example.com/old", "Old", StreamType.VIDEO_STREAM).apply {
            uploaderName = "ch"
            duration = 100
            uploadDate = DateWrapper(cutoff.minusDays(1), false)
        }
        val boundaryItem = StreamInfoItem(0, "https://example.com/boundary", "Boundary", StreamType.VIDEO_STREAM).apply {
            uploaderName = "ch"
            duration = 100
            uploadDate = DateWrapper(cutoff, false)
        }
        val liveNoDate = StreamInfoItem(0, "https://example.com/live", "Live", StreamType.LIVE_STREAM).apply {
            uploaderName = "ch"
            duration = -1
        }

        // First call with returnNewStreams = false
        val firstResult = manager.upsertAll(1L, listOf(existingItem), cutoff, returnNewStreams = false)
        assertTrue(firstResult.isEmpty())

        // Second call with returnNewStreams = true
        val secondResult = manager.upsertAll(
            1L,
            listOf(existingItem, freshItem, oldItem, boundaryItem, liveNoDate),
            cutoff,
            returnNewStreams = true
        )
        assertEquals(listOf(freshItem.url), secondResult.map { it.url })
        assertEquals(0, fakeStreamDAO.existsCallCount)
        Mockito.verify(mockFeedDAO, Mockito.times(2)).unlinkOldLivestreams(1L)
        Mockito.verify(mockFeedDAO, Mockito.times(2)).insertAll(Mockito.anyList<FeedEntity>())
        Mockito.verify(mockFeedDAO, Mockito.times(2)).setLastUpdatedForSubscription(Mockito.any(FeedLastUpdatedEntity::class.java) ?: FeedLastUpdatedEntity(1L, null))
    }

    private class FakeStreamDAO : StreamDAO() {
        private var nextUid = 1L
        val byKey = LinkedHashMap<Pair<Int, String>, StreamEntity>()
        val lookupBatchSizes = ArrayList<Int>()
        val updateBatchCalls = ArrayList<List<StreamEntity>>()
        var existsCallCount = 0

        override fun silentInsertInternal(stream: StreamEntity): Long {
            val key = stream.serviceId to stream.url
            if (byKey.containsKey(key)) return -1L
            val uid = nextUid++
            byKey[key] = stream.copy(uid = uid)
            return uid
        }

        override fun silentInsertAllInternal(streams: List<StreamEntity>): List<Long> {
            return streams.map { silentInsertInternal(it) }
        }

        override fun exists(serviceId: Int, url: String): Boolean {
            existsCallCount++
            return byKey.containsKey(serviceId to url)
        }

        override fun getStreamId(serviceId: Int, url: String): Long? {
            return byKey[serviceId to url]?.uid
        }

        override fun getStreamsByServiceAndUrls(serviceId: Int, urls: List<String>): List<StreamEntity> {
            lookupBatchSizes.add(urls.size)
            return urls.mapNotNull { url -> byKey[serviceId to url]?.copy() }
        }

        override fun update(entity: StreamEntity): Int {
            byKey[entity.serviceId to entity.url] = entity.copy()
            updateBatchCalls.add(listOf(entity.copy()))
            return 1
        }

        override fun update(entities: Collection<StreamEntity>) {
            val snapshot = entities.map { it.copy() }
            snapshot.forEach { byKey[it.serviceId to it.url] = it }
            updateBatchCalls.add(snapshot)
        }

        override fun getAll(): Flowable<List<StreamEntity>> = throw UnsupportedOperationException()
        override fun deleteAll(): Int = throw UnsupportedOperationException()
        override fun listByService(serviceId: Int): Flowable<List<StreamEntity>> = throw UnsupportedOperationException()
        override fun getStream(serviceId: Long, url: String): Flowable<List<StreamEntity>> = throw UnsupportedOperationException()
        override fun setUploaderUrl(serviceId: Long, url: String, uploaderUrl: String): Completable = throw UnsupportedOperationException()
        override fun deleteOrphans(): Int = throw UnsupportedOperationException()
        override fun insert(entity: StreamEntity): Long = throw UnsupportedOperationException()
        override fun insertAll(entities: Collection<StreamEntity>): List<Long> = throw UnsupportedOperationException()
        override fun delete(entity: StreamEntity) = throw UnsupportedOperationException()
    }

    private class FakeSubscriptionDAO : SubscriptionDAO() {
        private var nextUid = 1L
        val byKey = LinkedHashMap<Pair<Int, String>, SubscriptionEntity>()
        val lookupBatchSizes = ArrayList<Int>()
        val updateBatchCalls = ArrayList<List<SubscriptionEntity>>()

        override fun silentInsertAllInternal(entities: List<SubscriptionEntity>): List<Long> {
            return entities.map { entity ->
                val key = entity.serviceId to entity.url!!
                if (byKey.containsKey(key)) {
                    -1L
                } else {
                    val uid = nextUid++
                    byKey[key] = entity.copy(uid = uid)
                    uid
                }
            }
        }

        override fun getSubscriptionIdsByServiceAndUrls(
            serviceId: Int,
            urls: List<String>
        ): List<SubscriptionIdAndUrl> {
            lookupBatchSizes.add(urls.size)
            return urls.mapNotNull { url ->
                byKey[serviceId to url]?.let { SubscriptionIdAndUrl(it.uid, it.url) }
            }
        }

        override fun update(entity: SubscriptionEntity): Int {
            byKey[entity.serviceId to entity.url!!] = entity.copy()
            updateBatchCalls.add(listOf(entity.copy()))
            return 1
        }

        override fun update(entities: Collection<SubscriptionEntity>) {
            val snapshot = entities.map { it.copy() }
            snapshot.forEach { byKey[it.serviceId to it.url!!] = it }
            updateBatchCalls.add(snapshot)
        }

        override fun rowCount(): Flowable<Long> = throw UnsupportedOperationException()
        override fun listByService(serviceId: Int): Flowable<List<SubscriptionEntity>> = throw UnsupportedOperationException()
        override fun getAll(): Flowable<List<SubscriptionEntity>> = throw UnsupportedOperationException()
        override fun getSubscriptionsFiltered(filter: String): Flowable<List<SubscriptionEntity>> = throw UnsupportedOperationException()
        override fun getSubscriptionsOnlyUngrouped(currentGroupId: Long): Flowable<List<SubscriptionEntity>> = throw UnsupportedOperationException()
        override fun getSubscriptionsOnlyUngroupedFiltered(currentGroupId: Long, filter: String): Flowable<List<SubscriptionEntity>> = throw UnsupportedOperationException()
        override fun getSubscriptionFlowable(serviceId: Int, url: String): Flowable<List<SubscriptionEntity>> = throw UnsupportedOperationException()
        override fun getSubscription(serviceId: Int, url: String): Maybe<SubscriptionEntity> = throw UnsupportedOperationException()
        override fun getSubscription(subscriptionId: Long): SubscriptionEntity = throw UnsupportedOperationException()
        override fun deleteAll(): Int = throw UnsupportedOperationException()
        override fun deleteSubscription(serviceId: Int, url: String): Int = throw UnsupportedOperationException()
        override fun insert(entity: SubscriptionEntity): Long = throw UnsupportedOperationException()
        override fun insertAll(entities: Collection<SubscriptionEntity>): List<Long> = throw UnsupportedOperationException()
        override fun delete(entity: SubscriptionEntity) = throw UnsupportedOperationException()
    }
}

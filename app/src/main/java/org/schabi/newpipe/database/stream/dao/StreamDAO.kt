package org.schabi.newpipe.database.stream.dao

import androidx.room3.Dao
import androidx.room3.DaoReturnTypeConverters
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.rxjava3.RxDaoReturnTypeConverters
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import org.schabi.newpipe.database.BasicDAO
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.util.StreamTypeUtil

@Dao
@DaoReturnTypeConverters(RxDaoReturnTypeConverters::class)
abstract class StreamDAO : BasicDAO<StreamEntity> {
    @Query("SELECT * FROM streams")
    abstract override fun getAll(): Flowable<List<StreamEntity>>

    @Query("DELETE FROM streams")
    abstract override fun deleteAll(): Int

    @Query("SELECT * FROM streams WHERE service_id = :serviceId")
    abstract override fun listByService(serviceId: Int): Flowable<List<StreamEntity>>

    @Query("SELECT * FROM streams WHERE url = :url AND service_id = :serviceId")
    abstract fun getStream(serviceId: Long, url: String): Flowable<List<StreamEntity>>

    @Query("UPDATE streams SET uploader_url = :uploaderUrl WHERE url = :url AND service_id = :serviceId")
    abstract fun setUploaderUrl(serviceId: Long, url: String, uploaderUrl: String): Completable

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    internal abstract fun silentInsertInternal(stream: StreamEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    internal abstract fun silentInsertAllInternal(streams: List<StreamEntity>): List<Long>

    @Query("SELECT COUNT(*) != 0 FROM streams WHERE url = :url AND service_id = :serviceId")
    internal abstract fun exists(serviceId: Int, url: String): Boolean

    @Query("SELECT uid FROM streams WHERE url = :url AND service_id = :serviceId")
    abstract fun getStreamId(serviceId: Int, url: String): Long?

    @Query("SELECT * FROM streams WHERE service_id = :serviceId AND url IN (:urls)")
    internal abstract fun getStreamsByServiceAndUrls(
        serviceId: Int,
        urls: List<String>
    ): List<StreamEntity>

    @Transaction
    open fun upsert(newerStream: StreamEntity): Long {
        val uid = silentInsertInternal(newerStream)

        if (uid != -1L) {
            newerStream.uid = uid
            return uid
        }

        val existingStream = getStreamsByServiceAndUrls(
            newerStream.serviceId,
            listOf(newerStream.url)
        ).firstOrNull() ?: error("Stream cannot be null just after insertion.")

        mergeWithExisting(newerStream, existingStream)

        if (hasStreamChanged(newerStream, existingStream)) {
            update(newerStream)
        }
        return newerStream.uid
    }

    @Transaction
    open fun upsertAll(streams: List<StreamEntity>): List<Long> {
        return upsertAllCore(streams).streamIds
    }

    @Transaction
    internal open fun upsertAllWithNewIndices(streams: List<StreamEntity>): UpsertAllResult {
        return upsertAllCore(streams)
    }

    private fun upsertAllCore(streams: List<StreamEntity>): UpsertAllResult {
        if (streams.isEmpty()) {
            return UpsertAllResult(emptyList(), emptyList())
        }

        val insertUidList = silentInsertAllInternal(streams)
        val streamIds = LongArray(streams.size)
        val newlyInsertedIndices = ArrayList<Int>()
        val collidedIndices = ArrayList<Int>()
        val collidedUrlsByService = HashMap<Int, MutableSet<String>>()

        for ((index, uid) in insertUidList.withIndex()) {
            val stream = streams[index]
            if (uid != -1L) {
                stream.uid = uid
                streamIds[index] = uid
                newlyInsertedIndices.add(index)
            } else {
                collidedIndices.add(index)
                collidedUrlsByService.getOrPut(stream.serviceId) { LinkedHashSet() }
                    .add(stream.url)
            }
        }

        if (collidedIndices.isNotEmpty()) {
            val existingByKey = HashMap<Pair<Int, String>, StreamEntity>(collidedIndices.size)
            for ((serviceId, urls) in collidedUrlsByService) {
                for (urlChunk in urls.chunked(SQLITE_IN_CLAUSE_CHUNK_SIZE)) {
                    for (existing in getStreamsByServiceAndUrls(serviceId, urlChunk)) {
                        existingByKey[serviceId to existing.url] = existing
                    }
                }
            }

            val changedStreams = ArrayList<StreamEntity>()
            for (index in collidedIndices) {
                val newerStream = streams[index]
                val key = newerStream.serviceId to newerStream.url
                val existingStream = existingByKey[key]
                    ?: error("Stream cannot be null just after insertion.")

                mergeWithExisting(newerStream, existingStream)
                streamIds[index] = newerStream.uid

                if (hasStreamChanged(newerStream, existingStream)) {
                    changedStreams.add(newerStream)
                    existingByKey[key] = newerStream.copy()
                }
            }

            if (changedStreams.isNotEmpty()) {
                update(changedStreams)
            }
        }

        return UpsertAllResult(streamIds.toList(), newlyInsertedIndices)
    }

    private fun mergeWithExisting(newerStream: StreamEntity, existingStream: StreamEntity) {
        newerStream.uid = existingStream.uid

        if (!StreamTypeUtil.isLiveStream(newerStream.streamType)) {
            // Use the existent upload date if the newer stream does not have a better precision
            // (i.e. is an approximation). This is done to prevent unnecessary changes.
            val hasBetterPrecision =
                newerStream.uploadDate != null && newerStream.isUploadDateApproximation != true
            if (existingStream.uploadDate != null && !hasBetterPrecision) {
                newerStream.uploadDate = existingStream.uploadDate
                newerStream.textualUploadDate = existingStream.textualUploadDate
                newerStream.isUploadDateApproximation = existingStream.isUploadDateApproximation
            }

            if (existingStream.duration > 0 && newerStream.duration < 0) {
                newerStream.duration = existingStream.duration
            }
        }
    }

    private fun hasStreamChanged(merged: StreamEntity, existing: StreamEntity): Boolean {
        if (merged == existing) {
            return false
        }
        return merged.uid != existing.uid ||
            merged.serviceId != existing.serviceId ||
            merged.url != existing.url ||
            merged.title != existing.title ||
            merged.streamType != existing.streamType ||
            merged.duration != existing.duration ||
            merged.uploader != existing.uploader ||
            merged.uploaderUrl != existing.uploaderUrl ||
            merged.thumbnailUrl != existing.thumbnailUrl ||
            merged.viewCount != existing.viewCount ||
            merged.textualUploadDate != existing.textualUploadDate ||
            merged.uploadDate?.toInstant()?.toEpochMilli() !=
            existing.uploadDate?.toInstant()?.toEpochMilli() ||
            merged.isUploadDateApproximation != existing.isUploadDateApproximation
    }

    @Query(
        """
        DELETE FROM streams WHERE

        NOT EXISTS (SELECT 1 FROM stream_history sh
        WHERE sh.stream_id = streams.uid)

        AND NOT EXISTS (SELECT 1 FROM playlist_stream_join ps
        WHERE ps.stream_id = streams.uid)

        AND NOT EXISTS (SELECT 1 FROM feed f
        WHERE f.stream_id = streams.uid)
        """
    )
    abstract fun deleteOrphans(): Int

    internal data class UpsertAllResult(
        val streamIds: List<Long>,
        val newlyInsertedIndices: List<Int>
    )

    companion object {
        internal const val SQLITE_IN_CLAUSE_CHUNK_SIZE = 900
    }
}

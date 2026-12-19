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

    @Query("SELECT * FROM streams WHERE url = :url AND service_id = :serviceId")
    internal abstract fun getStreamForCompare(serviceId: Int, url: String): StreamEntity?

    @Transaction
    open fun upsert(newerStream: StreamEntity): Long {
        val uid = silentInsertInternal(newerStream)

        if (uid != -1L) {
            newerStream.uid = uid
            return uid
        }

        if (compareAndUpdateStream(newerStream)) {
            update(newerStream)
        }
        return newerStream.uid
    }

    @Transaction
    open fun upsertAll(streams: List<StreamEntity>): List<Long> {
        val insertUidList = silentInsertAllInternal(streams)

        val streamIds = ArrayList<Long>(streams.size)
        val streamsToUpdate = ArrayList<StreamEntity>()
        for ((index, uid) in insertUidList.withIndex()) {
            val newerStream = streams[index]
            if (uid != -1L) {
                streamIds.add(uid)
                newerStream.uid = uid
                continue
            }

            if (compareAndUpdateStream(newerStream)) {
                streamsToUpdate.add(newerStream)
            }
            streamIds.add(newerStream.uid)
        }

        if (streamsToUpdate.isNotEmpty()) {
            update(streamsToUpdate)
        }
        return streamIds
    }

    private fun compareAndUpdateStream(newerStream: StreamEntity): Boolean {
        val existentStream = getStreamForCompare(newerStream.serviceId, newerStream.url)
            ?: error("Stream cannot be null just after insertion.")
        newerStream.uid = existentStream.uid

        if (!StreamTypeUtil.isLiveStream(newerStream.streamType)) {
            // Use the existent upload date if the newer stream does not have a better precision
            // (i.e. is an approximation). This is done to prevent unnecessary changes.
            val hasBetterPrecision =
                newerStream.uploadDate != null && newerStream.isUploadDateApproximation != true
            if (existentStream.uploadDate != null && !hasBetterPrecision) {
                newerStream.uploadDate = existentStream.uploadDate
                newerStream.textualUploadDate = existentStream.textualUploadDate
                newerStream.isUploadDateApproximation = existentStream.isUploadDateApproximation
            }

            if (existentStream.duration > 0 && newerStream.duration < 0) {
                newerStream.duration = existentStream.duration
            }
        }

        return !hasSamePersistedFields(newerStream, existentStream)
    }

    private fun hasSamePersistedFields(newer: StreamEntity, existent: StreamEntity): Boolean {
        return newer.uid == existent.uid &&
            newer.serviceId == existent.serviceId &&
            newer.url == existent.url &&
            newer.title == existent.title &&
            newer.streamType == existent.streamType &&
            newer.duration == existent.duration &&
            newer.uploader == existent.uploader &&
            newer.uploaderUrl == existent.uploaderUrl &&
            newer.thumbnailUrl == existent.thumbnailUrl &&
            newer.viewCount == existent.viewCount &&
            newer.textualUploadDate == existent.textualUploadDate &&
            newer.uploadDate?.toInstant()?.toEpochMilli() ==
            existent.uploadDate?.toInstant()?.toEpochMilli() &&
            newer.isUploadDateApproximation == existent.isUploadDateApproximation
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
}

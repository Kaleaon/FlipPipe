package org.schabi.newpipe.database.subscription

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.DaoReturnTypeConverters
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.RewriteQueriesToDropUnusedColumns
import androidx.room3.Transaction
import androidx.room3.rxjava3.RxDaoReturnTypeConverters
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Maybe
import org.schabi.newpipe.database.BasicDAO

@Dao
@DaoReturnTypeConverters(RxDaoReturnTypeConverters::class)
abstract class SubscriptionDAO : BasicDAO<SubscriptionEntity> {
    @Query("SELECT COUNT(*) FROM subscriptions")
    abstract fun rowCount(): Flowable<Long>

    @Query("SELECT * FROM subscriptions WHERE service_id = :serviceId")
    abstract override fun listByService(serviceId: Int): Flowable<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE ASC")
    abstract override fun getAll(): Flowable<List<SubscriptionEntity>>

    @Query(
        """
        SELECT * FROM subscriptions

        WHERE name LIKE '%' || :filter || '%'

        ORDER BY name COLLATE NOCASE ASC
        """
    )
    abstract fun getSubscriptionsFiltered(filter: String): Flowable<List<SubscriptionEntity>>

    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT * FROM subscriptions s

        LEFT JOIN feed_group_subscription_join fgs
        ON s.uid = fgs.subscription_id

        WHERE (fgs.subscription_id IS NULL OR fgs.group_id = :currentGroupId)

        ORDER BY name COLLATE NOCASE ASC
        """
    )
    abstract fun getSubscriptionsOnlyUngrouped(
        currentGroupId: Long
    ): Flowable<List<SubscriptionEntity>>

    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT * FROM subscriptions s

        LEFT JOIN feed_group_subscription_join fgs
        ON s.uid = fgs.subscription_id

        WHERE (fgs.subscription_id IS NULL OR fgs.group_id = :currentGroupId)
        AND s.name LIKE '%' || :filter || '%'

        ORDER BY name COLLATE NOCASE ASC
        """
    )
    abstract fun getSubscriptionsOnlyUngroupedFiltered(
        currentGroupId: Long,
        filter: String
    ): Flowable<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE url LIKE :url AND service_id = :serviceId")
    abstract fun getSubscriptionFlowable(serviceId: Int, url: String): Flowable<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE url LIKE :url AND service_id = :serviceId")
    abstract fun getSubscription(serviceId: Int, url: String): Maybe<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions WHERE uid = :subscriptionId")
    abstract fun getSubscription(subscriptionId: Long): SubscriptionEntity

    @Query("DELETE FROM subscriptions")
    abstract override fun deleteAll(): Int

    @Query("DELETE FROM subscriptions WHERE url LIKE :url AND service_id = :serviceId")
    abstract fun deleteSubscription(serviceId: Int, url: String): Int

    @Query(
        """
        SELECT uid, url FROM subscriptions
        WHERE service_id = :serviceId AND url IN (:urls)
        """
    )
    internal abstract fun getSubscriptionIdsByServiceAndUrls(
        serviceId: Int,
        urls: List<String>
    ): List<SubscriptionIdAndUrl>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    internal abstract fun silentInsertAllInternal(entities: List<SubscriptionEntity>): List<Long>

    @Transaction
    open fun upsertAll(entities: List<SubscriptionEntity>): List<SubscriptionEntity> {
        if (entities.isEmpty()) {
            return entities
        }

        val insertUidList = silentInsertAllInternal(entities)
        val collidedEntities = ArrayList<SubscriptionEntity>()
        val collidedUrlsByService = HashMap<Int, MutableSet<String>>()

        insertUidList.forEachIndexed { index: Int, uidFromInsert: Long ->
            val entity = entities[index]

            if (uidFromInsert != -1L) {
                entity.uid = uidFromInsert
            } else {
                collidedEntities.add(entity)
                collidedUrlsByService.getOrPut(entity.serviceId) { LinkedHashSet() }
                    .add(entity.url!!)
            }
        }

        if (collidedEntities.isNotEmpty()) {
            val uidByKey = HashMap<Pair<Int, String>, Long>(collidedEntities.size)
            for ((serviceId, urls) in collidedUrlsByService) {
                for (urlChunk in urls.chunked(SQLITE_IN_CLAUSE_CHUNK_SIZE)) {
                    for (row in getSubscriptionIdsByServiceAndUrls(serviceId, urlChunk)) {
                        row.url?.let { url ->
                            uidByKey[serviceId to url] = row.uid
                        }
                    }
                }
            }

            for (entity in collidedEntities) {
                val subscriptionIdFromDb = uidByKey[entity.serviceId to entity.url!!]
                    ?: error("Subscription cannot be null just after insertion.")
                entity.uid = subscriptionIdFromDb
            }

            update(collidedEntities)
        }

        return entities
    }

    internal data class SubscriptionIdAndUrl(
        @ColumnInfo(name = SubscriptionEntity.SUBSCRIPTION_UID)
        val uid: Long,

        @ColumnInfo(name = SubscriptionEntity.SUBSCRIPTION_URL)
        val url: String?
    )

    companion object {
        internal const val SQLITE_IN_CLAUSE_CHUNK_SIZE = 900
    }
}

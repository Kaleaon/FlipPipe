/*
 * SPDX-FileCopyrightText: 2026 FlipPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.playqueue

import android.content.Context
import android.util.Log
import io.reactivex.rxjava3.core.Maybe
import io.reactivex.rxjava3.core.Scheduler
import io.reactivex.rxjava3.schedulers.Schedulers
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.PlayerType

/**
 * Persists and restores the active [PlayQueue] in an atomic JSON snapshot file
 * stored in app-private storage so background playback survives process kills
 * and device reboots without modifying the Room database schema.
 */
class PlayQueueSnapshotStore @JvmOverloads constructor(
    private val snapshotFile: File,
    private val maxItems: Int = DEFAULT_MAX_ITEMS,
    private val ioScheduler: Scheduler = Schedulers.io(),
    private val warningLogger: (String, Throwable?) -> Unit = DEFAULT_WARNING_LOGGER
) {
    private val ioLock = Any()
    private val generation = AtomicLong(0L)

    @Serializable
    data class PlayQueueSnapshot(
        val version: Int = CURRENT_VERSION,
        val items: List<PlayQueueItemSnapshot>,
        val queueIndex: Int,
        val recoveryPosition: Long = PlayQueueItem.RECOVERY_UNSET,
        val playerType: String = PlayerType.AUDIO.name,
        val shuffled: Boolean = false,
        val backup: List<PlayQueueItemSnapshot>? = null
    )

    @Serializable
    data class PlayQueueItemSnapshot(
        val title: String,
        val url: String,
        val serviceId: Int,
        val duration: Long,
        val thumbnails: List<ImageSnapshot> = emptyList(),
        val uploader: String = "",
        val uploaderUrl: String? = null,
        val streamType: String = StreamType.VIDEO_STREAM.name,
        val isAutoQueued: Boolean = false,
        val recoveryPosition: Long = PlayQueueItem.RECOVERY_UNSET,
        val isLocal: Boolean = false
    )

    @Serializable
    data class ImageSnapshot(
        val url: String,
        val height: Int = Image.HEIGHT_UNKNOWN,
        val width: Int = Image.WIDTH_UNKNOWN,
        val estimatedResolutionLevel: String = Image.ResolutionLevel.UNKNOWN.name
    )

    data class RestoredPlayQueue(
        val playQueue: SinglePlayQueue,
        val playerType: PlayerType,
        val shuffled: Boolean,
        val recoveryPosition: Long
    )

    /**
     * Captures an immutable snapshot of [playQueue] suitable for passing to a
     * background I/O thread. Returns `null` if the queue is empty.
     */
    fun createSnapshot(
        playQueue: PlayQueue,
        recoveryPosition: Long,
        playerType: PlayerType,
        shuffled: Boolean
    ): PlayQueueSnapshot? {
        val streams = playQueue.streams
        if (streams.isEmpty()) {
            return null
        }

        val capped = capItems(streams, playQueue.index, maxItems)
        val effectiveRecovery = if (recoveryPosition >= 0L) {
            recoveryPosition
        } else {
            capped.items[capped.adjustedIndex].recoveryPosition
        }

        val itemSnapshots = capped.items.mapIndexed { index, item ->
            val itemRecovery = if (index == capped.adjustedIndex && effectiveRecovery >= 0L) {
                effectiveRecovery
            } else {
                item.recoveryPosition
            }
            toItemSnapshot(item, itemRecovery)
        }

        val rawBackup = if (streams.size <= maxItems) playQueue.backup else null
        val backupSnapshots = rawBackup
            ?.takeIf { it.isNotEmpty() }
            ?.map { item -> toItemSnapshot(item, item.recoveryPosition) }

        return PlayQueueSnapshot(
            version = CURRENT_VERSION,
            items = itemSnapshots,
            queueIndex = capped.adjustedIndex,
            recoveryPosition = effectiveRecovery,
            playerType = playerType.name,
            shuffled = shuffled,
            backup = backupSnapshots
        )
    }

    /**
     * Schedules an atomic write of [snapshot] on [ioScheduler].
     */
    fun saveAsync(snapshot: PlayQueueSnapshot) {
        val expectedGen = generation.incrementAndGet()
        ioScheduler.scheduleDirect {
            saveInternal(snapshot, expectedGen)
        }
    }

    /**
     * Atomically writes [snapshot] synchronously. Intended for bounded teardown flush.
     */
    fun saveSync(snapshot: PlayQueueSnapshot): Boolean {
        val expectedGen = generation.incrementAndGet()
        return saveInternal(snapshot, expectedGen)
    }

    /**
     * Schedules deletion of the snapshot file on [ioScheduler] and invalidates
     * any earlier pending async writes.
     */
    fun clearAsync() {
        val expectedGen = generation.incrementAndGet()
        ioScheduler.scheduleDirect {
            clearInternal(expectedGen)
        }
    }

    /**
     * Deletes the snapshot file synchronously and invalidates earlier pending writes.
     */
    fun clearSync(): Boolean {
        val expectedGen = generation.incrementAndGet()
        return clearInternal(expectedGen)
    }

    /**
     * Reads and parses the saved snapshot asynchronously on [ioScheduler].
     * Completes empty when no valid snapshot exists.
     */
    fun loadAsync(): Maybe<RestoredPlayQueue> {
        return Maybe.fromCallable { loadSync() }
            .subscribeOn(ioScheduler)
    }

    /**
     * Reads and parses the saved snapshot synchronously. If the file is missing,
     * returns `null`. If the file is corrupt, truncated, or empty, logs a warning,
     * deletes the corrupt file, and returns `null`.
     */
    fun loadSync(): RestoredPlayQueue? {
        synchronized(ioLock) {
            if (!snapshotFile.exists()) {
                return null
            }

            return try {
                val content = snapshotFile.readText(Charsets.UTF_8)
                if (content.isBlank()) {
                    handleCorruptFile("Play queue snapshot file is empty", null)
                    return null
                }

                val snapshot = JSON.decodeFromString<PlayQueueSnapshot>(content)
                if (snapshot.items.isEmpty()) {
                    handleCorruptFile("Play queue snapshot contains no items", null)
                    return null
                }

                toRestoredPlayQueue(snapshot)
            } catch (e: Exception) {
                handleCorruptFile("Failed to parse play queue snapshot; deleting corrupt file", e)
                null
            }
        }
    }

    private fun saveInternal(snapshot: PlayQueueSnapshot, expectedGen: Long): Boolean {
        if (snapshot.items.isEmpty()) {
            return clearInternal(expectedGen)
        }

        val cappedSnapshot = enforceCapOnSnapshot(snapshot, maxItems)
        val payload = try {
            JSON.encodeToString(cappedSnapshot).toByteArray(Charsets.UTF_8)
        } catch (e: Exception) {
            warningLogger("Failed to serialize play queue snapshot", e)
            return false
        }

        synchronized(ioLock) {
            if (expectedGen != generation.get()) {
                return false
            }

            val parentDir = snapshotFile.parentFile
            if (parentDir != null && !parentDir.exists() && !parentDir.mkdirs()) {
                warningLogger("Failed to create directory for play queue snapshot", null)
                return false
            }

            val tempFile = File(parentDir, "${snapshotFile.name}.tmp")
            return try {
                FileOutputStream(tempFile).use { fos ->
                    fos.write(payload)
                    fos.flush()
                    fos.fd.sync()
                }

                if (!tempFile.renameTo(snapshotFile)) {
                    if (snapshotFile.exists() && !snapshotFile.delete()) {
                        throw IOException("Could not replace existing snapshot file")
                    }
                    if (!tempFile.renameTo(snapshotFile)) {
                        throw IOException("Could not rename temp snapshot file into place")
                    }
                }
                true
            } catch (e: Exception) {
                warningLogger("Failed to write play queue snapshot atomically", e)
                if (tempFile.exists()) {
                    tempFile.delete()
                }
                false
            }
        }
    }

    private fun clearInternal(expectedGen: Long): Boolean {
        synchronized(ioLock) {
            if (expectedGen != generation.get()) {
                return false
            }
            val tempFile = File(snapshotFile.parentFile, "${snapshotFile.name}.tmp")
            if (tempFile.exists()) {
                tempFile.delete()
            }
            return !snapshotFile.exists() || snapshotFile.delete()
        }
    }

    private fun handleCorruptFile(message: String, throwable: Throwable?) {
        warningLogger(message, throwable)
        if (snapshotFile.exists()) {
            snapshotFile.delete()
        }
    }

    private fun toRestoredPlayQueue(snapshot: PlayQueueSnapshot): RestoredPlayQueue {
        val cappedSnapshot = enforceCapOnSnapshot(snapshot, maxItems)
        val safeIndex = cappedSnapshot.queueIndex.coerceIn(0, cappedSnapshot.items.lastIndex)

        val playQueueItems = cappedSnapshot.items.mapIndexed { index, item ->
            val itemRecovery = if (index == safeIndex && cappedSnapshot.recoveryPosition >= 0L) {
                cappedSnapshot.recoveryPosition
            } else {
                item.recoveryPosition
            }
            toPlayQueueItem(item, itemRecovery)
        }

        val restoredBackup = cappedSnapshot.backup
            ?.takeIf { it.isNotEmpty() && cappedSnapshot.items.size == snapshot.items.size }
            ?.let { backupItems ->
                val byKey = mutableMapOf<Triple<Int, String, Boolean>, ArrayDeque<PlayQueueItem>>()
                for (item in playQueueItems) {
                    byKey.getOrPut(Triple(item.serviceId, item.url, item.isLocal)) { ArrayDeque() }
                        .addLast(item)
                }
                backupItems.map { backupItem ->
                    byKey[Triple(backupItem.serviceId, backupItem.url, backupItem.isLocal)]
                        ?.removeFirstOrNull()
                        ?: toPlayQueueItem(backupItem, backupItem.recoveryPosition)
                }
            }

        val queue = SinglePlayQueue.fromItems(playQueueItems, safeIndex, restoredBackup)
        val activeRecovery = playQueueItems[safeIndex].recoveryPosition
        return RestoredPlayQueue(
            playQueue = queue,
            playerType = parsePlayerType(cappedSnapshot.playerType),
            shuffled = cappedSnapshot.shuffled,
            recoveryPosition = activeRecovery
        )
    }

    private data class CappedList<T>(
        val items: List<T>,
        val adjustedIndex: Int
    )

    companion object {
        private const val TAG = "PlayQueueSnapshotStore"
        const val CURRENT_VERSION = 1
        const val DEFAULT_MAX_ITEMS = 500
        const val SNAPSHOT_FILE_NAME = "play_queue_snapshot.json"

        private val JSON = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        private val DEFAULT_WARNING_LOGGER: (String, Throwable?) -> Unit = { message, throwable ->
            runCatching {
                if (throwable != null) {
                    Log.w(TAG, message, throwable)
                } else {
                    Log.w(TAG, message)
                }
            }
        }

        @Volatile
        private var instance: PlayQueueSnapshotStore? = null

        @JvmStatic
        fun getInstance(context: Context): PlayQueueSnapshotStore {
            return instance ?: synchronized(this) {
                instance ?: PlayQueueSnapshotStore(
                    File(context.applicationContext.filesDir, SNAPSHOT_FILE_NAME)
                ).also { instance = it }
            }
        }

        private fun toItemSnapshot(
            item: PlayQueueItem,
            itemRecovery: Long
        ): PlayQueueItemSnapshot {
            return PlayQueueItemSnapshot(
                title = item.title,
                url = item.url,
                serviceId = item.serviceId,
                duration = item.duration,
                thumbnails = item.thumbnails.orEmpty().map { image ->
                    ImageSnapshot(
                        url = image.url,
                        height = image.height,
                        width = image.width,
                        estimatedResolutionLevel = image.estimatedResolutionLevel.name
                    )
                },
                uploader = item.uploader,
                uploaderUrl = item.uploaderUrl,
                streamType = item.streamType.name,
                isAutoQueued = item.isAutoQueued,
                recoveryPosition = itemRecovery,
                isLocal = item.isLocal
            )
        }

        private fun toPlayQueueItem(
            item: PlayQueueItemSnapshot,
            itemRecovery: Long
        ): PlayQueueItem {
            val thumbnails = item.thumbnails.map { img ->
                Image(
                    img.url,
                    img.height,
                    img.width,
                    parseResolutionLevel(img.estimatedResolutionLevel)
                )
            }
            val queueItem = PlayQueueItem.fromSnapshot(
                item.title,
                item.url,
                item.serviceId,
                item.duration,
                thumbnails,
                item.uploader,
                item.uploaderUrl,
                parseStreamType(item.streamType),
                item.isLocal
            )
            queueItem.isAutoQueued = item.isAutoQueued
            if (itemRecovery >= 0L) {
                queueItem.setRecoveryPosition(itemRecovery)
            }
            return queueItem
        }

        private fun <T> capItems(
            items: List<T>,
            queueIndex: Int,
            maxItems: Int
        ): CappedList<T> {
            val safeLimit = maxItems.coerceAtLeast(1)
            val clampedIndex = queueIndex.coerceIn(0, items.lastIndex)
            if (items.size <= safeLimit) {
                return CappedList(items, clampedIndex)
            }
            val start = if (clampedIndex < safeLimit) {
                0
            } else {
                (clampedIndex - safeLimit / 2).coerceIn(0, items.size - safeLimit)
            }
            val sliced = items.subList(start, start + safeLimit)
            return CappedList(sliced, clampedIndex - start)
        }

        private fun enforceCapOnSnapshot(
            snapshot: PlayQueueSnapshot,
            maxItems: Int
        ): PlayQueueSnapshot {
            if (snapshot.items.size <= maxItems) {
                val safeIndex = snapshot.queueIndex.coerceIn(0, snapshot.items.lastIndex)
                return if (safeIndex == snapshot.queueIndex) {
                    snapshot
                } else {
                    snapshot.copy(queueIndex = safeIndex)
                }
            }
            val capped = capItems(snapshot.items, snapshot.queueIndex, maxItems)
            return snapshot.copy(
                items = capped.items,
                queueIndex = capped.adjustedIndex,
                backup = null
            )
        }

        private fun parseStreamType(name: String): StreamType {
            return runCatching { StreamType.valueOf(name) }
                .getOrDefault(StreamType.VIDEO_STREAM)
        }

        private fun parseResolutionLevel(name: String): Image.ResolutionLevel {
            return runCatching { Image.ResolutionLevel.valueOf(name) }
                .getOrDefault(Image.ResolutionLevel.UNKNOWN)
        }

        private fun parsePlayerType(name: String): PlayerType {
            return runCatching { PlayerType.valueOf(name) }
                .getOrDefault(PlayerType.AUDIO)
        }
    }
}

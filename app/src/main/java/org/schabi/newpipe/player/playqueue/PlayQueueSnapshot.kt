/*
 * SPDX-FileCopyrightText: 2026 FlipPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.playqueue

import kotlinx.serialization.Serializable
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.PlayerType
import org.schabi.newpipe.util.image.ImageStrategy

@Serializable
data class PlayQueueSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val queueIndex: Int,
    val playbackPositionMs: Long,
    val playerType: String,
    val items: List<PlayQueueItemSnapshot>,
    val backup: List<PlayQueueItemSnapshot>? = null
) {
    fun toPlayerType(): PlayerType {
        return try {
            PlayerType.valueOf(playerType)
        } catch (_: IllegalArgumentException) {
            PlayerType.AUDIO
        }
    }

    fun toSinglePlayQueue(): SinglePlayQueue {
        require(items.isNotEmpty()) { "Cannot reconstruct PlayQueue from empty snapshot" }

        val safeIndex = queueIndex.coerceIn(0, items.lastIndex)
        val reconstructedItems = items.mapIndexed { idx, itemSnapshot ->
            val effectiveRecovery = if (idx == safeIndex && playbackPositionMs > 0L) {
                playbackPositionMs
            } else {
                itemSnapshot.recoveryPosition
            }
            itemSnapshot.toPlayQueueItem(effectiveRecovery)
        }

        val reconstructedBackup = backup?.let { backupSnapshots ->
            val pools = HashMap<Pair<Int, String>, ArrayDeque<PlayQueueItem>>()
            for (item in reconstructedItems) {
                val key = item.serviceId to item.url
                pools.getOrPut(key) { ArrayDeque() }.addLast(item)
            }
            backupSnapshots.map { backupSnapshot ->
                val key = backupSnapshot.serviceId to backupSnapshot.url
                pools[key]?.removeFirstOrNull()
                    ?: backupSnapshot.toPlayQueueItem(backupSnapshot.recoveryPosition)
            }
        }

        return SinglePlayQueue.fromItems(reconstructedItems, safeIndex, reconstructedBackup)
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1

        @JvmStatic
        fun from(
            playQueue: PlayQueue,
            playbackPositionMs: Long,
            playerType: PlayerType
        ): PlayQueueSnapshot? {
            val streamsSnapshot = ArrayList(playQueue.streams)
            if (streamsSnapshot.isEmpty()) {
                return null
            }
            val safeIndex = playQueue.index.coerceIn(0, streamsSnapshot.lastIndex)
            val clampedPos = playbackPositionMs.coerceAtLeast(0L)
            val backupSnapshot = playQueue.backup?.map { PlayQueueItemSnapshot.from(it) }

            return PlayQueueSnapshot(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                queueIndex = safeIndex,
                playbackPositionMs = clampedPos,
                playerType = playerType.name,
                items = streamsSnapshot.map { PlayQueueItemSnapshot.from(it) },
                backup = backupSnapshot
            )
        }
    }
}

@Serializable
data class PlayQueueItemSnapshot(
    val serviceId: Int,
    val url: String,
    val title: String,
    val duration: Long,
    val uploader: String,
    val uploaderUrl: String? = null,
    val streamType: String,
    val thumbnailUrl: String? = null,
    val isAutoQueued: Boolean = false,
    val recoveryPosition: Long = PlayQueueItem.RECOVERY_UNSET
) {
    fun toPlayQueueItem(overrideRecoveryPosition: Long = recoveryPosition): PlayQueueItem {
        val parsedStreamType = try {
            StreamType.valueOf(streamType)
        } catch (_: IllegalArgumentException) {
            StreamType.VIDEO_STREAM
        }
        val thumbnails = ImageStrategy.dbUrlToImageList(thumbnailUrl)
        return PlayQueueItem.fromSnapshot(
            title,
            url,
            serviceId,
            duration,
            thumbnails,
            uploader,
            uploaderUrl,
            parsedStreamType,
            isAutoQueued,
            overrideRecoveryPosition
        )
    }

    companion object {
        @JvmStatic
        fun from(item: PlayQueueItem): PlayQueueItemSnapshot {
            val primaryThumbnail = ImageStrategy.imageListToDbUrl(item.thumbnails)
                ?: item.thumbnails.firstOrNull()?.url
            return PlayQueueItemSnapshot(
                serviceId = item.serviceId,
                url = item.url,
                title = item.title,
                duration = item.duration,
                uploader = item.uploader,
                uploaderUrl = item.uploaderUrl,
                streamType = item.streamType.name,
                thumbnailUrl = primaryThumbnail,
                isAutoQueued = item.isAutoQueued,
                recoveryPosition = item.recoveryPosition
            )
        }
    }
}

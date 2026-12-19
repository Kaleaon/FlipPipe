/*
 * SPDX-FileCopyrightText: 2026 FlipPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.playqueue

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.Image.ResolutionLevel
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.PlayerType

class PlayQueueSnapshotStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun makeItem(
        serviceId: Int = 0,
        url: String = "https://example.com/watch?v=1",
        title: String = "Track 1",
        duration: Long = 180L,
        uploader: String = "Artist 1",
        uploaderUrl: String? = "https://example.com/channel/1",
        streamType: StreamType = StreamType.VIDEO_STREAM,
        thumbnailUrl: String? = "https://example.com/thumb1.jpg",
        isAutoQueued: Boolean = false,
        recoveryPosition: Long = PlayQueueItem.RECOVERY_UNSET
    ): PlayQueueItem {
        val thumbnails = if (thumbnailUrl != null) {
            listOf(Image(thumbnailUrl, 720, 1280, ResolutionLevel.MEDIUM))
        } else {
            emptyList()
        }
        return PlayQueueItem.fromSnapshot(
            title,
            url,
            serviceId,
            duration,
            thumbnails,
            uploader,
            uploaderUrl,
            streamType,
            isAutoQueued,
            recoveryPosition
        )
    }

    @Test
    fun roundTripSerializationPreservesAllFieldsAndBackupOrder() {
        val store = PlayQueueSnapshotStore(tempFolder.root)
        val itemA = makeItem(
            serviceId = 0,
            url = "https://example.com/watch?v=a",
            title = "Alpha",
            duration = 215L,
            uploader = "Uploader A",
            uploaderUrl = "https://example.com/u/a",
            streamType = StreamType.VIDEO_STREAM,
            thumbnailUrl = "https://example.com/a.jpg",
            isAutoQueued = false,
            recoveryPosition = 12_345L
        )
        val itemB = makeItem(
            serviceId = 1,
            url = "https://example.com/watch?v=b",
            title = "Beta",
            duration = 320L,
            uploader = "Uploader B",
            uploaderUrl = null,
            streamType = StreamType.AUDIO_STREAM,
            thumbnailUrl = "https://example.com/b.jpg",
            isAutoQueued = true,
            recoveryPosition = PlayQueueItem.RECOVERY_UNSET
        )
        val itemC = makeItem(
            serviceId = 0,
            url = "https://example.com/watch?v=c",
            title = "Gamma",
            duration = 95L,
            uploader = "Uploader C",
            uploaderUrl = "https://example.com/u/c",
            streamType = StreamType.LIVE_STREAM,
            thumbnailUrl = null,
            isAutoQueued = false,
            recoveryPosition = 5_000L
        )

        // Shuffled order: [itemB, itemC, itemA], unshuffled backup: [itemA, itemB, itemC]
        val queue = SinglePlayQueue.fromItems(
            listOf(itemB, itemC, itemA),
            1,
            listOf(itemA, itemB, itemC)
        )

        val snapshot = PlayQueueSnapshot.from(queue, 45_678L, PlayerType.AUDIO)
        assertNotNull(snapshot)

        store.save(snapshot!!)
        assertTrue(store.snapshotFile.exists())
        assertFalse(store.tempFile.exists())

        val loaded = store.load()
        assertNotNull(loaded)
        assertEquals(PlayQueueSnapshot.CURRENT_SCHEMA_VERSION, loaded!!.schemaVersion)
        assertEquals(1, loaded.queueIndex)
        assertEquals(45_678L, loaded.playbackPositionMs)
        assertEquals(PlayerType.AUDIO, loaded.toPlayerType())
        assertEquals(3, loaded.items.size)
        assertEquals(3, loaded.backup?.size)

        val first = loaded.items[0]
        assertEquals(1, first.serviceId)
        assertEquals("https://example.com/watch?v=b", first.url)
        assertEquals("Beta", first.title)
        assertEquals(320L, first.duration)
        assertEquals("Uploader B", first.uploader)
        assertNull(first.uploaderUrl)
        assertEquals(StreamType.AUDIO_STREAM.name, first.streamType)
        assertEquals("https://example.com/b.jpg", first.thumbnailUrl)
        assertTrue(first.isAutoQueued)
        assertEquals(PlayQueueItem.RECOVERY_UNSET, first.recoveryPosition)

        val third = loaded.items[2]
        assertEquals(12_345L, third.recoveryPosition)
        assertEquals("https://example.com/u/a", third.uploaderUrl)
    }

    @Test
    fun singlePlayQueueReconstructionPreservesOrderRecoveryAndUnshuffle() {
        val store = PlayQueueSnapshotStore(tempFolder.root)
        val itemA = makeItem(url = "https://example.com/a", title = "A")
        val itemB = makeItem(url = "https://example.com/b", title = "B")
        val itemC = makeItem(url = "https://example.com/c", title = "C")

        val original = SinglePlayQueue.fromItems(
            listOf(itemC, itemA, itemB),
            1,
            listOf(itemA, itemB, itemC)
        )
        val snapshot = PlayQueueSnapshot.from(original, 91_000L, PlayerType.MAIN)!!
        store.save(snapshot)

        val restored = store.load()!!.toSinglePlayQueue()
        assertTrue(restored.isComplete)
        assertTrue(restored.isShuffled)
        assertEquals(3, restored.size())
        assertEquals(1, restored.index)
        assertEquals("https://example.com/a", restored.item?.url)
        assertEquals(91_000L, restored.item?.recoveryPosition)
        assertEquals(
            listOf("https://example.com/c", "https://example.com/a", "https://example.com/b"),
            restored.streams.map { it.url }
        )

        // Unshuffling restores original backup order and tracks current item (itemA -> index 0)
        restored.unshuffle()
        assertFalse(restored.isShuffled)
        assertEquals(
            listOf("https://example.com/a", "https://example.com/b", "https://example.com/c"),
            restored.streams.map { it.url }
        )
        assertEquals(0, restored.index)
        assertEquals("https://example.com/a", restored.item?.url)
    }

    @Test
    fun schemaVersionMismatchDeletesFileAndReturnsNull() {
        val store = PlayQueueSnapshotStore(tempFolder.root)
        val futureJson = """
            {
              "schemaVersion": 999,
              "queueIndex": 0,
              "playbackPositionMs": 1000,
              "playerType": "AUDIO",
              "items": [
                {
                  "serviceId": 0,
                  "url": "https://example.com/1",
                  "title": "Future Track",
                  "duration": 60,
                  "uploader": "Uploader",
                  "streamType": "VIDEO_STREAM"
                }
              ]
            }
        """.trimIndent()
        store.snapshotFile.writeText(futureJson, Charsets.UTF_8)
        assertTrue(store.snapshotFile.exists())

        val loaded = store.load()
        assertNull(loaded)
        assertFalse(store.snapshotFile.exists())
    }

    @Test
    fun malformedJsonDeletesFileAndReturnsNullWithoutCrashing() {
        val store = PlayQueueSnapshotStore(tempFolder.root)
        store.snapshotFile.writeText("{not valid json!!!", Charsets.UTF_8)
        assertTrue(store.snapshotFile.exists())

        val loaded = store.load()
        assertNull(loaded)
        assertFalse(store.snapshotFile.exists())
    }

    @Test
    fun atomicSaveReplacesExistingFileAndLeavesNoTempFile() {
        val store = PlayQueueSnapshotStore(tempFolder.root)
        val firstQueue = SinglePlayQueue(makeItem(url = "https://example.com/1", title = "First"))
        val secondQueue = SinglePlayQueue(makeItem(url = "https://example.com/2", title = "Second"))

        store.save(PlayQueueSnapshot.from(firstQueue, 1_000L, PlayerType.AUDIO)!!)
        assertEquals("First", store.load()!!.items.single().title)
        assertFalse(store.tempFile.exists())

        store.save(PlayQueueSnapshot.from(secondQueue, 2_000L, PlayerType.MAIN)!!)
        val loaded = store.load()
        assertNotNull(loaded)
        assertEquals("Second", loaded!!.items.single().title)
        assertEquals(2_000L, loaded.playbackPositionMs)
        assertEquals(PlayerType.MAIN, loaded.toPlayerType())
        assertFalse(store.tempFile.exists())
        assertEquals(
            listOf(PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME),
            tempFolder.root.listFiles()?.map(File::getName)
        )
    }

    @Test
    fun deleteRemovesSnapshotAndTempFiles() {
        val store = PlayQueueSnapshotStore(tempFolder.root)
        val queue = SinglePlayQueue(makeItem())
        store.save(PlayQueueSnapshot.from(queue, 5_000L, PlayerType.AUDIO)!!)
        store.tempFile.writeText("stale temp", Charsets.UTF_8)

        store.delete()
        assertFalse(store.snapshotFile.exists())
        assertFalse(store.tempFile.exists())
        assertNull(store.load())
    }
}

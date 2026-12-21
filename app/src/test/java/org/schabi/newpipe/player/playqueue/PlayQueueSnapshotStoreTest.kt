/*
 * SPDX-FileCopyrightText: 2026 FlipPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.playqueue

import io.reactivex.rxjava3.schedulers.TestScheduler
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
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.PlayerType

class PlayQueueSnapshotStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun makeItem(
        index: Int,
        streamType: StreamType = StreamType.AUDIO_STREAM,
        isAutoQueued: Boolean = false,
        recoveryPosition: Long = PlayQueueItem.RECOVERY_UNSET
    ): PlayQueueItem {
        val thumbnails = listOf(
            Image(
                "https://example.com/thumb_$index.jpg",
                360,
                480,
                Image.ResolutionLevel.MEDIUM
            )
        )
        val item = PlayQueueItem.fromSnapshot(
            "Track $index",
            "https://example.com/watch?v=$index",
            index % 3,
            180L + index,
            thumbnails,
            "Artist $index",
            "https://example.com/channel/$index",
            streamType
        )
        item.isAutoQueued = isAutoQueued
        if (recoveryPosition != PlayQueueItem.RECOVERY_UNSET) {
            item.setRecoveryPosition(recoveryPosition)
        }
        return item
    }

    @Test
    fun roundTripPreservesAllFieldsAndMetadata() {
        val snapshotFile = File(tempFolder.root, PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME)
        val store = PlayQueueSnapshotStore(snapshotFile)

        val items = listOf(
            makeItem(0, StreamType.VIDEO_STREAM, isAutoQueued = false),
            makeItem(1, StreamType.AUDIO_STREAM, isAutoQueued = false, recoveryPosition = 42_500L),
            makeItem(2, StreamType.AUDIO_LIVE_STREAM, isAutoQueued = true)
        )
        val queue = SinglePlayQueue.fromItems(items, 1)

        val snapshot = store.createSnapshot(
            playQueue = queue,
            recoveryPosition = 42_500L,
            playerType = PlayerType.AUDIO,
            shuffled = true
        )
        assertNotNull(snapshot)
        assertTrue(store.saveSync(snapshot!!))
        assertTrue(snapshotFile.exists())

        val restored = store.loadSync()
        assertNotNull(restored)
        assertEquals(PlayerType.AUDIO, restored!!.playerType)
        assertTrue(restored.shuffled)
        assertEquals(42_500L, restored.recoveryPosition)

        val restoredQueue = restored.playQueue
        assertTrue(restoredQueue.isComplete)
        assertEquals(3, restoredQueue.size())
        assertEquals(1, restoredQueue.index)

        val restoredActive = restoredQueue.item
        assertNotNull(restoredActive)
        assertEquals("Track 1", restoredActive!!.title)
        assertEquals("https://example.com/watch?v=1", restoredActive.url)
        assertEquals(1, restoredActive.serviceId)
        assertEquals(181L, restoredActive.duration)
        assertEquals("Artist 1", restoredActive.uploader)
        assertEquals("https://example.com/channel/1", restoredActive.uploaderUrl)
        assertEquals(StreamType.AUDIO_STREAM, restoredActive.streamType)
        assertFalse(restoredActive.isAutoQueued)
        assertEquals(42_500L, restoredActive.recoveryPosition)
        assertEquals(1, restoredActive.thumbnails.size)
        assertEquals("https://example.com/thumb_1.jpg", restoredActive.thumbnails[0].url)
        assertEquals(360, restoredActive.thumbnails[0].height)
        assertEquals(480, restoredActive.thumbnails[0].width)
        assertEquals(
            Image.ResolutionLevel.MEDIUM,
            restoredActive.thumbnails[0].estimatedResolutionLevel
        )

        val restoredTail = restoredQueue.getItem(2)
        assertNotNull(restoredTail)
        assertTrue(restoredTail!!.isAutoQueued)
        assertEquals(StreamType.AUDIO_LIVE_STREAM, restoredTail.streamType)
    }

    @Test
    fun roundTripPreservesShuffledBackupAndUnshuffleOrder() {
        val snapshotFile = File(tempFolder.root, PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME)
        val scheduler = TestScheduler()
        val store = PlayQueueSnapshotStore(snapshotFile, ioScheduler = scheduler)

        val itemA = makeItem(0)
        val itemB = makeItem(1)
        val itemC = makeItem(2)

        val original = SinglePlayQueue.fromItems(
            listOf(itemC, itemA, itemB),
            1,
            listOf(itemA, itemB, itemC)
        )
        val snapshot = store.createSnapshot(original, 91_000L, PlayerType.MAIN, true)!!
        assertEquals(3, snapshot.backup?.size)
        assertTrue(store.saveSync(snapshot))

        val testObserver = store.loadAsync().test()
        scheduler.triggerActions()
        testObserver.assertComplete()
        val restored = testObserver.values().single()
        val restoredQueue = restored.playQueue

        assertTrue(restoredQueue.isComplete)
        assertTrue(restoredQueue.isShuffled)
        assertEquals(3, restoredQueue.size())
        assertEquals(1, restoredQueue.index)
        assertEquals("https://example.com/watch?v=0", restoredQueue.item?.url)
        assertEquals(91_000L, restoredQueue.item?.recoveryPosition)
        assertEquals(
            listOf(
                "https://example.com/watch?v=2",
                "https://example.com/watch?v=0",
                "https://example.com/watch?v=1"
            ),
            restoredQueue.streams.map { it.url }
        )

        restoredQueue.unshuffle()
        assertFalse(restoredQueue.isShuffled)
        assertEquals(
            listOf(
                "https://example.com/watch?v=0",
                "https://example.com/watch?v=1",
                "https://example.com/watch?v=2"
            ),
            restoredQueue.streams.map { it.url }
        )
        assertEquals(0, restoredQueue.index)
        assertEquals("https://example.com/watch?v=0", restoredQueue.item?.url)
    }

    @Test
    fun atomicReplacementOverwritesCleanlyWithoutTempFileLeftover() {
        val snapshotFile = File(tempFolder.root, PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME)
        val tempFile = File(tempFolder.root, "${PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME}.tmp")
        val store = PlayQueueSnapshotStore(snapshotFile)

        val firstQueue = SinglePlayQueue.fromItems(listOf(makeItem(0), makeItem(1)), 0)
        val firstSnapshot = store.createSnapshot(firstQueue, 1_000L, PlayerType.MAIN, false)!!
        assertTrue(store.saveSync(firstSnapshot))
        assertTrue(snapshotFile.exists())
        assertFalse(tempFile.exists())

        val secondQueue = SinglePlayQueue.fromItems(
            listOf(makeItem(10), makeItem(11), makeItem(12)),
            2
        )
        val secondSnapshot = store.createSnapshot(secondQueue, 99_000L, PlayerType.AUDIO, true)!!
        assertTrue(store.saveSync(secondSnapshot))
        assertTrue(snapshotFile.exists())
        assertFalse(tempFile.exists())

        val restored = store.loadSync()
        assertNotNull(restored)
        assertEquals(3, restored!!.playQueue.size())
        assertEquals(2, restored.playQueue.index)
        assertEquals("Track 12", restored.playQueue.item!!.title)
        assertEquals(99_000L, restored.recoveryPosition)
        assertEquals(PlayerType.AUDIO, restored.playerType)
    }

    @Test
    fun queueCapEnforcedWhenIndexWithinHead() {
        val snapshotFile = File(tempFolder.root, PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME)
        val store = PlayQueueSnapshotStore(snapshotFile, maxItems = 10)

        val items = (0 until 25).map { makeItem(it) }
        val queue = SinglePlayQueue.fromItems(items, 4)

        val snapshot = store.createSnapshot(queue, 12_345L, PlayerType.AUDIO, false)!!
        assertEquals(10, snapshot.items.size)
        assertEquals(4, snapshot.queueIndex)
        assertTrue(store.saveSync(snapshot))

        val restored = store.loadSync()!!
        assertEquals(10, restored.playQueue.size())
        assertEquals(4, restored.playQueue.index)
        assertEquals("Track 4", restored.playQueue.item!!.title)
        assertEquals(12_345L, restored.playQueue.item!!.recoveryPosition)
    }

    @Test
    fun queueCapPreservesActiveTrackWhenIndexExceedsCap() {
        val snapshotFile = File(tempFolder.root, PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME)
        val store = PlayQueueSnapshotStore(snapshotFile, maxItems = 10)

        val items = (0 until 25).map { makeItem(it) }
        val queue = SinglePlayQueue.fromItems(items, 20)

        val snapshot = store.createSnapshot(queue, 55_000L, PlayerType.AUDIO, false)!!
        assertEquals(10, snapshot.items.size)
        assertTrue(snapshot.queueIndex in 0 until 10)
        assertEquals("Track 20", snapshot.items[snapshot.queueIndex].title)
        assertTrue(store.saveSync(snapshot))

        val restored = store.loadSync()!!
        assertEquals(10, restored.playQueue.size())
        assertEquals("Track 20", restored.playQueue.item!!.title)
        assertEquals(55_000L, restored.playQueue.item!!.recoveryPosition)
    }

    @Test
    fun corruptTruncatedAndEmptyFilesRecoverGracefully() {
        val snapshotFile = File(tempFolder.root, PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME)
        val warnings = mutableListOf<String>()
        val store = PlayQueueSnapshotStore(
            snapshotFile = snapshotFile,
            warningLogger = { msg, _ -> warnings.add(msg) }
        )

        // Corrupt JSON
        snapshotFile.writeText("{not valid json!!!", Charsets.UTF_8)
        assertNull(store.loadSync())
        assertFalse(snapshotFile.exists())
        assertEquals(1, warnings.size)

        // Truncated JSON
        snapshotFile.writeText("""{"version":1,"items":[{"title":"Track 1","url":""", Charsets.UTF_8)
        assertNull(store.loadSync())
        assertFalse(snapshotFile.exists())
        assertEquals(2, warnings.size)

        // Empty file
        snapshotFile.writeText("   ", Charsets.UTF_8)
        assertNull(store.loadSync())
        assertFalse(snapshotFile.exists())
        assertEquals(3, warnings.size)

        // Valid JSON with empty items list
        snapshotFile.writeText("""{"version":1,"items":[],"queueIndex":0}""", Charsets.UTF_8)
        assertNull(store.loadSync())
        assertFalse(snapshotFile.exists())
        assertEquals(4, warnings.size)
    }

    @Test
    fun clearRemovesSnapshotFileAndSupersedesPendingAsyncSave() {
        val snapshotFile = File(tempFolder.root, PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME)
        val scheduler = TestScheduler()
        val store = PlayQueueSnapshotStore(snapshotFile, ioScheduler = scheduler)

        val queue = SinglePlayQueue.fromItems(listOf(makeItem(0)), 0)
        val snapshot = store.createSnapshot(queue, 5_000L, PlayerType.AUDIO, false)!!

        // Enqueue an async save, then immediately clear before the save executes.
        store.saveAsync(snapshot)
        store.clearAsync()

        scheduler.triggerActions()

        assertFalse(snapshotFile.exists())
        assertNull(store.loadSync())
    }

    @Test
    fun unknownEnumValuesAndExtraJsonKeysFallbackSafely() {
        val snapshotFile = File(tempFolder.root, PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME)
        val store = PlayQueueSnapshotStore(snapshotFile)

        snapshotFile.writeText(
            """
            {
              "version": 99,
              "futureField": "ignored",
              "queueIndex": 0,
              "recoveryPosition": 7000,
              "playerType": "FUTURE_PLAYER",
              "shuffled": false,
              "items": [
                {
                  "title": "Future Track",
                  "url": "https://example.com/future",
                  "serviceId": 0,
                  "duration": 120,
                  "uploader": "Future Artist",
                  "streamType": "FUTURE_STREAM",
                  "thumbnails": [
                    {
                      "url": "https://example.com/img.png",
                      "height": -1,
                      "width": -1,
                      "estimatedResolutionLevel": "FUTURE_RES"
                    }
                  ]
                }
              ]
            }
            """.trimIndent(),
            Charsets.UTF_8
        )

        val restored = store.loadSync()
        assertNotNull(restored)
        assertEquals(PlayerType.AUDIO, restored!!.playerType)
        assertEquals(StreamType.VIDEO_STREAM, restored.playQueue.item!!.streamType)
        assertEquals(
            Image.ResolutionLevel.UNKNOWN,
            restored.playQueue.item!!.thumbnails[0].estimatedResolutionLevel
        )
        assertEquals(7_000L, restored.playQueue.item!!.recoveryPosition)
        assertFalse(restored.playQueue.item!!.isLocal)
    }

    @Test
    fun localAudioItemsRoundTripPreservingLocalFlag() {
        val snapshotFile = File(tempFolder.root, PlayQueueSnapshotStore.SNAPSHOT_FILE_NAME)
        val store = PlayQueueSnapshotStore(snapshotFile)

        val localItem = PlayQueueItem.createLocal(
            "Offline Song",
            "file:///storage/emulated/0/Music/offline_song.m4a",
            215L,
            "Local Artist"
        )
        val remoteItem = makeItem(1)
        val queue = SinglePlayQueue.fromItems(listOf(localItem, remoteItem), 0)
        val snapshot = store.createSnapshot(queue, 30_000L, PlayerType.AUDIO, false)!!

        assertTrue(store.saveSync(snapshot))

        val restored = store.loadSync()
        assertNotNull(restored)
        assertEquals(2, restored!!.playQueue.size())

        val restoredLocal = restored.playQueue.getItem(0)!!
        assertTrue(restoredLocal.isLocal)
        assertEquals("Offline Song", restoredLocal.title)
        assertEquals("file:///storage/emulated/0/Music/offline_song.m4a", restoredLocal.url)
        assertEquals(215L, restoredLocal.duration)
        assertEquals("Local Artist", restoredLocal.uploader)
        assertEquals(30_000L, restoredLocal.recoveryPosition)

        val restoredRemote = restored.playQueue.getItem(1)!!
        assertFalse(restoredRemote.isLocal)
    }
}

package org.schabi.newpipe.player.playqueue;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.mediaitem.LocalMediaItemTag;
import org.schabi.newpipe.util.Constants;

import java.util.List;
import java.util.Optional;

public class LocalAudioPlayQueueTest {

    @Test
    public void deriveLocalTitleStripsExtension() {
        assertEquals("Track 01", PlayQueueItem.deriveLocalTitle("Track 01.opus"));
        assertEquals("song.live", PlayQueueItem.deriveLocalTitle("song.live.m4a"));
        assertEquals("noextension", PlayQueueItem.deriveLocalTitle("noextension"));
        assertEquals(".hidden", PlayQueueItem.deriveLocalTitle(".hidden"));
        assertEquals("", PlayQueueItem.deriveLocalTitle(""));
        assertEquals("", PlayQueueItem.deriveLocalTitle(null));
    }

    @Test
    public void fromLocalAudioPopulatesLocalFields() {
        final String uri = "file:///storage/emulated/0/Music/Demo%20Song.m4a";
        final PlayQueueItem item = PlayQueueItem.fromLocalAudio(uri, "Demo Song.m4a");

        assertTrue(item.isLocal());
        assertEquals("Demo Song", item.getTitle());
        assertEquals(uri, item.getUrl());
        assertEquals(Constants.NO_SERVICE_ID, item.getServiceId());
        assertEquals(StreamType.AUDIO_STREAM, item.getStreamType());
        assertEquals(0, item.getDuration());
        assertTrue(item.getThumbnails().isEmpty());
        assertEquals("", item.getUploader());
    }

    @Test
    public void fromLocalAudioCopyPreservesLocalFlag() {
        final String uri = "content://com.android.externalstorage.documents"
                + "/document/primary:Music/a.ogg";
        final PlayQueueItem original = PlayQueueItem.fromLocalAudio(uri, "a.ogg", "Artist", 180);
        final PlayQueueItem copy = original.copy();

        assertNotSame(original, copy);
        assertTrue(copy.isLocal());
        assertTrue(original.isSameItem(copy));
        assertEquals("a", copy.getTitle());
        assertEquals(uri, copy.getUrl());
        assertEquals(Constants.NO_SERVICE_ID, copy.getServiceId());
        assertEquals(StreamType.AUDIO_STREAM, copy.getStreamType());
        assertEquals("Artist", copy.getUploader());
        assertEquals(180, copy.getDuration());
    }

    @Test
    public void remotePlayQueueItemIsNotLocal() {
        final PlayQueueItem remote = PlayQueueTest.makeItemWithUrl("https://example.com/watch?v=1");
        assertFalse(remote.isLocal());
        assertFalse(remote.copy().isLocal());
    }

    @Test
    public void singlePlayQueueFromPlayQueueItemsSupportsMultiTrackAndMixedQueues() {
        final PlayQueueItem local1 = PlayQueueItem.fromLocalAudio("file:///a.opus", "a.opus");
        final PlayQueueItem local2 = PlayQueueItem.fromLocalAudio("file:///b.mp3", "b.mp3");
        final PlayQueueItem online = PlayQueueTest.makeItemWithUrl("https://example.com/1");

        final SinglePlayQueue queue = SinglePlayQueue.fromPlayQueueItems(
                List.of(local1, local2), 0);
        assertTrue(queue.isComplete());
        assertEquals(2, queue.size());
        assertEquals(0, queue.getIndex());
        assertSame(local1, queue.getItem());

        // Mix online and local tracks in the same PlayQueue
        queue.append(List.of(online));
        assertEquals(3, queue.size());
        assertSame(online, queue.getItem(2));
        assertTrue(queue.getItem(0).isLocal());
        assertTrue(queue.getItem(1).isLocal());
        assertFalse(queue.getItem(2).isLocal());

        final SinglePlayQueue snapshot = queue.snapshotCopy();
        assertNotSame(queue, snapshot);
        assertEquals(3, snapshot.size());
        assertTrue(snapshot.getItem(0).isLocal());
        assertTrue(snapshot.getItem(1).isLocal());
        assertFalse(snapshot.getItem(2).isLocal());
    }

    @Test
    public void localMediaItemTagHasExpectedMetadataAndNoStreamInfo() {
        final String uri = "file:///storage/emulated/0/Music/track.ogg";
        final LocalMediaItemTag tag = LocalMediaItemTag.of("Track", "Band", 215, uri);

        assertEquals(Constants.NO_SERVICE_ID, tag.getServiceId());
        assertEquals("Track", tag.getTitle());
        assertEquals("Band", tag.getUploaderName());
        assertEquals(215, tag.getDurationSeconds());
        assertEquals(uri, tag.getStreamUrl());
        assertNull(tag.getThumbnailUrl());
        assertEquals("", tag.getUploaderUrl());
        assertEquals(StreamType.AUDIO_STREAM, tag.getStreamType());
        assertTrue(tag.getErrors().isEmpty());
        assertEquals(Optional.empty(), tag.getMaybeStreamInfo());
        assertEquals(Optional.empty(), tag.getMaybeExtras(String.class));

        final LocalMediaItemTag withExtra = tag.withExtras("extra-value");
        assertEquals(Optional.of("extra-value"), withExtra.getMaybeExtras(String.class));
        assertEquals(Optional.empty(), withExtra.getMaybeExtras(Integer.class));
    }
}

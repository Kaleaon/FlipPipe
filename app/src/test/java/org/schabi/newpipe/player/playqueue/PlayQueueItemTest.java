package org.schabi.newpipe.player.playqueue;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.util.Constants;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class PlayQueueItemTest {

    public static final String URL = "MY_URL";

    @Test
    public void equalsMustNotBeOverloaded() {
        final PlayQueueItem a = PlayQueueTest.makeItemWithUrl(URL);
        final PlayQueueItem b = PlayQueueTest.makeItemWithUrl(URL);
        assertEquals(a, a);
        assertNotEquals(a, b); // they should compare different even if they have the same data
    }

    @Test
    public void localItemResolvesWithoutNetworkAndPreservesMetadata() {
        final String fileUri = "file:///storage/emulated/0/Music/track.opus";
        final PlayQueueItem local = PlayQueueItem.createLocal(
                "Offline Song", fileUri, 215, "Test Artist");

        assertTrue(local.isLocal());
        assertEquals(Constants.NO_SERVICE_ID, local.getServiceId());
        assertEquals("Offline Song", local.getTitle());
        assertEquals(fileUri, local.getUrl());
        assertEquals(215, local.getDuration());
        assertEquals("Test Artist", local.getUploader());
        assertEquals(StreamType.AUDIO_STREAM, local.getStreamType());

        final StreamInfo resolved = local.getStream().blockingGet();
        assertEquals(Constants.NO_SERVICE_ID, resolved.getServiceId());
        assertEquals("Offline Song", resolved.getName());
        assertEquals(fileUri, resolved.getUrl());
        assertEquals(215, resolved.getDuration());
        assertEquals("Test Artist", resolved.getUploaderName());
        assertEquals(StreamType.AUDIO_STREAM, resolved.getStreamType());
        assertTrue(resolved.getThumbnails().isEmpty());
        assertTrue(resolved.getRelatedItems().isEmpty());
    }

    @Test
    public void localItemCopyAndIsSameItem() {
        final String safUri = "content://com.android.externalstorage.documents"
                + "/document/primary%3AMusic%2Fsong.m4a";
        final PlayQueueItem original = PlayQueueItem.createLocal(
                "SAF Song", safUri, 180, null);
        final PlayQueueItem copy = original.copy();
        final PlayQueueItem snapshot = original.snapshotCopy();

        assertTrue(copy.isLocal());
        assertNotEquals(original, copy);
        assertTrue(original.isSameItem(copy));
        assertEquals("", copy.getUploader());

        assertTrue(snapshot.isLocal());
        assertNotEquals(original, snapshot);
        assertTrue(original.isSameItem(snapshot));

        final PlayQueueItem remote = PlayQueueTest.makeItemWithUrl(safUri);
        assertFalse(remote.isLocal());
        assertFalse(original.isSameItem(remote));
    }
}

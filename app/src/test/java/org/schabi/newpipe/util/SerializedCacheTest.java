package org.schabi.newpipe.util;

import android.util.Log;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.playqueue.ChannelTabPlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlaylistPlayQueue;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SerializedCacheTest {

    private static final int BENCHMARK_TRACK_COUNT = 1000;
    private static final int BENCHMARK_WARMUP_RUNS = 5;
    private static final int BENCHMARK_MEASURED_RUNS = 15;

    private MockedStatic<Log> mockedLog;

    @Before
    public void setUp() {
        mockedLog = Mockito.mockStatic(Log.class);
        SerializedCache.getInstance().clear();
    }

    @After
    public void tearDown() {
        SerializedCache.getInstance().clear();
        if (mockedLog != null) {
            mockedLog.close();
        }
    }

    private static List<StreamInfoItem> makeStreamItems(final int count) {
        final List<StreamInfoItem> items = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            final StreamInfoItem item = new StreamInfoItem(
                    0, "https://example.com/watch?v=" + i, "Track Title " + i,
                    StreamType.VIDEO_STREAM);
            item.setUploaderName("Channel " + (i % 50));
            item.setUploaderUrl("https://example.com/channel/" + (i % 50));
            item.setDuration(180L + i);
            item.setThumbnails(List.of(
                    new Image("https://example.com/thumb/" + i + "_hq.jpg",
                            360, 480, Image.ResolutionLevel.HIGH),
                    new Image("https://example.com/thumb/" + i + "_mq.jpg",
                            180, 320, Image.ResolutionLevel.MEDIUM)));
            items.add(item);
        }
        return items;
    }

    @Test
    public void putAndTakePlayQueueIsolatesMutationsAndDisposal() {
        final PlaylistPlayQueue original = new PlaylistPlayQueue(
                0, "https://example.com/playlist/1",
                new Page("https://example.com/playlist/1?page=2"),
                makeStreamItems(6), 0);
        original.setIndex(2);
        original.setIndex(4);
        original.setRecovery(4, 33_000L);
        Objects.requireNonNull(original.getItem(4)).setAutoQueued(true);
        original.shuffle();
        original.setIndex(2);
        final String currentUrl = Objects.requireNonNull(original.getItem()).getUrl();

        final String key = SerializedCache.getInstance().put(original, PlayQueue.class);
        assertNotNull(key);

        // Mutate and dispose the live queue before consumer takes from cache
        original.setIndex(0);
        original.remove(0);
        original.dispose();

        final PlayQueue taken = SerializedCache.getInstance().take(key, PlayQueue.class);
        assertNotNull(taken);
        assertNotSame(original, taken);
        assertTrue(taken instanceof PlaylistPlayQueue);
        assertFalse(taken.isDisposed());
        assertEquals(6, taken.size());
        assertTrue(taken.isShuffled());
        assertEquals(currentUrl, Objects.requireNonNull(taken.getItem()).getUrl());

        // Subsequent take returns null
        assertNull(SerializedCache.getInstance().take(key, PlayQueue.class));

        // Identity across backup and history works on the cached snapshot
        taken.unshuffle();
        assertFalse(taken.isShuffled());
        assertEquals(currentUrl, Objects.requireNonNull(taken.getItem()).getUrl());
        assertEquals(33_000L, Objects.requireNonNull(taken.getItem(4)).getRecoveryPosition());
        assertTrue(Objects.requireNonNull(taken.getItem(4)).isAutoQueued());
        assertTrue(taken.previous());
    }

    @Test
    public void putAndGetPreservesAllPlayQueueSubclasses() {
        final SinglePlayQueue single = new SinglePlayQueue(makeStreamItems(2), 1);
        final PlaylistPlayQueue playlist = new PlaylistPlayQueue(
                1, "https://example.com/pl", null, makeStreamItems(2), 0);
        final ListLinkHandler handler = new ListLinkHandler(
                "https://example.com/ch", "https://example.com/ch",
                "ch", Collections.emptyList(), "");
        final ChannelTabPlayQueue channelTab = new ChannelTabPlayQueue(
                2, handler, null, makeStreamItems(2), 1);

        final String singleKey = SerializedCache.getInstance().put(single, PlayQueue.class);
        final String playlistKey = SerializedCache.getInstance().put(playlist, PlayQueue.class);
        final String channelKey = SerializedCache.getInstance().put(channelTab, PlayQueue.class);

        assertNotNull(singleKey);
        assertNotNull(playlistKey);
        assertNotNull(channelKey);

        final PlayQueue singleCopy =
                SerializedCache.getInstance().get(singleKey, PlayQueue.class);
        final PlayQueue playlistCopy =
                SerializedCache.getInstance().get(playlistKey, PlayQueue.class);
        final PlayQueue channelCopy =
                SerializedCache.getInstance().get(channelKey, PlayQueue.class);

        assertTrue(singleCopy instanceof SinglePlayQueue);
        assertTrue(playlistCopy instanceof PlaylistPlayQueue);
        assertTrue(channelCopy instanceof ChannelTabPlayQueue);
        assertTrue(single.equalStreamsAndIndex(singleCopy));
        assertTrue(playlist.equalStreamsAndIndex(playlistCopy));
        assertTrue(channelTab.equalStreamsAndIndex(channelCopy));
    }

    @Test
    public void putFallsBackToJavaSerializationForOtherTypes() {
        final ArrayList<String> original = new ArrayList<>(List.of("alpha", "beta"));
        final String key = SerializedCache.getInstance().put(original, ArrayList.class);
        assertNotNull(key);

        original.add("gamma");

        final ArrayList<?> taken = SerializedCache.getInstance().take(key, ArrayList.class);
        assertNotNull(taken);
        assertNotSame(original, taken);
        assertEquals(List.of("alpha", "beta"), taken);
    }

    @Test
    public void putReturnsFalseWhenFallbackSerializationFails() {
        final BrokenSerializable broken = new BrokenSerializable();
        assertFalse(SerializedCache.getInstance().put("broken-key", broken,
                BrokenSerializable.class));
        assertNull(SerializedCache.getInstance().get("broken-key", BrokenSerializable.class));
    }

    @Test
    public void playQueueSnapshotCopyIsFasterThanReflectiveSerialization() throws Exception {
        final SinglePlayQueue queue = new SinglePlayQueue(
                makeStreamItems(BENCHMARK_TRACK_COUNT), 0);
        queue.shuffle();

        // Warmup both paths
        for (int i = 0; i < BENCHMARK_WARMUP_RUNS; i++) {
            final String key = SerializedCache.getInstance().put(queue, PlayQueue.class);
            assertNotNull(key);
            assertNotNull(SerializedCache.getInstance().take(key, PlayQueue.class));
            assertNotNull(reflectiveRoundTrip(queue));
        }

        final long[] snapshotNanos = new long[BENCHMARK_MEASURED_RUNS];
        final long[] reflectiveNanos = new long[BENCHMARK_MEASURED_RUNS];
        int serializedBytes = 0;

        for (int i = 0; i < BENCHMARK_MEASURED_RUNS; i++) {
            final long startSnap = System.nanoTime();
            final String key = SerializedCache.getInstance().put(queue, PlayQueue.class);
            final PlayQueue taken = SerializedCache.getInstance().take(
                    Objects.requireNonNull(key), PlayQueue.class);
            snapshotNanos[i] = System.nanoTime() - startSnap;
            assertNotNull(taken);

            final long startSer = System.nanoTime();
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (ObjectOutputStream oos = new ObjectOutputStream(out)) {
                oos.writeObject(queue);
                oos.flush();
            }
            final byte[] bytes = out.toByteArray();
            serializedBytes = bytes.length;
            final PlayQueue deserialized = (PlayQueue) new ObjectInputStream(
                    new ByteArrayInputStream(bytes)).readObject();
            reflectiveNanos[i] = System.nanoTime() - startSer;
            assertNotNull(deserialized);
        }

        Arrays.sort(snapshotNanos);
        Arrays.sort(reflectiveNanos);
        final long snapshotMedianNs = snapshotNanos[BENCHMARK_MEASURED_RUNS / 2];
        final long reflectiveMedianNs = reflectiveNanos[BENCHMARK_MEASURED_RUNS / 2];

        System.out.printf(
                "SerializedCache 1000-track benchmark: snapshotCopy median=%.3f ms, "
                        + "reflective serialization median=%.3f ms (%.1f KiB), speedup=%.1fx%n",
                snapshotMedianNs / 1_000_000.0,
                reflectiveMedianNs / 1_000_000.0,
                serializedBytes / 1024.0,
                (double) reflectiveMedianNs / Math.max(1L, snapshotMedianNs));

        assertTrue("Expected snapshotCopy (" + snapshotMedianNs
                        + " ns) to be faster than reflective serialization ("
                        + reflectiveMedianNs + " ns)",
                snapshotMedianNs < reflectiveMedianNs);
    }

    private static PlayQueue reflectiveRoundTrip(final PlayQueue queue) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ObjectOutputStream oos = new ObjectOutputStream(out)) {
            oos.writeObject(queue);
            oos.flush();
        }
        return (PlayQueue) new ObjectInputStream(
                new ByteArrayInputStream(out.toByteArray())).readObject();
    }

    private static final class BrokenSerializable implements Serializable {
        @SuppressWarnings("unused")
        private final Object nonSerializableField = new Object();
    }
}

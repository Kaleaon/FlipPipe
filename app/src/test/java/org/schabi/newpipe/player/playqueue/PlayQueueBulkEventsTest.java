package org.schabi.newpipe.player.playqueue;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import io.reactivex.rxjava3.android.plugins.RxAndroidPlugins;
import io.reactivex.rxjava3.schedulers.Schedulers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.schabi.newpipe.player.playqueue.PlayQueueTest.makeItemWithArtist;
import static org.schabi.newpipe.player.playqueue.PlayQueueTest.makeItemWithDuration;
import static org.schabi.newpipe.player.playqueue.PlayQueueTest.makeItemWithUrl;
import static org.schabi.newpipe.player.playqueue.PlayQueueTest.makePlayQueue;

@SuppressWarnings("checkstyle:HideUtilityClassConstructor")
public class PlayQueueBulkEventsTest {

    public static class BulkBenchmarkTests {
        private static PlayQueue initQueueWithCounter(
                final int index,
                final List<PlayQueueItem> streams,
                final AtomicInteger eventCount) {
            RxAndroidPlugins.setInitMainThreadSchedulerHandler(
                    scheduler -> Schedulers.trampoline());
            RxAndroidPlugins.setMainThreadSchedulerHandler(
                    scheduler -> Schedulers.trampoline());
            final PlayQueue queue = makePlayQueue(index, streams);
            queue.init();
            Objects.requireNonNull(queue.getBroadcastReceiver())
                    .skip(1) // skip InitEvent
                    .subscribe(event -> eventCount.incrementAndGet());
            return queue;
        }

        private static List<PlayQueueItem> makeBenchmarkItems(final int size) {
            final List<PlayQueueItem> items = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                final StreamInfoItem info = new StreamInfoItem(
                        0,
                        "URL_" + (i % (size / 2)),
                        String.format("Track %04d", size - i),
                        StreamType.VIDEO_STREAM);
                info.setUploaderName("Artist_" + (i / 10));
                info.setDuration((i % 2 == 0) ? 30 : 180);
                items.add(new PlayQueueItem(info));
            }
            return items;
        }

        @Test
        public void benchmarkBulkOperations() {
            final int[] sizes = {200, 1000};
            try {
                for (final int n : sizes) {
                    runBench("sortUpcomingByTitle", n,
                            q -> q.sortUpcomingByTitle());
                    runBench("spreadUpcomingArtists", n,
                            q -> q.spreadUpcomingArtists());
                    runBench("removeShortTracks", n,
                            q -> q.removeShortTracks());
                    runBench("removeDuplicates", n,
                            q -> q.removeDuplicates());
                    final List<PlayQueueItem> toInsert = makeBenchmarkItems(n / 2);
                    runBench("enqueueNext", n,
                            q -> q.enqueueNext(toInsert));
                }
            } finally {
                RxAndroidPlugins.reset();
            }
        }

        private interface QueueOp {
            void run(PlayQueue queue);
        }

        private static void runBench(final String name,
                                     final int n,
                                     final QueueOp op) {
            final AtomicInteger events = new AtomicInteger();
            final PlayQueue queue = initQueueWithCounter(
                    n / 4, makeBenchmarkItems(n), events);
            final long startNs = System.nanoTime();
            op.run(queue);
            final long elapsedNs = System.nanoTime() - startNs;
            System.out.printf("BENCH %-24s N=%-4d time=%.3f ms events=%d%n",
                    name, n, elapsedNs / 1_000_000.0, events.get());
            assertTrue("Expected at most 1 event for " + name, events.get() <= 1);
            queue.dispose();
        }
    }

    public static class AtomicBulkEventsTests {
        private static List<PlayQueueEvent> captureEvents(
                final PlayQueue queue,
                final Runnable action) {
            RxAndroidPlugins.setInitMainThreadSchedulerHandler(
                    scheduler -> Schedulers.trampoline());
            RxAndroidPlugins.setMainThreadSchedulerHandler(
                    scheduler -> Schedulers.trampoline());
            try {
                queue.init();
                final List<PlayQueueEvent> events = new ArrayList<>();
                Objects.requireNonNull(queue.getBroadcastReceiver())
                        .skip(1) // skip InitEvent
                        .subscribe(events::add);
                action.run();
                return events;
            } finally {
                queue.dispose();
                RxAndroidPlugins.reset();
            }
        }

        private static List<PlayQueueItem> makeRichQueue() {
            final List<PlayQueueItem> items = new ArrayList<>();
            final StreamInfoItem i0 = new StreamInfoItem(
                    0, "URL_0", "Zebra", StreamType.VIDEO_STREAM);
            i0.setUploaderName("Artist B");
            i0.setDuration(30);
            items.add(new PlayQueueItem(i0));

            final StreamInfoItem i1 = new StreamInfoItem(
                    0, "URL_1", "Middle", StreamType.VIDEO_STREAM);
            i1.setUploaderName("Artist A");
            i1.setDuration(180);
            items.add(new PlayQueueItem(i1));

            final StreamInfoItem i2 = new StreamInfoItem(
                    0, "URL_2", "Beta", StreamType.VIDEO_STREAM);
            i2.setUploaderName("Artist A");
            i2.setDuration(700);
            items.add(new PlayQueueItem(i2));

            final StreamInfoItem i3 = new StreamInfoItem(
                    0, "URL_0", "Gamma", StreamType.VIDEO_STREAM);
            i3.setUploaderName("Artist B");
            i3.setDuration(0);
            items.add(new PlayQueueItem(i3));

            final StreamInfoItem i4 = new StreamInfoItem(
                    0, "URL_4", "Alpha", StreamType.VIDEO_STREAM);
            i4.setUploaderName("Artist A");
            i4.setDuration(45);
            items.add(new PlayQueueItem(i4));

            final StreamInfoItem i5 = new StreamInfoItem(
                    0, "URL_5", "alpha", StreamType.VIDEO_STREAM);
            i5.setUploaderName("Artist C");
            i5.setDuration(240);
            items.add(new PlayQueueItem(i5));

            return items;
        }

        @Test
        public void allBulkRemovalMethodsEmitSingleBulkChangeEvent() {
            assertSingleBulkChange(makePlayQueue(2, makeRichQueue()),
                    PlayQueue::removeAllExceptCurrent, 2, 0, 1);
            assertSingleBulkChange(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::removeDuplicates, 1, 1, 5);
            assertSingleBulkChange(makePlayQueue(2, makeRichQueue()),
                    PlayQueue::removePlayed, 2, 0, 4);
            assertSingleBulkChange(makePlayQueue(2, makeRichQueue()),
                    PlayQueue::removeUpcoming, 2, 2, 3);
            assertSingleBulkChange(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::removeShortTracks, 1, 0, 4);
            assertSingleBulkChange(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::removeLongTracks, 1, 1, 5);
            assertSingleBulkChange(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::removeLiveTracks, 1, 1, 5);
            assertSingleBulkChange(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::keepOnlyCurrentArtist, 1, 0, 3);
            assertSingleBulkChange(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::removeCurrentArtist, 1, 1, 4);
            assertSingleBulkChange(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::keepOneTrackPerArtist, 1, 1, 4);
            assertSingleBulkChange(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::removeDuplicateTitles, 1, 1, 5);
        }

        @Test
        public void allBulkReorderMethodsEmitSingleReorderEvent() {
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::moveCurrentArtistNext, 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::moveCurrentArtistLast, 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::reverseUpcoming, 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::sortUpcomingByTitle, 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::sortUpcomingByTitleDescending, 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::sortUpcomingByArtist, 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::sortUpcomingByArtistDescending, 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::sortUpcomingByDuration, 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::sortUpcomingByDurationDescending, 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    q -> q.shuffleUpcoming(new Random(42)), 1);
            assertSingleReorder(makePlayQueue(1, makeRichQueue()),
                    PlayQueue::spreadUpcomingArtists, 1);
        }

        @Test
        public void bulkEnqueueNextEmitsSingleBulkChangeAndHandlesAutoQueuedAndShuffle() {
            final PlayQueueItem autoTail = makeItemWithUrl("URL_AUTO");
            autoTail.setAutoQueued(true);
            final List<PlayQueueItem> initial = List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    autoTail);
            final PlayQueue queue = makePlayQueue(0, initial);

            final PlayQueueItem nextA = makeItemWithUrl("URL_NEXT_A");
            final PlayQueueItem nextB = makeItemWithUrl("URL_NEXT_B");
            nextB.setAutoQueued(true);

            final List<PlayQueueEvent> events = captureEvents(queue,
                    () -> queue.enqueueNext(List.of(nextA, nextB)));
            assertEquals(1, events.size());
            assertEquals(PlayQueueEvent.Type.BULK_CHANGE, events.get(0).type());
            final PlayQueueEvent.BulkChangeEvent bulk =
                    (PlayQueueEvent.BulkChangeEvent) events.get(0);
            assertEquals(0, bulk.getOldSelectedIndex());
            assertEquals(0, bulk.getNewSelectedIndex());
            assertEquals(4, bulk.getNewSize());
            assertEquals(4, queue.size());
            assertSame(nextA, queue.getItem(1));
            assertSame(nextB, queue.getItem(2));
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertFalse(nextA.isAutoQueued());
            assertFalse(nextB.isAutoQueued());

            // Shuffled enqueueNext updates backup in original order
            final PlayQueue shuffledQueue = makePlayQueue(0, List.of(
                    makeItemWithUrl("S_0"),
                    makeItemWithUrl("S_1"),
                    makeItemWithUrl("S_2")));
            shuffledQueue.shuffle();
            final PlayQueueItem ins1 = makeItemWithUrl("INS_1");
            final PlayQueueItem ins2 = makeItemWithUrl("INS_2");
            final List<PlayQueueEvent> shuffledEvents = captureEvents(shuffledQueue,
                    () -> shuffledQueue.enqueueNext(List.of(ins1, ins2)));
            assertEquals(1, shuffledEvents.size());
            assertEquals(5, shuffledQueue.size());
            shuffledQueue.unshuffle();
            assertEquals(5, shuffledQueue.size());
            assertSame(ins1, shuffledQueue.getItem(3));
            assertSame(ins2, shuffledQueue.getItem(4));
        }

        @Test
        public void noOpBulkMethodsEmitZeroEvents() {
            final PlayQueue single = makePlayQueue(0, List.of(makeItemWithUrl("URL_0")));
            assertEquals(0, captureEvents(single, single::removeAllExceptCurrent).size());
            assertEquals(0, captureEvents(single, single::removeDuplicates).size());
            assertEquals(0, captureEvents(single, single::removePlayed).size());
            assertEquals(0, captureEvents(single, single::removeUpcoming).size());
            assertEquals(0, captureEvents(single, single::removeShortTracks).size());
            assertEquals(0, captureEvents(single, single::reverseUpcoming).size());
            assertEquals(0, captureEvents(single, () -> single.enqueueNext(List.of())).size());
        }

        @Test
        public void shuffledQueueBackupAndHistoryParityAfterBulkRemoval() {
            final PlayQueueItem t0 = makeItemWithDuration("URL_0", "Long0", 180);
            final PlayQueueItem t1 = makeItemWithDuration("URL_1", "Short1", 30);
            final PlayQueueItem t2 = makeItemWithDuration("URL_2", "Long2", 200);
            final PlayQueueItem t3 = makeItemWithDuration("URL_3", "Short3", 40);
            final PlayQueueItem t4 = makeItemWithDuration("URL_4", "Long4", 220);

            final PlayQueue queue = makePlayQueue(0, List.of(t0, t1, t2, t3, t4));
            queue.shuffle();
            // Navigate through a short track then to a long track so history has [t0, t1, t2]
            queue.setIndex(queue.indexOf(t1));
            queue.setIndex(queue.indexOf(t2));

            final List<PlayQueueEvent> events = captureEvents(queue, queue::removeShortTracks);
            assertEquals(1, events.size());
            assertEquals(3, queue.size());
            assertSame(t2, queue.getItem());

            // History must have removed t1 and must not repeat t2; previous() goes directly to t0
            assertTrue(queue.previous());
            assertSame(t0, queue.getItem());
            assertFalse(queue.previous());

            // Unshuffling restores only surviving tracks [t0, t2, t4] in backup order
            queue.unshuffle();
            assertEquals(3, queue.size());
            assertSame(t0, queue.getItem(0));
            assertSame(t2, queue.getItem(1));
            assertSame(t4, queue.getItem(2));
        }

        @Test
        public void spreadUpcomingArtistsMatchesReferenceImplementation() {
            final Random rng = new Random(12345);
            final String[] artists = {null, "Artist A", "Artist B", "Artist C", "Artist D"};
            for (int trial = 0; trial < 30; trial++) {
                final int n = 5 + rng.nextInt(25);
                final int playingIndex = rng.nextInt(n - 2);
                final List<PlayQueueItem> items = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    final String artist = artists[rng.nextInt(artists.length)];
                    if (artist == null) {
                        items.add(makeItemWithUrl("URL_" + i));
                    } else {
                        items.add(makeItemWithArtist("URL_" + i, "Title " + i, artist));
                    }
                }
                final List<PlayQueueItem> expected = referenceSpread(items, playingIndex);
                final PlayQueue queue = makePlayQueue(playingIndex, items);
                queue.spreadUpcomingArtists();
                assertEquals("Trial " + trial + " size mismatch",
                        expected.size(), queue.size());
                for (int i = 0; i < expected.size(); i++) {
                    assertSame("Trial " + trial + " mismatch at index " + i,
                            expected.get(i), queue.getItem(i));
                }
            }
        }

        private static List<PlayQueueItem> referenceSpread(
                final List<PlayQueueItem> items,
                final int playingIndex) {
            final int start = playingIndex + 1;
            final List<PlayQueueItem> result = new ArrayList<>(items.subList(0, start));
            final List<PlayQueueItem> remaining =
                    new ArrayList<>(items.subList(start, items.size()));
            String previousArtist = refArtistKey(items.get(playingIndex));
            while (!remaining.isEmpty()) {
                PlayQueueItem chosen = null;
                int chosenCount = -1;
                for (final PlayQueueItem candidate : remaining) {
                    final String artist = refArtistKey(candidate);
                    if (artist != null && artist.equals(previousArtist)) {
                        continue;
                    }
                    int count = 0;
                    for (final PlayQueueItem other : remaining) {
                        if (artist == null ? other == candidate
                                : artist.equals(refArtistKey(other))) {
                            count++;
                        }
                    }
                    if (count > chosenCount) {
                        chosen = candidate;
                        chosenCount = count;
                    }
                }
                if (chosen == null) {
                    result.addAll(remaining);
                    break;
                }
                result.add(chosen);
                remaining.remove(chosen);
                previousArtist = refArtistKey(chosen);
            }
            return result;
        }

        private static String refArtistKey(final PlayQueueItem item) {
            final String url = item.getUploaderUrl();
            if (url != null && !url.isEmpty()) {
                return "url:" + url;
            }
            final String name = item.getUploader();
            if (!name.isEmpty()) {
                return "name:" + name.toLowerCase(java.util.Locale.ROOT);
            }
            return null;
        }

        private static void assertSingleBulkChange(final PlayQueue queue,
                                                   final QueueOp op,
                                                   final int expectedOldIndex,
                                                   final int expectedNewIndex,
                                                   final int expectedNewSize) {
            final List<PlayQueueEvent> events = captureEvents(queue, () -> op.run(queue));
            assertEquals(1, events.size());
            assertEquals(PlayQueueEvent.Type.BULK_CHANGE, events.get(0).type());
            final PlayQueueEvent.BulkChangeEvent bulk =
                    (PlayQueueEvent.BulkChangeEvent) events.get(0);
            assertEquals(expectedOldIndex, bulk.getOldSelectedIndex());
            assertEquals(expectedNewIndex, bulk.getNewSelectedIndex());
            assertEquals(expectedNewSize, bulk.getNewSize());
        }

        private static void assertSingleReorder(final PlayQueue queue,
                                                final QueueOp op,
                                                final int expectedIndex) {
            final List<PlayQueueEvent> events = captureEvents(queue, () -> op.run(queue));
            assertEquals(1, events.size());
            assertEquals(PlayQueueEvent.Type.REORDER, events.get(0).type());
            final PlayQueueEvent.ReorderEvent reorder =
                    (PlayQueueEvent.ReorderEvent) events.get(0);
            assertEquals(expectedIndex, reorder.getFromSelectedIndex());
            assertEquals(expectedIndex, reorder.getToSelectedIndex());
        }

        private interface QueueOp {
            void run(PlayQueue queue);
        }
    }
}

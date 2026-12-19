package org.schabi.newpipe.player.playqueue;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import io.reactivex.rxjava3.android.plugins.RxAndroidPlugins;
import io.reactivex.rxjava3.schedulers.Schedulers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

@SuppressWarnings("checkstyle:HideUtilityClassConstructor")
public class PlayQueueTest {
    static PlayQueue makePlayQueue(final int index, final List<PlayQueueItem> streams) {
        // I tried using Mockito, but it didn't work for some reason
        return new PlayQueue(index, streams) {
            @Override
            public boolean isComplete() {
                throw new UnsupportedOperationException();
            }

            @Override
            public void fetch() {
                throw new UnsupportedOperationException();
            }
        };
    }

    static PlayQueueItem makeItemWithUrl(final String url) {
        final StreamInfoItem infoItem = new StreamInfoItem(
                0, url, "", StreamType.VIDEO_STREAM
        );
        return new PlayQueueItem(infoItem);
    }

    static PlayQueueItem makeItemWithTitle(final String url,
                                           final String title) {
        final StreamInfoItem infoItem = new StreamInfoItem(
                0, url, title, StreamType.VIDEO_STREAM
        );
        return new PlayQueueItem(infoItem);
    }

    static PlayQueueItem makeItemWithArtist(final String url,
                                            final String title,
                                            final String artist) {
        final StreamInfoItem infoItem = new StreamInfoItem(
                0, url, title, StreamType.VIDEO_STREAM
        );
        infoItem.setUploaderName(artist);
        return new PlayQueueItem(infoItem);
    }

    static PlayQueueItem makeItemWithDuration(final String url,
                                              final String title,
                                              final long duration) {
        final StreamInfoItem infoItem = new StreamInfoItem(
                0, url, title, StreamType.VIDEO_STREAM
        );
        infoItem.setDuration(duration);
        return new PlayQueueItem(infoItem);
    }

    public static class SetIndexTests {
        private static final int SIZE = 5;
        private PlayQueue nonEmptyQueue;
        private PlayQueue emptyQueue;

        @Before
        public void setup() {
            final List<PlayQueueItem> streams = new ArrayList<>(5);
            for (int i = 0; i < 5; ++i) {
                streams.add(makeItemWithUrl("URL_" + i));
            }
            nonEmptyQueue = spy(makePlayQueue(0, streams));
            emptyQueue = spy(makePlayQueue(0, new ArrayList<>()));
        }

        @Test
        public void negative() {
            nonEmptyQueue.setIndex(-5);
            assertEquals(0, nonEmptyQueue.getIndex());

            emptyQueue.setIndex(-5);
            assertEquals(0, nonEmptyQueue.getIndex());
        }

        @Test
        public void inBounds() {
            nonEmptyQueue.setIndex(2);
            assertEquals(2, nonEmptyQueue.getIndex());

            // emptyQueue not tested because 0 isn't technically inBounds
        }

        @Test
        public void outOfBoundIsComplete() {
            doReturn(true).when(nonEmptyQueue).isComplete();
            nonEmptyQueue.setIndex(7);
            assertEquals(2, nonEmptyQueue.getIndex());

            doReturn(true).when(emptyQueue).isComplete();
            emptyQueue.setIndex(2);
            assertEquals(0, emptyQueue.getIndex());
        }

        @Test
        public void outOfBoundsNotComplete() {
            doReturn(false).when(nonEmptyQueue).isComplete();
            nonEmptyQueue.setIndex(7);
            assertEquals(SIZE - 1, nonEmptyQueue.getIndex());

            doReturn(false).when(emptyQueue).isComplete();
            emptyQueue.setIndex(2);
            assertEquals(0, emptyQueue.getIndex());
        }

        @Test
        public void indexZero() {
            nonEmptyQueue.setIndex(0);
            assertEquals(0, nonEmptyQueue.getIndex());

            doReturn(true).when(emptyQueue).isComplete();
            emptyQueue.setIndex(0);
            assertEquals(0, emptyQueue.getIndex());

            doReturn(false).when(emptyQueue).isComplete();
            emptyQueue.setIndex(0);
            assertEquals(0, emptyQueue.getIndex());
        }

        @Test
        public void addToHistory() {
            nonEmptyQueue.setIndex(0);
            assertFalse(nonEmptyQueue.previous());

            nonEmptyQueue.setIndex(3);
            assertTrue(nonEmptyQueue.previous());
            assertEquals("URL_0", Objects.requireNonNull(nonEmptyQueue.getItem()).getUrl());
        }
    }

    public static class GetItemTests {
        private static List<PlayQueueItem> streams;
        private PlayQueue queue;

        @BeforeClass
        public static void init() {
            streams = new ArrayList<>(Collections.nCopies(5, makeItemWithUrl("OTHER_URL")));
            streams.set(3, makeItemWithUrl("TARGET_URL"));
        }

        @Before
        public void setup() {
            queue = makePlayQueue(0, streams);
        }

        @Test
        public void inBounds() {
            assertEquals("TARGET_URL", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("OTHER_URL", Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void outOfBounds() {
            assertNull(queue.getItem(-1));
            assertNull(queue.getItem(5));
        }

        @Test
        public void itemsAreNotCloned() {
            final PlayQueueItem item = makeItemWithUrl("A url");
            final PlayQueue playQueue = makePlayQueue(0, List.of(item));

            // make sure that items are not cloned when added to the queue
            assertSame(playQueue.getItem(), item);
        }
    }

    public static class RemoveAllExceptCurrentTests {
        @Test
        public void keepsOnlyCurrent() {
            final List<PlayQueueItem> streams = new ArrayList<>(5);
            for (int i = 0; i < 5; ++i) {
                streams.add(makeItemWithUrl("URL_" + i));
            }
            final PlayQueue queue = makePlayQueue(2, streams);
            queue.removeAllExceptCurrent();
            assertEquals(1, queue.size());
            assertEquals(0, queue.getIndex());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem()).getUrl());
            assertFalse(queue.previous());
        }

        @Test
        public void singleItemIsUntouched() {
            final PlayQueue queue = makePlayQueue(0,
                    List.of(makeItemWithUrl("URL_0")));
            queue.removeAllExceptCurrent();
            assertEquals(1, queue.size());
            assertEquals(0, queue.getIndex());
        }
    }

    public static class RemoveDuplicatesTests {
        @Test
        public void keepsFirstCopyOfEach() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_2"),
                    makeItemWithUrl("URL_1")));
            assertEquals(2, queue.removeDuplicates());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void keepsPlayingCopyOverEarlierCopy() {
            final PlayQueueItem playing = makeItemWithUrl("URL_0");
            final PlayQueue queue = makePlayQueue(2, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    playing,
                    makeItemWithUrl("URL_0")));
            assertEquals(2, queue.removeDuplicates());
            assertEquals(2, queue.size());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
        }

        @Test
        public void noDuplicatesRemovesNothing() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1")));
            assertEquals(0, queue.removeDuplicates());
            assertEquals(2, queue.size());
            assertEquals(1, queue.getIndex());
        }
    }

    public static class RemovePlayedTests {
        @Test
        public void keepsCurrentAndUpcoming() {
            final List<PlayQueueItem> streams = new ArrayList<>(5);
            for (int i = 0; i < 5; ++i) {
                streams.add(makeItemWithUrl("URL_" + i));
            }
            final PlayQueue queue = makePlayQueue(2, streams);
            assertEquals(2, queue.removePlayed());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem()).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertFalse(queue.previous());
        }

        @Test
        public void atStartRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1")));
            assertEquals(0, queue.removePlayed());
            assertEquals(2, queue.size());
            assertEquals(0, queue.getIndex());
        }
    }

    public static class RemoveUpcomingTests {
        @Test
        public void keepsPlayedAndCurrent() {
            final List<PlayQueueItem> streams = new ArrayList<>(5);
            for (int i = 0; i < 5; ++i) {
                streams.add(makeItemWithUrl("URL_" + i));
            }
            final PlayQueue queue = makePlayQueue(2, streams);
            assertEquals(2, queue.removeUpcoming());
            assertEquals(3, queue.size());
            assertEquals(2, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem()).getUrl());
            assertFalse(queue.previous());
        }

        @Test
        public void atEndRemovesNothing() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1")));
            assertEquals(0, queue.removeUpcoming());
            assertEquals(2, queue.size());
            assertEquals(1, queue.getIndex());
        }

        @Test
        public void singleItemRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0,
                    List.of(makeItemWithUrl("URL_0")));
            assertEquals(0, queue.removeUpcoming());
            assertEquals(1, queue.size());
            assertEquals(0, queue.getIndex());
        }
    }

    public static class RemoveShortTracksTests {
        @Test
        public void removesShortKeepsLongUnknownAndCurrent() {
            final PlayQueueItem playing =
                    makeItemWithDuration("URL_1", "Short playing", 30);
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithDuration("URL_0", "Short", 45),
                    playing,
                    makeItemWithDuration("URL_2", "Long", 180),
                    makeItemWithDuration("URL_3", "Unknown", 0),
                    makeItemWithDuration("URL_4", "Minute", 60),
                    makeItemWithDuration("URL_5", "Shorter", 59)));
            assertEquals(2, queue.removeShortTracks());
            assertEquals(4, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void noShortTracksRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithDuration("URL_0", "Long", 180),
                    makeItemWithDuration("URL_1", "Unknown", -1)));
            assertEquals(0, queue.removeShortTracks());
            assertEquals(2, queue.size());
            assertEquals(0, queue.getIndex());
        }

        @Test
        public void singleShortTrackRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithDuration("URL_0", "Short", 30)));
            assertEquals(0, queue.removeShortTracks());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveLongTracksTests {
        @Test
        public void removesLongKeepsShortUnknownAndCurrent() {
            final PlayQueueItem playing =
                    makeItemWithDuration("URL_1", "Long playing", 3600);
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithDuration("URL_0", "Compilation", 1800),
                    playing,
                    makeItemWithDuration("URL_2", "Song", 180),
                    makeItemWithDuration("URL_3", "Unknown", 0),
                    makeItemWithDuration("URL_4", "Ten minutes", 600),
                    makeItemWithDuration("URL_5", "Podcast", 601)));
            assertEquals(2, queue.removeLongTracks());
            assertEquals(4, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void noLongTracksRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithDuration("URL_0", "Song", 180),
                    makeItemWithDuration("URL_1", "Unknown", -1)));
            assertEquals(0, queue.removeLongTracks());
            assertEquals(2, queue.size());
            assertEquals(0, queue.getIndex());
        }

        @Test
        public void singleLongTrackRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithDuration("URL_0", "Compilation", 1800)));
            assertEquals(0, queue.removeLongTracks());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveLiveTracksTests {
        @Test
        public void removesLiveKeepsKnownAndCurrent() {
            final PlayQueueItem playing =
                    makeItemWithDuration("URL_1", "Live playing", 0);
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithDuration("URL_0", "Live before", -1),
                    playing,
                    makeItemWithDuration("URL_2", "Song", 180),
                    makeItemWithDuration("URL_3", "Unknown", 0),
                    makeItemWithDuration("URL_4", "Short", 30)));
            assertEquals(2, queue.removeLiveTracks());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void noLiveTracksRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithDuration("URL_0", "Song", 180),
                    makeItemWithDuration("URL_1", "Short", 30)));
            assertEquals(0, queue.removeLiveTracks());
            assertEquals(2, queue.size());
            assertEquals(0, queue.getIndex());
        }

        @Test
        public void singleLiveTrackRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithDuration("URL_0", "Live", 0)));
            assertEquals(0, queue.removeLiveTracks());
            assertEquals(1, queue.size());
        }
    }

    public static class KeepOnlyCurrentArtistTests {
        @Test
        public void removesOtherArtistsKeepsCurrentArtist() {
            final PlayQueueItem playing =
                    makeItemWithArtist("URL_1", "Playing", "Artist A");
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithArtist("URL_0", "Other before", "Artist B"),
                    playing,
                    makeItemWithArtist("URL_2", "Same artist", "artist a"),
                    makeItemWithArtist("URL_3", "Other after", "Artist C"),
                    makeItemWithArtist("URL_4", "Also same", "Artist A")));
            assertEquals(2, queue.keepOnlyCurrentArtist());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void sameArtistOnlyRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist A")));
            assertEquals(0, queue.keepOnlyCurrentArtist());
            assertEquals(2, queue.size());
        }

        @Test
        public void unknownCurrentArtistRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithArtist("URL_1", "Two", "Artist B")));
            assertEquals(0, queue.keepOnlyCurrentArtist());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A")));
            assertEquals(0, queue.keepOnlyCurrentArtist());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveCurrentArtistTests {
        @Test
        public void removesSameArtistKeepsOthersAndPlaying() {
            final PlayQueueItem playing =
                    makeItemWithArtist("URL_2", "Playing", "Artist A");
            final PlayQueue queue = makePlayQueue(2, List.of(
                    makeItemWithArtist("URL_0", "Same before", "artist a"),
                    makeItemWithArtist("URL_1", "Other", "Artist B"),
                    playing,
                    makeItemWithArtist("URL_3", "Same after", "Artist A"),
                    makeItemWithArtist("URL_4", "Other after", "Artist C")));
            assertEquals(2, queue.removeCurrentArtist());
            assertEquals(3, queue.size());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void otherArtistsOnlyRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist B")));
            assertEquals(0, queue.removeCurrentArtist());
            assertEquals(2, queue.size());
        }

        @Test
        public void unknownCurrentArtistRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithArtist("URL_1", "Two", "Artist B")));
            assertEquals(0, queue.removeCurrentArtist());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A")));
            assertEquals(0, queue.removeCurrentArtist());
            assertEquals(1, queue.size());
        }
    }

    public static class MoveCurrentArtistNextTests {
        @Test
        public void bringsSameArtistNextKeepsPlayedAndOrder() {
            final PlayQueueItem playing =
                    makeItemWithArtist("URL_1", "Playing", "Artist A");
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithArtist("URL_0", "Played", "Artist B"),
                    playing,
                    makeItemWithArtist("URL_2", "Other", "Artist B"),
                    makeItemWithArtist("URL_3", "Same one", "artist a"),
                    makeItemWithArtist("URL_4", "Other two", "Artist C"),
                    makeItemWithArtist("URL_5", "Same two", "Artist A")));
            assertEquals(2, queue.moveCurrentArtistNext());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist A"),
                    makeItemWithArtist("URL_2", "Three", "Artist B")));
            assertEquals(0, queue.moveCurrentArtistNext());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void unknownCurrentArtistMovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithArtist("URL_1", "Two", "Artist B"),
                    makeItemWithArtist("URL_2", "Three", "Artist B")));
            assertEquals(0, queue.moveCurrentArtistNext());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingMovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist A")));
            assertEquals(0, queue.moveCurrentArtistNext());
            assertEquals(2, queue.size());
        }
    }

    public static class MoveCurrentArtistLastTests {
        @Test
        public void defersSameArtistKeepsPlayedAndOrder() {
            final PlayQueueItem playing =
                    makeItemWithArtist("URL_1", "Playing", "Artist A");
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithArtist("URL_0", "Played", "Artist B"),
                    playing,
                    makeItemWithArtist("URL_2", "Same one", "artist a"),
                    makeItemWithArtist("URL_3", "Other", "Artist B"),
                    makeItemWithArtist("URL_4", "Same two", "Artist A"),
                    makeItemWithArtist("URL_5", "Other two", "Artist C")));
            assertEquals(2, queue.moveCurrentArtistLast());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist B"),
                    makeItemWithArtist("URL_2", "Three", "Artist A")));
            assertEquals(0, queue.moveCurrentArtistLast());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void unknownCurrentArtistMovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithArtist("URL_1", "Two", "Artist B"),
                    makeItemWithArtist("URL_2", "Three", "Artist B")));
            assertEquals(0, queue.moveCurrentArtistLast());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingMovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist A")));
            assertEquals(0, queue.moveCurrentArtistLast());
            assertEquals(2, queue.size());
        }
    }

    public static class SpreadUpcomingArtistsTests {
        @Test
        public void spreadsArtistBlocksKeepsPlayedAndOrder() {
            final PlayQueueItem playing =
                    makeItemWithArtist("URL_1", "Playing", "Artist A");
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithArtist("URL_0", "Played", "Artist B"),
                    playing,
                    makeItemWithArtist("URL_2", "Same one", "artist a"),
                    makeItemWithArtist("URL_3", "Same two", "Artist A"),
                    makeItemWithArtist("URL_4", "Other one", "Artist B"),
                    makeItemWithArtist("URL_5", "Other two", "Artist B")));
            assertEquals(4, queue.spreadUpcomingArtists());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            // Next avoids the playing artist, then artists alternate,
            // each keeping its own relative order.
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
        }

        @Test
        public void alreadySpreadMovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist C"),
                    makeItemWithArtist("URL_1", "Two", "Artist A"),
                    makeItemWithArtist("URL_2", "Three", "Artist B"),
                    makeItemWithArtist("URL_3", "Four", "Artist A"),
                    makeItemWithArtist("URL_4", "Five", "Artist B")));
            assertEquals(0, queue.spreadUpcomingArtists());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void singleArtistUpcomingMovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist A"),
                    makeItemWithArtist("URL_2", "Three", "Artist A")));
            assertEquals(0, queue.spreadUpcomingArtists());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void unknownArtistsAreTheirOwnArtist() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist A"),
                    makeItemWithArtist("URL_2", "Three", "Artist A"),
                    makeItemWithUrl("URL_3")));
            assertEquals(3, queue.spreadUpcomingArtists());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void singleUpcomingMovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist A")));
            assertEquals(0, queue.spreadUpcomingArtists());
            assertEquals(2, queue.size());
        }
    }

    public static class KeepOneTrackPerArtistTests {
        @Test
        public void keepsFirstPerArtistAndPlayed() {
            final PlayQueueItem playing =
                    makeItemWithArtist("URL_1", "Playing", "Artist A");
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithArtist("URL_0", "Played", "Artist B"),
                    playing,
                    makeItemWithArtist("URL_2", "Same artist", "artist a"),
                    makeItemWithArtist("URL_3", "Other one", "Artist B"),
                    makeItemWithArtist("URL_4", "Other two", "Artist B"),
                    makeItemWithArtist("URL_5", "Third", "Artist C")));
            assertEquals(2, queue.keepOneTrackPerArtist());
            assertEquals(4, queue.size());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void unknownArtistsAreKept() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithArtist("URL_2", "One", "Artist A"),
                    makeItemWithArtist("URL_3", "Two", "Artist A")));
            assertEquals(1, queue.keepOneTrackPerArtist());
            assertEquals(3, queue.size());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void alreadyOnePerArtistRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A"),
                    makeItemWithArtist("URL_1", "Two", "Artist B"),
                    makeItemWithArtist("URL_2", "Three", "Artist C")));
            assertEquals(0, queue.keepOneTrackPerArtist());
            assertEquals(3, queue.size());
        }

        @Test
        public void noUpcomingRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "One", "Artist A")));
            assertEquals(0, queue.keepOneTrackPerArtist());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveDuplicateTitlesTests {
        @Test
        public void keepsFirstCopyAndPlayed() {
            final PlayQueueItem playing =
                    makeItemWithTitle("URL_1", "Playing Song");
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithTitle("URL_0", "Other Song"),
                    playing,
                    makeItemWithTitle("URL_2", " playing song "),
                    makeItemWithTitle("URL_3", "Other Song"),
                    makeItemWithTitle("URL_4", "OTHER SONG"),
                    makeItemWithTitle("URL_5", "Third Song")));
            assertEquals(2, queue.removeDuplicateTitles());
            assertEquals(4, queue.size());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void blankTitlesAreKept() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithTitle("URL_0", ""),
                    makeItemWithTitle("URL_1", "  "),
                    makeItemWithTitle("URL_2", "One"),
                    makeItemWithTitle("URL_3", "one")));
            assertEquals(1, queue.removeDuplicateTitles());
            assertEquals(3, queue.size());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void noDuplicatesRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithTitle("URL_0", "One"),
                    makeItemWithTitle("URL_1", "Two"),
                    makeItemWithTitle("URL_2", "Three")));
            assertEquals(0, queue.removeDuplicateTitles());
            assertEquals(3, queue.size());
        }

        @Test
        public void noUpcomingRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithTitle("URL_0", "One")));
            assertEquals(0, queue.removeDuplicateTitles());
            assertEquals(1, queue.size());
        }
    }

    public static class ReverseUpcomingTests {
        @Test
        public void reversesOnlyUpcoming() {
            final List<PlayQueueItem> streams = new ArrayList<>(5);
            for (int i = 0; i < 5; ++i) {
                streams.add(makeItemWithUrl("URL_" + i));
            }
            final PlayQueue queue = makePlayQueue(1, streams);
            assertEquals(3, queue.reverseUpcoming());
            assertEquals(1, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void reversingTwiceRestoresOrder() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2")));
            assertEquals(2, queue.reverseUpcoming());
            assertEquals(2, queue.reverseUpcoming());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void singleUpcomingReversesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1")));
            assertEquals(0, queue.reverseUpcoming());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }
    }

    public static class SortUpcomingByTitleTests {
        @Test
        public void sortsOnlyUpcomingCaseInsensitively() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithTitle("URL_0", "zebra"),
                    makeItemWithTitle("URL_1", "middle"),
                    makeItemWithTitle("URL_2", "banana"),
                    makeItemWithTitle("URL_3", "Apple"),
                    makeItemWithTitle("URL_4", "cherry")));
            assertEquals(3, queue.sortUpcomingByTitle());
            assertEquals(1, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void sameTitleKeepsRelativeOrder() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithTitle("URL_0", "playing"),
                    makeItemWithTitle("URL_1", "same"),
                    makeItemWithTitle("URL_2", "aaa"),
                    makeItemWithTitle("URL_3", "same")));
            assertEquals(3, queue.sortUpcomingByTitle());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void alreadySortedSortsNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithTitle("URL_0", "playing"),
                    makeItemWithTitle("URL_1", "apple"),
                    makeItemWithTitle("URL_2", "Banana")));
            assertEquals(0, queue.sortUpcomingByTitle());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }
    }

    public static class SortUpcomingByTitleDescendingTests {
        @Test
        public void sortsOnlyUpcomingReverseCaseInsensitively() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithTitle("URL_0", "apple"),
                    makeItemWithTitle("URL_1", "middle"),
                    makeItemWithTitle("URL_2", "banana"),
                    makeItemWithTitle("URL_3", "Zebra"),
                    makeItemWithTitle("URL_4", "cherry")));
            assertEquals(3, queue.sortUpcomingByTitleDescending());
            assertEquals(1, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadySortedSortsNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithTitle("URL_0", "playing"),
                    makeItemWithTitle("URL_1", "Banana"),
                    makeItemWithTitle("URL_2", "apple")));
            assertEquals(0, queue.sortUpcomingByTitleDescending());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }
    }

    public static class SortUpcomingByArtistTests {
        @Test
        public void groupsOnlyUpcomingByArtistThenTitle() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithArtist("URL_0", "zebra", "Zed"),
                    makeItemWithArtist("URL_1", "middle", "Mid"),
                    makeItemWithArtist("URL_2", "banana", "zed"),
                    makeItemWithArtist("URL_3", "cherry", "Apple"),
                    makeItemWithArtist("URL_4", "apricot", "apple")));
            assertEquals(3, queue.sortUpcomingByArtist());
            assertEquals(1, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyGroupedSortsNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "playing", "Zed"),
                    makeItemWithArtist("URL_1", "apple", "Apple"),
                    makeItemWithArtist("URL_2", "banana", "Banana")));
            assertEquals(0, queue.sortUpcomingByArtist());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }
    }

    public static class SortUpcomingByArtistDescendingTests {
        @Test
        public void groupsOnlyUpcomingByArtistReverseThenTitle() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithArtist("URL_0", "apple", "Apple"),
                    makeItemWithArtist("URL_1", "middle", "Mid"),
                    makeItemWithArtist("URL_2", "cherry", "apple"),
                    makeItemWithArtist("URL_3", "banana", "Zed"),
                    makeItemWithArtist("URL_4", "apricot", "zed")));
            assertEquals(3, queue.sortUpcomingByArtistDescending());
            assertEquals(1, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyGroupedSortsNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "playing", "Apple"),
                    makeItemWithArtist("URL_1", "banana", "Banana"),
                    makeItemWithArtist("URL_2", "apple", "Apple")));
            assertEquals(0, queue.sortUpcomingByArtistDescending());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }
    }

    public static class SortUpcomingByDurationTests {
        @Test
        public void sortsShortestFirstUnknownLast() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithDuration("URL_0", "played", 10),
                    makeItemWithDuration("URL_1", "playing", 999),
                    makeItemWithDuration("URL_2", "long", 600),
                    makeItemWithDuration("URL_3", "live", -1),
                    makeItemWithDuration("URL_4", "short", 60)));
            assertEquals(3, queue.sortUpcomingByDuration());
            assertEquals(1, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadySortedSortsNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithDuration("URL_0", "playing", 999),
                    makeItemWithDuration("URL_1", "short", 60),
                    makeItemWithDuration("URL_2", "long", 600)));
            assertEquals(0, queue.sortUpcomingByDuration());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }
    }

    public static class SortUpcomingByDurationDescendingTests {
        @Test
        public void sortsLongestFirstUnknownLast() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithDuration("URL_0", "played", 9999),
                    makeItemWithDuration("URL_1", "playing", 10),
                    makeItemWithDuration("URL_2", "short", 60),
                    makeItemWithDuration("URL_3", "live", -1),
                    makeItemWithDuration("URL_4", "long", 600)));
            assertEquals(3, queue.sortUpcomingByDurationDescending());
            assertEquals(1, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadySortedSortsNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithDuration("URL_0", "playing", 10),
                    makeItemWithDuration("URL_1", "long", 600),
                    makeItemWithDuration("URL_2", "short", 60)));
            assertEquals(0, queue.sortUpcomingByDurationDescending());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }
    }

    public static class ShuffleUpcomingTests {
        @Test
        public void shufflesOnlyUpcoming() {
            final List<PlayQueueItem> streams = new ArrayList<>(7);
            for (int i = 0; i < 7; ++i) {
                streams.add(makeItemWithUrl("URL_" + i));
            }
            final PlayQueue queue = makePlayQueue(1, streams);
            assertEquals(5, queue.shuffleUpcoming(new Random(42)));
            assertEquals(1, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            final Set<String> upcoming = new HashSet<>();
            for (int i = 2; i < 7; ++i) {
                upcoming.add(
                        Objects.requireNonNull(queue.getItem(i)).getUrl());
            }
            assertEquals(Set.of("URL_2", "URL_3", "URL_4", "URL_5",
                    "URL_6"), upcoming);
        }

        @Test
        public void singleUpcomingShufflesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1")));
            assertEquals(0, queue.shuffleUpcoming(new Random(42)));
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }
    }

    public static class MoveToPlayNextTests {
        @Test
        public void upcomingTrackMovesRightAfterCurrent() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2"),
                    makeItemWithUrl("URL_3"),
                    makeItemWithUrl("URL_4")));
            assertTrue(queue.moveToPlayNext(4));
            assertEquals(1, queue.getIndex());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void playedTrackMovesRightAfterCurrent() {
            final PlayQueue queue = makePlayQueue(2, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2"),
                    makeItemWithUrl("URL_3")));
            assertTrue(queue.moveToPlayNext(0));
            // The playing track keeps playing, one slot earlier.
            assertEquals(1, queue.getIndex());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void currentNextAndOutOfRangeDoNotMove() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2")));
            assertFalse(queue.moveToPlayNext(1));
            assertFalse(queue.moveToPlayNext(2));
            assertFalse(queue.moveToPlayNext(-1));
            assertFalse(queue.moveToPlayNext(3));
            assertEquals(1, queue.getIndex());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }
    }

    public static class MoveToEndTests {
        @Test
        public void upcomingTrackMovesToEnd() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2"),
                    makeItemWithUrl("URL_3"),
                    makeItemWithUrl("URL_4")));
            assertTrue(queue.moveToEnd(2));
            assertEquals(1, queue.getIndex());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void playedTrackQueuesAgainAtEnd() {
            final PlayQueue queue = makePlayQueue(2, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2"),
                    makeItemWithUrl("URL_3")));
            assertTrue(queue.moveToEnd(0));
            // The playing track keeps playing, one slot earlier.
            assertEquals(1, queue.getIndex());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void currentLastAndOutOfRangeDoNotMove() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2")));
            assertFalse(queue.moveToEnd(1));
            assertFalse(queue.moveToEnd(2));
            assertFalse(queue.moveToEnd(-1));
            assertFalse(queue.moveToEnd(3));
            assertEquals(1, queue.getIndex());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }
    }

    public static class QueueAgainTests {
        @Test
        public void copyIsQueuedAtEndAndOriginalStays() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2")));
            assertTrue(queue.queueAgain(1));
            assertEquals(4, queue.size());
            assertEquals(1, queue.getIndex());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            // The queued copy is a fresh item, not the playing one.
            assertTrue(queue.getItem(1) != queue.getItem(3));
        }

        @Test
        public void playedTrackCanQueueAgain() {
            final PlayQueue queue = makePlayQueue(2, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2")));
            assertTrue(queue.queueAgain(0));
            assertEquals(2, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void outOfRangeDoesNotQueue() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0")));
            assertFalse(queue.queueAgain(-1));
            assertFalse(queue.queueAgain(1));
            assertEquals(1, queue.size());
        }
    }

    public static class QueueAgainNextTests {
        @Test
        public void copyLandsAfterCurrentAndOriginalStays() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2"),
                    makeItemWithUrl("URL_3")));
            assertTrue(queue.queueAgainNext(3));
            assertEquals(5, queue.size());
            assertEquals(1, queue.getIndex());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            // The queued copy is a fresh item, not the original.
            assertTrue(queue.getItem(2) != queue.getItem(4));
        }

        @Test
        public void playingTrackRepeatsNext() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2")));
            assertTrue(queue.queueAgainNext(1));
            assertEquals(1, queue.getIndex());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void playedTrackAndLastCurrentQueueAgainNext() {
            final PlayQueue queue = makePlayQueue(2, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2")));
            assertTrue(queue.queueAgainNext(0));
            assertEquals(2, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void outOfRangeDoesNotQueue() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithUrl("URL_0")));
            assertFalse(queue.queueAgainNext(-1));
            assertFalse(queue.queueAgainNext(1));
            assertEquals(1, queue.size());
        }
    }

    public static class EqualsTests {
        private final PlayQueueItem item1 = makeItemWithUrl("URL_1");
        private final PlayQueueItem item2 = makeItemWithUrl("URL_2");

        @Test
        public void sameStreams() {
            final List<PlayQueueItem> streams = Collections.nCopies(5, item1);
            final PlayQueue queue1 = makePlayQueue(0, streams);
            final PlayQueue queue2 = makePlayQueue(0, streams);
            assertTrue(queue1.equalStreams(queue2));
            assertTrue(queue1.equalStreamsAndIndex(queue2));
        }

        @Test
        public void sameStreamsDifferentIndex() {
            final List<PlayQueueItem> streams = Collections.nCopies(5, item1);
            final PlayQueue queue1 = makePlayQueue(1, streams);
            final PlayQueue queue2 = makePlayQueue(4, streams);
            assertTrue(queue1.equalStreams(queue2));
            assertFalse(queue1.equalStreamsAndIndex(queue2));
        }

        @Test
        public void sameSizeDifferentItems() {
            final List<PlayQueueItem> streams1 = Collections.nCopies(5, item1);
            final List<PlayQueueItem> streams2 = Collections.nCopies(5, item2);
            final PlayQueue queue1 = makePlayQueue(0, streams1);
            final PlayQueue queue2 = makePlayQueue(0, streams2);
            assertFalse(queue1.equalStreams(queue2));
        }

        @Test
        public void differentSizeStreams() {
            final List<PlayQueueItem> streams1 = Collections.nCopies(5, item1);
            final List<PlayQueueItem> streams2 = Collections.nCopies(6, item2);
            final PlayQueue queue1 = makePlayQueue(0, streams1);
            final PlayQueue queue2 = makePlayQueue(0, streams2);
            assertFalse(queue1.equalStreams(queue2));
        }
    }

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

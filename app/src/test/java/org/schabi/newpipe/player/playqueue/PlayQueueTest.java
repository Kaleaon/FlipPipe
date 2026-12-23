package org.schabi.newpipe.player.playqueue;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.subjects.PublishSubject;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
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

            @Override
            public PlayQueue snapshotCopy() {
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

    static PlayQueueItem makeItemWithService(final String url,
                                             final String title,
                                             final int serviceId) {
        final StreamInfoItem infoItem = new StreamInfoItem(
                serviceId, url, title, StreamType.VIDEO_STREAM
        );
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

    static PlayQueueItem makeFailedItem(final String url,
                                        final String title) throws Exception {
        final PlayQueueItem item = makeItemWithTitle(url, title);
        final Field field = PlayQueueItem.class.getDeclaredField("error");
        field.setAccessible(true);
        field.set(item, new RuntimeException("failed to load"));
        return item;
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

    public static class RemoveFailedTracksTests {
        @Test
        public void removesFailedKeepsLoadedAndCurrent() throws Exception {
            final PlayQueueItem playing = makeFailedItem("URL_1", "Failed playing");
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeFailedItem("URL_0", "Failed before"),
                    playing,
                    makeItemWithTitle("URL_2", "Song"),
                    makeFailedItem("URL_3", "Failed after"),
                    makeItemWithTitle("URL_4", "Other song")));
            assertEquals(2, queue.removeFailedTracks());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void noFailedTracksRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithTitle("URL_0", "Song"),
                    makeItemWithTitle("URL_1", "Other song")));
            assertEquals(0, queue.removeFailedTracks());
            assertEquals(2, queue.size());
            assertEquals(0, queue.getIndex());
        }

        @Test
        public void singleFailedTrackRemovesNothing() throws Exception {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeFailedItem("URL_0", "Failed")));
            assertEquals(0, queue.removeFailedTracks());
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

    public static class KeepOnlyCurrentServiceTests {
        @Test
        public void removesOtherServicesKeepsCurrentService() {
            final PlayQueueItem playing =
                    makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithService("URL_0", "Other before", 1),
                    playing,
                    makeItemWithService("URL_2", "Same service", 0),
                    makeItemWithService("URL_3", "Other after", 2),
                    makeItemWithService("URL_4", "Also same", 0)));
            assertEquals(2, queue.keepOnlyCurrentService());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void sameServiceOnlyRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithService("URL_0", "One", 0),
                    makeItemWithService("URL_1", "Two", 0)));
            assertEquals(0, queue.keepOnlyCurrentService());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithService("URL_0", "One", 0)));
            assertEquals(0, queue.keepOnlyCurrentService());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveCurrentServiceTests {
        @Test
        public void removesSameServiceKeepsOtherServices() {
            final PlayQueueItem playing =
                    makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithService("URL_0", "Same before", 0),
                    playing,
                    makeItemWithService("URL_2", "Other service", 1),
                    makeItemWithService("URL_3", "Same after", 0),
                    makeItemWithService("URL_4", "Also other", 2)));
            assertEquals(2, queue.removeCurrentService());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void otherServicesOnlyRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithService("URL_0", "One", 0),
                    makeItemWithService("URL_1", "Two", 1)));
            assertEquals(0, queue.removeCurrentService());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithService("URL_0", "One", 0)));
            assertEquals(0, queue.removeCurrentService());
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

        @Test
        public void tieBreakingAfterPartialConsumptionUsesCurrentHead() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "Playing", "Artist Z"),
                    makeItemWithArtist("URL_A1", "A1", "Artist A"),
                    makeItemWithArtist("URL_B1", "B1", "Artist B"),
                    makeItemWithArtist("URL_C1", "C1", "Artist C"),
                    makeItemWithArtist("URL_B2", "B2", "Artist B"),
                    makeItemWithArtist("URL_A2", "A2", "Artist A"),
                    makeItemWithArtist("URL_A3", "A3", "Artist A")));
            assertEquals(6, queue.spreadUpcomingArtists());
            assertEquals("URL_A1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_B1",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_A2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_C1",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_B2",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_A3",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void consecutiveUnknownArtistsStaySeparate() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "Playing", "Artist A"),
                    makeItemWithUrl("URL_U1"),
                    makeItemWithUrl("URL_U2"),
                    makeItemWithArtist("URL_A1", "A1", "Artist A")));
            assertEquals(0, queue.spreadUpcomingArtists());
            assertEquals("URL_U1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_U2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_A1",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void dominantArtistTailDrainsInOrder() {
            final PlayQueue queue = makePlayQueue(0, List.of(
                    makeItemWithArtist("URL_0", "Playing", "Artist A"),
                    makeItemWithArtist("URL_A1", "A1", "Artist A"),
                    makeItemWithArtist("URL_A2", "A2", "Artist A"),
                    makeItemWithArtist("URL_A3", "A3", "Artist A"),
                    makeItemWithArtist("URL_B1", "B1", "Artist B")));
            assertEquals(4, queue.spreadUpcomingArtists());
            assertEquals("URL_B1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_A1",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_A2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_A3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void spreadsFiveHundredTracksAcrossTenArtists() {
            final List<PlayQueueItem> items = new ArrayList<>(501);
            items.add(makeItemWithArtist("URL_PLAYING", "Playing", "Artist 0"));
            for (int i = 0; i < 500; i++) {
                items.add(makeItemWithArtist(
                        "URL_" + i, "Track " + i, "Artist " + (i / 50)));
            }
            final PlayQueue queue = makePlayQueue(0, items);
            assertEquals(500, queue.spreadUpcomingArtists());
            for (int i = 1; i < queue.size(); i++) {
                final String prev = Objects.requireNonNull(queue.getItem(i - 1))
                        .getUploader();
                final String curr = Objects.requireNonNull(queue.getItem(i))
                        .getUploader();
                assertFalse("Adjacent tracks at " + i + " share artist " + curr,
                        prev.equals(curr));
            }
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

    public static class MoveToStartTests {
        @Test
        public void upcomingTrackMovesToStart() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2"),
                    makeItemWithUrl("URL_3"),
                    makeItemWithUrl("URL_4")));
            assertTrue(queue.moveToStart(3));
            // The playing track keeps playing, one slot later.
            assertEquals(2, queue.getIndex());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void playedTrackMovesToStart() {
            final PlayQueue queue = makePlayQueue(3, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2"),
                    makeItemWithUrl("URL_3")));
            assertTrue(queue.moveToStart(1));
            assertEquals(3, queue.getIndex());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void currentFirstAndOutOfRangeDoNotMove() {
            final PlayQueue queue = makePlayQueue(1, List.of(
                    makeItemWithUrl("URL_0"),
                    makeItemWithUrl("URL_1"),
                    makeItemWithUrl("URL_2")));
            assertFalse(queue.moveToStart(1));
            assertFalse(queue.moveToStart(0));
            assertFalse(queue.moveToStart(-1));
            assertFalse(queue.moveToStart(3));
            assertEquals(1, queue.getIndex());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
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

    public static class InsertTests {
        @Test
        public void undoRemoveBeforeCurrentRestoresPositionAndIndex() {
            final PlayQueueItem first = makeItemWithUrl("URL_0");
            final PlayQueueItem second = makeItemWithUrl("URL_1");
            final PlayQueueItem third = makeItemWithUrl("URL_2");
            final PlayQueue queue = makePlayQueue(1, List.of(first, second, third));

            queue.remove(0);
            assertEquals(0, queue.getIndex());
            assertSame(second, queue.getItem());

            final int inserted = queue.insert(0, first);
            assertEquals(0, inserted);
            assertEquals(3, queue.size());
            assertEquals(1, queue.getIndex());
            assertSame(first, queue.getItem(0));
            assertSame(second, queue.getItem());
            assertSame(third, queue.getItem(2));
        }

        @Test
        public void undoRemoveOfCurrentKeepsActiveTrackPlaying() {
            final PlayQueueItem first = makeItemWithUrl("URL_0");
            final PlayQueueItem second = makeItemWithUrl("URL_1");
            final PlayQueueItem third = makeItemWithUrl("URL_2");
            final PlayQueue queue = makePlayQueue(1, List.of(first, second, third));

            queue.remove(1);
            assertEquals(1, queue.getIndex());
            assertSame(third, queue.getItem());

            final int inserted = queue.insert(1, second);
            assertEquals(1, inserted);
            assertEquals(3, queue.size());
            assertEquals(2, queue.getIndex());
            assertSame(third, queue.getItem());
            assertSame(second, queue.getItem(1));
        }

        @Test
        public void undoRemoveAfterCurrentKeepsCurrentIndexUnchanged() {
            final PlayQueueItem first = makeItemWithUrl("URL_0");
            final PlayQueueItem second = makeItemWithUrl("URL_1");
            final PlayQueueItem third = makeItemWithUrl("URL_2");
            final PlayQueue queue = makePlayQueue(0, List.of(first, second, third));

            queue.remove(1);
            assertEquals(0, queue.getIndex());
            assertEquals(2, queue.size());

            final int inserted = queue.insert(1, second);
            assertEquals(1, inserted);
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(first, queue.getItem(0));
            assertSame(second, queue.getItem(1));
            assertSame(third, queue.getItem(2));
        }

        @Test
        public void undoRemoveAtEndAppendsAndClampsOutOfRange() {
            final PlayQueueItem first = makeItemWithUrl("URL_0");
            final PlayQueueItem second = makeItemWithUrl("URL_1");
            final PlayQueue queue = makePlayQueue(0, List.of(first, second));

            queue.remove(1);
            assertEquals(1, queue.size());

            final int inserted = queue.insert(5, second);
            assertEquals(1, inserted);
            assertEquals(2, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(second, queue.getItem(1));

            final PlayQueueItem zero = makeItemWithUrl("URL_NEG");
            final int clampedLow = queue.insert(-3, zero);
            assertEquals(0, clampedLow);
            assertEquals(1, queue.getIndex());
            assertSame(zero, queue.getItem(0));
        }
    }

    public static class SnapshotCopyTests {
        private static StreamInfoItem makeStreamInfoItem(final int index) {
            final StreamInfoItem infoItem = new StreamInfoItem(
                    0, "https://example.com/watch?v=" + index, "Title " + index,
                    StreamType.VIDEO_STREAM);
            infoItem.setUploaderName("Uploader " + index);
            infoItem.setUploaderUrl("https://example.com/channel/" + index);
            infoItem.setDuration(120L + index);
            infoItem.setThumbnails(List.of(new Image(
                    "https://example.com/thumb/" + index + ".jpg",
                    Image.HEIGHT_UNKNOWN, Image.WIDTH_UNKNOWN,
                    Image.ResolutionLevel.MEDIUM)));
            return infoItem;
        }

        private static List<StreamInfoItem> makeStreamInfoItems(final int count) {
            final List<StreamInfoItem> items = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                items.add(makeStreamInfoItem(i));
            }
            return items;
        }

        private static void setField(final Class<?> clazz,
                                     final Object target,
                                     final String fieldName,
                                     final Object value) throws Exception {
            final Field field = clazz.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        }

        private static Object getField(final Class<?> clazz,
                                       final Object target,
                                       final String fieldName) throws Exception {
            final Field field = clazz.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.get(target);
        }

        @Test
        public void playQueueItemSnapshotCopyPreservesStateAndReusesImmutables() throws Exception {
            final PlayQueueItem original = new PlayQueueItem(makeStreamInfoItem(1));
            final RuntimeException expectedError = new RuntimeException("boom");
            original.setRecoveryPosition(42_000L);
            original.setAutoQueued(true);
            setField(PlayQueueItem.class, original, "error", expectedError);

            final PlayQueueItem copy = original.snapshotCopy();

            assertNotSame(original, copy);
            assertSame(original.getTitle(), copy.getTitle());
            assertSame(original.getUrl(), copy.getUrl());
            assertSame(original.getThumbnails(), copy.getThumbnails());
            assertSame(original.getUploader(), copy.getUploader());
            assertSame(original.getUploaderUrl(), copy.getUploaderUrl());
            assertSame(original.getStreamType(), copy.getStreamType());
            assertEquals(original.getServiceId(), copy.getServiceId());
            assertEquals(original.getDuration(), copy.getDuration());
            assertEquals(42_000L, copy.getRecoveryPosition());
            assertTrue(copy.isAutoQueued());
            assertSame(expectedError, copy.getError());

            // Post-snapshot mutations on original must not affect copy
            original.setRecoveryPosition(99_000L);
            original.setAutoQueued(false);
            setField(PlayQueueItem.class, original, "error", null);

            assertEquals(42_000L, copy.getRecoveryPosition());
            assertTrue(copy.isAutoQueued());
            assertSame(expectedError, copy.getError());
        }

        @Test
        public void snapshotCopyIsolatesMutationsAndPreservesEqualStreamsAndIndex() {
            final SinglePlayQueue original = new SinglePlayQueue(makeStreamInfoItems(5), 2);
            original.setRecovery(2, 15_000L);
            Objects.requireNonNull(original.getItem(2)).setAutoQueued(true);

            final SinglePlayQueue copy = original.snapshotCopy();

            assertNotSame(original, copy);
            assertTrue(original.equalStreamsAndIndex(copy));
            assertFalse(copy.isShuffled());

            for (int i = 0; i < original.size(); i++) {
                assertNotSame(original.getItem(i), copy.getItem(i));
            }

            // Mutate original heavily after snapshot
            original.setRecovery(2, 88_000L);
            Objects.requireNonNull(original.getItem(2)).setAutoQueued(false);
            original.setIndex(4);
            original.remove(0);
            original.append(List.of(makeItemWithUrl("https://example.com/watch?v=extra")));
            original.dispose();

            assertEquals(5, copy.size());
            assertEquals(2, copy.getIndex());
            assertEquals("https://example.com/watch?v=2",
                    Objects.requireNonNull(copy.getItem()).getUrl());
            assertEquals(15_000L, Objects.requireNonNull(copy.getItem()).getRecoveryPosition());
            assertTrue(Objects.requireNonNull(copy.getItem()).isAutoQueued());
            assertFalse(copy.isDisposed());
        }

        @Test
        public void snapshotCopyPreservesIdentityForUnshuffle() {
            final SinglePlayQueue original = new SinglePlayQueue(makeStreamInfoItems(6), 1);
            original.shuffle();
            original.setIndex(3);
            final String currentUrlBeforeUnshuffle =
                    Objects.requireNonNull(original.getItem()).getUrl();

            final SinglePlayQueue copy = original.snapshotCopy();
            assertTrue(copy.isShuffled());
            assertEquals(currentUrlBeforeUnshuffle,
                    Objects.requireNonNull(copy.getItem()).getUrl());

            copy.unshuffle();

            assertFalse(copy.isShuffled());
            assertEquals(6, copy.size());
            assertEquals(currentUrlBeforeUnshuffle,
                    Objects.requireNonNull(copy.getItem()).getUrl());
            for (int i = 0; i < 6; i++) {
                assertEquals("https://example.com/watch?v=" + i,
                        Objects.requireNonNull(copy.getItem(i)).getUrl());
            }
        }

        @Test
        public void snapshotCopyPreservesIdentityForPrevious() {
            final SinglePlayQueue original = new SinglePlayQueue(makeStreamInfoItems(5), 0);
            original.setIndex(3);
            original.setIndex(1);

            final SinglePlayQueue copy = original.snapshotCopy();
            // Mutate original history to ensure isolation
            original.setIndex(4);

            assertEquals(1, copy.getIndex());
            assertTrue(copy.previous());
            assertEquals(3, copy.getIndex());
            assertTrue(copy.previous());
            assertEquals(0, copy.getIndex());
            assertFalse(copy.previous());
        }

        @Test
        public void snapshotCopyResetsTransientFields() throws Exception {
            final PlaylistPlayQueue original = new PlaylistPlayQueue(
                    0, "https://example.com/playlist",
                    new Page("https://example.com/playlist?page=2"),
                    makeStreamInfoItems(3), 1);

            final PublishSubject<PlayQueueEvent> subject = PublishSubject.create();
            setField(PlayQueue.class, original, "eventBroadcast", subject);
            setField(PlayQueue.class, original, "broadcastReceiver",
                    Flowable.<PlayQueueEvent>empty());
            setField(PlayQueue.class, original, "disposed", true);
            setField(AbstractInfoPlayQueue.class, original, "fetchReactor",
                    Disposable.empty());

            final PlaylistPlayQueue copy = original.snapshotCopy();

            assertNull(getField(PlayQueue.class, copy, "eventBroadcast"));
            assertNull(copy.getBroadcastReceiver());
            assertFalse(copy.isDisposed());
            assertNull(getField(AbstractInfoPlayQueue.class, copy, "fetchReactor"));
        }

        @Test
        public void snapshotCopyPreservesSubclassFields() {
            final Page nextPage = new Page("https://example.com/next");

            final PlaylistPlayQueue playlistQueue = new PlaylistPlayQueue(
                    2, "https://example.com/playlist", nextPage,
                    makeStreamInfoItems(3), 1);
            final PlaylistPlayQueue playlistCopy = playlistQueue.snapshotCopy();
            assertEquals(2, playlistCopy.serviceId);
            assertEquals("https://example.com/playlist", playlistCopy.baseUrl);
            assertSame(nextPage, playlistCopy.nextPage);
            assertFalse(playlistCopy.isInitial);
            assertFalse(playlistCopy.isComplete());

            final PlaylistPlayQueue initialPlaylist = new PlaylistPlayQueue(
                    2, "https://example.com/empty", null,
                    Collections.emptyList(), 0);
            final PlaylistPlayQueue initialCopy = initialPlaylist.snapshotCopy();
            assertTrue(initialCopy.isInitial);
            assertFalse(initialCopy.isComplete());

            final PlaylistPlayQueue completePlaylist = new PlaylistPlayQueue(
                    2, "https://example.com/done", null,
                    makeStreamInfoItems(2), 0);
            final PlaylistPlayQueue completeCopy = completePlaylist.snapshotCopy();
            assertFalse(completeCopy.isInitial);
            assertTrue(completeCopy.isComplete());

            final ListLinkHandler linkHandler = new ListLinkHandler(
                    "https://example.com/channel/videos",
                    "https://example.com/channel/videos",
                    "channel_id", Collections.emptyList(), "");
            final ChannelTabPlayQueue channelQueue = new ChannelTabPlayQueue(
                    3, linkHandler, nextPage, makeStreamInfoItems(4), 2);
            final ChannelTabPlayQueue channelCopy = channelQueue.snapshotCopy();
            assertNotNull(channelCopy);
            assertEquals(3, channelCopy.serviceId);
            assertEquals("https://example.com/channel/videos", channelCopy.baseUrl);
            assertSame(linkHandler, channelCopy.linkHandler);
            assertSame(nextPage, channelCopy.nextPage);
            assertEquals(2, channelCopy.getIndex());
            assertFalse(channelCopy.isInitial);
            assertFalse(channelCopy.isComplete());
        }
    }
}

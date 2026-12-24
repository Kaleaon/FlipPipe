package org.schabi.newpipe.player.playqueue;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.util.List;
import java.util.Objects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

/**
 * Service clean-up tests split out of {@link PlayQueueTest}, which
 * reached checkstyle's 2,000-line file limit.
 */
@SuppressWarnings("checkstyle:HideUtilityClassConstructor")
public class PlayQueueServiceTests {
    public static class KeepOnlyCurrentServiceTests {
        @Test
        public void removesOtherServicesKeepsCurrentService() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Other before", 1),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Same service", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Other after", 2),
                    PlayQueueTest.makeItemWithService("URL_4", "Also same", 0)));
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 0)));
            assertEquals(0, queue.keepOnlyCurrentService());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0)));
            assertEquals(0, queue.keepOnlyCurrentService());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveCurrentServiceTests {
        @Test
        public void removesSameServiceKeepsOtherServices() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Same before", 0),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Other service", 1),
                    PlayQueueTest.makeItemWithService("URL_3", "Same after", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "Also other", 2)));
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 1)));
            assertEquals(0, queue.removeCurrentService());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0)));
            assertEquals(0, queue.removeCurrentService());
            assertEquals(1, queue.size());
        }
    }

    public static class MoveCurrentServiceNextTests {
        @Test
        public void movesSameServiceUpcomingNextKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 1),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Other", 1),
                    PlayQueueTest.makeItemWithService("URL_3", "Same", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "Also other", 2),
                    PlayQueueTest.makeItemWithService("URL_5", "Also same", 0)));
            assertEquals(2, queue.moveCurrentServiceNext());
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Three", 1)));
            assertEquals(0, queue.moveCurrentServiceNext());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void otherServicesOnlyMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 1),
                    PlayQueueTest.makeItemWithService("URL_2", "Three", 2)));
            assertEquals(0, queue.moveCurrentServiceNext());
            assertEquals(3, queue.size());
        }
    }

    public static class MoveCurrentServiceLastTests {
        @Test
        public void movesSameServiceUpcomingLastKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 1),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Same", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Other", 1),
                    PlayQueueTest.makeItemWithService("URL_4", "Also same", 0),
                    PlayQueueTest.makeItemWithService("URL_5", "Also other", 2)));
            assertEquals(2, queue.moveCurrentServiceLast());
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 1),
                    PlayQueueTest.makeItemWithService("URL_2", "Three", 0)));
            assertEquals(0, queue.moveCurrentServiceLast());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void otherServicesOnlyMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 1),
                    PlayQueueTest.makeItemWithService("URL_2", "Three", 2)));
            assertEquals(0, queue.moveCurrentServiceLast());
            assertEquals(3, queue.size());
        }
    }

    public static class SortUpcomingByServiceTests {
        @Test
        public void groupsUpcomingByServiceThenTitleKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 1);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 2),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Beta", 1),
                    PlayQueueTest.makeItemWithService("URL_3", "Zulu", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "Alpha", 1),
                    PlayQueueTest.makeItemWithService("URL_5", "Yankee", 0)));
            assertEquals(4, queue.sortUpcomingByService());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
        }

        @Test
        public void alreadySortedSortsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Alpha", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Beta", 1)));
            assertEquals(0, queue.sortUpcomingByService());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingSortsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 1)));
            assertEquals(0, queue.sortUpcomingByService());
            assertEquals(2, queue.size());
        }
    }

    public static class SortUpcomingByServiceDescendingTests {
        @Test
        public void groupsUpcomingByServiceReverseThenTitleKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 1);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 0),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Beta", 1),
                    PlayQueueTest.makeItemWithService("URL_3", "Zulu", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "Alpha", 1),
                    PlayQueueTest.makeItemWithService("URL_5", "Yankee", 0)));
            assertEquals(4, queue.sortUpcomingByServiceDescending());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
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
        public void alreadySortedSortsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Alpha", 1),
                    PlayQueueTest.makeItemWithService("URL_2", "Beta", 0)));
            assertEquals(0, queue.sortUpcomingByServiceDescending());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingSortsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 1)));
            assertEquals(0, queue.sortUpcomingByServiceDescending());
            assertEquals(2, queue.size());
        }
    }

    public static class SortUpcomingByTypeTests {
        @Test
        public void groupsUpcomingByTypeThenTitleKeepsPlayed() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithType(
                    "URL_1", "Playing", StreamType.VIDEO_STREAM);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Played", StreamType.LIVE_STREAM),
                    playing,
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Beta", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Zulu", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_4", "Alpha", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_5", "Yankee", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_6", "Live", StreamType.LIVE_STREAM)));
            assertEquals(5, queue.sortUpcomingByType());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadySortedSortsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Alpha", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Beta", StreamType.VIDEO_STREAM)));
            assertEquals(0, queue.sortUpcomingByType());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingSortsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Two", StreamType.VIDEO_STREAM)));
            assertEquals(0, queue.sortUpcomingByType());
            assertEquals(2, queue.size());
        }
    }

    public static class SortUpcomingByTypeDescendingTests {
        @Test
        public void groupsUpcomingByTypeReverseThenTitleKeepsPlayed() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithType(
                    "URL_1", "Playing", StreamType.AUDIO_STREAM);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Played", StreamType.AUDIO_STREAM),
                    playing,
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Beta", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Zulu", StreamType.LIVE_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_4", "Alpha", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_5", "Yankee", StreamType.LIVE_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_6", "Alpha", StreamType.AUDIO_STREAM)));
            assertEquals(5, queue.sortUpcomingByTypeDescending());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadySortedSortsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Alpha", StreamType.LIVE_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Beta", StreamType.VIDEO_STREAM)));
            assertEquals(0, queue.sortUpcomingByTypeDescending());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingSortsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Two", StreamType.LIVE_STREAM)));
            assertEquals(0, queue.sortUpcomingByTypeDescending());
            assertEquals(2, queue.size());
        }
    }

    public static class SpreadUpcomingServicesTests {
        @Test
        public void spreadsServiceBlocksKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 1),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Same A", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Same B", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "Other A", 1),
                    PlayQueueTest.makeItemWithService("URL_5", "Same C", 0),
                    PlayQueueTest.makeItemWithService("URL_6", "Other B", 1)));
            assertEquals(5, queue.spreadUpcomingServices());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadySpreadSpreadsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 1),
                    PlayQueueTest.makeItemWithService("URL_2", "Three", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Four", 1)));
            assertEquals(0, queue.spreadUpcomingServices());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingSpreadsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 1)));
            assertEquals(0, queue.spreadUpcomingServices());
            assertEquals(2, queue.size());
        }
    }

    public static class SpreadUpcomingDurationsTests {
        @Test
        public void spreadsDurationBlocksKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithDuration("URL_1", "Playing", 180);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Played", 120),
                    playing,
                    PlayQueueTest.makeItemWithDuration("URL_2", "Same A", 180),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Same B", 180),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Other A", 120),
                    PlayQueueTest.makeItemWithDuration("URL_5", "Same C", 180),
                    PlayQueueTest.makeItemWithDuration("URL_6", "Other B", 120)));
            assertEquals(5, queue.spreadUpcomingDurations());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadySpreadSpreadsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "One", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Two", 120),
                    PlayQueueTest.makeItemWithDuration("URL_2", "Three", 180),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Four", 120)));
            assertEquals(0, queue.spreadUpcomingDurations());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void unknownDurationsAreTheirOwnLength() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Playing", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Live A", 0),
                    PlayQueueTest.makeItemWithDuration("URL_2", "Live B", 0)));
            assertEquals(0, queue.spreadUpcomingDurations());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingSpreadsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "One", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Two", 180)));
            assertEquals(0, queue.spreadUpcomingDurations());
            assertEquals(2, queue.size());
        }
    }

    public static class SpreadUpcomingTitlesTests {
        @Test
        public void spreadsTitleBlocksKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 0),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "song ", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "Other", 0),
                    PlayQueueTest.makeItemWithService("URL_5", "SONG", 0),
                    PlayQueueTest.makeItemWithService("URL_6", "Other", 0)));
            assertEquals(5, queue.spreadUpcomingTitles());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadySpreadSpreadsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Other", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Other", 0)));
            assertEquals(0, queue.spreadUpcomingTitles());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void blankTitlesAreTheirOwnTitle() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "", 0),
                    PlayQueueTest.makeItemWithService("URL_2", " ", 0)));
            assertEquals(0, queue.spreadUpcomingTitles());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingSpreadsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0)));
            assertEquals(0, queue.spreadUpcomingTitles());
            assertEquals(2, queue.size());
        }
    }

    public static class KeepOneTrackPerServiceTests {
        @Test
        public void keepsFirstUpcomingPerServiceCountsCurrent() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 1),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Same service", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Other first", 1),
                    PlayQueueTest.makeItemWithService("URL_4", "Other repeat", 1),
                    PlayQueueTest.makeItemWithService("URL_5", "Third first", 2),
                    PlayQueueTest.makeItemWithService("URL_6", "Third repeat", 2)));
            assertEquals(3, queue.keepOneTrackPerService());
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
        public void alreadyOnePerServiceRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 1),
                    PlayQueueTest.makeItemWithService("URL_2", "Three", 2)));
            assertEquals(0, queue.keepOneTrackPerService());
            assertEquals(3, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0)));
            assertEquals(0, queue.keepOneTrackPerService());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveLongerThanCurrentTests {
        @Test
        public void removesLongerKeepsShorterEqualAndUnknown() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithDuration(
                    "URL_1", "Playing", 180);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Mix before", 3600),
                    playing,
                    PlayQueueTest.makeItemWithDuration("URL_2", "Shorter", 120),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Same length", 180),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Unknown", 0),
                    PlayQueueTest.makeItemWithDuration("URL_5", "Longer", 181)));
            assertEquals(2, queue.removeLongerThanCurrent());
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
        public void unknownCurrentDurationRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Live", 0),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Long", 3600)));
            assertEquals(0, queue.removeLongerThanCurrent());
            assertEquals(2, queue.size());
        }

        @Test
        public void noneLongerRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Playing", 600),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Song", 180)));
            assertEquals(0, queue.removeLongerThanCurrent());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Playing", 180)));
            assertEquals(0, queue.removeLongerThanCurrent());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveShorterThanCurrentTests {
        @Test
        public void removesShorterKeepsLongerEqualAndUnknown() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithDuration(
                    "URL_1", "Playing", 180);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Intro before", 30),
                    playing,
                    PlayQueueTest.makeItemWithDuration("URL_2", "Longer", 3600),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Same length", 180),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Unknown", 0),
                    PlayQueueTest.makeItemWithDuration("URL_5", "Shorter", 179)));
            assertEquals(2, queue.removeShorterThanCurrent());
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
        public void unknownCurrentDurationRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Live", 0),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Short", 30)));
            assertEquals(0, queue.removeShorterThanCurrent());
            assertEquals(2, queue.size());
        }

        @Test
        public void noneShorterRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Playing", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Mix", 3600)));
            assertEquals(0, queue.removeShorterThanCurrent());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Playing", 180)));
            assertEquals(0, queue.removeShorterThanCurrent());
            assertEquals(1, queue.size());
        }
    }
    public static class KeepOneTrackPerDurationTests {
        @Test
        public void keepsFirstUpcomingPerDurationCountsCurrent() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithDuration(
                    "URL_1", "Playing", 180);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Played", 180),
                    playing,
                    PlayQueueTest.makeItemWithDuration("URL_2", "Same length", 180),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Other first", 120),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Other repeat", 120),
                    PlayQueueTest.makeItemWithDuration("URL_5", "Unknown one", 0),
                    PlayQueueTest.makeItemWithDuration("URL_6", "Unknown two", 0),
                    PlayQueueTest.makeItemWithDuration("URL_7", "Third first", 240),
                    PlayQueueTest.makeItemWithDuration("URL_8", "Third repeat", 240)));
            assertEquals(3, queue.keepOneTrackPerDuration());
            assertEquals(6, queue.size());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_7",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
        }

        @Test
        public void alreadyOnePerDurationRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "One", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Two", 120),
                    PlayQueueTest.makeItemWithDuration("URL_2", "Live", 0)));
            assertEquals(0, queue.keepOneTrackPerDuration());
            assertEquals(3, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "One", 180)));
            assertEquals(0, queue.keepOneTrackPerDuration());
            assertEquals(1, queue.size());
        }
    }
    public static class KeepOneTrackPerTypeTests {
        @Test
        public void keepsFirstUpcomingPerTypeCountsCurrent() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithType(
                    "URL_1", "Playing", StreamType.AUDIO_STREAM);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Played audio", StreamType.AUDIO_STREAM),
                    playing,
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Audio repeat", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Video first", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_4", "Video repeat", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_5", "Live first", StreamType.LIVE_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_6", "Live repeat", StreamType.LIVE_STREAM)));
            assertEquals(3, queue.keepOneTrackPerType());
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
        public void alreadyOnePerTypeRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Audio", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Video", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Live", StreamType.LIVE_STREAM)));
            assertEquals(0, queue.keepOneTrackPerType());
            assertEquals(3, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM)));
            assertEquals(0, queue.keepOneTrackPerType());
            assertEquals(1, queue.size());
        }
    }
    public static class KeepOnlyCurrentDurationTests {
        @Test
        public void keepsExactDurationAndUnknownRemovesOthers() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithDuration(
                    "URL_1", "Playing", 180);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Played other", 120),
                    playing,
                    PlayQueueTest.makeItemWithDuration("URL_2", "Same length", 180),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Shorter", 60),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Longer", 3600),
                    PlayQueueTest.makeItemWithDuration("URL_5", "Unknown", 0)));
            assertEquals(3, queue.keepOnlyCurrentDuration());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void unknownCurrentDurationRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Live", 0),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Song", 180)));
            assertEquals(0, queue.keepOnlyCurrentDuration());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Playing", 180)));
            assertEquals(0, queue.keepOnlyCurrentDuration());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveCurrentDurationTests {
        @Test
        public void removesSameDurationKeepsOthersAndUnknown() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithDuration(
                    "URL_1", "Playing", 180);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Played same", 180),
                    playing,
                    PlayQueueTest.makeItemWithDuration("URL_2", "Same length", 180),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Shorter", 60),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Longer", 3600),
                    PlayQueueTest.makeItemWithDuration("URL_5", "Unknown", 0)));
            assertEquals(2, queue.removeCurrentDuration());
            assertEquals(4, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void unknownCurrentDurationRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Live", 0),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Song", 180)));
            assertEquals(0, queue.removeCurrentDuration());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Playing", 180)));
            assertEquals(0, queue.removeCurrentDuration());
            assertEquals(1, queue.size());
        }
    }

    public static class MoveCurrentDurationNextTests {
        @Test
        public void movesSameDurationUpcomingNextKeepsPlayed() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithDuration(
                    "URL_1", "Playing", 180);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Played", 60),
                    playing,
                    PlayQueueTest.makeItemWithDuration("URL_2", "Shorter", 60),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Same", 180),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Unknown", 0),
                    PlayQueueTest.makeItemWithDuration("URL_5", "Also same", 180)));
            assertEquals(2, queue.moveCurrentDurationNext());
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "One", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Two", 180),
                    PlayQueueTest.makeItemWithDuration("URL_2", "Three", 60)));
            assertEquals(0, queue.moveCurrentDurationNext());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void unknownCurrentDurationMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Live", 0),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Song", 180),
                    PlayQueueTest.makeItemWithDuration("URL_2", "Also live", 0)));
            assertEquals(0, queue.moveCurrentDurationNext());
            assertEquals(3, queue.size());
        }
    }
    public static class MoveCurrentDurationLastTests {
        @Test
        public void movesSameDurationUpcomingLastKeepsPlayed() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithDuration(
                    "URL_1", "Playing", 180);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Played", 60),
                    playing,
                    PlayQueueTest.makeItemWithDuration("URL_2", "Same", 180),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Shorter", 60),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Also same", 180),
                    PlayQueueTest.makeItemWithDuration("URL_5", "Unknown", 0)));
            assertEquals(2, queue.moveCurrentDurationLast());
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "One", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Two", 60),
                    PlayQueueTest.makeItemWithDuration("URL_2", "Three", 180)));
            assertEquals(0, queue.moveCurrentDurationLast());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void unknownCurrentDurationMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Live", 0),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Song", 180),
                    PlayQueueTest.makeItemWithDuration("URL_2", "Also live", 0)));
            assertEquals(0, queue.moveCurrentDurationLast());
            assertEquals(3, queue.size());
        }
    }
    public static class KeepOnlyCurrentTitleTests {
        @Test
        public void keepsSameTitleAndBlankRemovesOthers() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played other", 0),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", " song ", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Other", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "SONG", 0),
                    PlayQueueTest.makeItemWithService("URL_5", "", 0)));
            assertEquals(2, queue.keepOnlyCurrentTitle());
            assertEquals(4, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void blankCurrentTitleRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", " ", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0)));
            assertEquals(0, queue.keepOnlyCurrentTitle());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0)));
            assertEquals(0, queue.keepOnlyCurrentTitle());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveCurrentTitleTests {
        @Test
        public void removesSameTitleKeepsOthersAndBlank() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played other", 0),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", " song ", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Other", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "SONG", 0),
                    PlayQueueTest.makeItemWithService("URL_5", "", 0)));
            assertEquals(2, queue.removeCurrentTitle());
            assertEquals(4, queue.size());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void blankCurrentTitleRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", " ", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0)));
            assertEquals(0, queue.removeCurrentTitle());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0)));
            assertEquals(0, queue.removeCurrentTitle());
            assertEquals(1, queue.size());
        }
    }

    public static class KeepOnlyCurrentTypeTests {
        @Test
        public void keepsSameTypeRemovesOthers() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithType(
                    "URL_1", "Playing", StreamType.AUDIO_STREAM);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Played video", StreamType.VIDEO_STREAM),
                    playing,
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Audio two", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Video", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_4", "Live", StreamType.LIVE_STREAM)));
            assertEquals(3, queue.keepOnlyCurrentType());
            assertEquals(2, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void sameTypeOnlyRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Two", StreamType.AUDIO_STREAM)));
            assertEquals(0, queue.keepOnlyCurrentType());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM)));
            assertEquals(0, queue.keepOnlyCurrentType());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveCurrentTypeTests {
        @Test
        public void removesSameTypeKeepsOthers() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithType(
                    "URL_1", "Playing", StreamType.AUDIO_STREAM);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Played audio", StreamType.AUDIO_STREAM),
                    playing,
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Audio two", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Video", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_4", "Live", StreamType.LIVE_STREAM)));
            assertEquals(2, queue.removeCurrentType());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void otherTypesOnlyRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Two", StreamType.VIDEO_STREAM)));
            assertEquals(0, queue.removeCurrentType());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM)));
            assertEquals(0, queue.removeCurrentType());
            assertEquals(1, queue.size());
        }
    }

    public static class MoveCurrentTitleNextTests {
        @Test
        public void movesSameTitleUpcomingNextKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 0),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Other", 0),
                    PlayQueueTest.makeItemWithService("URL_3", " song ", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "", 0),
                    PlayQueueTest.makeItemWithService("URL_5", "SONG", 0)));
            assertEquals(2, queue.moveCurrentTitleNext());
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "song", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Other", 0)));
            assertEquals(0, queue.moveCurrentTitleNext());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void blankCurrentTitleMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", " ", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "", 0)));
            assertEquals(0, queue.moveCurrentTitleNext());
            assertEquals(3, queue.size());
        }
    }
    public static class MoveCurrentTitleLastTests {
        @Test
        public void movesSameTitleUpcomingLastKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 0),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", " song ", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Other", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "SONG", 0),
                    PlayQueueTest.makeItemWithService("URL_5", "", 0)));
            assertEquals(2, queue.moveCurrentTitleLast());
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Other", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "song", 0)));
            assertEquals(0, queue.moveCurrentTitleLast());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void blankCurrentTitleMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", " ", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "", 0)));
            assertEquals(0, queue.moveCurrentTitleLast());
            assertEquals(3, queue.size());
        }
    }

    public static class MoveCurrentTypeNextTests {
        @Test
        public void movesSameTypeUpcomingNextKeepsPlayed() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithType(
                    "URL_1", "Playing", StreamType.AUDIO_STREAM);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Played", StreamType.VIDEO_STREAM),
                    playing,
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Video", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Audio one", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_4", "Live", StreamType.LIVE_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_5", "Audio two", StreamType.AUDIO_STREAM)));
            assertEquals(2, queue.moveCurrentTypeNext());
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Playing", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Audio", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Video", StreamType.VIDEO_STREAM)));
            assertEquals(0, queue.moveCurrentTypeNext());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void noMatchingTypeMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Playing", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Video", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Live", StreamType.LIVE_STREAM)));
            assertEquals(0, queue.moveCurrentTypeNext());
            assertEquals(3, queue.size());
        }
    }

    public static class MoveCurrentTypeLastTests {
        @Test
        public void movesSameTypeUpcomingLastKeepsPlayed() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithType(
                    "URL_1", "Playing", StreamType.AUDIO_STREAM);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Played", StreamType.VIDEO_STREAM),
                    playing,
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Audio one", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Video", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_4", "Audio two", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_5", "Live", StreamType.LIVE_STREAM)));
            assertEquals(2, queue.moveCurrentTypeLast());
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
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Playing", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Video", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Audio", StreamType.AUDIO_STREAM)));
            assertEquals(0, queue.moveCurrentTypeLast());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void noMatchingTypeMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Playing", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Video", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Live", StreamType.LIVE_STREAM)));
            assertEquals(0, queue.moveCurrentTypeLast());
            assertEquals(3, queue.size());
        }
    }

    public static class GroupUpcomingArtistsTests {
        @Test
        public void groupsArtistBlocksKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithArtist("URL_1", "Playing", "Alpha");
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Played", "Beta"),
                    playing,
                    PlayQueueTest.makeItemWithArtist("URL_2", "One", "Beta"),
                    PlayQueueTest.makeItemWithArtist("URL_3", "Two", "alpha"),
                    PlayQueueTest.makeItemWithArtist("URL_4", "Three", "Beta"),
                    PlayQueueTest.makeItemWithArtist("URL_5", "Four", "Gamma"),
                    PlayQueueTest.makeItemWithArtist("URL_6", "Five", "Alpha")));
            assertEquals(5, queue.groupUpcomingArtists());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadyGroupedGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Song", "Alpha"),
                    PlayQueueTest.makeItemWithArtist("URL_1", "One", "Beta"),
                    PlayQueueTest.makeItemWithArtist("URL_2", "Two", "Beta"),
                    PlayQueueTest.makeItemWithArtist("URL_3", "Three", "Gamma")));
            assertEquals(0, queue.groupUpcomingArtists());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void unknownArtistsAreTheirOwnGroup() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Song", "Alpha"),
                    PlayQueueTest.makeItemWithArtist("URL_1", "One", ""),
                    PlayQueueTest.makeItemWithArtist("URL_2", "Two", "Beta"),
                    PlayQueueTest.makeItemWithArtist("URL_3", "Three", ""),
                    PlayQueueTest.makeItemWithArtist("URL_4", "Four", "Beta")));
            assertEquals(4, queue.groupUpcomingArtists());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void singleUpcomingGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Song", "Alpha"),
                    PlayQueueTest.makeItemWithArtist("URL_1", "One", "Beta")));
            assertEquals(0, queue.groupUpcomingArtists());
            assertEquals(2, queue.size());
        }
    }

    public static class GroupUpcomingServicesTests {
        @Test
        public void groupsServiceBlocksKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 1),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "One", 1),
                    PlayQueueTest.makeItemWithService("URL_3", "Two", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "Three", 1),
                    PlayQueueTest.makeItemWithService("URL_5", "Four", 2),
                    PlayQueueTest.makeItemWithService("URL_6", "Five", 0)));
            assertEquals(5, queue.groupUpcomingServices());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadyGroupedGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "One", 1),
                    PlayQueueTest.makeItemWithService("URL_2", "Two", 1),
                    PlayQueueTest.makeItemWithService("URL_3", "Three", 2)));
            assertEquals(0, queue.groupUpcomingServices());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "One", 1)));
            assertEquals(0, queue.groupUpcomingServices());
            assertEquals(2, queue.size());
        }
    }

    public static class GroupUpcomingDurationsTests {
        @Test
        public void groupsDurationBlocksKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithDuration("URL_1", "Playing", 180);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Played", 120),
                    playing,
                    PlayQueueTest.makeItemWithDuration("URL_2", "One", 120),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Two", 180),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Three", 120),
                    PlayQueueTest.makeItemWithDuration("URL_5", "Four", 240),
                    PlayQueueTest.makeItemWithDuration("URL_6", "Five", 180)));
            assertEquals(5, queue.groupUpcomingDurations());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadyGroupedGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Song", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "One", 120),
                    PlayQueueTest.makeItemWithDuration("URL_2", "Two", 120),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Three", 240)));
            assertEquals(0, queue.groupUpcomingDurations());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void unknownDurationsAreTheirOwnGroup() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "Song", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Live A", 0),
                    PlayQueueTest.makeItemWithDuration("URL_2", "One", 120),
                    PlayQueueTest.makeItemWithDuration("URL_3", "Live B", 0),
                    PlayQueueTest.makeItemWithDuration("URL_4", "Two", 120)));
            assertEquals(4, queue.groupUpcomingDurations());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void singleUpcomingGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithDuration("URL_0", "One", 180),
                    PlayQueueTest.makeItemWithDuration("URL_1", "Two", 120)));
            assertEquals(0, queue.groupUpcomingDurations());
            assertEquals(2, queue.size());
        }
    }

    public static class GroupUpcomingTitlesTests {
        @Test
        public void groupsTitleBlocksKeepsPlayed() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Played", 0),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Other", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "song ", 0),
                    PlayQueueTest.makeItemWithService("URL_5", "Third", 0),
                    PlayQueueTest.makeItemWithService("URL_6", "SONG", 0)));
            assertEquals(5, queue.groupUpcomingTitles());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadyGroupedGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "one", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Two", 0)));
            assertEquals(0, queue.groupUpcomingTitles());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void blankTitlesAreTheirOwnGroup() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Song", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_3", " ", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "one", 0)));
            assertEquals(4, queue.groupUpcomingTitles());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void singleUpcomingGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 0)));
            assertEquals(0, queue.groupUpcomingTitles());
            assertEquals(2, queue.size());
        }
    }

    public static class GroupUpcomingTypesTests {
        @Test
        public void groupsTypeBlocksKeepsPlayed() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithType(
                    "URL_1", "Playing", StreamType.VIDEO_STREAM);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Played", StreamType.AUDIO_STREAM),
                    playing,
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Audio one", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Video one", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_4", "Audio two", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_5", "Live one", StreamType.LIVE_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_6", "Video two", StreamType.VIDEO_STREAM)));
            assertEquals(5, queue.groupUpcomingTypes());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadyGroupedGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Playing", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Audio one", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Audio two", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Video one", StreamType.VIDEO_STREAM)));
            assertEquals(0, queue.groupUpcomingTypes());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingGroupsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Two", StreamType.VIDEO_STREAM)));
            assertEquals(0, queue.groupUpcomingTypes());
            assertEquals(2, queue.size());
        }
    }

    public static class SpreadUpcomingTypesTests {
        @Test
        public void spreadsTypeBlocksKeepsPlayed() {
            final PlayQueueItem playing = PlayQueueTest.makeItemWithType(
                    "URL_1", "Playing", StreamType.VIDEO_STREAM);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Played", StreamType.AUDIO_STREAM),
                    playing,
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Video one", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Video two", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_4", "Audio one", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_5", "Video three", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_6", "Audio two", StreamType.AUDIO_STREAM)));
            assertEquals(5, queue.spreadUpcomingTypes());
            assertEquals(1, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_0",
                    Objects.requireNonNull(queue.getItem(0)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_6",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("URL_3",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
            assertEquals("URL_5",
                    Objects.requireNonNull(queue.getItem(6)).getUrl());
        }

        @Test
        public void alreadySpreadSpreadsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "Playing", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Audio one", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_2", "Video one", StreamType.VIDEO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_3", "Audio two", StreamType.AUDIO_STREAM)));
            assertEquals(0, queue.spreadUpcomingTypes());
            assertEquals("URL_1",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
        }

        @Test
        public void singleUpcomingSpreadsNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithType(
                            "URL_0", "One", StreamType.AUDIO_STREAM),
                    PlayQueueTest.makeItemWithType(
                            "URL_1", "Two", StreamType.AUDIO_STREAM)));
            assertEquals(0, queue.spreadUpcomingTypes());
            assertEquals(2, queue.size());
        }
    }

    public static class RemoveAutoQueuedTracksTests {
        private static PlayQueueItem autoQueued(final String url, final String title) {
            final PlayQueueItem item =
                    PlayQueueTest.makeItemWithService(url, title, 0);
            item.setAutoQueued(true);
            return item;
        }

        @Test
        public void removesAutoQueuedKeepsChosenAndPlaying() {
            final PlayQueueItem playing = autoQueued("URL_1", "Playing");
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    autoQueued("URL_0", "Auto before"),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Chosen", 0),
                    autoQueued("URL_3", "Auto after"),
                    PlayQueueTest.makeItemWithService("URL_4", "Also chosen", 0)));
            assertEquals(2, queue.removeAutoQueuedTracks());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void chosenOnlyRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 0)));
            assertEquals(0, queue.removeAutoQueuedTracks());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    autoQueued("URL_0", "One")));
            assertEquals(0, queue.removeAutoQueuedTracks());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveChosenTracksTests {
        private static PlayQueueItem autoQueued(final String url, final String title) {
            final PlayQueueItem item =
                    PlayQueueTest.makeItemWithService(url, title, 0);
            item.setAutoQueued(true);
            return item;
        }

        @Test
        public void removesChosenKeepsAutoQueuedAndPlaying() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Chosen before", 0),
                    playing,
                    autoQueued("URL_2", "Auto"),
                    PlayQueueTest.makeItemWithService("URL_3", "Chosen after", 0),
                    autoQueued("URL_4", "Also auto")));
            assertEquals(2, queue.removeChosenTracks());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void autoQueuedOnlyRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    autoQueued("URL_0", "One"),
                    autoQueued("URL_1", "Two")));
            assertEquals(0, queue.removeChosenTracks());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0)));
            assertEquals(0, queue.removeChosenTracks());
            assertEquals(1, queue.size());
        }
    }
    public static class RemoveLocalTracksTests {
        @Test
        public void removesLocalKeepsStreamedAndPlaying() {
            final PlayQueueItem playing =
                    PlayQueueItem.createLocal("Playing", "file:///playing.mp3", 60, null);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueItem.createLocal("Before", "file:///before.mp3", 60, null),
                    playing,
                    PlayQueueTest.makeItemWithService("URL_2", "Streamed", 0),
                    PlayQueueItem.createLocal("After", "file:///after.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_4", "Also streamed", 0)));
            assertEquals(2, queue.removeLocalTracks());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("URL_2",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void streamedOnlyRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Two", 0)));
            assertEquals(0, queue.removeLocalTracks());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueItem.createLocal("One", "file:///one.mp3", 60, null)));
            assertEquals(0, queue.removeLocalTracks());
            assertEquals(1, queue.size());
        }
    }

    public static class RemoveStreamedTracksTests {
        @Test
        public void removesStreamedKeepsLocalAndPlaying() {
            final PlayQueueItem playing =
                    PlayQueueTest.makeItemWithService("URL_1", "Playing", 0);
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Before", 0),
                    playing,
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_3", "After", 0),
                    PlayQueueItem.createLocal("Also local", "file:///also.mp3", 60, null)));
            assertEquals(2, queue.removeStreamedTracks());
            assertEquals(3, queue.size());
            assertEquals(0, queue.getIndex());
            assertSame(playing, queue.getItem());
            assertEquals("file:///local.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///also.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
        }

        @Test
        public void localOnlyRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueItem.createLocal("One", "file:///one.mp3", 60, null),
                    PlayQueueItem.createLocal("Two", "file:///two.mp3", 60, null)));
            assertEquals(0, queue.removeStreamedTracks());
            assertEquals(2, queue.size());
        }

        @Test
        public void singleTrackRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "One", 0)));
            assertEquals(0, queue.removeStreamedTracks());
            assertEquals(1, queue.size());
        }
    }

    public static class MoveLocalTracksNextTests {
        @Test
        public void movesLocalAheadOfStreamedKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Streamed", 0),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_3", "Also streamed", 0),
                    PlayQueueItem.createLocal("Also local", "file:///also.mp3", 60, null)));
            assertEquals(2, queue.moveLocalTracksNext());
            assertEquals("file:///local.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///also.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_2", "Streamed", 0)));
            assertEquals(0, queue.moveLocalTracksNext());
        }

        @Test
        public void noLocalMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Streamed", 0)));
            assertEquals(0, queue.moveLocalTracksNext());
        }
    }
}

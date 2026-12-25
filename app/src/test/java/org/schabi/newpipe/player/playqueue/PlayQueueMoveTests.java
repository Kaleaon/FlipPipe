package org.schabi.newpipe.player.playqueue;

import org.junit.Test;

import java.util.List;
import java.util.Objects;

import static org.junit.Assert.assertEquals;

/**
 * Queue reorder tests split out of {@link PlayQueueServiceTests},
 * which reached checkstyle's 2,000-line file limit.
 */
@SuppressWarnings("checkstyle:HideUtilityClassConstructor")
public class PlayQueueMoveTests {
    public static class MoveStreamedTracksNextTests {
        @Test
        public void movesStreamedAheadOfLocalKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueItem.createLocal("Playing", "file:///playing.mp3", 60, null),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_2", "Streamed", 0),
                    PlayQueueItem.createLocal("Also local", "file:///also.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_4", "Also streamed", 0)));
            assertEquals(2, queue.moveStreamedTracksNext());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///local.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///also.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueItem.createLocal("Playing", "file:///playing.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_1", "Streamed", 0),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null)));
            assertEquals(0, queue.moveStreamedTracksNext());
        }

        @Test
        public void noStreamedMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueItem.createLocal("Playing", "file:///playing.mp3", 60, null),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null)));
            assertEquals(0, queue.moveStreamedTracksNext());
        }
    }

    public static class MoveLocalTracksLastTests {
        @Test
        public void movesLocalBehindStreamedKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_2", "Streamed", 0),
                    PlayQueueItem.createLocal("Also local", "file:///also.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_4", "Also streamed", 0)));
            assertEquals(2, queue.moveLocalTracksLast());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///local.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///also.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Streamed", 0),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null)));
            assertEquals(0, queue.moveLocalTracksLast());
        }

        @Test
        public void noLocalMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Streamed", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Also streamed", 0)));
            assertEquals(0, queue.moveLocalTracksLast());
        }
    }
    public static class MoveStreamedTracksLastTests {
        @Test
        public void movesStreamedBehindLocalKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueItem.createLocal("Playing", "file:///playing.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_1", "Streamed", 0),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_3", "Also streamed", 0),
                    PlayQueueItem.createLocal("Also local", "file:///also.mp3", 60, null)));
            assertEquals(2, queue.moveStreamedTracksLast());
            assertEquals("file:///local.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///also.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueItem.createLocal("Playing", "file:///playing.mp3", 60, null),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null),
                    PlayQueueTest.makeItemWithService("URL_2", "Streamed", 0)));
            assertEquals(0, queue.moveStreamedTracksLast());
        }

        @Test
        public void noStreamedMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueItem.createLocal("Playing", "file:///playing.mp3", 60, null),
                    PlayQueueItem.createLocal("Local", "file:///local.mp3", 60, null),
                    PlayQueueItem.createLocal("Also local", "file:///also.mp3", 60, null)));
            assertEquals(0, queue.moveStreamedTracksLast());
        }
    }

    public static class MoveChosenTracksNextTests {
        private static PlayQueueItem autoItem(final String url, final String title) {
            final PlayQueueItem item = PlayQueueTest.makeItemWithService(url, title, 0);
            item.setAutoQueued(true);
            return item;
        }

        @Test
        public void movesChosenAheadOfAutoQueuedKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    autoItem("URL_1", "Auto"),
                    PlayQueueTest.makeItemWithService("URL_2", "Chosen", 0),
                    autoItem("URL_3", "Also auto"),
                    PlayQueueTest.makeItemWithService("URL_4", "Also chosen", 0)));
            assertEquals(2, queue.moveChosenTracksNext());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Chosen", 0),
                    autoItem("URL_2", "Auto")));
            assertEquals(0, queue.moveChosenTracksNext());
        }

        @Test
        public void noChosenMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    autoItem("URL_1", "Auto"),
                    autoItem("URL_2", "Also auto")));
            assertEquals(0, queue.moveChosenTracksNext());
        }
    }

    public static class MoveChosenTracksLastTests {
        private static PlayQueueItem autoItem(final String url, final String title) {
            final PlayQueueItem item = PlayQueueTest.makeItemWithService(url, title, 0);
            item.setAutoQueued(true);
            return item;
        }

        @Test
        public void movesChosenBehindAutoQueuedKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Chosen", 0),
                    autoItem("URL_2", "Auto"),
                    PlayQueueTest.makeItemWithService("URL_3", "Also chosen", 0),
                    autoItem("URL_4", "Also auto")));
            assertEquals(2, queue.moveChosenTracksLast());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    autoItem("URL_1", "Auto"),
                    PlayQueueTest.makeItemWithService("URL_2", "Chosen", 0)));
            assertEquals(0, queue.moveChosenTracksLast());
        }

        @Test
        public void noChosenMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    autoItem("URL_1", "Auto"),
                    autoItem("URL_2", "Also auto")));
            assertEquals(0, queue.moveChosenTracksLast());
        }
    }

    public static class MoveAutoQueuedTracksNextTests {
        private static PlayQueueItem autoItem(final String url, final String title) {
            final PlayQueueItem item = PlayQueueTest.makeItemWithService(url, title, 0);
            item.setAutoQueued(true);
            return item;
        }

        @Test
        public void movesAutoQueuedAheadOfChosenKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Chosen", 0),
                    autoItem("URL_2", "Auto"),
                    PlayQueueTest.makeItemWithService("URL_3", "Also chosen", 0),
                    autoItem("URL_4", "Also auto")));
            assertEquals(2, queue.moveAutoQueuedTracksNext());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    autoItem("URL_1", "Auto"),
                    PlayQueueTest.makeItemWithService("URL_2", "Chosen", 0)));
            assertEquals(0, queue.moveAutoQueuedTracksNext());
        }

        @Test
        public void noAutoQueuedMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Chosen", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Also chosen", 0)));
            assertEquals(0, queue.moveAutoQueuedTracksNext());
        }
    }

    public static class MoveAutoQueuedTracksLastTests {
        private static PlayQueueItem autoItem(final String url, final String title) {
            final PlayQueueItem item = PlayQueueTest.makeItemWithService(url, title, 0);
            item.setAutoQueued(true);
            return item;
        }

        @Test
        public void movesAutoQueuedBehindChosenKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    autoItem("URL_1", "Auto"),
                    PlayQueueTest.makeItemWithService("URL_2", "Chosen", 0),
                    autoItem("URL_3", "Also auto"),
                    PlayQueueTest.makeItemWithService("URL_4", "Also chosen", 0)));
            assertEquals(2, queue.moveAutoQueuedTracksLast());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Chosen", 0),
                    autoItem("URL_2", "Auto")));
            assertEquals(0, queue.moveAutoQueuedTracksLast());
        }

        @Test
        public void noAutoQueuedMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Chosen", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Also chosen", 0)));
            assertEquals(0, queue.moveAutoQueuedTracksLast());
        }
    }

    public static class MoveShortTracksNextTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesShortAheadOfLongerKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///long.mp3", 240),
                    item("file:///short.mp3", 30),
                    item("file:///live.mp3", 0),
                    item("file:///also-short.mp3", 45)));
            assertEquals(2, queue.moveShortTracksNext());
            assertEquals("file:///short.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///also-short.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///long.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///short.mp3", 30),
                    item("file:///long.mp3", 240)));
            assertEquals(0, queue.moveShortTracksNext());
        }

        @Test
        public void noShortMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///long.mp3", 240),
                    item("file:///also-long.mp3", 300)));
            assertEquals(0, queue.moveShortTracksNext());
        }
    }

    public static class MoveShortTracksLastTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesShortBehindLongerKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///short.mp3", 30),
                    item("file:///long.mp3", 240),
                    item("file:///also-short.mp3", 45),
                    item("file:///live.mp3", 0)));
            assertEquals(2, queue.moveShortTracksLast());
            assertEquals("file:///long.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///short.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///also-short.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///long.mp3", 240),
                    item("file:///short.mp3", 30)));
            assertEquals(0, queue.moveShortTracksLast());
        }

        @Test
        public void noShortMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///long.mp3", 240),
                    item("file:///also-long.mp3", 300)));
            assertEquals(0, queue.moveShortTracksLast());
        }
    }

    public static class MoveLongTracksNextTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesLongAheadOfShorterKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 240),
                    item("file:///mix.mp3", 3600),
                    item("file:///live.mp3", 0),
                    item("file:///album.mp3", 1800)));
            assertEquals(2, queue.moveLongTracksNext());
            assertEquals("file:///mix.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///album.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///song.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///mix.mp3", 3600),
                    item("file:///song.mp3", 240)));
            assertEquals(0, queue.moveLongTracksNext());
        }

        @Test
        public void noLongMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 240),
                    item("file:///live.mp3", 0)));
            assertEquals(0, queue.moveLongTracksNext());
        }
    }

    public static class MoveLongTracksLastTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesLongBehindShorterKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///mix.mp3", 3600),
                    item("file:///song.mp3", 240),
                    item("file:///album.mp3", 1800),
                    item("file:///live.mp3", 0)));
            assertEquals(2, queue.moveLongTracksLast());
            assertEquals("file:///song.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///mix.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///album.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 240),
                    item("file:///mix.mp3", 3600)));
            assertEquals(0, queue.moveLongTracksLast());
        }

        @Test
        public void noLongMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 240),
                    item("file:///live.mp3", 0)));
            assertEquals(0, queue.moveLongTracksLast());
        }
    }

    public static class MoveLiveTracksNextTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesLiveAheadOfOthersKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 240),
                    item("file:///live1.mp3", 0),
                    item("file:///mix.mp3", 3600),
                    item("file:///live2.mp3", -1)));
            assertEquals(2, queue.moveLiveTracksNext());
            assertEquals("file:///live1.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///live2.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///song.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///mix.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///live.mp3", 0),
                    item("file:///song.mp3", 240)));
            assertEquals(0, queue.moveLiveTracksNext());
        }

        @Test
        public void noLiveMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 240),
                    item("file:///mix.mp3", 3600)));
            assertEquals(0, queue.moveLiveTracksNext());
        }
    }

    public static class MoveLiveTracksLastTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesLiveBehindOthersKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///live1.mp3", 0),
                    item("file:///song.mp3", 240),
                    item("file:///live2.mp3", -1),
                    item("file:///mix.mp3", 3600)));
            assertEquals(2, queue.moveLiveTracksLast());
            assertEquals("file:///song.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///mix.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///live1.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///live2.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 240),
                    item("file:///live.mp3", 0)));
            assertEquals(0, queue.moveLiveTracksLast());
        }

        @Test
        public void noLiveMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 240),
                    item("file:///mix.mp3", 3600)));
            assertEquals(0, queue.moveLiveTracksLast());
        }
    }

    public static class MoveLongerThanCurrentNextTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesLongerAheadOfOthersKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 120),
                    item("file:///mix1.mp3", 3600),
                    item("file:///live.mp3", 0),
                    item("file:///mix2.mp3", 600)));
            assertEquals(2, queue.moveLongerThanCurrentNext());
            assertEquals("file:///mix1.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///mix2.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///song.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///mix.mp3", 3600),
                    item("file:///song.mp3", 120)));
            assertEquals(0, queue.moveLongerThanCurrentNext());
        }

        @Test
        public void unknownPlayingDurationMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 0),
                    item("file:///song.mp3", 120),
                    item("file:///mix.mp3", 3600)));
            assertEquals(0, queue.moveLongerThanCurrentNext());
        }
    }

    public static class MoveLongerThanCurrentLastTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesLongerBehindOthersKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///mix1.mp3", 3600),
                    item("file:///song.mp3", 120),
                    item("file:///live.mp3", 0),
                    item("file:///mix2.mp3", 600)));
            assertEquals(2, queue.moveLongerThanCurrentLast());
            assertEquals("file:///song.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///mix1.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///mix2.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 120),
                    item("file:///mix.mp3", 3600)));
            assertEquals(0, queue.moveLongerThanCurrentLast());
        }

        @Test
        public void unknownPlayingDurationMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 0),
                    item("file:///mix.mp3", 3600),
                    item("file:///song.mp3", 120)));
            assertEquals(0, queue.moveLongerThanCurrentLast());
        }
    }

    public static class MoveShorterThanCurrentNextTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesShorterAheadOfOthersKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///mix.mp3", 3600),
                    item("file:///song1.mp3", 120),
                    item("file:///live.mp3", 0),
                    item("file:///song2.mp3", 60)));
            assertEquals(2, queue.moveShorterThanCurrentNext());
            assertEquals("file:///song1.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///song2.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///mix.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song.mp3", 120),
                    item("file:///mix.mp3", 3600)));
            assertEquals(0, queue.moveShorterThanCurrentNext());
        }

        @Test
        public void unknownPlayingDurationMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 0),
                    item("file:///mix.mp3", 3600),
                    item("file:///song.mp3", 120)));
            assertEquals(0, queue.moveShorterThanCurrentNext());
        }
    }

    public static class MoveShorterThanCurrentLastTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesShorterBehindOthersKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///song1.mp3", 120),
                    item("file:///mix.mp3", 3600),
                    item("file:///live.mp3", 0),
                    item("file:///song2.mp3", 60)));
            assertEquals(2, queue.moveShorterThanCurrentLast());
            assertEquals("file:///mix.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///song1.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///song2.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///mix.mp3", 3600),
                    item("file:///song.mp3", 120)));
            assertEquals(0, queue.moveShorterThanCurrentLast());
        }

        @Test
        public void unknownPlayingDurationMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 0),
                    item("file:///song.mp3", 120),
                    item("file:///mix.mp3", 3600)));
            assertEquals(0, queue.moveShorterThanCurrentLast());
        }
    }

    public static class MoveOtherArtistsNextTests {
        @Test
        public void movesOtherArtistsAheadOfCurrentKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Playing", "Artist A"),
                    PlayQueueTest.makeItemWithArtist("URL_1", "Same", "Artist A"),
                    PlayQueueTest.makeItemWithArtist("URL_2", "Other", "Artist B"),
                    PlayQueueTest.makeItemWithArtist("URL_3", "Also same", "artist a"),
                    PlayQueueTest.makeItemWithArtist("URL_4", "Unknown", "")));
            assertEquals(2, queue.moveOtherArtistsNext());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Playing", "Artist A"),
                    PlayQueueTest.makeItemWithArtist("URL_1", "Other", "Artist B"),
                    PlayQueueTest.makeItemWithArtist("URL_2", "Same", "Artist A")));
            assertEquals(0, queue.moveOtherArtistsNext());
        }

        @Test
        public void unknownPlayingArtistMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Playing", ""),
                    PlayQueueTest.makeItemWithArtist("URL_1", "Same", ""),
                    PlayQueueTest.makeItemWithArtist("URL_2", "Other", "Artist B")));
            assertEquals(0, queue.moveOtherArtistsNext());
        }
    }
    public static class MoveOtherArtistsLastTests {
        @Test
        public void movesOtherArtistsBehindCurrentKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Playing", "Artist A"),
                    PlayQueueTest.makeItemWithArtist("URL_1", "Other", "Artist B"),
                    PlayQueueTest.makeItemWithArtist("URL_2", "Same", "Artist A"),
                    PlayQueueTest.makeItemWithArtist("URL_3", "Unknown", ""),
                    PlayQueueTest.makeItemWithArtist("URL_4", "Also same", "artist a")));
            assertEquals(2, queue.moveOtherArtistsLast());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Playing", "Artist A"),
                    PlayQueueTest.makeItemWithArtist("URL_1", "Same", "Artist A"),
                    PlayQueueTest.makeItemWithArtist("URL_2", "Other", "Artist B")));
            assertEquals(0, queue.moveOtherArtistsLast());
        }

        @Test
        public void unknownPlayingArtistMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithArtist("URL_0", "Playing", ""),
                    PlayQueueTest.makeItemWithArtist("URL_1", "Other", "Artist B"),
                    PlayQueueTest.makeItemWithArtist("URL_2", "Same", "")));
            assertEquals(0, queue.moveOtherArtistsLast());
        }
    }

    public static class MoveOtherServicesNextTests {
        @Test
        public void movesOtherServicesAheadOfCurrentKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Same", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Other", 1),
                    PlayQueueTest.makeItemWithService("URL_3", "Also same", 0),
                    PlayQueueTest.makeItemWithService("URL_4", "Also other", 2)));
            assertEquals(2, queue.moveOtherServicesNext());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Other", 1),
                    PlayQueueTest.makeItemWithService("URL_2", "Same", 0)));
            assertEquals(0, queue.moveOtherServicesNext());
        }

        @Test
        public void noOtherServiceMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Same", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Also same", 0)));
            assertEquals(0, queue.moveOtherServicesNext());
        }
    }
    public static class MoveOtherServicesLastTests {
        @Test
        public void movesOtherServicesBehindCurrentKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Other", 1),
                    PlayQueueTest.makeItemWithService("URL_2", "Same", 0),
                    PlayQueueTest.makeItemWithService("URL_3", "Also other", 2),
                    PlayQueueTest.makeItemWithService("URL_4", "Also same", 0)));
            assertEquals(2, queue.moveOtherServicesLast());
            assertEquals("URL_2", Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("URL_4", Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("URL_1", Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("URL_3", Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Same", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Other", 1)));
            assertEquals(0, queue.moveOtherServicesLast());
        }

        @Test
        public void noOtherServiceMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    PlayQueueTest.makeItemWithService("URL_0", "Playing", 0),
                    PlayQueueTest.makeItemWithService("URL_1", "Same", 0),
                    PlayQueueTest.makeItemWithService("URL_2", "Also same", 0)));
            assertEquals(0, queue.moveOtherServicesLast());
        }
    }

    public static class MoveMediumTracksNextTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesMediumAheadOfShortLongAndLiveKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///short.mp3", 30),
                    item("file:///medium.mp3", 60),
                    item("file:///long.mp3", 601),
                    item("file:///also-medium.mp3", 600),
                    item("file:///live.mp3", 0)));
            assertEquals(2, queue.moveMediumTracksNext());
            assertEquals("file:///medium.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///also-medium.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///short.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///long.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///medium.mp3", 240),
                    item("file:///short.mp3", 30)));
            assertEquals(0, queue.moveMediumTracksNext());
        }

        @Test
        public void noMediumMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///short.mp3", 30),
                    item("file:///long.mp3", 900)));
            assertEquals(0, queue.moveMediumTracksNext());
        }
    }

    public static class MoveMediumTracksLastTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void movesMediumBehindShortLongAndLiveKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///medium.mp3", 60),
                    item("file:///short.mp3", 30),
                    item("file:///also-medium.mp3", 600),
                    item("file:///long.mp3", 601),
                    item("file:///live.mp3", 0)));
            assertEquals(2, queue.moveMediumTracksLast());
            assertEquals("file:///short.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///long.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///medium.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
            assertEquals("file:///also-medium.mp3",
                    Objects.requireNonNull(queue.getItem(5)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///short.mp3", 30),
                    item("file:///medium.mp3", 240)));
            assertEquals(0, queue.moveMediumTracksLast());
        }

        @Test
        public void noMediumMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///short.mp3", 30),
                    item("file:///long.mp3", 900)));
            assertEquals(0, queue.moveMediumTracksLast());
        }
    }

    public static class MoveFailedTracksLastTests {
        private static PlayQueueItem item(final String url, final boolean failed) {
            final PlayQueueItem item = PlayQueueItem.createLocal(url, url, 180, null);
            if (failed) {
                item.setError(new RuntimeException("failed to load"));
            }
            return item;
        }

        @Test
        public void movesFailedBehindLoadableKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", false),
                    item("file:///failed.mp3", true),
                    item("file:///ok.mp3", false),
                    item("file:///also-failed.mp3", true),
                    item("file:///also-ok.mp3", false)));
            assertEquals(2, queue.moveFailedTracksLast());
            assertEquals("file:///ok.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///also-ok.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///failed.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///also-failed.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyLastMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", false),
                    item("file:///ok.mp3", false),
                    item("file:///failed.mp3", true)));
            assertEquals(0, queue.moveFailedTracksLast());
        }

        @Test
        public void noFailedMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", false),
                    item("file:///ok.mp3", false),
                    item("file:///also-ok.mp3", false)));
            assertEquals(0, queue.moveFailedTracksLast());
        }
    }

    public static class MoveFailedTracksNextTests {
        private static PlayQueueItem item(final String url, final boolean failed) {
            final PlayQueueItem item = PlayQueueItem.createLocal(url, url, 180, null);
            if (failed) {
                item.setError(new RuntimeException("failed to load"));
            }
            return item;
        }

        @Test
        public void movesFailedAheadOfLoadableKeepingOrder() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", false),
                    item("file:///ok.mp3", false),
                    item("file:///failed.mp3", true),
                    item("file:///also-ok.mp3", false),
                    item("file:///also-failed.mp3", true)));
            assertEquals(2, queue.moveFailedTracksNext());
            assertEquals("file:///failed.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///also-failed.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///ok.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
            assertEquals("file:///also-ok.mp3",
                    Objects.requireNonNull(queue.getItem(4)).getUrl());
        }

        @Test
        public void alreadyNextMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", false),
                    item("file:///failed.mp3", true),
                    item("file:///ok.mp3", false)));
            assertEquals(0, queue.moveFailedTracksNext());
        }

        @Test
        public void noFailedMovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", false),
                    item("file:///ok.mp3", false),
                    item("file:///also-ok.mp3", false)));
            assertEquals(0, queue.moveFailedTracksNext());
        }
    }

    public static class RemoveMediumTracksTests {
        private static PlayQueueItem item(final String url, final long duration) {
            return PlayQueueItem.createLocal(url, url, duration, null);
        }

        @Test
        public void removesMediumKeepingShortLongLiveAndPlaying() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(1, List.of(
                    item("file:///played-medium.mp3", 180),
                    item("file:///playing.mp3", 240),
                    item("file:///short.mp3", 59),
                    item("file:///medium.mp3", 60),
                    item("file:///also-medium.mp3", 600),
                    item("file:///long.mp3", 601),
                    item("file:///live.mp3", 0)));
            assertEquals(3, queue.removeMediumTracks());
            assertEquals(4, queue.size());
            assertEquals("file:///playing.mp3",
                    Objects.requireNonNull(queue.getItem()).getUrl());
            assertEquals("file:///short.mp3",
                    Objects.requireNonNull(queue.getItem(1)).getUrl());
            assertEquals("file:///long.mp3",
                    Objects.requireNonNull(queue.getItem(2)).getUrl());
            assertEquals("file:///live.mp3",
                    Objects.requireNonNull(queue.getItem(3)).getUrl());
        }

        @Test
        public void noMediumRemovesNothing() {
            final PlayQueue queue = PlayQueueTest.makePlayQueue(0, List.of(
                    item("file:///playing.mp3", 180),
                    item("file:///short.mp3", 30),
                    item("file:///long.mp3", 900),
                    item("file:///live.mp3", 0)));
            assertEquals(0, queue.removeMediumTracks());
            assertEquals(4, queue.size());
        }
    }
}

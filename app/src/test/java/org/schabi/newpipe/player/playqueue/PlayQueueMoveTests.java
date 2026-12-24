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
}

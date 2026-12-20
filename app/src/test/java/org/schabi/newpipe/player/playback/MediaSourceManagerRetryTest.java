package org.schabi.newpipe.player.playback;

import org.junit.Test;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;

public class MediaSourceManagerRetryTest {

    @Test
    public void retryDelaysIncreaseExponentiallyPerItemAndCapAt32Seconds() {
        final Map<PlayQueueItem, Integer> failureCounts = new ConcurrentHashMap<>();
        final PlayQueueItem itemA = mock(PlayQueueItem.class);
        final PlayQueueItem itemB = mock(PlayQueueItem.class);

        assertEquals(2_000L, MediaSourceManager.nextRetryDelayMillis(failureCounts, itemA));
        assertEquals(4_000L, MediaSourceManager.nextRetryDelayMillis(failureCounts, itemA));
        assertEquals(8_000L, MediaSourceManager.nextRetryDelayMillis(failureCounts, itemA));
        assertEquals(16_000L, MediaSourceManager.nextRetryDelayMillis(failureCounts, itemA));
        assertEquals(32_000L, MediaSourceManager.nextRetryDelayMillis(failureCounts, itemA));
        assertEquals(32_000L, MediaSourceManager.nextRetryDelayMillis(failureCounts, itemA));

        // Separate item starts independently at 2 seconds
        assertEquals(2_000L, MediaSourceManager.nextRetryDelayMillis(failureCounts, itemB));
        assertEquals(4_000L, MediaSourceManager.nextRetryDelayMillis(failureCounts, itemB));

        // Clearing after successful load resets delay back to 2 seconds
        MediaSourceManager.clearRetryDelay(failureCounts, itemA);
        assertEquals(2_000L, MediaSourceManager.nextRetryDelayMillis(failureCounts, itemA));
    }
}

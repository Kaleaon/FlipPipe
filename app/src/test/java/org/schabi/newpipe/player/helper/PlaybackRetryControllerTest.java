package org.schabi.newpipe.player.helper;

import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.HttpDataSource;

import org.junit.Test;
import org.schabi.newpipe.player.helper.PlaybackRetryController.NetworkRetryDecision;
import org.schabi.newpipe.player.helper.PlaybackRetryController.NetworkRetryDecision.Action;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class PlaybackRetryControllerTest {

    private static final class TestPlaybackException extends PlaybackException {
        TestPlaybackException(final String message, final Throwable cause, final int errorCode) {
            super(message, cause, errorCode, 0L);
        }
    }

    private static PlaybackException makeHttpError(final int responseCode) {
        final HttpDataSource.InvalidResponseCodeException cause =
                new HttpDataSource.InvalidResponseCodeException(
                        responseCode,
                        "HTTP " + responseCode,
                        null,
                        Collections.emptyMap(),
                        mock(DataSpec.class),
                        new byte[0]);
        return new TestPlaybackException(
                "HTTP error", cause, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS);
    }

    @Test
    public void detectsHttp403InDirectAndNestedCauses() {
        assertTrue(PlaybackRetryController.isHttp403Error(makeHttpError(403)));

        final HttpDataSource.InvalidResponseCodeException inner403 =
                new HttpDataSource.InvalidResponseCodeException(
                        403, "Forbidden", null, Collections.emptyMap(),
                        mock(DataSpec.class), new byte[0]);
        final PlaybackException nested = new TestPlaybackException(
                "Wrapped", new IOException(inner403),
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS);
        assertTrue(PlaybackRetryController.isHttp403Error(nested));

        assertFalse(PlaybackRetryController.isHttp403Error(makeHttpError(404)));
        assertFalse(PlaybackRetryController.isHttp403Error(makeHttpError(500)));
        assertFalse(PlaybackRetryController.isHttp403Error(
                new TestPlaybackException("IO", new IOException("net"),
                        PlaybackException.ERROR_CODE_IO_UNSPECIFIED)));
        assertFalse(PlaybackRetryController.isHttp403Error(null));
    }

    @Test
    public void capsHttp403RefreshesAtTwoPerQueueItem() {
        final PlaybackRetryController controller = new PlaybackRetryController(() -> 0L);
        final PlayQueueItem itemA = mock(PlayQueueItem.class);
        final PlayQueueItem itemB = mock(PlayQueueItem.class);

        assertTrue(controller.recordHttp403Failure(itemA));
        assertEquals(1, controller.getHttp403RefreshAttempts());

        assertTrue(controller.recordHttp403Failure(itemA));
        assertEquals(2, controller.getHttp403RefreshAttempts());

        // 3rd consecutive 403 for same item exhausts cap -> skip item
        assertFalse(controller.recordHttp403Failure(itemA));
        assertEquals(0, controller.getHttp403RefreshAttempts());

        // Different item gets its own 2 refresh attempts
        assertTrue(controller.recordHttp403Failure(itemB));
        assertTrue(controller.recordHttp403Failure(itemB));
        assertFalse(controller.recordHttp403Failure(itemB));
    }

    @Test
    public void computesCappedExponentialBackoffSequence() {
        assertEquals(2_000L, PlaybackRetryController.computeBackoffDelayMillis(0));
        assertEquals(2_000L, PlaybackRetryController.computeBackoffDelayMillis(1));
        assertEquals(4_000L, PlaybackRetryController.computeBackoffDelayMillis(2));
        assertEquals(8_000L, PlaybackRetryController.computeBackoffDelayMillis(3));
        assertEquals(16_000L, PlaybackRetryController.computeBackoffDelayMillis(4));
        assertEquals(32_000L, PlaybackRetryController.computeBackoffDelayMillis(5));
        assertEquals(32_000L, PlaybackRetryController.computeBackoffDelayMillis(6));
        assertEquals(32_000L, PlaybackRetryController.computeBackoffDelayMillis(100));
    }

    @Test
    public void networkRetriesFollowBackoffAndExhaustAfterFiveAttempts() {
        final PlaybackRetryController controller = new PlaybackRetryController(() -> 0L);
        final PlayQueueItem item = mock(PlayQueueItem.class);
        final long[] expectedDelays = {2_000L, 4_000L, 8_000L, 16_000L, 32_000L};

        for (int i = 0; i < expectedDelays.length; i++) {
            final NetworkRetryDecision decision = controller.recordNetworkFailure(item, true);
            assertEquals(Action.SCHEDULE_RETRY, decision.getAction());
            assertEquals(expectedDelays[i], decision.getDelayMillis());
            assertEquals(i + 1, decision.getAttemptNumber());
            assertTrue(controller.isRetryActive());

            assertTrue(controller.onScheduledRetryFired(true));
        }

        // 6th failure exhausts retries
        final NetworkRetryDecision exhausted = controller.recordNetworkFailure(item, true);
        assertEquals(Action.EXHAUSTED, exhausted.getAction());
        assertEquals(5, exhausted.getAttemptNumber());
        assertFalse(controller.isRetryActive());
    }

    @Test
    public void offlinePausesRetriesAndNetworkReturnTriggersSingleReload() {
        final PlaybackRetryController controller = new PlaybackRetryController(() -> 0L);
        final PlayQueueItem item = mock(PlayQueueItem.class);

        final NetworkRetryDecision offline = controller.recordNetworkFailure(item, false);
        assertEquals(Action.PAUSE_OFFLINE, offline.getAction());
        assertTrue(controller.isWaitingForNetwork());
        assertTrue(controller.isRetryActive());

        // Connectivity returns -> single reload
        assertTrue(controller.onNetworkAvailable());
        assertFalse(controller.isWaitingForNetwork());
        assertFalse(controller.isRetryActive());
        assertEquals(0, controller.getNetworkRetryAttempts());

        // Subsequent duplicate onAvailable callbacks do nothing
        assertFalse(controller.onNetworkAvailable());
    }

    @Test
    public void networkLostCancelsScheduledRetryUntilConnectivityReturns() {
        final PlaybackRetryController controller = new PlaybackRetryController(() -> 0L);
        final PlayQueueItem item = mock(PlayQueueItem.class);

        final NetworkRetryDecision scheduled = controller.recordNetworkFailure(item, true);
        assertEquals(Action.SCHEDULE_RETRY, scheduled.getAction());
        assertTrue(controller.isRetryActive());

        // Device still has another active network -> keep scheduled retry
        assertFalse(controller.onNetworkLost(true));
        assertFalse(controller.isWaitingForNetwork());

        // Device loses all internet connectivity -> cancel scheduled retry & pause
        assertTrue(controller.onNetworkLost(false));
        assertTrue(controller.isWaitingForNetwork());
        assertTrue(controller.isRetryActive());

        // Stale timer firing must not trigger reload
        assertFalse(controller.onScheduledRetryFired(true));

        // Connectivity returns -> single reload
        assertTrue(controller.onNetworkAvailable());
        assertFalse(controller.onNetworkAvailable());
    }

    @Test
    public void scheduledRetryFiredWhileOfflineTransitionsToWaitingForNetwork() {
        final PlaybackRetryController controller = new PlaybackRetryController(() -> 0L);
        final PlayQueueItem item = mock(PlayQueueItem.class);

        controller.recordNetworkFailure(item, true);
        assertFalse(controller.onScheduledRetryFired(false));
        assertTrue(controller.isWaitingForNetwork());
        assertTrue(controller.isRetryActive());

        assertTrue(controller.onNetworkAvailable());
        assertFalse(controller.isRetryActive());
    }

    @Test
    public void resetsCountersOnPlayingAndQueueItemSwitch() {
        final PlaybackRetryController controller = new PlaybackRetryController(() -> 0L);
        final PlayQueueItem itemA = mock(PlayQueueItem.class);
        final PlayQueueItem itemB = mock(PlayQueueItem.class);

        assertTrue(controller.recordHttp403Failure(itemA));
        controller.recordNetworkFailure(itemA, true);
        assertEquals(1, controller.getHttp403RefreshAttempts());
        assertEquals(1, controller.getNetworkRetryAttempts());

        // Entering playing state resets all retry counters
        controller.onPlaying();
        assertEquals(0, controller.getHttp403RefreshAttempts());
        assertEquals(0, controller.getNetworkRetryAttempts());
        assertFalse(controller.isRetryActive());

        // Build up retries again, then switch queue item
        assertTrue(controller.recordHttp403Failure(itemA));
        controller.recordNetworkFailure(itemA, false);
        assertFalse(controller.onQueueItemChanged(itemA));
        assertTrue(controller.isWaitingForNetwork());

        assertTrue(controller.onQueueItemChanged(itemB));
        assertEquals(0, controller.getHttp403RefreshAttempts());
        assertEquals(0, controller.getNetworkRetryAttempts());
        assertFalse(controller.isRetryActive());
    }

    @Test
    public void enforcesThirtySecondErrorNotificationCooldown() {
        final AtomicLong clock = new AtomicLong(0L);
        final PlaybackRetryController controller = new PlaybackRetryController(clock::get);

        // First alert allowed immediately
        assertTrue(controller.shouldPostErrorNotification());

        // Suppressed within 30 seconds
        clock.set(15_000L);
        assertFalse(controller.shouldPostErrorNotification());

        clock.set(29_999L);
        assertFalse(controller.shouldPostErrorNotification());

        // Cooldown persists across onPlaying and queue item switches
        controller.onPlaying();
        controller.onQueueItemChanged(mock(PlayQueueItem.class));
        assertFalse(controller.shouldPostErrorNotification());

        // Allowed again at exactly 30 seconds
        clock.set(30_000L);
        assertTrue(controller.shouldPostErrorNotification());

        // Suppressed again until 60 seconds
        clock.set(59_999L);
        assertFalse(controller.shouldPostErrorNotification());
        clock.set(60_000L);
        assertTrue(controller.shouldPostErrorNotification());
    }
}

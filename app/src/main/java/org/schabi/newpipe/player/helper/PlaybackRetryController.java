package org.schabi.newpipe.player.helper;

import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.upstream.HttpDataSource;

import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import java.util.function.LongSupplier;

/**
 * Coordinates player error recovery policies:
 * <ul>
 *     <li>HTTP 403 expired-URL refreshes capped at {@link #MAX_HTTP_403_REFRESH_ATTEMPTS} per
 *     queue item.</li>
 *     <li>Capped exponential backoff for network reloads ({@link #INITIAL_BACKOFF_DELAY_MS} to
 *     {@link #MAX_BACKOFF_DELAY_MS} across at most {@link #MAX_NETWORK_RETRY_ATTEMPTS}
 *     attempts).</li>
 *     <li>Offline pause and single-reload resume when network connectivity returns.</li>
 *     <li>Suppression of error notifications during active retry windows and a
 *     {@link #ERROR_NOTIFICATION_COOLDOWN_MS} cooldown on repeated playback error alerts.</li>
 * </ul>
 */
public final class PlaybackRetryController {
    public static final int HTTP_STATUS_FORBIDDEN = 403;
    public static final int MAX_HTTP_403_REFRESH_ATTEMPTS = 2;
    public static final int MAX_NETWORK_RETRY_ATTEMPTS = 5;
    public static final long INITIAL_BACKOFF_DELAY_MS = 2_000L;
    public static final long MAX_BACKOFF_DELAY_MS = 32_000L;
    public static final long ERROR_NOTIFICATION_COOLDOWN_MS = 30_000L;

    private static final int MAX_CAUSE_DEPTH = 10;
    private static final int MAX_BACKOFF_SHIFT = 10;

    @NonNull
    private final LongSupplier clockMillis;

    @Nullable
    private PlayQueueItem trackedItem;
    private int http403RefreshAttempts;
    private int networkRetryAttempts;
    private boolean waitingForNetwork;
    private boolean networkRetryScheduled;
    private long lastErrorNotificationTimeMs = Long.MIN_VALUE;

    public PlaybackRetryController() {
        this(SystemClock::elapsedRealtime);
    }

    public PlaybackRetryController(@NonNull final LongSupplier clockMillis) {
        this.clockMillis = clockMillis;
    }

    /**
     * Checks whether the given {@link PlaybackException} was caused by an HTTP 403 response.
     *
     * @param error the playback exception to inspect
     * @return {@code true} if an {@link HttpDataSource.InvalidResponseCodeException} with status
     * 403 is present in the cause chain
     */
    public static boolean isHttp403Error(@Nullable final PlaybackException error) {
        if (error == null) {
            return false;
        }
        Throwable cause = error.getCause();
        int depth = 0;
        while (cause != null && depth < MAX_CAUSE_DEPTH) {
            if (cause instanceof HttpDataSource.InvalidResponseCodeException
                    && ((HttpDataSource.InvalidResponseCodeException) cause).responseCode
                    == HTTP_STATUS_FORBIDDEN) {
                return true;
            }
            cause = cause.getCause();
            depth++;
        }
        return false;
    }

    /**
     * Computes capped exponential backoff delay in milliseconds for a 1-based attempt number.
     * Sequence: 2s, 4s, 8s, 16s, 32s (capped at 32s).
     *
     * @param attemptNumber 1-based retry attempt number
     * @return delay in milliseconds
     */
    public static long computeBackoffDelayMillis(final int attemptNumber) {
        if (attemptNumber <= 1) {
            return INITIAL_BACKOFF_DELAY_MS;
        }
        final int shift = Math.min(attemptNumber - 1, MAX_BACKOFF_SHIFT);
        return Math.min(INITIAL_BACKOFF_DELAY_MS << shift, MAX_BACKOFF_DELAY_MS);
    }

    /**
     * Records an HTTP 403 failure for the current queue item.
     *
     * @param item the current {@link PlayQueueItem}
     * @return {@code true} if an automatic cache eviction and refresh should be attempted,
     * {@code false} if the per-item cap has been reached and the item should be skipped
     */
    public boolean recordHttp403Failure(@Nullable final PlayQueueItem item) {
        syncTrackedItem(item);
        if (item == null) {
            return false;
        }
        if (http403RefreshAttempts < MAX_HTTP_403_REFRESH_ATTEMPTS) {
            http403RefreshAttempts++;
            return true;
        }
        http403RefreshAttempts = 0;
        return false;
    }

    /**
     * Records a transient network failure for the current queue item and decides the next action.
     *
     * @param item               the current {@link PlayQueueItem}
     * @param isNetworkAvailable whether the device currently has internet connectivity
     * @return the {@link NetworkRetryDecision} to execute
     */
    @NonNull
    public NetworkRetryDecision recordNetworkFailure(@Nullable final PlayQueueItem item,
                                                     final boolean isNetworkAvailable) {
        syncTrackedItem(item);
        if (!isNetworkAvailable) {
            waitingForNetwork = true;
            networkRetryScheduled = false;
            return NetworkRetryDecision.pauseOffline(networkRetryAttempts);
        }
        if (networkRetryAttempts >= MAX_NETWORK_RETRY_ATTEMPTS) {
            waitingForNetwork = false;
            networkRetryScheduled = false;
            return NetworkRetryDecision.exhausted(networkRetryAttempts);
        }
        networkRetryAttempts++;
        waitingForNetwork = false;
        networkRetryScheduled = true;
        final long delayMillis = computeBackoffDelayMillis(networkRetryAttempts);
        return NetworkRetryDecision.scheduleRetry(delayMillis, networkRetryAttempts);
    }

    /**
     * Handles a network-lost callback. If a retry timer is currently scheduled and no internet
     * network remains active, pauses retries until connectivity returns.
     *
     * @param isNetworkAvailable whether any internet-capable network is still active
     * @return {@code true} if the caller should cancel the scheduled retry runnable
     */
    public boolean onNetworkLost(final boolean isNetworkAvailable) {
        if (!isNetworkAvailable && networkRetryScheduled) {
            networkRetryScheduled = false;
            waitingForNetwork = true;
            return true;
        }
        return false;
    }

    /**
     * Handles a network-available callback.
     *
     * @return {@code true} if retries were paused offline and the caller should trigger a single
     * reload
     */
    public boolean onNetworkAvailable() {
        if (waitingForNetwork) {
            waitingForNetwork = false;
            networkRetryScheduled = false;
            networkRetryAttempts = 0;
            return true;
        }
        return false;
    }

    /**
     * Validates that a scheduled retry runnable should proceed when its delay elapses.
     *
     * @param isNetworkAvailable whether internet connectivity is currently active
     * @return {@code true} if the caller should reload the play queue manager
     */
    public boolean onScheduledRetryFired(final boolean isNetworkAvailable) {
        if (!networkRetryScheduled) {
            return false;
        }
        networkRetryScheduled = false;
        if (!isNetworkAvailable) {
            waitingForNetwork = true;
            return false;
        }
        return true;
    }

    /**
     * Resets retry counters when playback enters the playing state.
     * Does not reset the error notification cooldown.
     */
    public void onPlaying() {
        http403RefreshAttempts = 0;
        networkRetryAttempts = 0;
        waitingForNetwork = false;
        networkRetryScheduled = false;
    }

    /**
     * Resets retry counters when switching to a different queue item.
     * Does not reset the error notification cooldown.
     *
     * @param newItem the newly selected {@link PlayQueueItem}
     * @return {@code true} if the tracked item changed and pending retry state was cleared
     */
    public boolean onQueueItemChanged(@Nullable final PlayQueueItem newItem) {
        if (newItem != trackedItem) {
            trackedItem = newItem;
            http403RefreshAttempts = 0;
            networkRetryAttempts = 0;
            waitingForNetwork = false;
            networkRetryScheduled = false;
            return true;
        }
        return false;
    }

    /**
     * Resets all retry counters and pending flags (e.g. on player stop, destroy, or manual retry).
     * Does not reset the error notification cooldown.
     */
    public void resetRetries() {
        trackedItem = null;
        http403RefreshAttempts = 0;
        networkRetryAttempts = 0;
        waitingForNetwork = false;
        networkRetryScheduled = false;
    }

    /**
     * @return {@code true} when a retry timer is pending or retries are paused waiting for network
     */
    public boolean isRetryActive() {
        return waitingForNetwork || networkRetryScheduled;
    }

    /**
     * Checks whether a playback error notification may be posted under the 30-second cooldown,
     * and records the current timestamp if allowed.
     *
     * @return {@code true} if the alert should be posted, {@code false} if suppressed by cooldown
     */
    public boolean shouldPostErrorNotification() {
        final long now = clockMillis.getAsLong();
        if (lastErrorNotificationTimeMs != Long.MIN_VALUE
                && now - lastErrorNotificationTimeMs < ERROR_NOTIFICATION_COOLDOWN_MS) {
            return false;
        }
        lastErrorNotificationTimeMs = now;
        return true;
    }

    public int getHttp403RefreshAttempts() {
        return http403RefreshAttempts;
    }

    public int getNetworkRetryAttempts() {
        return networkRetryAttempts;
    }

    public boolean isWaitingForNetwork() {
        return waitingForNetwork;
    }

    private void syncTrackedItem(@Nullable final PlayQueueItem item) {
        if (item != trackedItem) {
            trackedItem = item;
            http403RefreshAttempts = 0;
            networkRetryAttempts = 0;
            waitingForNetwork = false;
            networkRetryScheduled = false;
        }
    }

    public static final class NetworkRetryDecision {
        public enum Action {
            SCHEDULE_RETRY,
            PAUSE_OFFLINE,
            EXHAUSTED
        }

        @NonNull
        private final Action action;
        private final long delayMillis;
        private final int attemptNumber;

        private NetworkRetryDecision(@NonNull final Action action,
                                     final long delayMillis,
                                     final int attemptNumber) {
            this.action = action;
            this.delayMillis = delayMillis;
            this.attemptNumber = attemptNumber;
        }

        @NonNull
        static NetworkRetryDecision scheduleRetry(final long delayMillis,
                                                  final int attemptNumber) {
            return new NetworkRetryDecision(Action.SCHEDULE_RETRY, delayMillis, attemptNumber);
        }

        @NonNull
        static NetworkRetryDecision pauseOffline(final int attemptNumber) {
            return new NetworkRetryDecision(Action.PAUSE_OFFLINE, 0L, attemptNumber);
        }

        @NonNull
        static NetworkRetryDecision exhausted(final int attemptNumber) {
            return new NetworkRetryDecision(Action.EXHAUSTED, 0L, attemptNumber);
        }

        @NonNull
        public Action getAction() {
            return action;
        }

        public long getDelayMillis() {
            return delayMillis;
        }

        public int getAttemptNumber() {
            return attemptNumber;
        }
    }
}

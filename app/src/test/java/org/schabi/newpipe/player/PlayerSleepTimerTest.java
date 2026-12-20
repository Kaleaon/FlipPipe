package org.schabi.newpipe.player;

import static com.google.android.exoplayer2.Player.DISCONTINUITY_REASON_AUTO_TRANSITION;
import static com.google.android.exoplayer2.Player.DISCONTINUITY_REASON_REMOVE;
import static com.google.android.exoplayer2.Player.PositionInfo;
import static com.google.android.exoplayer2.Player.REPEAT_MODE_OFF;
import static com.google.android.exoplayer2.Player.REPEAT_MODE_ONE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.util.Log;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.schabi.newpipe.player.helper.PlaybackRetryController;
import org.schabi.newpipe.player.playqueue.PlayQueue;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicLong;

public class PlayerSleepTimerTest {

    private Player player;
    private AtomicLong nowMs;
    private MockedStatic<Log> mockedLog;

    @Before
    public void setUp() throws Exception {
        mockedLog = mockStatic(Log.class);
        nowMs = new AtomicLong(10_000L);
        player = mock(Player.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        final Field retryControllerField = Player.class.getDeclaredField("retryController");
        retryControllerField.setAccessible(true);
        retryControllerField.set(player, new PlaybackRetryController());
        doAnswer(invocation -> nowMs.get()).when(player).getSleepTimerNowMs();
        doNothing().when(player).scheduleSleepTimerCallback(anyLong());
        doNothing().when(player).cancelSleepTimerCallback();
        doNothing().when(player).showSleepTimerToast(anyInt(), any(Object[].class));
        doNothing().when(player).pause();
    }

    @After
    public void tearDown() {
        if (mockedLog != null) {
            mockedLog.close();
        }
    }

    @Test
    public void remainingTimeCalculation() {
        assertEquals(0L, player.getSleepTimerRemainingMs());
        assertFalse(player.isSleepTimerEndOfTrack());

        player.setSleepTimerMinutes(15);
        assertEquals(15, player.getSleepTimerMinutes());
        assertEquals(15 * 60_000L, player.getSleepTimerRemainingMs());
        assertFalse(player.isSleepTimerEndOfTrack());

        nowMs.addAndGet(5 * 60_000L + 500L);
        assertEquals(10 * 60_000L - 500L, player.getSleepTimerRemainingMs());

        nowMs.addAndGet(15 * 60_000L);
        assertEquals(0L, player.getSleepTimerRemainingMs());
    }

    @Test
    public void modeSwitchesBetweenMinutesEndOfTrackAndOff() {
        player.setSleepTimerMinutes(30);
        assertEquals(30, player.getSleepTimerMinutes());
        assertEquals(30 * 60_000L, player.getSleepTimerRemainingMs());
        assertFalse(player.isSleepTimerEndOfTrack());
        verify(player).scheduleSleepTimerCallback(30 * 60_000L);

        player.setSleepTimerEndOfTrack();
        assertTrue(player.isSleepTimerEndOfTrack());
        assertEquals(0, player.getSleepTimerMinutes());
        assertEquals(0L, player.getSleepTimerRemainingMs());

        player.setSleepTimerMinutes(45);
        assertFalse(player.isSleepTimerEndOfTrack());
        assertEquals(45, player.getSleepTimerMinutes());
        assertEquals(45 * 60_000L, player.getSleepTimerRemainingMs());
        verify(player).scheduleSleepTimerCallback(45 * 60_000L);

        player.cancelSleepTimer();
        assertFalse(player.isSleepTimerEndOfTrack());
        assertEquals(0, player.getSleepTimerMinutes());
        assertEquals(0L, player.getSleepTimerRemainingMs());

        player.setSleepTimerMinutes(0);
        assertFalse(player.isSleepTimerEndOfTrack());
        assertEquals(0, player.getSleepTimerMinutes());
        assertEquals(0L, player.getSleepTimerRemainingMs());
    }

    @Test
    public void timerResetOnExpiry() {
        player.setSleepTimerMinutes(15);
        assertEquals(15 * 60_000L, player.getSleepTimerRemainingMs());

        player.onSleepTimerExpired();

        assertEquals(0, player.getSleepTimerMinutes());
        assertEquals(0L, player.getSleepTimerRemainingMs());
        assertFalse(player.isSleepTimerEndOfTrack());
        verify(player, times(1)).pause();
    }

    @Test
    public void cycleSleepTimerStepOrder() {
        final int[] expectedMinutes = {15, 30, 45, 60, 90};
        for (final int minutes : expectedMinutes) {
            player.cycleSleepTimer();
            assertEquals(minutes, player.getSleepTimerMinutes());
            assertEquals(minutes * 60_000L, player.getSleepTimerRemainingMs());
            assertFalse(player.isSleepTimerEndOfTrack());
        }

        // After 90 min -> End of track
        player.cycleSleepTimer();
        assertTrue(player.isSleepTimerEndOfTrack());
        assertEquals(0, player.getSleepTimerMinutes());
        assertEquals(0L, player.getSleepTimerRemainingMs());

        // After End of track -> Off
        player.cycleSleepTimer();
        assertFalse(player.isSleepTimerEndOfTrack());
        assertEquals(0, player.getSleepTimerMinutes());
        assertEquals(0L, player.getSleepTimerRemainingMs());

        // Wraps back to 15 min
        player.cycleSleepTimer();
        assertEquals(15, player.getSleepTimerMinutes());
    }

    @Test
    public void endOfTrackPausesOnAutoTransitionInRepeatOne() throws Exception {
        final PlayQueue queue = mock(PlayQueue.class);
        when(queue.getIndex()).thenReturn(0);
        setPlayQueue(player, queue);
        doReturn(REPEAT_MODE_ONE).when(player).getRepeatMode();

        player.setSleepTimerEndOfTrack();
        assertTrue(player.isSleepTimerEndOfTrack());

        final PositionInfo pos = new PositionInfo(
                null, 0, null, null, 0, 0L, 0L, -1, -1);
        player.onPositionDiscontinuity(pos, pos, DISCONTINUITY_REASON_AUTO_TRANSITION);

        assertFalse(player.isSleepTimerEndOfTrack());
        verify(player, times(1)).pause();
    }

    @Test
    public void endOfTrackPausesOnAutoTransitionToNextTrack() throws Exception {
        final PlayQueue queue = mock(PlayQueue.class);
        when(queue.getIndex()).thenReturn(0);
        setPlayQueue(player, queue);
        doReturn(REPEAT_MODE_OFF).when(player).getRepeatMode();
        doReturn(Player.STATE_PLAYING).when(player).getCurrentState();

        player.setSleepTimerEndOfTrack();
        assertTrue(player.isSleepTimerEndOfTrack());

        final PositionInfo oldPos = new PositionInfo(
                null, 0, null, null, 0, 0L, 0L, -1, -1);
        final PositionInfo newPos = new PositionInfo(
                null, 1, null, null, 1, 0L, 0L, -1, -1);
        player.onPositionDiscontinuity(oldPos, newPos, DISCONTINUITY_REASON_AUTO_TRANSITION);

        assertFalse(player.isSleepTimerEndOfTrack());
        verify(queue, times(1)).setIndex(1);
        verify(player, times(1)).pause();
    }

    @Test
    public void endOfTrackDoesNotPauseOnRemoveDiscontinuity() throws Exception {
        final PlayQueue queue = mock(PlayQueue.class);
        when(queue.getIndex()).thenReturn(0);
        setPlayQueue(player, queue);
        doReturn(REPEAT_MODE_OFF).when(player).getRepeatMode();
        doReturn(Player.STATE_PLAYING).when(player).getCurrentState();

        player.setSleepTimerEndOfTrack();

        final PositionInfo oldPos = new PositionInfo(
                null, 0, null, null, 0, 0L, 0L, -1, -1);
        final PositionInfo newPos = new PositionInfo(
                null, 0, null, null, 0, 0L, 0L, -1, -1);
        player.onPositionDiscontinuity(oldPos, newPos, DISCONTINUITY_REASON_REMOVE);

        assertTrue(player.isSleepTimerEndOfTrack());
        verify(player, never()).pause();
    }

    private static void setPlayQueue(final Player target, final PlayQueue queue)
            throws Exception {
        final Field field = Player.class.getDeclaredField("playQueue");
        field.setAccessible(true);
        field.set(target, queue);
    }
}

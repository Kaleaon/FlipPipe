package org.schabi.newpipe.player;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import android.view.KeyEvent;

import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;
import org.schabi.newpipe.player.helper.PlayerTransportKeyDispatcher;
import org.schabi.newpipe.player.helper.PlayerTransportKeyDispatcher.PlayPauseMode;

public class PlayerTransportKeyDispatcherTest {

    private Player player;

    @Before
    public void setUp() {
        player = mock(Player.class);
    }

    @Test
    public void nullPlayerReturnsFalseWithoutCallback() {
        final Runnable onSpeedChanged = mock(Runnable.class);

        assertFalse(PlayerTransportKeyDispatcher.dispatch(null, KeyEvent.KEYCODE_5));
        assertFalse(PlayerTransportKeyDispatcher.dispatch(
                null, KeyEvent.KEYCODE_2, onSpeedChanged));
        assertFalse(PlayerTransportKeyDispatcher.dispatch(
                null, KeyEvent.KEYCODE_8, PlayPauseMode.GUARDED_PLAY_PAUSE, onSpeedChanged));
        verifyNoInteractions(onSpeedChanged);
    }

    @Test
    public void unhandledKeysReturnFalseWithoutSideEffects() {
        final Runnable onSpeedChanged = mock(Runnable.class);
        final int[] unhandledKeys = {
                KeyEvent.KEYCODE_SPACE,
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_STAR,
                KeyEvent.KEYCODE_POUND,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_UNKNOWN
        };

        for (final int keyCode : unhandledKeys) {
            assertFalse(PlayerTransportKeyDispatcher.dispatch(player, keyCode, onSpeedChanged));
            assertFalse(PlayerTransportKeyDispatcher.dispatch(
                    player, keyCode, PlayPauseMode.GUARDED_PLAY_PAUSE, onSpeedChanged));
        }
        verifyNoInteractions(player, onSpeedChanged);
    }

    @Test
    public void playPauseToggleKeys() {
        final int[] keys = {
                KeyEvent.KEYCODE_5,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_CALL
        };
        for (final int keyCode : keys) {
            final Player mockPlayer = mock(Player.class);
            assertTrue(PlayerTransportKeyDispatcher.dispatch(mockPlayer, keyCode));
            verify(mockPlayer).playPause();
            verifyNoMoreInteractions(mockPlayer);
        }
    }

    @Test
    public void directModeExplicitPlayAndPauseKeys() {
        assertTrue(PlayerTransportKeyDispatcher.dispatch(player, KeyEvent.KEYCODE_MEDIA_PLAY));
        verify(player).play();
        verifyNoMoreInteractions(player);

        final Player pausePlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                pausePlayer, KeyEvent.KEYCODE_MEDIA_PAUSE));
        verify(pausePlayer).pause();
        verifyNoMoreInteractions(pausePlayer);

        final Player endCallPlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                endCallPlayer, KeyEvent.KEYCODE_ENDCALL));
        verify(endCallPlayer).pause();
        verifyNoMoreInteractions(endCallPlayer);
    }

    @Test
    public void seekKeys() {
        assertTrue(PlayerTransportKeyDispatcher.dispatch(player, KeyEvent.KEYCODE_4));
        verify(player).fastRewind();
        verifyNoMoreInteractions(player);

        final Player rewindPlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                rewindPlayer, KeyEvent.KEYCODE_MEDIA_REWIND));
        verify(rewindPlayer).fastRewind();
        verifyNoMoreInteractions(rewindPlayer);

        final Player forwardDigitPlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                forwardDigitPlayer, KeyEvent.KEYCODE_6));
        verify(forwardDigitPlayer).fastForward();
        verifyNoMoreInteractions(forwardDigitPlayer);

        final Player forwardMediaPlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                forwardMediaPlayer, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD));
        verify(forwardMediaPlayer).fastForward();
        verifyNoMoreInteractions(forwardMediaPlayer);
    }

    @Test
    public void previousAndNextKeys() {
        assertTrue(PlayerTransportKeyDispatcher.dispatch(player, KeyEvent.KEYCODE_1));
        verify(player).playPrevious();
        verifyNoMoreInteractions(player);

        final Player prevMediaPlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                prevMediaPlayer, KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        verify(prevMediaPlayer).playPrevious();
        verifyNoMoreInteractions(prevMediaPlayer);

        final Player nextDigitPlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                nextDigitPlayer, KeyEvent.KEYCODE_3));
        verify(nextDigitPlayer).playNext();
        verifyNoMoreInteractions(nextDigitPlayer);

        final Player nextMediaPlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                nextMediaPlayer, KeyEvent.KEYCODE_MEDIA_NEXT));
        verify(nextMediaPlayer).playNext();
        verifyNoMoreInteractions(nextMediaPlayer);
    }

    @Test
    public void repeatShuffleAndSleepTimerKeys() {
        assertTrue(PlayerTransportKeyDispatcher.dispatch(player, KeyEvent.KEYCODE_7));
        verify(player).cycleNextRepeatMode();
        verifyNoMoreInteractions(player);

        final Player shufflePlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(shufflePlayer, KeyEvent.KEYCODE_9));
        verify(shufflePlayer).toggleShuffleModeEnabled();
        verifyNoMoreInteractions(shufflePlayer);

        final Player sleepPlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(sleepPlayer, KeyEvent.KEYCODE_0));
        verify(sleepPlayer).cycleSleepTimer();
        verifyNoMoreInteractions(sleepPlayer);
    }

    @Test
    public void speedStepKeysInvokeCallbackSynchronouslyAfterPlayerStep() {
        final Runnable slowerCallback = mock(Runnable.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                player, KeyEvent.KEYCODE_2, slowerCallback));
        final InOrder slowerOrder = inOrder(player, slowerCallback);
        slowerOrder.verify(player).stepPlaybackSpeed(false);
        slowerOrder.verify(slowerCallback).run();
        verifyNoMoreInteractions(player, slowerCallback);

        final Player fasterPlayer = mock(Player.class);
        final Runnable fasterCallback = mock(Runnable.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                fasterPlayer, KeyEvent.KEYCODE_8, fasterCallback));
        final InOrder fasterOrder = inOrder(fasterPlayer, fasterCallback);
        fasterOrder.verify(fasterPlayer).stepPlaybackSpeed(true);
        fasterOrder.verify(fasterCallback).run();
        verifyNoMoreInteractions(fasterPlayer, fasterCallback);
    }

    @Test
    public void speedStepKeysAllowNullCallback() {
        assertTrue(PlayerTransportKeyDispatcher.dispatch(player, KeyEvent.KEYCODE_2));
        verify(player).stepPlaybackSpeed(false);
        verifyNoMoreInteractions(player);

        final Player fasterPlayer = mock(Player.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(fasterPlayer, KeyEvent.KEYCODE_8));
        verify(fasterPlayer).stepPlaybackSpeed(true);
        verifyNoMoreInteractions(fasterPlayer);
    }

    @Test
    public void nonSpeedTransportKeysDoNotInvokeSpeedCallback() {
        final Runnable onSpeedChanged = mock(Runnable.class);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                player, KeyEvent.KEYCODE_5, onSpeedChanged));
        verify(player).playPause();
        verifyNoInteractions(onSpeedChanged);
    }

    @Test
    public void guardedPlayPauseModeMediaPlay() {
        when(player.isPlaying()).thenReturn(false);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                player, KeyEvent.KEYCODE_MEDIA_PLAY, PlayPauseMode.GUARDED_PLAY_PAUSE, null));
        verify(player).isPlaying();
        verify(player).playPause();
        verify(player, never()).play();
        verifyNoMoreInteractions(player);

        final Player playingPlayer = mock(Player.class);
        when(playingPlayer.isPlaying()).thenReturn(true);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                playingPlayer, KeyEvent.KEYCODE_MEDIA_PLAY,
                PlayPauseMode.GUARDED_PLAY_PAUSE, null));
        verify(playingPlayer).isPlaying();
        verify(playingPlayer, never()).playPause();
        verify(playingPlayer, never()).play();
        verifyNoMoreInteractions(playingPlayer);
    }

    @Test
    public void guardedPlayPauseModeMediaPause() {
        when(player.isPlaying()).thenReturn(true);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                player, KeyEvent.KEYCODE_MEDIA_PAUSE, PlayPauseMode.GUARDED_PLAY_PAUSE, null));
        verify(player).isPlaying();
        verify(player).playPause();
        verify(player, never()).pause();
        verifyNoMoreInteractions(player);

        final Player pausedPlayer = mock(Player.class);
        when(pausedPlayer.isPlaying()).thenReturn(false);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                pausedPlayer, KeyEvent.KEYCODE_MEDIA_PAUSE,
                PlayPauseMode.GUARDED_PLAY_PAUSE, null));
        verify(pausedPlayer).isPlaying();
        verify(pausedPlayer, never()).playPause();
        verify(pausedPlayer, never()).pause();
        verifyNoMoreInteractions(pausedPlayer);
    }

    @Test
    public void guardedPlayPauseModeEndCall() {
        when(player.isPlaying()).thenReturn(true);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                player, KeyEvent.KEYCODE_ENDCALL, PlayPauseMode.GUARDED_PLAY_PAUSE, null));
        verify(player).isPlaying();
        verify(player).playPause();
        verify(player, never()).pause();
        verifyNoMoreInteractions(player);

        final Player pausedPlayer = mock(Player.class);
        when(pausedPlayer.isPlaying()).thenReturn(false);
        assertTrue(PlayerTransportKeyDispatcher.dispatch(
                pausedPlayer, KeyEvent.KEYCODE_ENDCALL,
                PlayPauseMode.GUARDED_PLAY_PAUSE, null));
        verify(pausedPlayer).isPlaying();
        verify(pausedPlayer, never()).playPause();
        verify(pausedPlayer, never()).pause();
        verifyNoMoreInteractions(pausedPlayer);
    }
}

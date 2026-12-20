package org.schabi.newpipe.player.helper;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.player.Player;

/**
 * Stateless dispatcher for FlipPipe's shared 19-key keypad and media transport map,
 * shared across {@code VideoPlayerUi}, {@code VideoDetailFragment}, and {@code PlayQueueActivity}.
 */
public final class PlayerTransportKeyDispatcher {

    /** Controls how explicit play, pause, and end-call keys are dispatched to {@link Player}. */
    public enum PlayPauseMode {
        /** Call {@link Player#play()} and {@link Player#pause()} directly. */
        DIRECT,
        /**
         * Preserve {@code PlayQueueActivity}'s {@link Player#isPlaying()} guards around
         * {@link Player#playPause()} for end-call, media-play, and media-pause keys.
         */
        GUARDED_PLAY_PAUSE
    }

    private PlayerTransportKeyDispatcher() {
    }

    public static boolean dispatch(@Nullable final Player player, final int keyCode) {
        return dispatch(player, keyCode, PlayPauseMode.DIRECT, null);
    }

    public static boolean dispatch(@Nullable final Player player,
                                   final int keyCode,
                                   @Nullable final Runnable onSpeedChanged) {
        return dispatch(player, keyCode, PlayPauseMode.DIRECT, onSpeedChanged);
    }

    /**
     * Dispatches a shared transport key to {@code player}.
     *
     * @param player         the player to control, or {@code null}
     * @param keyCode        the Android {@link KeyEvent} key code
     * @param playPauseMode  dispatch mode for explicit play/pause/end-call keys
     * @param onSpeedChanged optional callback run synchronously after speed-step keys
     * @return {@code true} if the key was handled, {@code false} otherwise
     */
    public static boolean dispatch(@Nullable final Player player,
                                   final int keyCode,
                                   @NonNull final PlayPauseMode playPauseMode,
                                   @Nullable final Runnable onSpeedChanged) {
        if (player == null) {
            return false;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_5:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            // FlipPipe: the green Call key toggles play/pause and the red End key pauses,
            // like a flip phone's own music player. Only while a player is open - with no
            // player these keys keep their phone behaviour.
            case KeyEvent.KEYCODE_CALL:
                player.playPause();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (playPauseMode == PlayPauseMode.GUARDED_PLAY_PAUSE) {
                    if (!player.isPlaying()) {
                        player.playPause();
                    }
                } else {
                    player.play();
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_ENDCALL:
                if (playPauseMode == PlayPauseMode.GUARDED_PLAY_PAUSE) {
                    if (player.isPlaying()) {
                        player.playPause();
                    }
                } else {
                    player.pause();
                }
                return true;
            case KeyEvent.KEYCODE_4:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                player.fastRewind();
                return true;
            case KeyEvent.KEYCODE_6:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                player.fastForward();
                return true;
            case KeyEvent.KEYCODE_1:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                player.playPrevious();
                return true;
            case KeyEvent.KEYCODE_3:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                player.playNext();
                return true;
            case KeyEvent.KEYCODE_7:
                player.cycleNextRepeatMode();
                return true;
            case KeyEvent.KEYCODE_9:
                player.toggleShuffleModeEnabled();
                return true;
            case KeyEvent.KEYCODE_2:
                player.stepPlaybackSpeed(false);
                if (onSpeedChanged != null) {
                    onSpeedChanged.run();
                }
                return true;
            case KeyEvent.KEYCODE_8:
                player.stepPlaybackSpeed(true);
                if (onSpeedChanged != null) {
                    onSpeedChanged.run();
                }
                return true;
            case KeyEvent.KEYCODE_0:
                player.cycleSleepTimer();
                return true;
            default:
                return false;
        }
    }
}

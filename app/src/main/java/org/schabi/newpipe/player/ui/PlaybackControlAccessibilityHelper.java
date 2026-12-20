package org.schabi.newpipe.player.ui;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.ViewCompat;

import org.schabi.newpipe.R;
import org.schabi.newpipe.player.Player;

/**
 * Stateless helper for updating playback control visuals together with their
 * TalkBack accessibility metadata across queue, mini-player, and video player UIs.
 *
 * <p>Action-switching controls (play/pause/replay, mute/unmute, enter/exit fullscreen)
 * update {@link View#setContentDescription(CharSequence)}. Stateful mode toggles
 * (repeat and shuffle) preserve a stable control name via
 * {@link View#setContentDescription(CharSequence)} and announce their current mode via
 * {@link ViewCompat#setStateDescription(View, CharSequence)} for API 23+ compatibility.</p>
 */
public final class PlaybackControlAccessibilityHelper {
    static final int SHUFFLE_ENABLED_ALPHA = 255;
    static final int SHUFFLE_DISABLED_ALPHA = 77;

    /**
     * Action that will be performed when a play/pause/replay button is activated.
     */
    public enum PlayPauseAction {
        PLAY,
        PAUSE,
        REPLAY
    }

    @FunctionalInterface
    interface StateDescriptionSetter {
        void setStateDescription(@NonNull View view, @Nullable CharSequence stateDescription);
    }

    private PlaybackControlAccessibilityHelper() {
    }

    /**
     * Updates a play/pause/replay button's icon and action content description.
     *
     * @param button the playback button to update
     * @param action the action performed when the button is clicked
     */
    public static void updatePlayPauseButton(@NonNull final ImageView button,
                                             @NonNull final PlayPauseAction action) {
        button.setImageResource(getPlayPauseDrawableRes(action));
        button.setContentDescription(
                button.getContext().getString(getPlayPauseContentDescriptionRes(action)));
    }

    /**
     * Updates a binary play/pause button (such as the mini-player overlay button)
     * based on whether playback is currently active.
     *
     * @param button    the play/pause button to update
     * @param isPlaying whether playback is currently active
     */
    public static void updatePlayPauseButton(@NonNull final ImageView button,
                                             final boolean isPlaying) {
        updatePlayPauseButton(button, isPlaying ? PlayPauseAction.PAUSE : PlayPauseAction.PLAY);
    }

    /**
     * Updates a play/pause/replay button from a {@link Player} state constant.
     * Non-actionable states (such as buffering or blocked) leave the button unchanged.
     *
     * @param button      the play/pause button to update
     * @param playerState the current {@link Player} state constant
     */
    public static void updatePlayPauseButtonForPlayerState(@NonNull final ImageView button,
                                                           final int playerState) {
        final PlayPauseAction action = mapPlayerStateToAction(playerState);
        if (action != null) {
            updatePlayPauseButton(button, action);
        }
    }

    /**
     * Updates a repeat mode toggle button's icon, stable control name, and state description.
     *
     * @param button     the repeat button to update
     * @param repeatMode the ExoPlayer repeat mode constant
     */
    public static void updateRepeatButton(
            @NonNull final ImageView button,
            @com.google.android.exoplayer2.Player.RepeatMode final int repeatMode) {
        updateRepeatButton(button, repeatMode, ViewCompat::setStateDescription);
    }

    @VisibleForTesting
    static void updateRepeatButton(
            @NonNull final ImageView button,
            @com.google.android.exoplayer2.Player.RepeatMode final int repeatMode,
            @NonNull final StateDescriptionSetter stateDescriptionSetter) {
        final Context context = button.getContext();
        button.setImageResource(getRepeatDrawableRes(repeatMode));
        button.setContentDescription(context.getString(R.string.notification_action_repeat));
        stateDescriptionSetter.setStateDescription(
                button, context.getString(getRepeatStateDescriptionRes(repeatMode)));
    }

    /**
     * Updates a shuffle toggle button's alpha, stable control name, and state description.
     *
     * @param button   the shuffle button to update
     * @param shuffled whether shuffle mode is enabled
     */
    public static void updateShuffleButton(@NonNull final ImageView button,
                                           final boolean shuffled) {
        updateShuffleButton(button, shuffled, ViewCompat::setStateDescription);
    }

    @VisibleForTesting
    static void updateShuffleButton(@NonNull final ImageView button,
                                    final boolean shuffled,
                                    @NonNull final StateDescriptionSetter stateDescriptionSetter) {
        final Context context = button.getContext();
        button.setImageAlpha(getShuffleAlpha(shuffled));
        button.setContentDescription(context.getString(R.string.notification_action_shuffle));
        stateDescriptionSetter.setStateDescription(
                button, context.getString(getShuffleStateDescriptionRes(shuffled)));
    }

    /**
     * Updates a mute/unmute button's icon and action content description.
     *
     * @param button  the mute toggle button to update
     * @param isMuted whether audio is currently muted
     */
    public static void updateMuteButton(@NonNull final ImageView button,
                                        final boolean isMuted) {
        button.setImageResource(getMuteDrawableRes(isMuted));
        button.setContentDescription(
                button.getContext().getString(getMuteContentDescriptionRes(isMuted)));
    }

    /**
     * Updates a fullscreen toggle button's icon and action content description.
     *
     * @param button       the fullscreen toggle button to update
     * @param isFullscreen whether the player is currently in fullscreen mode
     */
    public static void updateFullscreenButton(@NonNull final ImageView button,
                                              final boolean isFullscreen) {
        button.setImageResource(getFullscreenDrawableRes(isFullscreen));
        button.setContentDescription(
                button.getContext().getString(getFullscreenContentDescriptionRes(isFullscreen)));
    }

    @Nullable
    static PlayPauseAction mapPlayerStateToAction(final int playerState) {
        return switch (playerState) {
            case Player.STATE_PAUSED -> PlayPauseAction.PLAY;
            case Player.STATE_PLAYING -> PlayPauseAction.PAUSE;
            case Player.STATE_COMPLETED -> PlayPauseAction.REPLAY;
            default -> null;
        };
    }

    @DrawableRes
    static int getPlayPauseDrawableRes(@NonNull final PlayPauseAction action) {
        return switch (action) {
            case PLAY -> R.drawable.ic_play_arrow;
            case PAUSE -> R.drawable.ic_pause;
            case REPLAY -> R.drawable.ic_replay;
        };
    }

    @StringRes
    static int getPlayPauseContentDescriptionRes(@NonNull final PlayPauseAction action) {
        return switch (action) {
            case PLAY -> R.string.play;
            case PAUSE -> R.string.pause;
            case REPLAY -> R.string.replay;
        };
    }

    @DrawableRes
    static int getRepeatDrawableRes(
            @com.google.android.exoplayer2.Player.RepeatMode final int repeatMode) {
        return switch (repeatMode) {
            case com.google.android.exoplayer2.Player.REPEAT_MODE_ALL ->
                    com.google.android.exoplayer2.ui.R.drawable.exo_controls_repeat_all;
            case com.google.android.exoplayer2.Player.REPEAT_MODE_ONE ->
                    com.google.android.exoplayer2.ui.R.drawable.exo_controls_repeat_one;
            default -> com.google.android.exoplayer2.ui.R.drawable.exo_controls_repeat_off;
        };
    }

    @StringRes
    static int getRepeatStateDescriptionRes(
            @com.google.android.exoplayer2.Player.RepeatMode final int repeatMode) {
        return switch (repeatMode) {
            case com.google.android.exoplayer2.Player.REPEAT_MODE_ALL -> R.string.repeat_mode_all;
            case com.google.android.exoplayer2.Player.REPEAT_MODE_ONE -> R.string.repeat_mode_one;
            default -> R.string.repeat_mode_off;
        };
    }

    static int getShuffleAlpha(final boolean shuffled) {
        return shuffled ? SHUFFLE_ENABLED_ALPHA : SHUFFLE_DISABLED_ALPHA;
    }

    @StringRes
    static int getShuffleStateDescriptionRes(final boolean shuffled) {
        return shuffled ? R.string.shuffle_mode_on : R.string.shuffle_mode_off;
    }

    @DrawableRes
    static int getMuteDrawableRes(final boolean isMuted) {
        return isMuted ? R.drawable.ic_volume_off : R.drawable.ic_volume_up;
    }

    @StringRes
    static int getMuteContentDescriptionRes(final boolean isMuted) {
        return isMuted ? R.string.unmute : R.string.mute;
    }

    @DrawableRes
    static int getFullscreenDrawableRes(final boolean isFullscreen) {
        return isFullscreen ? R.drawable.ic_fullscreen_exit : R.drawable.ic_fullscreen;
    }

    @StringRes
    static int getFullscreenContentDescriptionRes(final boolean isFullscreen) {
        return isFullscreen ? R.string.exit_fullscreen : R.string.enter_fullscreen;
    }
}

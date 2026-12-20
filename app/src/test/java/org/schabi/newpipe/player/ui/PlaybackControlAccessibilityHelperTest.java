package org.schabi.newpipe.player.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.widget.ImageView;

import org.junit.Before;
import org.junit.Test;
import org.schabi.newpipe.R;
import org.schabi.newpipe.player.Player;
import org.schabi.newpipe.player.ui.PlaybackControlAccessibilityHelper.PlayPauseAction;
import org.schabi.newpipe.player.ui.PlaybackControlAccessibilityHelper.StateDescriptionSetter;

public class PlaybackControlAccessibilityHelperTest {
    private Context context;
    private ImageView button;
    private StateDescriptionSetter stateDescriptionSetter;

    @Before
    public void setUp() {
        context = mock(Context.class);
        button = mock(ImageView.class);
        stateDescriptionSetter = mock(StateDescriptionSetter.class);
        when(button.getContext()).thenReturn(context);

        when(context.getString(R.string.play)).thenReturn("Play");
        when(context.getString(R.string.pause)).thenReturn("Pause");
        when(context.getString(R.string.replay)).thenReturn("Replay");
        when(context.getString(R.string.mute)).thenReturn("Mute");
        when(context.getString(R.string.unmute)).thenReturn("Unmute");
        when(context.getString(R.string.enter_fullscreen)).thenReturn("Enter fullscreen");
        when(context.getString(R.string.exit_fullscreen)).thenReturn("Exit fullscreen");
        when(context.getString(R.string.notification_action_repeat)).thenReturn("Repeat");
        when(context.getString(R.string.notification_action_shuffle)).thenReturn("Shuffle");
        when(context.getString(R.string.repeat_mode_off)).thenReturn("Repeat off");
        when(context.getString(R.string.repeat_mode_one)).thenReturn("Repeat one");
        when(context.getString(R.string.repeat_mode_all)).thenReturn("Repeat all");
        when(context.getString(R.string.shuffle_mode_on)).thenReturn("Shuffle on");
        when(context.getString(R.string.shuffle_mode_off)).thenReturn("Shuffle off");
    }

    @Test
    public void updatePlayPauseButtonActionMappings() {
        PlaybackControlAccessibilityHelper.updatePlayPauseButton(button, PlayPauseAction.PLAY);
        verify(button).setImageResource(R.drawable.ic_play_arrow);
        verify(button).setContentDescription("Play");

        PlaybackControlAccessibilityHelper.updatePlayPauseButton(button, PlayPauseAction.PAUSE);
        verify(button).setImageResource(R.drawable.ic_pause);
        verify(button).setContentDescription("Pause");

        PlaybackControlAccessibilityHelper.updatePlayPauseButton(button, PlayPauseAction.REPLAY);
        verify(button).setImageResource(R.drawable.ic_replay);
        verify(button).setContentDescription("Replay");
    }

    @Test
    public void updatePlayPauseButtonBooleanOverlayStates() {
        PlaybackControlAccessibilityHelper.updatePlayPauseButton(button, true);
        verify(button).setImageResource(R.drawable.ic_pause);
        verify(button).setContentDescription("Pause");

        PlaybackControlAccessibilityHelper.updatePlayPauseButton(button, false);
        verify(button).setImageResource(R.drawable.ic_play_arrow);
        verify(button).setContentDescription("Play");
    }

    @Test
    public void updatePlayPauseButtonForPlayerStates() {
        PlaybackControlAccessibilityHelper.updatePlayPauseButtonForPlayerState(
                button, Player.STATE_PAUSED);
        verify(button).setImageResource(R.drawable.ic_play_arrow);
        verify(button).setContentDescription("Play");

        PlaybackControlAccessibilityHelper.updatePlayPauseButtonForPlayerState(
                button, Player.STATE_PLAYING);
        verify(button).setImageResource(R.drawable.ic_pause);
        verify(button).setContentDescription("Pause");

        PlaybackControlAccessibilityHelper.updatePlayPauseButtonForPlayerState(
                button, Player.STATE_COMPLETED);
        verify(button).setImageResource(R.drawable.ic_replay);
        verify(button).setContentDescription("Replay");
    }

    @Test
    public void updatePlayPauseButtonIgnoresNonActionablePlayerStates() {
        assertNull(PlaybackControlAccessibilityHelper.mapPlayerStateToAction(
                Player.STATE_BUFFERING));
        assertNull(PlaybackControlAccessibilityHelper.mapPlayerStateToAction(
                Player.STATE_BLOCKED));

        final ImageView untouchedButton = mock(ImageView.class);
        PlaybackControlAccessibilityHelper.updatePlayPauseButtonForPlayerState(
                untouchedButton, Player.STATE_BUFFERING);
        PlaybackControlAccessibilityHelper.updatePlayPauseButtonForPlayerState(
                untouchedButton, Player.STATE_BLOCKED);
        verifyNoMoreInteractions(untouchedButton);
    }

    @Test
    public void updateRepeatButtonModes() {
        PlaybackControlAccessibilityHelper.updateRepeatButton(
                button,
                com.google.android.exoplayer2.Player.REPEAT_MODE_OFF,
                stateDescriptionSetter);
        verify(button).setImageResource(
                com.google.android.exoplayer2.ui.R.drawable.exo_controls_repeat_off);
        verify(button).setContentDescription("Repeat");
        verify(stateDescriptionSetter).setStateDescription(button, "Repeat off");

        PlaybackControlAccessibilityHelper.updateRepeatButton(
                button,
                com.google.android.exoplayer2.Player.REPEAT_MODE_ONE,
                stateDescriptionSetter);
        verify(button).setImageResource(
                com.google.android.exoplayer2.ui.R.drawable.exo_controls_repeat_one);
        verify(stateDescriptionSetter).setStateDescription(button, "Repeat one");

        PlaybackControlAccessibilityHelper.updateRepeatButton(
                button,
                com.google.android.exoplayer2.Player.REPEAT_MODE_ALL,
                stateDescriptionSetter);
        verify(button).setImageResource(
                com.google.android.exoplayer2.ui.R.drawable.exo_controls_repeat_all);
        verify(stateDescriptionSetter).setStateDescription(button, "Repeat all");
    }

    @Test
    public void updateShuffleButtonStates() {
        PlaybackControlAccessibilityHelper.updateShuffleButton(
                button, true, stateDescriptionSetter);
        verify(button).setImageAlpha(PlaybackControlAccessibilityHelper.SHUFFLE_ENABLED_ALPHA);
        verify(button).setContentDescription("Shuffle");
        verify(stateDescriptionSetter).setStateDescription(button, "Shuffle on");

        PlaybackControlAccessibilityHelper.updateShuffleButton(
                button, false, stateDescriptionSetter);
        verify(button).setImageAlpha(PlaybackControlAccessibilityHelper.SHUFFLE_DISABLED_ALPHA);
        verify(stateDescriptionSetter).setStateDescription(button, "Shuffle off");
    }

    @Test
    public void updateMuteButtonStates() {
        PlaybackControlAccessibilityHelper.updateMuteButton(button, true);
        verify(button).setImageResource(R.drawable.ic_volume_off);
        verify(button).setContentDescription("Unmute");

        PlaybackControlAccessibilityHelper.updateMuteButton(button, false);
        verify(button).setImageResource(R.drawable.ic_volume_up);
        verify(button).setContentDescription("Mute");
    }

    @Test
    public void updateFullscreenButtonStates() {
        PlaybackControlAccessibilityHelper.updateFullscreenButton(button, true);
        verify(button).setImageResource(R.drawable.ic_fullscreen_exit);
        verify(button).setContentDescription("Exit fullscreen");

        PlaybackControlAccessibilityHelper.updateFullscreenButton(button, false);
        verify(button).setImageResource(R.drawable.ic_fullscreen);
        verify(button).setContentDescription("Enter fullscreen");
    }

    @Test
    public void pureResourceMappingsCoverEveryState() {
        assertEquals(R.drawable.ic_play_arrow,
                PlaybackControlAccessibilityHelper.getPlayPauseDrawableRes(PlayPauseAction.PLAY));
        assertEquals(R.string.play,
                PlaybackControlAccessibilityHelper.getPlayPauseContentDescriptionRes(
                        PlayPauseAction.PLAY));
        assertEquals(R.drawable.ic_pause,
                PlaybackControlAccessibilityHelper.getPlayPauseDrawableRes(PlayPauseAction.PAUSE));
        assertEquals(R.string.pause,
                PlaybackControlAccessibilityHelper.getPlayPauseContentDescriptionRes(
                        PlayPauseAction.PAUSE));
        assertEquals(R.drawable.ic_replay,
                PlaybackControlAccessibilityHelper.getPlayPauseDrawableRes(PlayPauseAction.REPLAY));
        assertEquals(R.string.replay,
                PlaybackControlAccessibilityHelper.getPlayPauseContentDescriptionRes(
                        PlayPauseAction.REPLAY));

        assertEquals(R.string.repeat_mode_off,
                PlaybackControlAccessibilityHelper.getRepeatStateDescriptionRes(
                        com.google.android.exoplayer2.Player.REPEAT_MODE_OFF));
        assertEquals(R.string.repeat_mode_one,
                PlaybackControlAccessibilityHelper.getRepeatStateDescriptionRes(
                        com.google.android.exoplayer2.Player.REPEAT_MODE_ONE));
        assertEquals(R.string.repeat_mode_all,
                PlaybackControlAccessibilityHelper.getRepeatStateDescriptionRes(
                        com.google.android.exoplayer2.Player.REPEAT_MODE_ALL));

        assertEquals(255, PlaybackControlAccessibilityHelper.getShuffleAlpha(true));
        assertEquals(77, PlaybackControlAccessibilityHelper.getShuffleAlpha(false));
        assertEquals(R.string.shuffle_mode_on,
                PlaybackControlAccessibilityHelper.getShuffleStateDescriptionRes(true));
        assertEquals(R.string.shuffle_mode_off,
                PlaybackControlAccessibilityHelper.getShuffleStateDescriptionRes(false));

        assertEquals(R.drawable.ic_volume_off,
                PlaybackControlAccessibilityHelper.getMuteDrawableRes(true));
        assertEquals(R.string.unmute,
                PlaybackControlAccessibilityHelper.getMuteContentDescriptionRes(true));
        assertEquals(R.drawable.ic_volume_up,
                PlaybackControlAccessibilityHelper.getMuteDrawableRes(false));
        assertEquals(R.string.mute,
                PlaybackControlAccessibilityHelper.getMuteContentDescriptionRes(false));

        assertEquals(R.drawable.ic_fullscreen_exit,
                PlaybackControlAccessibilityHelper.getFullscreenDrawableRes(true));
        assertEquals(R.string.exit_fullscreen,
                PlaybackControlAccessibilityHelper.getFullscreenContentDescriptionRes(true));
        assertEquals(R.drawable.ic_fullscreen,
                PlaybackControlAccessibilityHelper.getFullscreenDrawableRes(false));
        assertEquals(R.string.enter_fullscreen,
                PlaybackControlAccessibilityHelper.getFullscreenContentDescriptionRes(false));
    }
}

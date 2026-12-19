package org.schabi.newpipe.util;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.schabi.newpipe.player.helper.PlayerHolder;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class KeyHelperTest {

    private MockedStatic<PlayerHolder> playerHolderStatic;
    private PlayerHolder playerHolder;
    private Activity activity;
    private InputMethodManager imm;
    private AudioManager audioManager;

    @Before
    public void setUp() {
        playerHolder = mock(PlayerHolder.class);
        playerHolderStatic = mockStatic(PlayerHolder.class);
        playerHolderStatic.when(PlayerHolder::getInstance).thenReturn(playerHolder);
        when(playerHolder.isPlayerOpen()).thenReturn(true);

        activity = mock(Activity.class);
        imm = mock(InputMethodManager.class);
        audioManager = mock(AudioManager.class);

        when(activity.getCurrentFocus()).thenReturn(mock(View.class));
        when(activity.getSystemService(Context.INPUT_METHOD_SERVICE)).thenReturn(imm);
        when(activity.getSystemService(Context.AUDIO_SERVICE)).thenReturn(audioManager);
        when(imm.isAcceptingText()).thenReturn(false);
    }

    @After
    public void tearDown() {
        playerHolderStatic.close();
    }

    private static KeyEvent keyDown(final int repeatCount) {
        final KeyEvent event = mock(KeyEvent.class);
        when(event.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        when(event.getRepeatCount()).thenReturn(repeatCount);
        return event;
    }

    @Test
    public void dispatchTransportKeyRoutesExtendedControlsToPlayerHolder() {
        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_2, keyDown(0)));
        verify(playerHolder).stepPlaybackSpeed(false);

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_8, keyDown(0)));
        verify(playerHolder).stepPlaybackSpeed(true);

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_7, keyDown(0)));
        verify(playerHolder).cycleNextRepeatMode();

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_9, keyDown(0)));
        verify(playerHolder).toggleShuffleModeEnabled();

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_0, keyDown(0)));
        verify(playerHolder).cycleSleepTimer();

        verifyNoInteractions(audioManager);
    }

    @Test
    public void dispatchTransportKeyAllowsRepeatsForSpeedKeys() {
        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_2, keyDown(1)));
        verify(playerHolder).stepPlaybackSpeed(false);

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_8, keyDown(2)));
        verify(playerHolder).stepPlaybackSpeed(true);
    }

    @Test
    public void dispatchTransportKeySwallowsRepeatsForOneShotExtendedKeys() {
        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_7, keyDown(1)));
        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_9, keyDown(1)));
        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_0, keyDown(1)));

        verify(playerHolder, never()).cycleNextRepeatMode();
        verify(playerHolder, never()).toggleShuffleModeEnabled();
        verify(playerHolder, never()).cycleSleepTimer();
    }

    @Test
    public void dispatchTransportKeyPassesThroughHeldNonTransportKeys() {
        final int[] nonTransportKeys = {
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_STAR,
            KeyEvent.KEYCODE_POUND,
            KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_A
        };

        for (final int keyCode : nonTransportKeys) {
            assertFalse("Expected pass-through for held keyCode " + keyCode,
                    KeyHelper.dispatchTransportKey(activity, keyCode, keyDown(1)));
        }

        verify(playerHolder, never()).isPlayerOpen();
        verifyNoInteractions(audioManager);
    }

    @Test
    public void dispatchTransportKeySuppressesDigitsWhenEditTextFocused() {
        when(activity.getCurrentFocus()).thenReturn(mock(EditText.class));

        final int[] digitKeys = {
            KeyEvent.KEYCODE_0,
            KeyEvent.KEYCODE_2,
            KeyEvent.KEYCODE_5,
            KeyEvent.KEYCODE_7,
            KeyEvent.KEYCODE_8,
            KeyEvent.KEYCODE_9
        };

        for (final int keyCode : digitKeys) {
            assertFalse(KeyHelper.dispatchTransportKey(activity, keyCode, keyDown(0)));
        }

        verify(playerHolder, never()).stepPlaybackSpeed(false);
        verify(playerHolder, never()).stepPlaybackSpeed(true);
        verify(playerHolder, never()).cycleNextRepeatMode();
        verify(playerHolder, never()).toggleShuffleModeEnabled();
        verify(playerHolder, never()).cycleSleepTimer();
        verifyNoInteractions(audioManager);
    }

    @Test
    public void dispatchTransportKeySuppressesDigitsWhenImeAcceptingText() {
        when(imm.isAcceptingText()).thenReturn(true);

        final int[] digitKeys = {
            KeyEvent.KEYCODE_0,
            KeyEvent.KEYCODE_2,
            KeyEvent.KEYCODE_5,
            KeyEvent.KEYCODE_7,
            KeyEvent.KEYCODE_8,
            KeyEvent.KEYCODE_9
        };

        for (final int keyCode : digitKeys) {
            assertFalse(KeyHelper.dispatchTransportKey(activity, keyCode, keyDown(0)));
        }

        verify(playerHolder, never()).stepPlaybackSpeed(false);
        verify(playerHolder, never()).stepPlaybackSpeed(true);
        verify(playerHolder, never()).cycleNextRepeatMode();
        verify(playerHolder, never()).toggleShuffleModeEnabled();
        verify(playerHolder, never()).cycleSleepTimer();
        verifyNoInteractions(audioManager);
    }

    @Test
    public void dispatchTransportKeyExemptsCallAndEndKeysFromTextGuards() {
        when(activity.getCurrentFocus()).thenReturn(mock(EditText.class));
        when(imm.isAcceptingText()).thenReturn(true);

        try (MockedConstruction<KeyEvent> ignored = mockConstruction(KeyEvent.class)) {
            assertTrue(KeyHelper.dispatchTransportKey(
                    activity, KeyEvent.KEYCODE_CALL, keyDown(0)));
            assertTrue(KeyHelper.dispatchTransportKey(
                    activity, KeyEvent.KEYCODE_ENDCALL, keyDown(0)));
        }

        verify(audioManager, times(4)).dispatchMediaKeyEvent(any(KeyEvent.class));
    }

    @Test
    public void dispatchTransportKeyReturnsFalseWhenNoPlayerOpen() {
        when(playerHolder.isPlayerOpen()).thenReturn(false);

        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_2, keyDown(0)));
        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_7, keyDown(0)));
        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_0, keyDown(0)));

        verify(playerHolder, never()).stepPlaybackSpeed(false);
        verify(playerHolder, never()).cycleNextRepeatMode();
        verify(playerHolder, never()).cycleSleepTimer();
    }

    @Test
    public void dispatchTransportKeyReturnsFalseOnKeyUp() {
        final KeyEvent keyUp = mock(KeyEvent.class);
        when(keyUp.getAction()).thenReturn(KeyEvent.ACTION_UP);
        when(keyUp.getRepeatCount()).thenReturn(0);

        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_2, keyUp));
        verify(playerHolder, never()).isPlayerOpen();
    }
}

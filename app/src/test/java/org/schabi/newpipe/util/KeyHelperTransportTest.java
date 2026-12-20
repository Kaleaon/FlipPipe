package org.schabi.newpipe.util;

import android.app.Activity;
import android.content.Context;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.schabi.newpipe.player.Player;
import org.schabi.newpipe.player.PlayerService;
import org.schabi.newpipe.player.helper.PlayerHolder;

import java.lang.reflect.Field;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

public class KeyHelperTransportTest {

    private static final int[] CANONICAL_TRANSPORT_KEYS = {
        KeyEvent.KEYCODE_0,
        KeyEvent.KEYCODE_1,
        KeyEvent.KEYCODE_2,
        KeyEvent.KEYCODE_3,
        KeyEvent.KEYCODE_4,
        KeyEvent.KEYCODE_5,
        KeyEvent.KEYCODE_6,
        KeyEvent.KEYCODE_7,
        KeyEvent.KEYCODE_8,
        KeyEvent.KEYCODE_9,
        KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_CALL,
        KeyEvent.KEYCODE_ENDCALL,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_REWIND,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_NEXT
    };

    private static final int[] NON_TRANSPORT_KEYS = {
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_STAR,
        KeyEvent.KEYCODE_POUND,
        KeyEvent.KEYCODE_DEL,
        KeyEvent.KEYCODE_VOLUME_UP,
        KeyEvent.KEYCODE_SOFT_LEFT,
        KeyEvent.KEYCODE_A
    };

    private static MockedStatic<Log> mockedLog;

    private Activity activity;
    private InputMethodManager imm;
    private Player player;
    private PlayerService playerService;

    @BeforeClass
    public static void setUpClass() {
        mockedLog = mockStatic(Log.class);
        mockedLog.when(() -> Log.isLoggable(anyString(), anyInt())).thenReturn(false);
    }

    @AfterClass
    public static void tearDownClass() {
        if (mockedLog != null) {
            mockedLog.close();
            mockedLog = null;
        }
    }

    @Before
    public void setUp() throws Exception {
        activity = mock(Activity.class);
        imm = mock(InputMethodManager.class);
        player = mock(Player.class);
        playerService = mock(PlayerService.class);

        when(activity.getSystemService(Context.INPUT_METHOD_SERVICE)).thenReturn(imm);
        when(imm.isAcceptingText()).thenReturn(false);
        when(playerService.getPlayer()).thenReturn(player);
        setPlayerServiceOnHolder(playerService);
    }

    @After
    public void tearDown() throws Exception {
        setPlayerServiceOnHolder(null);
    }

    @Test
    public void isTransportKeyMatchesCanonicalSet() {
        for (final int keyCode : CANONICAL_TRANSPORT_KEYS) {
            assertTrue("Expected transport key: " + keyCode, KeyHelper.isTransportKey(keyCode));
        }
        for (final int keyCode : NON_TRANSPORT_KEYS) {
            assertFalse("Expected non-transport key: " + keyCode,
                    KeyHelper.isTransportKey(keyCode));
        }
    }

    @Test
    public void handleTransportKeyNullPlayerReturnsFalse() {
        assertFalse(KeyHelper.handleTransportKey(null, KeyEvent.KEYCODE_5));
        assertFalse(KeyHelper.handleTransportKey(null, KeyEvent.KEYCODE_SPACE));
    }

    @Test
    public void handleTransportKeyDispatchesAllCanonicalMappings() {
        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_0));
        verify(player).cycleSleepTimer();

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_1));
        verify(player).playPrevious();

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_2));
        verify(player).stepPlaybackSpeed(false);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_3));
        verify(player).playNext();

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_4));
        verify(player).fastRewind();

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_5));
        verify(player).playPause();

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_6));
        verify(player).fastForward();

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_7));
        verify(player).cycleNextRepeatMode();

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_8));
        verify(player).stepPlaybackSpeed(true);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_9));
        verify(player).toggleShuffleModeEnabled();

        verifyNoMoreInteractions(player);
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_SPACE));
        verify(player).playPause();
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_CALL));
        verify(player).playPause();
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        verify(player).playPause();
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_MEDIA_PLAY));
        verify(player).play();
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_MEDIA_PAUSE));
        verify(player).pause();
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_ENDCALL));
        verify(player).pause();
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_MEDIA_REWIND));
        verify(player).fastRewind();
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD));
        verify(player).fastForward();
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        verify(player).playPrevious();
        reset(player);

        assertTrue(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_MEDIA_NEXT));
        verify(player).playNext();
        reset(player);

        assertFalse(KeyHelper.handleTransportKey(player, KeyEvent.KEYCODE_MENU));
        verifyNoInteractions(player);
    }

    @Test
    public void playerHolderDispatchTransportKeyRespectsPlayerOpenState() throws Exception {
        assertTrue(PlayerHolder.getInstance().dispatchTransportKey(KeyEvent.KEYCODE_0));
        verify(player).cycleSleepTimer();
        reset(player);

        setPlayerServiceOnHolder(null);
        assertFalse(PlayerHolder.getInstance().isPlayerOpen());
        assertFalse(PlayerHolder.getInstance().dispatchTransportKey(KeyEvent.KEYCODE_0));
        verifyNoInteractions(player);
    }

    @Test
    public void dispatchTransportKeyRoutesFullKeySetDirectlyToPlayer() {
        for (final int keyCode : CANONICAL_TRANSPORT_KEYS) {
            assertTrue("Expected keyCode " + keyCode + " to be dispatched",
                    KeyHelper.dispatchTransportKey(activity, keyCode, downEvent(0)));
        }
        verify(player).cycleSleepTimer();
        verify(player).stepPlaybackSpeed(false);
        verify(player).stepPlaybackSpeed(true);
        verify(player).cycleNextRepeatMode();
        verify(player).toggleShuffleModeEnabled();
        verify(player).play();
    }

    @Test
    public void dispatchTransportKeyDoesNotSwallowHeldNonTransportKeys() {
        for (final int keyCode : NON_TRANSPORT_KEYS) {
            assertFalse("Expected non-transport press to fall through: " + keyCode,
                    KeyHelper.dispatchTransportKey(activity, keyCode, downEvent(0)));
            assertFalse("Expected held non-transport repeat to fall through: " + keyCode,
                    KeyHelper.dispatchTransportKey(activity, keyCode, downEvent(3)));
        }
        verifyNoInteractions(player);
    }

    @Test
    public void dispatchTransportKeyIgnoresActionUpNullEventAndClosedPlayer() throws Exception {
        final KeyEvent upEvent = mock(KeyEvent.class);
        when(upEvent.getAction()).thenReturn(KeyEvent.ACTION_UP);
        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_5, upEvent));
        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_5, null));

        setPlayerServiceOnHolder(null);
        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_5, downEvent(0)));
        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_CALL, downEvent(0)));
        verifyNoInteractions(player);
    }

    @Test
    public void dispatchTransportKeyPreservesEditTextGuardExceptCallAndEnd() {
        final EditText editText = mock(EditText.class);
        when(activity.getCurrentFocus()).thenReturn(editText);

        final int[] typingKeys = {
            KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2,
            KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5,
            KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_8,
            KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_SPACE
        };
        for (final int keyCode : typingKeys) {
            assertFalse("Expected EditText to keep key " + keyCode,
                    KeyHelper.dispatchTransportKey(activity, keyCode, downEvent(0)));
        }
        verifyNoInteractions(player);

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_CALL, downEvent(0)));
        verify(player).playPause();
        assertTrue(KeyHelper.dispatchTransportKey(
                activity, KeyEvent.KEYCODE_ENDCALL, downEvent(0)));
        verify(player).pause();
    }

    @Test
    public void dispatchTransportKeyPreservesComposeImeGuardExceptCallAndEnd() {
        when(activity.getCurrentFocus()).thenReturn(mock(View.class));
        when(imm.isAcceptingText()).thenReturn(true);

        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_2, downEvent(0)));
        assertFalse(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_SPACE, downEvent(0)));
        verifyNoInteractions(player);

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_CALL, downEvent(0)));
        verify(player).playPause();
        assertTrue(KeyHelper.dispatchTransportKey(
                activity, KeyEvent.KEYCODE_ENDCALL, downEvent(0)));
        verify(player).pause();
    }

    @Test
    public void dispatchTransportKeyRepeatsSeekAndSpeedAndSwallowsOneShotRepeats() {
        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_2, downEvent(2)));
        verify(player).stepPlaybackSpeed(false);

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_8, downEvent(2)));
        verify(player).stepPlaybackSpeed(true);

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_4, downEvent(2)));
        verify(player).fastRewind();

        assertTrue(KeyHelper.dispatchTransportKey(activity, KeyEvent.KEYCODE_6, downEvent(2)));
        verify(player).fastForward();

        reset(player);

        final int[] oneShotKeys = {
            KeyEvent.KEYCODE_0,
            KeyEvent.KEYCODE_1,
            KeyEvent.KEYCODE_3,
            KeyEvent.KEYCODE_5,
            KeyEvent.KEYCODE_7,
            KeyEvent.KEYCODE_9,
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_CALL,
            KeyEvent.KEYCODE_ENDCALL,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_NEXT
        };
        for (final int keyCode : oneShotKeys) {
            assertTrue("Expected repeat to be swallowed for " + keyCode,
                    KeyHelper.dispatchTransportKey(activity, keyCode, downEvent(2)));
        }
        verifyNoInteractions(player);
    }

    private static KeyEvent downEvent(final int repeatCount) {
        final KeyEvent event = mock(KeyEvent.class);
        when(event.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        when(event.getRepeatCount()).thenReturn(repeatCount);
        return event;
    }

    private static void setPlayerServiceOnHolder(final PlayerService service) throws Exception {
        final Field field = PlayerHolder.class.getDeclaredField("playerService");
        field.setAccessible(true);
        field.set(PlayerHolder.getInstance(), service);
    }
}

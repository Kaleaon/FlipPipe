package org.schabi.newpipe.player.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.accessibility.AccessibilityManager;

import org.junit.Test;
import org.schabi.newpipe.R;
import org.schabi.newpipe.player.Player;
import org.schabi.newpipe.player.helper.PlayerHelper;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class VideoPlayerUiControlsHideTimeTest {
    private static final int EXPECTED_ACCESSIBILITY_FLAGS =
            AccessibilityManager.FLAG_CONTENT_CONTROLS
                    | AccessibilityManager.FLAG_CONTENT_ICONS
                    | AccessibilityManager.FLAG_CONTENT_TEXT;

    @Test
    public void defaultPreferenceUsesTouchAndDpadDefaultsWhenNoAccessibilityActive() {
        final AccessibilityManager accessibilityManager = mock(AccessibilityManager.class);
        when(accessibilityManager.isTouchExplorationEnabled()).thenReturn(false);

        assertEquals(
                VideoPlayerUi.DEFAULT_CONTROLS_HIDE_TIME,
                VideoPlayerUi.resolveControlsHideTime(true, 0L, accessibilityManager, null));
        assertEquals(
                VideoPlayerUi.DPAD_CONTROLS_HIDE_TIME,
                VideoPlayerUi.resolveControlsHideTime(false, 0L, accessibilityManager, null));
        verify(accessibilityManager, never()).getRecommendedTimeoutMillis(anyInt(), anyInt());
    }

    @Test
    public void defaultPreferenceHandlesNullAccessibilityManager() {
        assertEquals(
                VideoPlayerUi.DEFAULT_CONTROLS_HIDE_TIME,
                VideoPlayerUi.resolveControlsHideTime(true, 0L, null, null));
        assertEquals(
                VideoPlayerUi.DPAD_CONTROLS_HIDE_TIME,
                VideoPlayerUi.resolveControlsHideTime(false, 0L, null, null));
    }

    @Test
    public void numericPreferencesOverrideDefaultInTouchAndDpadModes() {
        final AccessibilityManager accessibilityManager = mock(AccessibilityManager.class);
        when(accessibilityManager.isTouchExplorationEnabled()).thenReturn(false);

        assertEquals(10_000L, VideoPlayerUi.resolveControlsHideTime(
                true, 10_000L, accessibilityManager, null));
        assertEquals(20_000L, VideoPlayerUi.resolveControlsHideTime(
                true, 20_000L, accessibilityManager, null));
        assertEquals(30_000L, VideoPlayerUi.resolveControlsHideTime(
                false, 30_000L, accessibilityManager, null));
        assertEquals(70_000L, VideoPlayerUi.resolveControlsHideTime(
                false, 70_000L, accessibilityManager, null));
    }

    @Test
    public void neverPreferenceDisablesAutoHide() {
        final AccessibilityManager accessibilityManager = mock(AccessibilityManager.class);
        when(accessibilityManager.isTouchExplorationEnabled()).thenReturn(false);

        assertEquals(
                VideoPlayerUi.CONTROLS_HIDE_TIME_NEVER,
                VideoPlayerUi.resolveControlsHideTime(
                        true,
                        VideoPlayerUi.CONTROLS_HIDE_TIME_NEVER,
                        accessibilityManager,
                        VideoPlayerUi::getRecommendedTimeoutMillisApi29));
        assertEquals(
                VideoPlayerUi.CONTROLS_HIDE_TIME_NEVER,
                VideoPlayerUi.resolveControlsHideTime(
                        false,
                        VideoPlayerUi.CONTROLS_HIDE_TIME_NEVER,
                        accessibilityManager,
                        VideoPlayerUi::getRecommendedTimeoutMillisApi29));
        verify(accessibilityManager, never()).getRecommendedTimeoutMillis(anyInt(), anyInt());
    }

    @Test
    public void touchExplorationEnabledAlwaysDisablesAutoHide() {
        final AccessibilityManager accessibilityManager = mock(AccessibilityManager.class);
        when(accessibilityManager.isTouchExplorationEnabled()).thenReturn(true);

        assertEquals(
                VideoPlayerUi.CONTROLS_HIDE_TIME_NEVER,
                VideoPlayerUi.resolveControlsHideTime(
                        true, 0L, accessibilityManager,
                        VideoPlayerUi::getRecommendedTimeoutMillisApi29));
        assertEquals(
                VideoPlayerUi.CONTROLS_HIDE_TIME_NEVER,
                VideoPlayerUi.resolveControlsHideTime(
                        false, 20_000L, accessibilityManager,
                        VideoPlayerUi::getRecommendedTimeoutMillisApi29));
        verify(accessibilityManager, never()).getRecommendedTimeoutMillis(anyInt(), anyInt());
    }

    @Test
    public void api29RecommendedTimeoutExtendsDefaultWhenSystemTimeoutIsLonger() {
        final AccessibilityManager accessibilityManager = mock(AccessibilityManager.class);
        when(accessibilityManager.isTouchExplorationEnabled()).thenReturn(false);
        when(accessibilityManager.getRecommendedTimeoutMillis(
                (int) VideoPlayerUi.DEFAULT_CONTROLS_HIDE_TIME,
                EXPECTED_ACCESSIBILITY_FLAGS))
                .thenReturn(30_000);
        when(accessibilityManager.getRecommendedTimeoutMillis(
                (int) VideoPlayerUi.DPAD_CONTROLS_HIDE_TIME,
                EXPECTED_ACCESSIBILITY_FLAGS))
                .thenReturn(30_000);

        assertEquals(
                30_000L,
                VideoPlayerUi.resolveControlsHideTime(
                        true, 0L, accessibilityManager,
                        VideoPlayerUi::getRecommendedTimeoutMillisApi29));
        assertEquals(
                30_000L,
                VideoPlayerUi.resolveControlsHideTime(
                        false, 0L, accessibilityManager,
                        VideoPlayerUi::getRecommendedTimeoutMillisApi29));

        verify(accessibilityManager).getRecommendedTimeoutMillis(
                (int) VideoPlayerUi.DEFAULT_CONTROLS_HIDE_TIME,
                EXPECTED_ACCESSIBILITY_FLAGS);
        verify(accessibilityManager).getRecommendedTimeoutMillis(
                (int) VideoPlayerUi.DPAD_CONTROLS_HIDE_TIME,
                EXPECTED_ACCESSIBILITY_FLAGS);
    }

    @Test
    public void api29KeepsLargerOfConfiguredTimeoutAndRecommendedTimeout() {
        final AccessibilityManager accessibilityManager = mock(AccessibilityManager.class);
        when(accessibilityManager.isTouchExplorationEnabled()).thenReturn(false);
        when(accessibilityManager.getRecommendedTimeoutMillis(
                70_000, EXPECTED_ACCESSIBILITY_FLAGS))
                .thenReturn(10_000);
        when(accessibilityManager.getRecommendedTimeoutMillis(
                20_000, EXPECTED_ACCESSIBILITY_FLAGS))
                .thenReturn(20_000);
        when(accessibilityManager.getRecommendedTimeoutMillis(
                10_000, EXPECTED_ACCESSIBILITY_FLAGS))
                .thenReturn(60_000);

        assertEquals(
                70_000L,
                VideoPlayerUi.resolveControlsHideTime(
                        true, 70_000L, accessibilityManager,
                        VideoPlayerUi::getRecommendedTimeoutMillisApi29));
        assertEquals(
                20_000L,
                VideoPlayerUi.resolveControlsHideTime(
                        true, 20_000L, accessibilityManager,
                        VideoPlayerUi::getRecommendedTimeoutMillisApi29));
        assertEquals(
                60_000L,
                VideoPlayerUi.resolveControlsHideTime(
                        false, 10_000L, accessibilityManager,
                        VideoPlayerUi::getRecommendedTimeoutMillisApi29));
    }

    @Test
    public void retrieveControlsHideTimeoutFromPreferencesParsesValuesAndFallsBack() {
        final Player player = mock(Player.class);
        final Context context = mock(Context.class);
        final SharedPreferences prefs = mock(SharedPreferences.class);

        when(player.getContext()).thenReturn(context);
        when(player.getPrefs()).thenReturn(prefs);
        when(context.getString(R.string.controls_hide_timeout_key))
                .thenReturn("controls_hide_timeout");
        when(context.getString(R.string.controls_hide_timeout_default_value))
                .thenReturn("0");

        when(prefs.getString("controls_hide_timeout", "0")).thenReturn("0");
        assertEquals(0L, PlayerHelper.retrieveControlsHideTimeoutFromPreferences(player));

        when(prefs.getString("controls_hide_timeout", "0")).thenReturn("20000");
        assertEquals(20_000L, PlayerHelper.retrieveControlsHideTimeoutFromPreferences(player));

        when(prefs.getString("controls_hide_timeout", "0")).thenReturn("70000");
        assertEquals(70_000L, PlayerHelper.retrieveControlsHideTimeoutFromPreferences(player));

        when(prefs.getString("controls_hide_timeout", "0")).thenReturn("-1");
        assertEquals(
                VideoPlayerUi.CONTROLS_HIDE_TIME_NEVER,
                PlayerHelper.retrieveControlsHideTimeoutFromPreferences(player));

        when(prefs.getString("controls_hide_timeout", "0")).thenReturn(null);
        assertEquals(0L, PlayerHelper.retrieveControlsHideTimeoutFromPreferences(player));

        when(prefs.getString("controls_hide_timeout", "0")).thenReturn("invalid");
        assertEquals(0L, PlayerHelper.retrieveControlsHideTimeoutFromPreferences(player));
    }
}

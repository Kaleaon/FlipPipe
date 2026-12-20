package org.schabi.newpipe.util;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.DisplayMetrics;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.schabi.newpipe.R;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ThemeHelperTest {
    private static final String PACKAGE_NAME = "org.schabi.newpipe";
    private static final String PREFS_NAME = PACKAGE_NAME + "_preferences";
    private static final String THEME_KEY = "theme";
    private static final String LIGHT_THEME = "light_theme";
    private static final String DARK_THEME = "dark_theme";
    private static final String BLACK_THEME = "black_theme";
    private static final String AUTO_DEVICE_THEME = "auto_device_theme";

    @Before
    public void setUp() {
        ThemeHelper.resetWebViewNightModeStateForTesting();
    }

    @After
    public void tearDown() {
        ThemeHelper.resetWebViewNightModeStateForTesting();
    }

    @Test
    @SuppressWarnings("deprecation")
    public void restoreNightModeLightThemeIsNoOp() {
        final Context appContext = mockThemeContext(LIGHT_THEME);
        final Activity activity = mockActivityWithUiMode(Configuration.UI_MODE_NIGHT_NO);
        ThemeHelper.trackLiveActivity(activity);

        ThemeHelper.restoreNightModeAfterWebViewInit(
                appContext, ThemeHelperTest::copyConfiguration);

        verify(activity.getResources(), never()).updateConfiguration(any(), any());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void restoreNightModeDarkThemeResetToNoRestoresNightYes() {
        final Context appContext = mockThemeContext(DARK_THEME);
        final int initialUiMode = Configuration.UI_MODE_TYPE_NORMAL
                | Configuration.UI_MODE_NIGHT_NO;
        final Activity activity = mockActivityWithUiMode(initialUiMode);
        final DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        ThemeHelper.trackLiveActivity(activity);

        ThemeHelper.restoreNightModeAfterWebViewInit(
                appContext, ThemeHelperTest::copyConfiguration);

        final ArgumentCaptor<Configuration> configCaptor =
                ArgumentCaptor.forClass(Configuration.class);
        verify(activity.getResources(), times(1))
                .updateConfiguration(configCaptor.capture(), eq(metrics));
        final Configuration updated = configCaptor.getValue();
        assertEquals(Configuration.UI_MODE_NIGHT_YES,
                updated.uiMode & Configuration.UI_MODE_NIGHT_MASK);
        assertEquals(Configuration.UI_MODE_TYPE_NORMAL,
                updated.uiMode & Configuration.UI_MODE_TYPE_MASK);
    }

    @Test
    @SuppressWarnings("deprecation")
    public void restoreNightModeDarkThemeAlreadyNightYesDoesNotUpdate() {
        final Context appContext = mockThemeContext(DARK_THEME);
        final Activity activity = mockActivityWithUiMode(Configuration.UI_MODE_NIGHT_YES);
        ThemeHelper.trackLiveActivity(activity);

        ThemeHelper.restoreNightModeAfterWebViewInit(
                appContext, ThemeHelperTest::copyConfiguration);

        verify(activity.getResources(), never()).updateConfiguration(any(), any());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void restoreNightModeCalledTwiceIsIdempotent() {
        final Context appContext = mockThemeContext(DARK_THEME);
        final Activity activity = mockActivityWithUiMode(Configuration.UI_MODE_NIGHT_NO);
        ThemeHelper.trackLiveActivity(activity);

        ThemeHelper.restoreNightModeAfterWebViewInit(
                appContext, ThemeHelperTest::copyConfiguration);
        ThemeHelper.restoreNightModeAfterWebViewInit(
                appContext, ThemeHelperTest::copyConfiguration);

        verify(activity.getResources(), times(1)).updateConfiguration(any(), any());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void restoreNightModeLifecycleCallbacksAndDirectActivityContext() {
        final Application application = mock(Application.class);
        final ArgumentCaptor<Application.ActivityLifecycleCallbacks> callbacksCaptor =
                ArgumentCaptor.forClass(Application.ActivityLifecycleCallbacks.class);
        ThemeHelper.registerActivityLifecycleCallbacks(application);
        verify(application).registerActivityLifecycleCallbacks(callbacksCaptor.capture());
        final Application.ActivityLifecycleCallbacks callbacks = callbacksCaptor.getValue();

        final Activity liveActivity = mockActivityWithUiMode(Configuration.UI_MODE_NIGHT_NO);
        final Activity destroyedActivity = mockActivityWithUiMode(Configuration.UI_MODE_NIGHT_NO);
        final Activity recaptchaActivity = mockThemeActivity(
                BLACK_THEME, Configuration.UI_MODE_NIGHT_NO);

        callbacks.onActivityCreated(liveActivity, null);
        callbacks.onActivityCreated(destroyedActivity, null);
        callbacks.onActivityDestroyed(destroyedActivity);

        ThemeHelper.restoreNightModeAfterWebViewInit(
                recaptchaActivity, ThemeHelperTest::copyConfiguration);

        verify(liveActivity.getResources(), times(1)).updateConfiguration(any(), any());
        verify(recaptchaActivity.getResources(), times(1)).updateConfiguration(any(), any());
        verify(destroyedActivity.getResources(), never()).updateConfiguration(any(), any());
    }

    private static Context mockThemeContext(final String selectedTheme) {
        final Context context = mock(Context.class);
        final Resources resources = mock(Resources.class);
        configureThemeMocks(context, resources, selectedTheme);
        return context;
    }

    private static Activity mockThemeActivity(final String selectedTheme, final int uiMode) {
        final Activity activity = mockActivityWithUiMode(uiMode);
        configureThemeMocks(activity, activity.getResources(), selectedTheme);
        return activity;
    }

    private static void configureThemeMocks(final Context context,
                                            final Resources resources,
                                            final String selectedTheme) {
        final SharedPreferences prefs = mock(SharedPreferences.class);
        when(context.getPackageName()).thenReturn(PACKAGE_NAME);
        when(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)).thenReturn(prefs);
        when(context.getString(R.string.theme_key)).thenReturn(THEME_KEY);
        when(context.getString(R.string.default_theme_value)).thenReturn(LIGHT_THEME);
        when(prefs.getString(THEME_KEY, LIGHT_THEME)).thenReturn(selectedTheme);

        when(context.getResources()).thenReturn(resources);
        when(resources.getString(R.string.light_theme_key)).thenReturn(LIGHT_THEME);
        when(resources.getString(R.string.dark_theme_key)).thenReturn(DARK_THEME);
        when(resources.getString(R.string.black_theme_key)).thenReturn(BLACK_THEME);
        when(resources.getString(R.string.auto_device_theme_key)).thenReturn(AUTO_DEVICE_THEME);
    }

    private static Activity mockActivityWithUiMode(final int uiMode) {
        final Activity activity = mock(Activity.class);
        final Resources resources = mock(Resources.class);
        final Configuration config = mockConfig(uiMode);
        final DisplayMetrics metrics = mock(DisplayMetrics.class);

        when(activity.isDestroyed()).thenReturn(false);
        when(activity.getResources()).thenReturn(resources);
        when(resources.getConfiguration()).thenReturn(config);
        when(resources.getDisplayMetrics()).thenReturn(metrics);
        return activity;
    }

    private static Configuration mockConfig(final int uiMode) {
        final Configuration config = mock(Configuration.class);
        config.uiMode = uiMode;
        return config;
    }

    private static Configuration copyConfiguration(final Configuration original) {
        return mockConfig(original.uiMode);
    }
}

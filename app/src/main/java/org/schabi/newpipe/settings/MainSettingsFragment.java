package org.schabi.newpipe.settings;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;

import org.schabi.newpipe.MainActivity;
import org.schabi.newpipe.R;
import org.schabi.newpipe.util.ReleaseVersionUtil;

public class MainSettingsFragment extends BasePreferenceFragment {
    public static final boolean DEBUG = MainActivity.DEBUG;

    private SettingsActivity settingsActivity;

    @Override
    public void onCreatePreferences(final Bundle savedInstanceState, final String rootKey) {
        addPreferencesFromResourceRegistry();

        // Check if the app is updatable
        if (!ReleaseVersionUtil.INSTANCE.isReleaseApk()) {
            getPreferenceScreen().removePreference(
                    requirePreference(R.string.update_pref_screen_key));

            defaultPreferences.edit().putBoolean(getString(R.string.update_app_key), false).apply();
        }

        // Hide debug preferences in RELEASE build variant
        if (!DEBUG) {
            getPreferenceScreen().removePreference(
                    requirePreference(R.string.debug_pref_screen_key));
        }
    }

    @Override
    public void onViewCreated(@NonNull final View view,
                              @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull final Menu menu,
                                     @NonNull final MenuInflater inflater) {
                // -- Link settings activity and register menu --
                settingsActivity = (SettingsActivity) getActivity();
                if (settingsActivity == null) {
                    return;
                }

                inflater.inflate(R.menu.menu_settings_main_fragment, menu);

                final MenuItem menuSearchItem = menu.findItem(R.id.action_search);
                if (menuSearchItem != null) {
                    settingsActivity.setMenuSearchItem(menuSearchItem);
                    menuSearchItem.setOnMenuItemClickListener(ev -> {
                        settingsActivity.setSearchActive(true);
                        return true;
                    });
                }
            }

            @Override
            public boolean onMenuItemSelected(@NonNull final MenuItem menuItem) {
                return false;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    @Override
    public void onDestroy() {
        // Unlink activity so that we don't get memory problems
        if (settingsActivity != null) {
            settingsActivity.setMenuSearchItem(null);
            settingsActivity = null;
        }
        super.onDestroy();
    }
}

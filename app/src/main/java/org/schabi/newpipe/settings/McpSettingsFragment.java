package org.schabi.newpipe.settings;

import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import org.schabi.newpipe.R;
import org.schabi.newpipe.util.McpControl;

/*
 * McpSettingsFragment.java is part of FlipPipe, a fork of NewPipe.
 *
 * FlipPipe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

/**
 * Settings screen for FlipPipe MCP controls: the on/off toggle,
 * the live status (address, pairing code, current screen), the
 * recorded diagnostics events, and a clear-log action. Everything
 * here is D-pad operable like the rest of settings.
 */
public class McpSettingsFragment extends BasePreferenceFragment {
    private Preference statusPreference;
    private Preference eventsPreference;

    @Override
    public void onCreatePreferences(final Bundle savedInstanceState, final String rootKey) {
        addPreferencesFromResourceRegistry();
        McpControl.init(requireContext());

        final SwitchPreferenceCompat toggle =
                requirePreference(R.string.mcp_controls_enabled_key);
        toggle.setChecked(McpControl.isEnabled());
        toggle.setOnPreferenceChangeListener((preference, newValue) -> {
            McpControl.setEnabled(Boolean.TRUE.equals(newValue));
            refreshSummaries();
            return true;
        });

        statusPreference = requirePreference(R.string.mcp_controls_status_key);
        eventsPreference = requirePreference(R.string.mcp_controls_events_key);

        final Preference clearPreference =
                requirePreference(R.string.mcp_controls_clear_key);
        clearPreference.setOnPreferenceClickListener(preference -> {
            McpControl.clearEvents();
            refreshSummaries();
            return true;
        });

        refreshSummaries();
    }

    @Override
    public void onResume() {
        super.onResume();
        McpControl.init(requireContext());
        refreshSummaries();
    }

    private void refreshSummaries() {
        if (statusPreference != null) {
            statusPreference.setSummary(McpControl.statusLine());
        }
        if (eventsPreference != null) {
            final String events = McpControl.eventsText();
            eventsPreference.setSummary(events.isEmpty()
                    ? "No events recorded yet."
                    : events);
        }
    }
}

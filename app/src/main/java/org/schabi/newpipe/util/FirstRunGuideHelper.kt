/*
 * SPDX-FileCopyrightText: 2026 Kaleaon
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.util

import android.content.SharedPreferences
import android.view.KeyEvent
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import org.schabi.newpipe.R

/**
 * FlipPipe: manages the single-screen first-run quick-start dialog.
 *
 * The pending flag is seeded only when [org.schabi.newpipe.App.isFirstRun] is true
 * (fresh install where `last_used_preferences_version` was unset), so existing users
 * never see the dialog on upgrades.
 */
object FirstRunGuideHelper {

    @JvmStatic
    fun seedIfFirstRun(
        prefs: SharedPreferences,
        pendingKey: String,
        isFirstRun: Boolean
    ) {
        if (isFirstRun) {
            prefs.edit { putBoolean(pendingKey, true) }
        }
    }

    @JvmStatic
    fun consumePending(
        prefs: SharedPreferences,
        pendingKey: String
    ): Boolean {
        if (!prefs.getBoolean(pendingKey, false)) {
            return false
        }
        prefs.edit { putBoolean(pendingKey, false) }
        return true
    }

    @JvmStatic
    fun showQuickStartDialog(
        activity: AppCompatActivity,
        onSearch: Runnable
    ): AlertDialog {
        val contentView = LayoutInflater.from(activity)
            .inflate(R.layout.dialog_first_run_guide, null)
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.first_run_guide_title)
            .setView(contentView)
            .setCancelable(true)
            .setPositiveButton(R.string.first_run_guide_search_button) { _, _ ->
                onSearch.run()
            }
            .setNegativeButton(R.string.first_run_guide_dismiss_button, null)
            .show()

        // Allow pressing # or hardware Search directly from the dialog to jump into Search.
        dialog.setOnKeyListener { d, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                event.repeatCount == 0 &&
                (keyCode == KeyEvent.KEYCODE_POUND || keyCode == KeyEvent.KEYCODE_SEARCH)
            ) {
                d.dismiss()
                onSearch.run()
                true
            } else {
                false
            }
        }

        // FlipPipe: focus "Search (#)" by default so one Center press opens Search.
        KeyHelper.focusDialogButton(dialog, AlertDialog.BUTTON_POSITIVE)
        return dialog
    }
}

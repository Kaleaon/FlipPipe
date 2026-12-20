package org.schabi.newpipe.util;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import org.schabi.newpipe.R;

/**
 * FlipPipe: native AlertDialog presenting categorized keypad controls
 * (Navigation, Lists, Playback, Queue) so D-pad users can open it quickly
 * from the drawer or options menu without loading Compose.
 */
public final class KeypadGuideDialog {

    private KeypadGuideDialog() {
    }

    /**
     * Show the categorized keypad guide dialog and focus its OK button
     * for D-pad navigation.
     *
     * @param context the activity or themed context
     * @return the shown AlertDialog
     */
    @NonNull
    public static AlertDialog show(@NonNull final Context context) {
        final View content = LayoutInflater.from(context)
                .inflate(R.layout.dialog_keypad_guide, null);
        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.keypad_guide_title)
                .setView(content)
                .setPositiveButton(android.R.string.ok, null)
                .show();
        KeyHelper.focusDialogButton(dialog, AlertDialog.BUTTON_POSITIVE);
        return dialog;
    }
}

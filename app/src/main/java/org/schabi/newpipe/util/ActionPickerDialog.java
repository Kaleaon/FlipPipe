package org.schabi.newpipe.util;

import android.content.Context;
import android.content.DialogInterface;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import org.schabi.newpipe.R;
import org.schabi.newpipe.views.FocusOverlayView;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Keypad-indexed {@link AlertDialog} picker for flip-phone D-pad and 1-9 key navigation.
 * Prefixes rows 1-9 when the picker has 9 or fewer entries, attaches a {@link FocusOverlayView}
 * ring, focuses row 0 on open, and maps physical keys 1-9 (first press only) to run the matching
 * entry without leaking digit keys to background transport.
 */
public final class ActionPickerDialog {
    static final int MAX_KEYPAD_ITEMS = 9;

    private ActionPickerDialog() {
    }

    /**
     * Playback modes offered in Step 2 of {@link #showPlayQueuePicker}.
     */
    public enum PlayMode {
        PLAY,
        ENQUEUE,
        ENQUEUE_NEXT,
        SHUFFLE
    }

    /**
     * A single labeled action in an {@link ActionPickerDialog}.
     */
    public static final class Entry {
        @NonNull
        private final CharSequence label;
        @NonNull
        private final Runnable action;

        public Entry(@NonNull final CharSequence label, @NonNull final Runnable action) {
            this.label = label;
            this.action = action;
        }

        @NonNull
        public static Entry of(@NonNull final Context context,
                               @StringRes final int labelRes,
                               @NonNull final Runnable action) {
            return new Entry(context.getString(labelRes), action);
        }

        @NonNull
        public static Entry of(@NonNull final CharSequence label,
                               @NonNull final Runnable action) {
            return new Entry(label, action);
        }

        @NonNull
        public CharSequence getLabel() {
            return label;
        }

        public void run() {
            action.run();
        }
    }

    /**
     * A stream-set slice for Step 1 of {@link #showPlayQueuePicker}.
     */
    public static final class PlaySlice {
        @NonNull
        private final CharSequence label;
        @NonNull
        private final Consumer<PlayMode> handler;

        public PlaySlice(@NonNull final CharSequence label,
                         @NonNull final Consumer<PlayMode> handler) {
            this.label = label;
            this.handler = handler;
        }

        @NonNull
        public static PlaySlice of(@NonNull final Context context,
                                   @StringRes final int labelRes,
                                   @NonNull final Consumer<PlayMode> handler) {
            return new PlaySlice(context.getString(labelRes), handler);
        }

        @NonNull
        public static PlaySlice of(@NonNull final CharSequence label,
                                   @NonNull final Consumer<PlayMode> handler) {
            return new PlaySlice(label, handler);
        }

        @NonNull
        public CharSequence getLabel() {
            return label;
        }

        public void dispatch(@NonNull final PlayMode mode) {
            handler.accept(mode);
        }
    }

    /**
     * Show a keypad-indexed picker dialog with a string resource title.
     *
     * @param context the UI context
     * @param titleRes title string resource
     * @param entries ordered list of actions (at most 9 for single-digit keypad indexing)
     * @return the shown {@link AlertDialog}, or {@code null} if {@code entries} is empty
     */
    @Nullable
    public static AlertDialog show(@NonNull final Context context,
                                   @StringRes final int titleRes,
                                   @NonNull final List<Entry> entries) {
        return show(context, context.getString(titleRes), entries, 0, null);
    }

    /**
     * Show a keypad-indexed picker dialog with a string resource title, custom initial focus
     * index, and optional cancel listener.
     *
     * @param context the UI context
     * @param titleRes title string resource
     * @param entries ordered list of actions (at most 9 for single-digit keypad indexing)
     * @param initialFocusIndex row index to focus when the dialog opens
     * @param onCancelListener optional listener invoked when the dialog is cancelled
     * @return the shown {@link AlertDialog}, or {@code null} if {@code entries} is empty
     */
    @Nullable
    public static AlertDialog show(@NonNull final Context context,
                                   @StringRes final int titleRes,
                                   @NonNull final List<Entry> entries,
                                   final int initialFocusIndex,
                                   @Nullable final DialogInterface.OnCancelListener
                                           onCancelListener) {
        return show(context, context.getString(titleRes), entries, initialFocusIndex,
                onCancelListener);
    }

    /**
     * Show a keypad-indexed picker dialog.
     *
     * @param context the UI context
     * @param title dialog title
     * @param entries ordered list of actions (at most 9 for single-digit keypad indexing)
     * @return the shown {@link AlertDialog}, or {@code null} if {@code entries} is empty
     */
    @Nullable
    public static AlertDialog show(@NonNull final Context context,
                                   @NonNull final CharSequence title,
                                   @NonNull final List<Entry> entries) {
        return show(context, title, entries, 0, null);
    }

    /**
     * Show a keypad-indexed picker dialog with a custom initial focus index and optional cancel
     * listener.
     *
     * @param context the UI context
     * @param title dialog title
     * @param entries ordered list of actions (at most 9 for single-digit keypad indexing)
     * @param initialFocusIndex row index to focus when the dialog opens
     * @param onCancelListener optional listener invoked when the dialog is cancelled
     * @return the shown {@link AlertDialog}, or {@code null} if {@code entries} is empty
     */
    @Nullable
    public static AlertDialog show(@NonNull final Context context,
                                   @NonNull final CharSequence title,
                                   @NonNull final List<Entry> entries,
                                   final int initialFocusIndex,
                                   @Nullable final DialogInterface.OnCancelListener
                                           onCancelListener) {
        if (entries.isEmpty()) {
            return null;
        }

        final CharSequence[] items = formatLabels(entries);
        final AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(title)
                .setItems(items, (d, which) -> entries.get(which).run());
        if (onCancelListener != null) {
            builder.setOnCancelListener(onCancelListener);
        }
        final AlertDialog dialog = builder.create();
        dialog.setOnKeyListener(createKeyListener(entries));
        dialog.show();
        FocusOverlayView.setupFocusObserver(dialog);
        KeyHelper.focusDialogList(dialog, initialFocusIndex);
        return dialog;
    }

    /**
     * Show a keypad-indexed single-choice picker dialog with a string resource title and initial
     * focus on the active item.
     *
     * @param context the UI context
     * @param titleRes title string resource
     * @param labels choice labels
     * @param checkedIndex currently active choice index
     * @param onSelected callback receiving the chosen index
     * @return the shown {@link AlertDialog}, or {@code null} if {@code labels} is empty
     */
    @Nullable
    public static AlertDialog showSingleChoice(@NonNull final Context context,
                                               @StringRes final int titleRes,
                                               @NonNull final CharSequence[] labels,
                                               final int checkedIndex,
                                               @NonNull final IntConsumer onSelected) {
        return showSingleChoice(context, context.getString(titleRes), labels, checkedIndex,
                onSelected);
    }

    /**
     * Show a keypad-indexed single-choice picker dialog with initial focus on the active item.
     *
     * @param context the UI context
     * @param title dialog title
     * @param labels choice labels
     * @param checkedIndex currently active choice index
     * @param onSelected callback receiving the chosen index
     * @return the shown {@link AlertDialog}, or {@code null} if {@code labels} is empty
     */
    @Nullable
    public static AlertDialog showSingleChoice(@NonNull final Context context,
                                               @NonNull final CharSequence title,
                                               @NonNull final CharSequence[] labels,
                                               final int checkedIndex,
                                               @NonNull final IntConsumer onSelected) {
        if (labels.length == 0) {
            return null;
        }

        final CharSequence[] items = formatLabels(labels);
        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setSingleChoiceItems(items, checkedIndex, (d, which) -> {
                    d.dismiss();
                    onSelected.accept(which);
                })
                .create();
        dialog.setOnKeyListener(createIndexKeyListener(labels.length, onSelected));
        dialog.show();
        FocusOverlayView.setupFocusObserver(dialog);
        KeyHelper.focusDialogList(dialog, checkedIndex);
        return dialog;
    }

    /**
     * Show a two-step playback picker: Step 1 selects a stream slice, Step 2 selects
     * Play, Enqueue, Enqueue next, or Shuffle.
     *
     * @param context the UI context
     * @param titleRes title string resource for Step 1
     * @param slices ordered list of stream slices (at most 9)
     * @return the shown Step 1 {@link AlertDialog}, or {@code null} if {@code slices} is empty
     */
    @Nullable
    public static AlertDialog showPlayQueuePicker(@NonNull final Context context,
                                                  @StringRes final int titleRes,
                                                  @NonNull final List<PlaySlice> slices) {
        return showPlayQueuePicker(context, context.getString(titleRes), slices);
    }

    /**
     * Show a two-step playback picker: Step 1 selects a stream slice, Step 2 selects
     * Play, Enqueue, Enqueue next, or Shuffle.
     *
     * @param context the UI context
     * @param title title for Step 1
     * @param slices ordered list of stream slices (at most 9)
     * @return the shown Step 1 {@link AlertDialog}, or {@code null} if {@code slices} is empty
     */
    @Nullable
    public static AlertDialog showPlayQueuePicker(@NonNull final Context context,
                                                  @NonNull final CharSequence title,
                                                  @NonNull final List<PlaySlice> slices) {
        if (slices.isEmpty()) {
            return null;
        }
        final Entry[] step1Entries = new Entry[slices.size()];
        for (int i = 0; i < slices.size(); i++) {
            final PlaySlice slice = slices.get(i);
            step1Entries[i] = Entry.of(slice.getLabel(), () -> show(
                    context,
                    slice.getLabel(),
                    buildModeEntries(context, slice)
            ));
        }
        return show(context, title, Arrays.asList(step1Entries));
    }

    @NonNull
    static List<Entry> buildModeEntries(@NonNull final Context context,
                                        @NonNull final PlaySlice slice) {
        return Arrays.asList(
                Entry.of(context, R.string.play, () -> slice.dispatch(PlayMode.PLAY)),
                Entry.of(context, R.string.enqueue_stream, () -> slice.dispatch(PlayMode.ENQUEUE)),
                Entry.of(context, R.string.enqueue_next_stream,
                        () -> slice.dispatch(PlayMode.ENQUEUE_NEXT)),
                Entry.of(context, R.string.shuffle, () -> slice.dispatch(PlayMode.SHUFFLE))
        );
    }

    @NonNull
    static CharSequence[] formatLabels(@NonNull final List<Entry> entries) {
        final int size = entries.size();
        final CharSequence[] rawLabels = new CharSequence[size];
        for (int i = 0; i < size; i++) {
            rawLabels[i] = entries.get(i).getLabel();
        }
        return formatLabels(rawLabels);
    }

    @NonNull
    static CharSequence[] formatLabels(@NonNull final CharSequence[] rawLabels) {
        final int size = rawLabels.length;
        final boolean prefixDigits = size <= MAX_KEYPAD_ITEMS;
        final CharSequence[] labels = new CharSequence[size];
        for (int i = 0; i < size; i++) {
            final CharSequence raw = rawLabels[i];
            labels[i] = prefixDigits ? (" " + (i + 1) + ".  " + raw) : raw;
        }
        return labels;
    }

    @NonNull
    static DialogInterface.OnKeyListener createKeyListener(@NonNull final List<Entry> entries) {
        return createIndexKeyListener(entries.size(), index -> entries.get(index).run());
    }

    @NonNull
    static DialogInterface.OnKeyListener createIndexKeyListener(
            final int itemCount,
            @NonNull final IntConsumer onSelected) {
        return (dialog, keyCode, event) -> {
            if (keyCode < KeyEvent.KEYCODE_1 || keyCode > KeyEvent.KEYCODE_9) {
                return false;
            }
            // Consume all 1-9 events (down, repeat, and up) while the picker is open
            // so digit keys never fire duplicates or leak to KeyHelper.dispatchTransportKey.
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                final int index = keyCode - KeyEvent.KEYCODE_1;
                if (index < itemCount) {
                    dialog.dismiss();
                    onSelected.accept(index);
                }
            }
            return true;
        };
    }
}

package org.schabi.newpipe.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

/**
 * FlipPipe: shared D-pad-focused picker dialogs and duration-slice utilities.
 * Consolidates flat queue, quick-mix, sort, cleanup, and reorder action matrices
 * into compact AlertDialog pickers that open with visible D-pad focus via
 * {@link KeyHelper#focusDialogList}.
 */
public final class QueuePickerHelper {
    public static final int DEFAULT_SLICE_LIMIT = 25;

    private static final int[] STANDARD_DURATION_SLICES = {
            R.string.queue_slice_all_loaded,
            R.string.queue_slice_shortest_25,
            R.string.queue_slice_longest_25
    };

    private static final int[] QUEUE_ACTION_LABELS = {
            R.string.queue_action_play,
            R.string.queue_action_shuffle,
            R.string.queue_action_enqueue,
            R.string.queue_action_enqueue_next
    };

    private static final QueueAction[] QUEUE_ACTIONS = {
            QueueAction.PLAY,
            QueueAction.SHUFFLE,
            QueueAction.ENQUEUE,
            QueueAction.ENQUEUE_NEXT
    };

    private static final DurationSlice[] STANDARD_SLICES = {
            DurationSlice.ALL,
            DurationSlice.SHORTEST,
            DurationSlice.LONGEST
    };

    private QueuePickerHelper() {
    }

    /**
     * Queue action chosen in the second step of a two-step queue picker.
     */
    public enum QueueAction {
        PLAY,
        SHUFFLE,
        ENQUEUE,
        ENQUEUE_NEXT
    }

    /**
     * Standard duration slice options shared across browse, playlist, channel,
     * search, kiosk, and related-item screens.
     */
    public enum DurationSlice {
        ALL,
        SHORTEST,
        LONGEST
    }

    /**
     * Label and runnable pair for single-step action pickers (Sort, Clean up, Reorder).
     */
    public static final class ActionItem {
        @StringRes
        private final int labelRes;
        private final Runnable action;

        public ActionItem(@StringRes final int labelRes, @NonNull final Runnable action) {
            this.labelRes = labelRes;
            this.action = action;
        }

        @StringRes
        public int getLabelRes() {
            return labelRes;
        }

        @NonNull
        public Runnable getAction() {
            return action;
        }
    }

    /**
     * Filter and order a list of streams by duration slice using the default 25-item cap.
     * For {@link DurationSlice#SHORTEST} and {@link DurationSlice#LONGEST}, streams with
     * unknown or live durations ({@code duration <= 0}) are excluded and ties are broken
     * by case-insensitive title.
     *
     * @param streams the source streams
     * @param slice   the requested duration slice
     * @return a new list containing the selected slice
     */
    @NonNull
    public static List<StreamInfoItem> sliceStreams(
            @Nullable final List<StreamInfoItem> streams,
            @NonNull final DurationSlice slice) {
        return sliceStreams(streams, slice, DEFAULT_SLICE_LIMIT);
    }

    /**
     * Filter and order a list of streams by duration slice with an explicit cap.
     *
     * @param streams the source streams
     * @param slice   the requested duration slice
     * @param limit   maximum number of items for shortest/longest slices
     * @return a new list containing the selected slice
     */
    @NonNull
    public static List<StreamInfoItem> sliceStreams(
            @Nullable final List<StreamInfoItem> streams,
            @NonNull final DurationSlice slice,
            final int limit) {
        if (streams == null || streams.isEmpty()) {
            return new ArrayList<>();
        }
        if (slice == DurationSlice.ALL) {
            return new ArrayList<>(streams);
        }
        if (limit <= 0) {
            return new ArrayList<>();
        }
        final List<StreamInfoItem> filtered = new ArrayList<>();
        for (final StreamInfoItem stream : streams) {
            if (stream != null && stream.getDuration() > 0) {
                filtered.add(stream);
            }
        }
        final Comparator<StreamInfoItem> byDuration =
                Comparator.comparingLong(StreamInfoItem::getDuration);
        final Comparator<StreamInfoItem> comparator =
                (slice == DurationSlice.LONGEST ? byDuration.reversed() : byDuration)
                        .thenComparing(stream -> {
                            final String name = stream.getName();
                            return name == null ? "" : name.toLowerCase(Locale.ROOT);
                        });
        filtered.sort(comparator);
        if (filtered.size() > limit) {
            return new ArrayList<>(filtered.subList(0, limit));
        }
        return filtered;
    }

    /**
     * Execute a {@link QueueAction} on a non-empty list of streams.
     *
     * @param context the context to start playback or enqueue from
     * @param streams the streams to queue
     * @param action  the queue action to execute
     */
    public static void executeQueueAction(
            @NonNull final Context context,
            @Nullable final List<StreamInfoItem> streams,
            @NonNull final QueueAction action) {
        if (streams == null || streams.isEmpty()) {
            return;
        }
        executeQueueAction(context, new SinglePlayQueue(streams, 0), action);
    }

    /**
     * Execute a {@link QueueAction} on a non-empty {@link PlayQueue}.
     *
     * @param context the context to start playback or enqueue from
     * @param queue   the play queue to execute on
     * @param action  the queue action to execute
     */
    public static void executeQueueAction(
            @NonNull final Context context,
            @Nullable final PlayQueue queue,
            @NonNull final QueueAction action) {
        if (queue == null || queue.size() <= 0) {
            return;
        }
        switch (action) {
            case ENQUEUE:
                NavigationHelper.enqueueOnPlayer(context, queue);
                break;
            case ENQUEUE_NEXT:
                NavigationHelper.enqueueNextOnPlayer(context, queue);
                break;
            case SHUFFLE:
                KeyHelper.shufflePlayInBackground(context, queue);
                break;
            case PLAY:
            default:
                NavigationHelper.playOnBackgroundPlayer(context, queue, false);
                break;
        }
    }

    /**
     * Show the standard two-step duration-slice queue picker:
     * Step 1 selects {@code All loaded}, {@code 25 shortest}, or {@code 25 longest};
     * Step 2 selects {@code Play}, {@code Shuffle}, {@code Enqueue}, or {@code Enqueue next}.
     *
     * @param context     the dialog context
     * @param titleRes    the title resource for the slice picker
     * @param onSelection callback receiving the chosen slice and queue action
     */
    public static void showStandardDurationSlicePicker(
            @NonNull final Context context,
            @StringRes final int titleRes,
            @NonNull final BiConsumer<DurationSlice, QueueAction> onSelection) {
        showQueuePicker(context, titleRes, STANDARD_DURATION_SLICES,
                (sliceIndex, action) ->
                        onSelection.accept(STANDARD_SLICES[sliceIndex], action));
    }

    /**
     * Show a two-step D-pad-focused queue picker with custom slice labels.
     * Pressing Back in the second step returns to the slice picker with focus
     * restored to the previously selected slice.
     *
     * @param context       the dialog context
     * @param titleRes      the title resource for the slice picker
     * @param sliceLabelRes string resource IDs for the available slices
     * @param onSelection   callback receiving the chosen slice index and queue action
     */
    public static void showQueuePicker(
            @NonNull final Context context,
            @StringRes final int titleRes,
            @NonNull final int[] sliceLabelRes,
            @NonNull final BiConsumer<Integer, QueueAction> onSelection) {
        showSliceStep(context, titleRes, sliceLabelRes, 0, onSelection);
    }

    private static void showSliceStep(
            @NonNull final Context context,
            @StringRes final int titleRes,
            @NonNull final int[] sliceLabelRes,
            final int initialIndex,
            @NonNull final BiConsumer<Integer, QueueAction> onSelection) {
        final CharSequence[] sliceLabels = new CharSequence[sliceLabelRes.length];
        for (int i = 0; i < sliceLabelRes.length; i++) {
            sliceLabels[i] = context.getString(sliceLabelRes[i]);
        }
        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(titleRes)
                .setItems(sliceLabels, (d, sliceIndex) ->
                        showActionStep(context, titleRes, sliceLabelRes,
                                sliceIndex, onSelection))
                .show();
        KeyHelper.focusDialogList(dialog, initialIndex);
    }

    private static void showActionStep(
            @NonNull final Context context,
            @StringRes final int parentTitleRes,
            @NonNull final int[] sliceLabelRes,
            final int sliceIndex,
            @NonNull final BiConsumer<Integer, QueueAction> onSelection) {
        final CharSequence[] actionLabels = new CharSequence[QUEUE_ACTION_LABELS.length];
        for (int i = 0; i < QUEUE_ACTION_LABELS.length; i++) {
            actionLabels[i] = context.getString(QUEUE_ACTION_LABELS[i]);
        }
        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(sliceLabelRes[sliceIndex])
                .setItems(actionLabels, (d, actionIndex) ->
                        onSelection.accept(sliceIndex, QUEUE_ACTIONS[actionIndex]))
                .setOnCancelListener(d ->
                        showSliceStep(context, parentTitleRes, sliceLabelRes,
                                sliceIndex, onSelection))
                .show();
        KeyHelper.focusDialogList(dialog, 0);
    }

    /**
     * Show a single-step D-pad-focused action picker dialog (e.g. Sort, Clean up, Reorder).
     *
     * @param context  the dialog context
     * @param titleRes the dialog title resource
     * @param items    the ordered list of action items to display
     */
    public static void showActionPicker(
            @NonNull final Context context,
            @StringRes final int titleRes,
            @NonNull final List<ActionItem> items) {
        final CharSequence[] labels = new CharSequence[items.size()];
        for (int i = 0; i < items.size(); i++) {
            labels[i] = context.getString(items.get(i).getLabelRes());
        }
        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(titleRes)
                .setItems(labels, (d, which) -> items.get(which).getAction().run())
                .show();
        KeyHelper.focusDialogList(dialog, 0);
    }

    /**
     * Show a single-choice D-pad-focused picker dialog with focus on the active item.
     *
     * @param context      the dialog context
     * @param titleRes     the dialog title resource
     * @param labels       the choice labels
     * @param checkedIndex the currently active choice index
     * @param onSelected   callback receiving the chosen index
     */
    public static void showSingleChoicePicker(
            @NonNull final Context context,
            @StringRes final int titleRes,
            @NonNull final CharSequence[] labels,
            final int checkedIndex,
            @NonNull final IntConsumer onSelected) {
        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(titleRes)
                .setSingleChoiceItems(labels, checkedIndex, (d, which) -> {
                    d.dismiss();
                    onSelected.accept(which);
                })
                .show();
        KeyHelper.focusDialogList(dialog, checkedIndex);
    }
}

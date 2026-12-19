package org.schabi.newpipe.local.history;

import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Parcelable;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.evernote.android.state.State;
import com.google.android.material.snackbar.Snackbar;

import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.databinding.PlaylistControlBinding;
import org.schabi.newpipe.databinding.StatisticPlaylistControlBinding;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.list.playlist.PlaylistControlViewHolder;
import org.schabi.newpipe.info_list.dialog.InfoItemDialog;
import org.schabi.newpipe.info_list.dialog.StreamDialogDefaultEntry;
import org.schabi.newpipe.local.BaseLocalListFragment;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.settings.HistorySettingsFragment;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.OnClickGesture;
import org.schabi.newpipe.util.PlayButtonHelper;
import org.schabi.newpipe.util.QueuePickerHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;

public class StatisticsPlaylistFragment
        extends BaseLocalListFragment<List<StreamStatisticsEntry>, Void>
        implements PlaylistControlViewHolder {
    // FlipPipe: which slice of history a remove-tracks pass drops.
    private static final int REMOVE_SHORT = 0;
    private static final int REMOVE_LONG = 1;
    private static final int REMOVE_LIVE = 2;
    private static final int REMOVE_PLAYED_ONCE = 3;
    private static final int REMOVE_STALE = 4;
    private static final int REMOVE_RECENT = 5;
    private static final int REMOVE_DUPLICATE_TITLES = 6;

    private final CompositeDisposable disposables = new CompositeDisposable();
    @State
    Parcelable itemsListState;
    private StatisticSortMode sortMode = StatisticSortMode.LAST_PLAYED;

    private StatisticPlaylistControlBinding headerBinding;
    private PlaylistControlBinding playlistControlBinding;

    /* Used for independent events */
    private Subscription databaseSubscription;
    private HistoryRecordManager recordManager;

    private List<StreamStatisticsEntry> processResult(final List<StreamStatisticsEntry> results) {
        final Comparator<StreamStatisticsEntry> comparator;
        switch (sortMode) {
            case LAST_PLAYED:
                comparator = Comparator.comparing(StreamStatisticsEntry::getLatestAccessDate)
                        .reversed();
                break;
            case MOST_PLAYED:
                comparator = Comparator.comparingLong(StreamStatisticsEntry::getWatchCount)
                        .reversed();
                break;
            case TITLE:
                // FlipPipe: finding a song in a long history by scrolling
                // it chronologically is a lot of D-pad presses; title
                // order makes the walk predictable. Uploader breaks ties.
                comparator = Comparator
                        .comparing((StreamStatisticsEntry entry) ->
                                entry.getStreamEntity().getTitle(),
                                String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(entry -> entry.getStreamEntity().getUploader(),
                                String.CASE_INSENSITIVE_ORDER);
                break;
            case ARTIST:
                // FlipPipe: the other way people hunt a song is by who
                // made it; artist order groups one uploader's tracks
                // together, title order inside the group.
                comparator = Comparator
                        .comparing((StreamStatisticsEntry entry) ->
                                entry.getStreamEntity().getUploader(),
                                String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(entry -> entry.getStreamEntity().getTitle(),
                                String.CASE_INSENSITIVE_ORDER);
                break;
            case DURATION:
                // FlipPipe: shortest first suits a quick listen between
                // other things; unknown/live durations go last, title
                // breaks ties.
                comparator = Comparator
                        .comparingLong((StreamStatisticsEntry entry) -> {
                            final long duration = entry.getStreamEntity().getDuration();
                            return duration <= 0 ? Long.MAX_VALUE : duration;
                        })
                        .thenComparing(entry -> entry.getStreamEntity().getTitle(),
                                String.CASE_INSENSITIVE_ORDER);
                break;
            default:
                return null;
        }
        Collections.sort(results, comparator);
        return results;
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Creation
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        recordManager = new HistoryRecordManager(getContext());
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_playlist, container, false);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (activity != null) {
            displaySortMode(sortMode);
        }
    }

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        inflater.inflate(R.menu.menu_history, menu);
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Views
    ///////////////////////////////////////////////////////////////////////////

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);
        if (!useAsFrontPage) {
            setTitle(getString(R.string.title_last_played));
        }
    }

    @Override
    protected Supplier<View> getListHeaderSupplier() {
        headerBinding = StatisticPlaylistControlBinding.inflate(activity.getLayoutInflater(),
                itemsList, false);
        playlistControlBinding = headerBinding.playlistControl;

        return headerBinding::getRoot;
    }

    @Override
    protected void initListeners() {
        super.initListeners();

        itemListAdapter.setSelectedListener(new OnClickGesture<>() {
            @Override
            public void selected(final LocalItem selectedItem) {
                if (selectedItem instanceof StreamStatisticsEntry) {
                    final StreamEntity item =
                            ((StreamStatisticsEntry) selectedItem).getStreamEntity();
                    NavigationHelper.openVideoDetailFragment(requireContext(), getFM(),
                            item.getServiceId(), item.getUrl(), item.getTitle(), null, false);
                }
            }

            @Override
            public void held(final LocalItem selectedItem) {
                if (selectedItem instanceof StreamStatisticsEntry) {
                    showInfoItemDialog((StreamStatisticsEntry) selectedItem);
                }
            }

            @Override
            public boolean delete(final LocalItem selectedItem) {
                // FlipPipe: Del deletes the focused history entry via
                // the same path as the held/Menu dialog Delete entry.
                if (selectedItem instanceof StreamStatisticsEntry) {
                    final int index = itemListAdapter.getItemsList().indexOf(selectedItem);
                    if (index >= 0) {
                        deleteEntry(index);
                        return true;
                    }
                }
                return false;
            }
        });
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        final int id = item.getItemId();
        if (id == R.id.menu_item_history_play_all_background) {
            QueuePickerHelper.executeQueueAction(requireContext(), getPlayQueue(),
                    QueuePickerHelper.QueueAction.PLAY);
        } else if (id == R.id.menu_item_history_quick_mixes) {
            openQuickMixesPicker();
        } else if (id == R.id.menu_item_history_sort) {
            openSortModePicker();
        } else if (id == R.id.menu_item_history_clean_up) {
            openCleanUpPicker();
        } else if (id == R.id.action_history_clear) {
            HistorySettingsFragment
                    .openDeleteWatchHistoryDialog(requireContext(), recordManager, disposables);
        } else {
            return super.onOptionsItemSelected(item);
        }
        return true;
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Loading
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void startLoading(final boolean forceLoad) {
        super.startLoading(forceLoad);
        recordManager.getStreamStatistics()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(getHistoryObserver());
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Destruction
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void onPause() {
        super.onPause();
        itemsListState = Objects.requireNonNull(itemsList.getLayoutManager()).onSaveInstanceState();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();

        if (itemListAdapter != null) {
            itemListAdapter.unsetSelectedListener();
        }

        headerBinding = null;
        playlistControlBinding = null;

        if (databaseSubscription != null) {
            databaseSubscription.cancel();
        }
        databaseSubscription = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        recordManager = null;
        itemsListState = null;
    }

    ///////////////////////////////////////////////////////////////////////////
    // Statistics Loader
    ///////////////////////////////////////////////////////////////////////////

    private Subscriber<List<StreamStatisticsEntry>> getHistoryObserver() {
        return new Subscriber<List<StreamStatisticsEntry>>() {
            @Override
            public void onSubscribe(final Subscription s) {
                showLoading();

                if (databaseSubscription != null) {
                    databaseSubscription.cancel();
                }
                databaseSubscription = s;
                databaseSubscription.request(1);
            }

            @Override
            public void onNext(final List<StreamStatisticsEntry> streams) {
                handleResult(streams);
                if (databaseSubscription != null) {
                    databaseSubscription.request(1);
                }
            }

            @Override
            public void onError(final Throwable exception) {
                showError(
                        new ErrorInfo(exception, UserAction.SOMETHING_ELSE, "History Statistics"));
            }

            @Override
            public void onComplete() {
            }
        };
    }

    @Override
    public void handleResult(@NonNull final List<StreamStatisticsEntry> result) {
        super.handleResult(result);
        if (itemListAdapter == null) {
            return;
        }

        playlistControlBinding.getRoot().setVisibility(View.VISIBLE);

        itemListAdapter.clearStreamItemList();

        if (result.isEmpty()) {
            showEmptyState();
            return;
        }

        itemListAdapter.addItems(processResult(result));
        if (itemsListState != null && itemsList.getLayoutManager() != null) {
            itemsList.getLayoutManager().onRestoreInstanceState(itemsListState);
            itemsListState = null;
        }

        PlayButtonHelper.initPlaylistControlClickListener(activity, playlistControlBinding, this);

        displaySortMode(sortMode);
        headerBinding.sortButton.setOnClickListener(view -> openSortModePicker());

        hideLoading();
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment Error Handling
    ///////////////////////////////////////////////////////////////////////////

    @Override
    protected void resetFragment() {
        super.resetFragment();
        if (databaseSubscription != null) {
            databaseSubscription.cancel();
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    private void openSortModePicker() {
        // FlipPipe: pick any sort mode directly instead of cycling
        // through all five modes one reload at a time.
        final StatisticSortMode[] modes = StatisticSortMode.values();
        final CharSequence[] labels = new CharSequence[modes.length];
        for (int i = 0; i < modes.length; i++) {
            labels[i] = getString(modes[i].getResourceId());
        }
        QueuePickerHelper.showSingleChoicePicker(
                requireContext(),
                R.string.history_sort_picker_title,
                labels,
                sortMode.ordinal(),
                selectedIndex -> {
                    final StatisticSortMode chosen = modes[selectedIndex];
                    if (chosen != sortMode) {
                        sortMode = chosen;
                        displaySortMode(sortMode);
                        startLoading(true);
                    }
                });
    }

    private void openQuickMixesPicker() {
        final int[] sliceLabels = {
                R.string.queue_slice_all_in_history,
                R.string.queue_slice_top_played_25,
                R.string.queue_slice_recent_25,
                R.string.queue_slice_least_recent_25,
                R.string.queue_slice_least_played_25,
                R.string.queue_slice_shortest_25,
                R.string.queue_slice_longest_25,
                R.string.queue_slice_top_artist_25
        };
        QueuePickerHelper.showQueuePicker(
                requireContext(),
                R.string.quick_mixes_title,
                sliceLabels,
                (sliceIndex, action) -> {
                    if (sliceIndex == 0) {
                        QueuePickerHelper.executeQueueAction(
                                requireContext(), getPlayQueue(), action);
                        return;
                    }
                    final List<StreamInfoItem> streams;
                    switch (sliceIndex) {
                        case 1:
                            streams = topPlayed();
                            break;
                        case 2:
                            streams = recentPlayed();
                            break;
                        case 3:
                            streams = leastRecentPlayed();
                            break;
                        case 4:
                            streams = leastPlayed();
                            break;
                        case 5:
                            streams = shortestPlayed();
                            break;
                        case 6:
                            streams = longestPlayed();
                            break;
                        case 7:
                            streams = topArtistPlayed();
                            break;
                        default:
                            return;
                    }
                    QueuePickerHelper.executeQueueAction(requireContext(), streams, action);
                });
    }

    private void openCleanUpPicker() {
        QueuePickerHelper.showActionPicker(
                requireContext(),
                R.string.clean_up_picker_title,
                Arrays.asList(
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_short_tracks_history,
                                () -> openRemoveTracksDialog(REMOVE_SHORT)),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_long_tracks_history,
                                () -> openRemoveTracksDialog(REMOVE_LONG)),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_live_tracks_history,
                                () -> openRemoveTracksDialog(REMOVE_LIVE)),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_played_once_tracks_history,
                                () -> openRemoveTracksDialog(REMOVE_PLAYED_ONCE)),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_stale_tracks_history,
                                () -> openRemoveTracksDialog(REMOVE_STALE)),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_recent_tracks_history,
                                () -> openRemoveTracksDialog(REMOVE_RECENT)),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_duplicate_titles_history,
                                () -> openRemoveTracksDialog(REMOVE_DUPLICATE_TITLES))
                ));
    }

    private PlayQueue getPlayQueueStartingAt(final StreamStatisticsEntry infoItem) {
        return getPlayQueue(Math.max(itemListAdapter.getItemsList().indexOf(infoItem), 0));
    }

    private void showInfoItemDialog(final StreamStatisticsEntry item) {
        final Context context = getContext();
        final StreamInfoItem infoItem = item.toStreamInfoItem();

        try {
            final InfoItemDialog.Builder dialogBuilder =
                    new InfoItemDialog.Builder(getActivity(), context, this, infoItem);

            // set entries in the middle; the others are added automatically
            dialogBuilder
                    .addEntry(StreamDialogDefaultEntry.DELETE)
                    .setAction(
                            StreamDialogDefaultEntry.DELETE,
                            (f, i) -> deleteEntry(
                                    Math.max(itemListAdapter.getItemsList().indexOf(item), 0)))
                    .create()
                    .show();
        } catch (final IllegalArgumentException e) {
            InfoItemDialog.Builder.reportErrorDuringInitialization(e, infoItem);
        }
    }

    private List<StreamInfoItem> topArtistPlayed() {
        if (itemListAdapter == null) {
            return new ArrayList<>();
        }
        final Map<String, Long> playsByArtist = new HashMap<>();
        final List<StreamStatisticsEntry> entries = new ArrayList<>();
        for (final LocalItem item : itemListAdapter.getItemsList()) {
            if (item instanceof StreamStatisticsEntry) {
                final StreamStatisticsEntry entry = (StreamStatisticsEntry) item;
                final String artist = entry.getStreamEntity().getUploader();
                if (artist != null && !artist.trim().isEmpty()) {
                    entries.add(entry);
                    playsByArtist.merge(artist, entry.getWatchCount(), Long::sum);
                }
            }
        }
        String topArtist = null;
        long topPlays = -1;
        for (final Map.Entry<String, Long> artistPlays : playsByArtist.entrySet()) {
            if (artistPlays.getValue() > topPlays
                    || (artistPlays.getValue() == topPlays && topArtist != null
                    && String.CASE_INSENSITIVE_ORDER.compare(
                            artistPlays.getKey(), topArtist) < 0)) {
                topArtist = artistPlays.getKey();
                topPlays = artistPlays.getValue();
            }
        }
        if (topArtist == null) {
            return new ArrayList<>();
        }
        final String artist = topArtist;
        entries.removeIf(entry ->
                !artist.equals(entry.getStreamEntity().getUploader()));
        entries.sort(Comparator
                .comparingLong(StreamStatisticsEntry::getWatchCount)
                .reversed()
                .thenComparing(entry -> entry.getStreamEntity().getTitle(),
                        String.CASE_INSENSITIVE_ORDER));
        final List<StreamInfoItem> top = new ArrayList<>();
        for (final StreamStatisticsEntry entry : entries) {
            if (top.size() >= 25) {
                break;
            }
            top.add(entry.toStreamInfoItem());
        }
        return top;
    }

    private List<StreamInfoItem> longestPlayed() {
        if (itemListAdapter == null) {
            return new ArrayList<>();
        }
        final List<StreamStatisticsEntry> entries = new ArrayList<>();
        for (final LocalItem item : itemListAdapter.getItemsList()) {
            if (item instanceof StreamStatisticsEntry) {
                final StreamStatisticsEntry entry = (StreamStatisticsEntry) item;
                if (entry.getStreamEntity().getDuration() > 0) {
                    entries.add(entry);
                }
            }
        }
        entries.sort(Comparator
                .comparingLong((StreamStatisticsEntry entry) ->
                        entry.getStreamEntity().getDuration())
                .reversed()
                .thenComparing(entry -> entry.getStreamEntity().getTitle(),
                        String.CASE_INSENSITIVE_ORDER));
        final List<StreamInfoItem> longest = new ArrayList<>();
        for (final StreamStatisticsEntry entry : entries) {
            if (longest.size() >= 25) {
                break;
            }
            longest.add(entry.toStreamInfoItem());
        }
        return longest;
    }

    private List<StreamInfoItem> shortestPlayed() {
        if (itemListAdapter == null) {
            return new ArrayList<>();
        }
        final List<StreamStatisticsEntry> entries = new ArrayList<>();
        for (final LocalItem item : itemListAdapter.getItemsList()) {
            if (item instanceof StreamStatisticsEntry) {
                final StreamStatisticsEntry entry = (StreamStatisticsEntry) item;
                if (entry.getStreamEntity().getDuration() > 0) {
                    entries.add(entry);
                }
            }
        }
        entries.sort(Comparator
                .comparingLong((StreamStatisticsEntry entry) ->
                        entry.getStreamEntity().getDuration())
                .thenComparing(entry -> entry.getStreamEntity().getTitle(),
                        String.CASE_INSENSITIVE_ORDER));
        final List<StreamInfoItem> shortest = new ArrayList<>();
        for (final StreamStatisticsEntry entry : entries) {
            if (shortest.size() >= 25) {
                break;
            }
            shortest.add(entry.toStreamInfoItem());
        }
        return shortest;
    }

    private List<StreamInfoItem> leastPlayed() {
        if (itemListAdapter == null) {
            return new ArrayList<>();
        }
        final List<StreamStatisticsEntry> entries = new ArrayList<>();
        for (final LocalItem item : itemListAdapter.getItemsList()) {
            if (item instanceof StreamStatisticsEntry) {
                entries.add((StreamStatisticsEntry) item);
            }
        }
        entries.sort(Comparator
                .comparingLong(StreamStatisticsEntry::getWatchCount)
                .thenComparing(entry -> entry.getStreamEntity().getTitle(),
                        String.CASE_INSENSITIVE_ORDER));
        final List<StreamInfoItem> leastPlayed = new ArrayList<>();
        for (final StreamStatisticsEntry entry : entries) {
            if (leastPlayed.size() >= 25) {
                break;
            }
            leastPlayed.add(entry.toStreamInfoItem());
        }
        return leastPlayed;
    }

    private List<StreamInfoItem> leastRecentPlayed() {
        if (itemListAdapter == null) {
            return new ArrayList<>();
        }
        final List<StreamStatisticsEntry> entries = new ArrayList<>();
        for (final LocalItem item : itemListAdapter.getItemsList()) {
            if (item instanceof StreamStatisticsEntry) {
                entries.add((StreamStatisticsEntry) item);
            }
        }
        entries.sort(Comparator
                .comparing(StreamStatisticsEntry::getLatestAccessDate,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(entry -> entry.getStreamEntity().getTitle(),
                        String.CASE_INSENSITIVE_ORDER));
        final List<StreamInfoItem> leastRecent = new ArrayList<>();
        for (final StreamStatisticsEntry entry : entries) {
            if (leastRecent.size() >= 25) {
                break;
            }
            leastRecent.add(entry.toStreamInfoItem());
        }
        return leastRecent;
    }

    private List<StreamInfoItem> recentPlayed() {
        if (itemListAdapter == null) {
            return new ArrayList<>();
        }
        final List<StreamStatisticsEntry> entries = new ArrayList<>();
        for (final LocalItem item : itemListAdapter.getItemsList()) {
            if (item instanceof StreamStatisticsEntry) {
                entries.add((StreamStatisticsEntry) item);
            }
        }
        entries.sort(Comparator
                .comparing(StreamStatisticsEntry::getLatestAccessDate,
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(entry -> entry.getStreamEntity().getTitle(),
                        String.CASE_INSENSITIVE_ORDER));
        final List<StreamInfoItem> recent = new ArrayList<>();
        for (final StreamStatisticsEntry entry : entries) {
            if (recent.size() >= 25) {
                break;
            }
            recent.add(entry.toStreamInfoItem());
        }
        return recent;
    }

    private List<StreamInfoItem> topPlayed() {
        // FlipPipe: a favourites queue without first cycling the
        // sort button to Most Played and then playing the whole
        // history; the twenty-five most-played tracks, most
        // played first, whatever the list is sorted by now.
        if (itemListAdapter == null) {
            return new ArrayList<>();
        }
        final List<StreamStatisticsEntry> entries = new ArrayList<>();
        for (final LocalItem item : itemListAdapter.getItemsList()) {
            if (item instanceof StreamStatisticsEntry) {
                entries.add((StreamStatisticsEntry) item);
            }
        }
        entries.sort(Comparator
                .comparingLong(StreamStatisticsEntry::getWatchCount)
                .reversed()
                .thenComparing(entry -> entry.getStreamEntity().getTitle(),
                        String.CASE_INSENSITIVE_ORDER));
        final List<StreamInfoItem> top = new ArrayList<>();
        for (final StreamStatisticsEntry entry : entries) {
            if (top.size() >= 25) {
                break;
            }
            top.add(entry.toStreamInfoItem());
        }
        return top;
    }

    private void openRemoveTracksDialog(final int mode) {
        // FlipPipe: shorts/intros, long mixes, live streams,
        // one-off plays, long-unplayed and just-played tracks
        // clutter a music history and deleting them
        // one Del at a time is a long D-pad walk; removal cannot be
        // undone, so focus Cancel.
        final int title;
        final int message;
        if (mode == REMOVE_LONG) {
            title = R.string.remove_long_tracks_history;
            message = R.string.remove_long_tracks_history_message;
        } else if (mode == REMOVE_LIVE) {
            title = R.string.remove_live_tracks_history;
            message = R.string.remove_live_tracks_history_message;
        } else if (mode == REMOVE_PLAYED_ONCE) {
            title = R.string.remove_played_once_tracks_history;
            message = R.string.remove_played_once_tracks_history_message;
        } else if (mode == REMOVE_STALE) {
            title = R.string.remove_stale_tracks_history;
            message = R.string.remove_stale_tracks_history_message;
        } else if (mode == REMOVE_RECENT) {
            title = R.string.remove_recent_tracks_history;
            message = R.string.remove_recent_tracks_history_message;
        } else if (mode == REMOVE_DUPLICATE_TITLES) {
            title = R.string.remove_duplicate_titles_history;
            message = R.string.remove_duplicate_titles_history_message;
        } else {
            title = R.string.remove_short_tracks_history;
            message = R.string.remove_short_tracks_history_message;
        }
        KeyHelper.focusDialogButton(new AlertDialog.Builder(this.getActivity())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(R.string.ok,
                        (dialog, i) -> removeTracks(mode))
                .setNeutralButton(R.string.cancel, null)
                .show(), DialogInterface.BUTTON_NEUTRAL);
    }

    private void removeTracks(final int mode) {
        if (itemListAdapter == null || recordManager == null) {
            return;
        }
        final int removedMessage;
        if (mode == REMOVE_LONG) {
            removedMessage = R.string.long_tracks_removed;
        } else if (mode == REMOVE_LIVE) {
            removedMessage = R.string.live_tracks_removed;
        } else if (mode == REMOVE_PLAYED_ONCE) {
            removedMessage = R.string.played_once_tracks_removed;
        } else if (mode == REMOVE_STALE) {
            removedMessage = R.string.stale_tracks_removed;
        } else if (mode == REMOVE_RECENT) {
            removedMessage = R.string.recent_tracks_removed;
        } else if (mode == REMOVE_DUPLICATE_TITLES) {
            removedMessage = R.string.duplicate_titles_removed;
        } else {
            removedMessage = R.string.short_tracks_removed;
        }
        // FlipPipe: for duplicate titles the copy kept is the
        // most-played one (most recent on a tie), so the favourite
        // upload survives; blank titles are never grouped.
        final Map<String, StreamStatisticsEntry> titleKeepers = new HashMap<>();
        if (mode == REMOVE_DUPLICATE_TITLES) {
            for (final LocalItem item : itemListAdapter.getItemsList()) {
                if (item instanceof StreamStatisticsEntry) {
                    final StreamStatisticsEntry entry = (StreamStatisticsEntry) item;
                    final String title = entry.getStreamEntity().getTitle();
                    if (title == null || title.trim().isEmpty()) {
                        continue;
                    }
                    final String key = title.trim().toLowerCase(Locale.ROOT);
                    final StreamStatisticsEntry keeper = titleKeepers.get(key);
                    if (keeper == null
                            || entry.getWatchCount() > keeper.getWatchCount()
                            || (entry.getWatchCount() == keeper.getWatchCount()
                                    && entry.getLatestAccessDate() != null
                                    && (keeper.getLatestAccessDate() == null
                                            || entry.getLatestAccessDate().isAfter(
                                                    keeper.getLatestAccessDate())))) {
                        titleKeepers.put(key, entry);
                    }
                }
            }
        }
        final List<Completable> deletions = new ArrayList<>();
        for (final LocalItem item : itemListAdapter.getItemsList()) {
            if (item instanceof StreamStatisticsEntry) {
                final StreamStatisticsEntry entry = (StreamStatisticsEntry) item;
                final long duration = entry.getStreamEntity().getDuration();
                final boolean matches;
                if (mode == REMOVE_LONG) {
                    matches = duration > 600;
                } else if (mode == REMOVE_LIVE) {
                    // Live and unknown-duration streams report no
                    // positive duration, as in the play queue.
                    matches = duration <= 0;
                } else if (mode == REMOVE_PLAYED_ONCE) {
                    // One-off plays never became favourites; anything
                    // played twice or more is kept.
                    matches = entry.getWatchCount() <= 1;
                } else if (mode == REMOVE_STALE) {
                    // Not played in ninety days; a missing date is
                    // kept rather than guessed at.
                    matches = entry.getLatestAccessDate() != null
                            && entry.getLatestAccessDate().isBefore(
                                    java.time.OffsetDateTime.now().minusDays(90));
                } else if (mode == REMOVE_RECENT) {
                    // Played within the last day, e.g. accidental
                    // plays; a missing date is kept.
                    matches = entry.getLatestAccessDate() != null
                            && entry.getLatestAccessDate().isAfter(
                                    java.time.OffsetDateTime.now().minusDays(1));
                } else if (mode == REMOVE_DUPLICATE_TITLES) {
                    // Same song from different uploads; only the
                    // keeper chosen above stays.
                    final String title = entry.getStreamEntity().getTitle();
                    matches = title != null && !title.trim().isEmpty()
                            && titleKeepers.get(
                                    title.trim().toLowerCase(Locale.ROOT)) != entry;
                } else {
                    matches = duration > 0 && duration < 60;
                }
                if (matches) {
                    deletions.add(recordManager
                            .deleteStreamHistoryAndState(entry.getStreamId()));
                }
            }
        }
        if (deletions.isEmpty()) {
            Toast.makeText(getContext(),
                    getString(removedMessage, 0),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        disposables.add(Completable.merge(deletions)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        () -> {
                            Toast.makeText(getContext(),
                                    getString(removedMessage,
                                            deletions.size()),
                                    Toast.LENGTH_SHORT).show();
                            startLoading(true);
                        },
                        throwable -> showSnackBarError(new ErrorInfo(throwable,
                                UserAction.DELETE_FROM_HISTORY, "Deleting items"))));
    }

    private void deleteEntry(final int index) {
        final LocalItem infoItem = itemListAdapter.getItemsList().get(index);
        if (infoItem instanceof StreamStatisticsEntry) {
            final StreamStatisticsEntry entry = (StreamStatisticsEntry) infoItem;
            final Disposable onDelete = recordManager
                    .deleteStreamHistoryAndState(entry.getStreamId())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(
                            () -> {
                                if (getView() != null) {
                                    Snackbar.make(getView(), R.string.one_item_deleted,
                                            Snackbar.LENGTH_SHORT).show();
                                } else {
                                    Toast.makeText(getContext(),
                                            R.string.one_item_deleted,
                                            Toast.LENGTH_SHORT).show();
                                }
                            },
                            throwable -> showSnackBarError(new ErrorInfo(throwable,
                                    UserAction.DELETE_FROM_HISTORY, "Deleting item")));

            disposables.add(onDelete);
        }
    }

    @Override
    public PlayQueue getPlayQueue() {
        return getPlayQueue(0);
    }

    private PlayQueue getPlayQueue(final int index) {
        if (itemListAdapter == null) {
            return new SinglePlayQueue(Collections.emptyList(), 0);
        }

        final List<LocalItem> infoItems = itemListAdapter.getItemsList();
        final List<StreamInfoItem> streamInfoItems = new ArrayList<>(infoItems.size());
        for (final LocalItem item : infoItems) {
            if (item instanceof StreamStatisticsEntry) {
                streamInfoItems.add(((StreamStatisticsEntry) item).toStreamInfoItem());
            }
        }
        return new SinglePlayQueue(streamInfoItems, index);
    }

    private void displaySortMode(final StatisticSortMode mode) {
        final int resourceIdOfSortMode = mode.getResourceId();
        final String modeLabel = getString(resourceIdOfSortMode);
        setTitle(modeLabel);
        if (headerBinding != null) {
            headerBinding.sortButtonIcon.setImageResource(
                    mode == StatisticSortMode.LAST_PLAYED
                            ? R.drawable.ic_history
                            : R.drawable.ic_filter_list);
            headerBinding.sortButtonText.setText(
                    getString(R.string.history_sort_button_label, modeLabel));
        }
    }

    private enum StatisticSortMode {
        LAST_PLAYED(R.string.title_last_played),
        MOST_PLAYED(R.string.title_most_played),
        TITLE(R.string.title_history_by_title),
        ARTIST(R.string.title_history_by_artist),
        DURATION(R.string.title_history_by_duration);

        private final int resourceId;

        StatisticSortMode(final int theResourceId) {
            this.resourceId = theResourceId;
        }

        int getResourceId() {
            return resourceId;
        }
    }
}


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
import androidx.core.os.BundleCompat;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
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
import org.schabi.newpipe.util.ServiceHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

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
    private static final int UNDO_SNACKBAR_DURATION_MS = 5000;
    private static final String KEY_ITEMS_LIST_STATE = "items_list_state";
    private static final Map<Integer, SliceAction> SLICE_ACTIONS = createSliceActions();

    private final CompositeDisposable disposables = new CompositeDisposable();
    Parcelable itemsListState;
    private StatisticSortMode sortMode = StatisticSortMode.LAST_PLAYED;

    private StatisticPlaylistControlBinding headerBinding;
    private PlaylistControlBinding playlistControlBinding;

    /* Used for independent events */
    private Subscription databaseSubscription;
    private HistoryRecordManager recordManager;

    @Nullable
    private StreamStatisticsEntry pendingDeletedEntry;
    private int pendingDeletedIndex = -1;
    @Nullable
    private Snackbar pendingDeleteSnackbar;

    static List<StreamStatisticsEntry> processResult(
            final List<StreamStatisticsEntry> results,
            final StatisticSortMode mode) {
        final Comparator<StreamStatisticsEntry> comparator;
        switch (mode) {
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
                return Collections.emptyList();
        }
        final List<StreamStatisticsEntry> sorted = new ArrayList<>(results);
        Collections.sort(sorted, comparator);
        return sorted;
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
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelable(KEY_ITEMS_LIST_STATE, itemsListState);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull final Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        itemsListState = BundleCompat.getParcelable(
                savedInstanceState, KEY_ITEMS_LIST_STATE, Parcelable.class);
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_playlist, container, false);
    }

    @Override
    public void onViewCreated(@NonNull final View rootView, final Bundle savedInstanceState) {
        super.onViewCreated(rootView, savedInstanceState);
        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull final Menu menu,
                                     @NonNull final MenuInflater inflater) {
                inflater.inflate(R.menu.menu_history, menu);
            }

            @Override
            public void onPrepareMenu(@NonNull final Menu menu) {
                updateActionBar();
            }

            @Override
            public boolean onMenuItemSelected(@NonNull final MenuItem item) {
                return handleMenuItemSelected(item);
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (activity != null) {
            displaySortMode(sortMode);
        }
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
        configureEmptyState(
                R.string.empty_history_title,
                R.string.empty_history_hint,
                R.string.empty_action_search_music,
                v -> NavigationHelper.openSearchFragment(
                        getFM(), ServiceHelper.getSelectedServiceId(activity), ""),
                R.string.empty_action_trending_music,
                v -> NavigationHelper.openTrendingMusic(getFM(), activity)
        );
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
                if (selectedItem instanceof StreamStatisticsEntry entry) {
                    NavigationHelper.openStreamByPreferredAction(
                            requireContext(),
                            getFM(),
                            entry.toStreamInfoItem(),
                            null,
                            () -> showInfoItemDialog(entry));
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

    private boolean handleMenuItemSelected(@NonNull final MenuItem item) {
        if (item.getItemId() == R.id.menu_item_history_play_all_background
                || item.getItemId() == R.id.menu_item_history_enqueue_all
                || item.getItemId() == R.id.menu_item_history_enqueue_next
                || item.getItemId() == R.id.menu_item_history_shuffle_background) {
            // FlipPipe: whole history list from the menu, in list
            // order; enqueue appends instead of replacing the queue.
            final PlayQueue queue = getPlayQueue();
            if (queue.size() > 0) {
                if (item.getItemId() == R.id.menu_item_history_enqueue_all) {
                    NavigationHelper.enqueueOnPlayer(requireContext(), queue);
                } else if (item.getItemId()
                        == R.id.menu_item_history_enqueue_next) {
                    NavigationHelper.enqueueNextOnPlayer(requireContext(), queue);
                } else if (item.getItemId()
                        == R.id.menu_item_history_shuffle_background) {
                    KeyHelper.shufflePlayInBackground(requireContext(), queue);
                } else {
                    NavigationHelper.playOnBackgroundPlayer(requireContext(), queue, false);
                }
            }
        } else if (item.getItemId() == R.id.menu_item_history_remove_short_tracks) {
            openRemoveTracksDialog(REMOVE_SHORT);
        } else if (item.getItemId() == R.id.menu_item_history_remove_long_tracks) {
            openRemoveTracksDialog(REMOVE_LONG);
        } else if (item.getItemId() == R.id.menu_item_history_remove_live_tracks) {
            openRemoveTracksDialog(REMOVE_LIVE);
        } else if (item.getItemId()
                == R.id.menu_item_history_remove_played_once_tracks) {
            openRemoveTracksDialog(REMOVE_PLAYED_ONCE);
        } else if (item.getItemId()
                == R.id.menu_item_history_remove_stale_tracks) {
            openRemoveTracksDialog(REMOVE_STALE);
        } else if (item.getItemId()
                == R.id.menu_item_history_remove_recent_tracks) {
            openRemoveTracksDialog(REMOVE_RECENT);
        } else if (item.getItemId()
                == R.id.menu_item_history_remove_duplicate_titles) {
            openRemoveTracksDialog(REMOVE_DUPLICATE_TITLES);
        } else if (SLICE_ACTIONS.containsKey(item.getItemId())) {
            final SliceAction action = SLICE_ACTIONS.get(item.getItemId());
            if (action != null) {
                dispatchSlicePlayback(action.slice, action.mode);
            }
        } else if (item.getItemId() == R.id.action_history_clear) {
            HistorySettingsFragment
                    .openDeleteWatchHistoryDialog(requireContext(), recordManager, disposables);
        } else {
            return false;
        }
        return true;
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Loading
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void startLoading(final boolean forceLoad) {
        super.startLoading(forceLoad);
        final StatisticSortMode currentSortMode = sortMode;
        recordManager.getStreamStatistics()
                .distinctUntilChanged()
                .observeOn(Schedulers.computation())
                .map(results -> processResult(results, currentSortMode))
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(getHistoryObserver());
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Destruction
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void onPause() {
        super.onPause();
        commitPendingDeletion();
        itemsListState = Objects.requireNonNull(itemsList.getLayoutManager()).onSaveInstanceState();
    }

    @Override
    public void onDestroyView() {
        commitPendingDeletion();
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
        disposables.clear();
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

        final List<StreamStatisticsEntry> visibleResult;
        if (pendingDeletedEntry != null) {
            final long pendingId = pendingDeletedEntry.getStreamId();
            visibleResult = new ArrayList<>(result.size());
            for (final StreamStatisticsEntry entry : result) {
                if (entry.getStreamId() != pendingId) {
                    visibleResult.add(entry);
                }
            }
        } else {
            visibleResult = result;
        }

        if (visibleResult.isEmpty()) {
            updateEmptyFilterState();
            showEmptyState();
            return;
        }

        itemListAdapter.addItems(visibleResult);
        updateEmptyFilterState();
        if (itemsListState != null && itemsList.getLayoutManager() != null) {
            itemsList.getLayoutManager().onRestoreInstanceState(itemsListState);
            itemsListState = null;
        }

        PlayButtonHelper.initPlaylistControlClickListener(activity, playlistControlBinding, this);

        headerBinding.sortButton.setOnClickListener(view -> toggleSortMode());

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

    private void toggleSortMode() {
        commitPendingDeletion();
        // FlipPipe: the sort button cycles Last Played -> Most Played ->
        // By Title -> By Artist -> By Duration; its label names the
        // next mode.
        if (sortMode == StatisticSortMode.LAST_PLAYED) {
            sortMode = StatisticSortMode.MOST_PLAYED;
            setTitle(getString(R.string.title_most_played));
            headerBinding.sortButtonIcon.setImageResource(R.drawable.ic_filter_list);
            headerBinding.sortButtonText.setText(R.string.title_history_by_title);
        } else if (sortMode == StatisticSortMode.MOST_PLAYED) {
            sortMode = StatisticSortMode.TITLE;
            setTitle(getString(R.string.title_history_by_title));
            headerBinding.sortButtonIcon.setImageResource(R.drawable.ic_filter_list);
            headerBinding.sortButtonText.setText(R.string.title_history_by_artist);
        } else if (sortMode == StatisticSortMode.TITLE) {
            sortMode = StatisticSortMode.ARTIST;
            setTitle(getString(R.string.title_history_by_artist));
            headerBinding.sortButtonIcon.setImageResource(R.drawable.ic_filter_list);
            headerBinding.sortButtonText.setText(R.string.title_history_by_duration);
        } else if (sortMode == StatisticSortMode.ARTIST) {
            sortMode = StatisticSortMode.DURATION;
            setTitle(getString(R.string.title_history_by_duration));
            headerBinding.sortButtonIcon.setImageResource(R.drawable.ic_history);
            headerBinding.sortButtonText.setText(R.string.title_last_played);
        } else {
            sortMode = StatisticSortMode.LAST_PLAYED;
            setTitle(getString(R.string.title_last_played));
            headerBinding.sortButtonIcon.setImageResource(
                R.drawable.ic_filter_list);
            headerBinding.sortButtonText.setText(R.string.title_most_played);
        }
        startLoading(true);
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

    private static Map<Integer, SliceAction> createSliceActions() {
        final Map<Integer, SliceAction> actions = new HashMap<>(28);
        registerSliceActions(actions, HistorySliceSelector.HistorySlice.TOP_PLAYED,
                R.id.menu_item_history_play_top_played,
                R.id.menu_item_history_enqueue_top_played,
                R.id.menu_item_history_enqueue_next_top_played,
                R.id.menu_item_history_shuffle_top_played);
        registerSliceActions(actions, HistorySliceSelector.HistorySlice.RECENT_PLAYED,
                R.id.menu_item_history_play_recent,
                R.id.menu_item_history_enqueue_recent,
                R.id.menu_item_history_enqueue_next_recent,
                R.id.menu_item_history_shuffle_recent);
        registerSliceActions(actions, HistorySliceSelector.HistorySlice.LEAST_RECENT_PLAYED,
                R.id.menu_item_history_play_least_recent,
                R.id.menu_item_history_enqueue_least_recent,
                R.id.menu_item_history_enqueue_next_least_recent,
                R.id.menu_item_history_shuffle_least_recent);
        registerSliceActions(actions, HistorySliceSelector.HistorySlice.LEAST_PLAYED,
                R.id.menu_item_history_play_least_played,
                R.id.menu_item_history_enqueue_least_played,
                R.id.menu_item_history_enqueue_next_least_played,
                R.id.menu_item_history_shuffle_least_played);
        registerSliceActions(actions, HistorySliceSelector.HistorySlice.SHORTEST_PLAYED,
                R.id.menu_item_history_play_shortest,
                R.id.menu_item_history_enqueue_shortest,
                R.id.menu_item_history_enqueue_next_shortest,
                R.id.menu_item_history_shuffle_shortest);
        registerSliceActions(actions, HistorySliceSelector.HistorySlice.LONGEST_PLAYED,
                R.id.menu_item_history_play_longest,
                R.id.menu_item_history_enqueue_longest,
                R.id.menu_item_history_enqueue_next_longest,
                R.id.menu_item_history_shuffle_longest);
        registerSliceActions(actions, HistorySliceSelector.HistorySlice.TOP_ARTIST_PLAYED,
                R.id.menu_item_history_play_top_artist,
                R.id.menu_item_history_enqueue_top_artist,
                R.id.menu_item_history_enqueue_next_top_artist,
                R.id.menu_item_history_shuffle_top_artist);
        return Collections.unmodifiableMap(actions);
    }

    private static void registerSliceActions(
            final Map<Integer, SliceAction> actions,
            final HistorySliceSelector.HistorySlice slice,
            final int playId,
            final int enqueueId,
            final int enqueueNextId,
            final int shuffleId) {
        actions.put(playId, new SliceAction(slice, PlaybackMode.PLAY));
        actions.put(enqueueId, new SliceAction(slice, PlaybackMode.ENQUEUE));
        actions.put(enqueueNextId, new SliceAction(slice, PlaybackMode.ENQUEUE_NEXT));
        actions.put(shuffleId, new SliceAction(slice, PlaybackMode.SHUFFLE));
    }

    private void dispatchSlicePlayback(final HistorySliceSelector.HistorySlice slice,
                                       final PlaybackMode mode) {
        final List<StreamInfoItem> items = HistorySliceSelector.select(
                itemListAdapter == null ? null : itemListAdapter.getItemsList(), slice);
        if (items.isEmpty()) {
            return;
        }
        final PlayQueue queue = new SinglePlayQueue(items, 0);
        switch (mode) {
            case PLAY:
                NavigationHelper.playOnBackgroundPlayer(requireContext(), queue, false);
                break;
            case ENQUEUE:
                NavigationHelper.enqueueOnPlayer(requireContext(), queue);
                break;
            case ENQUEUE_NEXT:
                NavigationHelper.enqueueNextOnPlayer(requireContext(), queue);
                break;
            case SHUFFLE:
                KeyHelper.shufflePlayInBackground(requireContext(), queue);
                break;
        }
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
        final List<Long> streamIds = new ArrayList<>();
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
                    streamIds.add(entry.getStreamId());
                }
            }
        }
        if (streamIds.isEmpty()) {
            final Context context = getContext();
            if (context != null) {
                Toast.makeText(context,
                        context.getString(removedMessage, 0),
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        commitPendingDeletion();
        disposables.add(recordManager.deleteStreamHistoryAndState(streamIds)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        () -> {
                            final Context context = getContext();
                            if (context != null) {
                                Toast.makeText(context,
                                        context.getString(removedMessage,
                                                streamIds.size()),
                                        Toast.LENGTH_SHORT).show();
                            }
                        },
                        throwable -> showSnackBarError(new ErrorInfo(throwable,
                                UserAction.DELETE_FROM_HISTORY, "Deleting items"))));
    }

    private void deleteEntry(final int index) {
        if (itemListAdapter == null) {
            return;
        }
        // FlipPipe: commit any previous pending deletion before starting a new one.
        commitPendingDeletion();

        final List<LocalItem> items = itemListAdapter.getItemsList();
        if (index < 0 || index >= items.size()) {
            return;
        }
        final LocalItem infoItem = items.get(index);
        if (!(infoItem instanceof StreamStatisticsEntry)) {
            return;
        }
        final StreamStatisticsEntry entry = (StreamStatisticsEntry) infoItem;
        itemListAdapter.removeItem(entry);
        updateEmptyFilterState();

        final View rootView = getView();
        if (rootView == null) {
            commitEntryDeletion(entry);
            return;
        }

        pendingDeletedEntry = entry;
        pendingDeletedIndex = index;

        final Snackbar snackbar = Snackbar.make(
                rootView, R.string.one_item_deleted, UNDO_SNACKBAR_DURATION_MS);
        snackbar.setAction(R.string.undo, v -> undoPendingDeletion());
        snackbar.addCallback(new Snackbar.Callback() {
            @Override
            public void onDismissed(final Snackbar transientBottomBar, final int event) {
                if (pendingDeleteSnackbar == transientBottomBar) {
                    pendingDeleteSnackbar = null;
                    if (pendingDeletedEntry != null) {
                        commitPendingDeletion();
                    }
                }
            }
        });
        pendingDeleteSnackbar = snackbar;
        KeyHelper.focusSnackbarAction(snackbar);
        snackbar.show();
    }

    private void undoPendingDeletion() {
        final StreamStatisticsEntry entry = pendingDeletedEntry;
        final int index = pendingDeletedIndex;
        pendingDeletedEntry = null;
        pendingDeletedIndex = -1;
        pendingDeleteSnackbar = null;

        if (entry == null || itemListAdapter == null) {
            return;
        }
        final int restoredIndex = itemListAdapter.insertItem(index, entry);
        updateEmptyFilterState();
        if (itemsList != null) {
            final int adapterPos = itemListAdapter.getAdapterPositionForItemIndex(restoredIndex);
            if (adapterPos != RecyclerView.NO_POSITION) {
                KeyHelper.focusItem(itemsList, adapterPos);
            }
        }
    }

    private void commitPendingDeletion() {
        final StreamStatisticsEntry entryToCommit = pendingDeletedEntry;
        final Snackbar snackbarToDismiss = pendingDeleteSnackbar;
        pendingDeletedEntry = null;
        pendingDeletedIndex = -1;
        pendingDeleteSnackbar = null;

        if (snackbarToDismiss != null) {
            snackbarToDismiss.dismiss();
        }
        if (entryToCommit != null) {
            commitEntryDeletion(entryToCommit);
        }
    }

    private void commitEntryDeletion(@NonNull final StreamStatisticsEntry entry) {
        if (recordManager == null) {
            return;
        }
        final Disposable onDelete = recordManager
                .deleteStreamHistoryAndState(entry.getStreamId())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        () -> { },
                        throwable -> {
                            if (isAdded()) {
                                showSnackBarError(new ErrorInfo(throwable,
                                        UserAction.DELETE_FROM_HISTORY, "Deleting item"));
                            }
                        });

        disposables.add(onDelete);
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
        setTitle(getString(resourceIdOfSortMode));
    }

    private enum PlaybackMode {
        PLAY,
        ENQUEUE,
        ENQUEUE_NEXT,
        SHUFFLE
    }

    private static final class SliceAction {
        final HistorySliceSelector.HistorySlice slice;
        final PlaybackMode mode;

        SliceAction(final HistorySliceSelector.HistorySlice slice,
                    final PlaybackMode mode) {
            this.slice = slice;
            this.mode = mode;
        }
    }

    enum StatisticSortMode {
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


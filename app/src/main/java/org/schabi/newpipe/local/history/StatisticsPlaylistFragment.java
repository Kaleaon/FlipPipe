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
    private static final int UNDO_SNACKBAR_DURATION_MS = 5000;

    private final CompositeDisposable disposables = new CompositeDisposable();
    @State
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
        } else if (item.getItemId()
                == R.id.menu_item_history_play_top_played) {
            playTopPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_top_played) {
            enqueueTopPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_next_top_played) {
            enqueueNextTopPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_shuffle_top_played) {
            shuffleTopPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_play_recent) {
            playRecentPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_recent) {
            enqueueRecentPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_next_recent) {
            enqueueNextRecentPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_shuffle_recent) {
            shuffleRecentPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_play_least_recent) {
            playLeastRecentPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_least_recent) {
            enqueueLeastRecentPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_next_least_recent) {
            enqueueNextLeastRecentPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_shuffle_least_recent) {
            shuffleLeastRecentPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_play_least_played) {
            playLeastPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_least_played) {
            enqueueLeastPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_next_least_played) {
            enqueueNextLeastPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_shuffle_least_played) {
            shuffleLeastPlayed();
        } else if (item.getItemId()
                == R.id.menu_item_history_play_shortest) {
            playShortest();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_shortest) {
            enqueueShortest();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_next_shortest) {
            enqueueNextShortest();
        } else if (item.getItemId()
                == R.id.menu_item_history_shuffle_shortest) {
            shuffleShortest();
        } else if (item.getItemId()
                == R.id.menu_item_history_play_longest) {
            playLongest();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_longest) {
            enqueueLongest();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_next_longest) {
            enqueueNextLongest();
        } else if (item.getItemId()
                == R.id.menu_item_history_shuffle_longest) {
            shuffleLongest();
        } else if (item.getItemId()
                == R.id.menu_item_history_play_top_artist) {
            playTopArtist();
        } else if (item.getItemId()
                == R.id.menu_item_history_shuffle_top_artist) {
            shuffleTopArtist();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_top_artist) {
            enqueueTopArtist();
        } else if (item.getItemId()
                == R.id.menu_item_history_enqueue_next_top_artist) {
            enqueueNextTopArtist();
        } else if (item.getItemId() == R.id.action_history_clear) {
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
            showEmptyState();
            return;
        }

        itemListAdapter.addItems(processResult(visibleResult));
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

    private void playTopPlayed() {
        final List<StreamInfoItem> top = topPlayed();
        if (!top.isEmpty()) {
            NavigationHelper.playOnBackgroundPlayer(requireContext(),
                    new SinglePlayQueue(top, 0), false);
        }
    }

    private void enqueueTopPlayed() {
        // FlipPipe: same favourites set, appended to whatever is
        // already queued instead of replacing it.
        final List<StreamInfoItem> top = topPlayed();
        if (!top.isEmpty()) {
            NavigationHelper.enqueueOnPlayer(requireContext(),
                    new SinglePlayQueue(top, 0));
        }
    }

    private void enqueueNextTopPlayed() {
        // FlipPipe: same favourites set, inserted right after the
        // current track instead of appended to the queue end.
        final List<StreamInfoItem> top = topPlayed();
        if (!top.isEmpty()) {
            NavigationHelper.enqueueNextOnPlayer(requireContext(),
                    new SinglePlayQueue(top, 0));
        }
    }

    private void shuffleTopPlayed() {
        // FlipPipe: same favourites set, shuffle-played in the
        // background instead of most-played-first.
        final List<StreamInfoItem> top = topPlayed();
        if (!top.isEmpty()) {
            KeyHelper.shufflePlayInBackground(requireContext(),
                    new SinglePlayQueue(top, 0));
        }
    }

    private void playRecentPlayed() {
        // FlipPipe: the twenty-five most recently played tracks,
        // newest first, whatever the list is sorted by now.
        final List<StreamInfoItem> recent = recentPlayed();
        if (!recent.isEmpty()) {
            NavigationHelper.playOnBackgroundPlayer(requireContext(),
                    new SinglePlayQueue(recent, 0), false);
        }
    }

    private void enqueueRecentPlayed() {
        // FlipPipe: same recent set, appended to whatever is
        // already queued instead of replacing it.
        final List<StreamInfoItem> recent = recentPlayed();
        if (!recent.isEmpty()) {
            NavigationHelper.enqueueOnPlayer(requireContext(),
                    new SinglePlayQueue(recent, 0));
        }
    }

    private void enqueueNextRecentPlayed() {
        // FlipPipe: same recent set, inserted right after the
        // current track instead of appended to the queue end.
        final List<StreamInfoItem> recent = recentPlayed();
        if (!recent.isEmpty()) {
            NavigationHelper.enqueueNextOnPlayer(requireContext(),
                    new SinglePlayQueue(recent, 0));
        }
    }

    private void shuffleRecentPlayed() {
        // FlipPipe: same recent set, shuffle-played in the
        // background instead of newest-first.
        final List<StreamInfoItem> recent = recentPlayed();
        if (!recent.isEmpty()) {
            KeyHelper.shufflePlayInBackground(requireContext(),
                    new SinglePlayQueue(recent, 0));
        }
    }

    private void playLeastRecentPlayed() {
        // FlipPipe: the twenty-five least recently played tracks,
        // oldest first, to rediscover forgotten favourites
        // whatever the list is sorted by now.
        final List<StreamInfoItem> leastRecent = leastRecentPlayed();
        if (!leastRecent.isEmpty()) {
            NavigationHelper.playOnBackgroundPlayer(requireContext(),
                    new SinglePlayQueue(leastRecent, 0), false);
        }
    }

    private void enqueueLeastRecentPlayed() {
        // FlipPipe: same least-recent set, appended to whatever is
        // already queued instead of replacing it.
        final List<StreamInfoItem> leastRecent = leastRecentPlayed();
        if (!leastRecent.isEmpty()) {
            NavigationHelper.enqueueOnPlayer(requireContext(),
                    new SinglePlayQueue(leastRecent, 0));
        }
    }

    private void enqueueNextLeastRecentPlayed() {
        // FlipPipe: same least-recent set, inserted right after
        // the current track instead of appended to the queue end.
        final List<StreamInfoItem> leastRecent = leastRecentPlayed();
        if (!leastRecent.isEmpty()) {
            NavigationHelper.enqueueNextOnPlayer(requireContext(),
                    new SinglePlayQueue(leastRecent, 0));
        }
    }

    private void shuffleLeastRecentPlayed() {
        // FlipPipe: same least-recent set, shuffle-played in the
        // background instead of oldest-first.
        final List<StreamInfoItem> leastRecent = leastRecentPlayed();
        if (!leastRecent.isEmpty()) {
            KeyHelper.shufflePlayInBackground(requireContext(),
                    new SinglePlayQueue(leastRecent, 0));
        }
    }

    private void playLeastPlayed() {
        // FlipPipe: the twenty-five least-played tracks, fewest
        // plays first, to rediscover one-off finds whatever the
        // list is sorted by now.
        final List<StreamInfoItem> leastPlayed = leastPlayed();
        if (!leastPlayed.isEmpty()) {
            NavigationHelper.playOnBackgroundPlayer(requireContext(),
                    new SinglePlayQueue(leastPlayed, 0), false);
        }
    }

    private void enqueueLeastPlayed() {
        // FlipPipe: same least-played set, appended to whatever is
        // already queued instead of replacing it.
        final List<StreamInfoItem> leastPlayed = leastPlayed();
        if (!leastPlayed.isEmpty()) {
            NavigationHelper.enqueueOnPlayer(requireContext(),
                    new SinglePlayQueue(leastPlayed, 0));
        }
    }

    private void enqueueNextLeastPlayed() {
        // FlipPipe: same least-played set, inserted right after
        // the current track instead of appended to the queue end.
        final List<StreamInfoItem> leastPlayed = leastPlayed();
        if (!leastPlayed.isEmpty()) {
            NavigationHelper.enqueueNextOnPlayer(requireContext(),
                    new SinglePlayQueue(leastPlayed, 0));
        }
    }

    private void shuffleLeastPlayed() {
        // FlipPipe: same least-played set, shuffle-played in the
        // background instead of fewest-plays-first.
        final List<StreamInfoItem> leastPlayed = leastPlayed();
        if (!leastPlayed.isEmpty()) {
            KeyHelper.shufflePlayInBackground(requireContext(),
                    new SinglePlayQueue(leastPlayed, 0));
        }
    }

    private void playShortest() {
        // FlipPipe: the twenty-five shortest tracks in history,
        // shortest first, for a quick listen whatever the list is
        // sorted by now. Live/unknown durations are left out.
        final List<StreamInfoItem> shortest = shortestPlayed();
        if (!shortest.isEmpty()) {
            NavigationHelper.playOnBackgroundPlayer(requireContext(),
                    new SinglePlayQueue(shortest, 0), false);
        }
    }

    private void enqueueShortest() {
        // FlipPipe: same shortest set, appended to whatever is
        // already queued instead of replacing it.
        final List<StreamInfoItem> shortest = shortestPlayed();
        if (!shortest.isEmpty()) {
            NavigationHelper.enqueueOnPlayer(requireContext(),
                    new SinglePlayQueue(shortest, 0));
        }
    }

    private void enqueueNextShortest() {
        // FlipPipe: same shortest set, inserted right after
        // the current track instead of appended to the queue end.
        final List<StreamInfoItem> shortest = shortestPlayed();
        if (!shortest.isEmpty()) {
            NavigationHelper.enqueueNextOnPlayer(requireContext(),
                    new SinglePlayQueue(shortest, 0));
        }
    }

    private void shuffleShortest() {
        // FlipPipe: same shortest set, shuffle-played in the
        // background instead of shortest-first.
        final List<StreamInfoItem> shortest = shortestPlayed();
        if (!shortest.isEmpty()) {
            KeyHelper.shufflePlayInBackground(requireContext(),
                    new SinglePlayQueue(shortest, 0));
        }
    }

    private void playLongest() {
        // FlipPipe: the twenty-five longest tracks in history,
        // longest first, for settling in whatever the list is
        // sorted by now. Live/unknown durations are left out.
        final List<StreamInfoItem> longest = longestPlayed();
        if (!longest.isEmpty()) {
            NavigationHelper.playOnBackgroundPlayer(requireContext(),
                    new SinglePlayQueue(longest, 0), false);
        }
    }

    private void enqueueLongest() {
        // FlipPipe: same longest set, appended to whatever is
        // already queued instead of replacing it.
        final List<StreamInfoItem> longest = longestPlayed();
        if (!longest.isEmpty()) {
            NavigationHelper.enqueueOnPlayer(requireContext(),
                    new SinglePlayQueue(longest, 0));
        }
    }

    private void enqueueNextLongest() {
        // FlipPipe: same longest set, inserted right after the
        // current track instead of at the queue end.
        final List<StreamInfoItem> longest = longestPlayed();
        if (!longest.isEmpty()) {
            NavigationHelper.enqueueNextOnPlayer(requireContext(),
                    new SinglePlayQueue(longest, 0));
        }
    }

    private void shuffleLongest() {
        // FlipPipe: same longest set, shuffle-played in the
        // background instead of longest-first.
        final List<StreamInfoItem> longest = longestPlayed();
        if (!longest.isEmpty()) {
            KeyHelper.shufflePlayInBackground(requireContext(),
                    new SinglePlayQueue(longest, 0));
        }
    }

    private void playTopArtist() {
        // FlipPipe: up to twenty-five tracks by the artist with
        // the most total plays in history, most played first,
        // for a one-artist session without sorting by artist
        // and picking through the list on the D-pad.
        final List<StreamInfoItem> topArtist = topArtistPlayed();
        if (!topArtist.isEmpty()) {
            NavigationHelper.playOnBackgroundPlayer(requireContext(),
                    new SinglePlayQueue(topArtist, 0), false);
        }
    }

    private void shuffleTopArtist() {
        // FlipPipe: same top-artist set, shuffle-played in the
        // background instead of most-played-first.
        final List<StreamInfoItem> topArtist = topArtistPlayed();
        if (!topArtist.isEmpty()) {
            KeyHelper.shufflePlayInBackground(requireContext(),
                    new SinglePlayQueue(topArtist, 0));
        }
    }

    private void enqueueTopArtist() {
        // FlipPipe: same top-artist set, appended to whatever is
        // already queued instead of replacing it.
        final List<StreamInfoItem> topArtist = topArtistPlayed();
        if (!topArtist.isEmpty()) {
            NavigationHelper.enqueueOnPlayer(requireContext(),
                    new SinglePlayQueue(topArtist, 0));
        }
    }

    private void enqueueNextTopArtist() {
        // FlipPipe: same top-artist set, inserted right after the
        // playing track instead of appended to the queue end.
        final List<StreamInfoItem> topArtist = topArtistPlayed();
        if (!topArtist.isEmpty()) {
            NavigationHelper.enqueueNextOnPlayer(requireContext(),
                    new SinglePlayQueue(topArtist, 0));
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
        commitPendingDeletion();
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
        if (itemsList != null) {
            KeyHelper.focusItem(
                    itemsList, itemListAdapter.getAdapterPositionForItemIndex(restoredIndex));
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


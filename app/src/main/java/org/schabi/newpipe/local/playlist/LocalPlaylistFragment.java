package org.schabi.newpipe.local.playlist;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.schabi.newpipe.error.ErrorUtil.showUiErrorSnackbar;
import static org.schabi.newpipe.ktx.ViewUtils.animate;
import static org.schabi.newpipe.local.playlist.ExportPlaylistKt.export;
import static org.schabi.newpipe.local.playlist.PlayListShareMode.JUST_URLS;
import static org.schabi.newpipe.local.playlist.PlayListShareMode.WITH_TITLES;
import static org.schabi.newpipe.local.playlist.PlayListShareMode.YOUTUBE_TEMP_PLAYLIST;
import static org.schabi.newpipe.util.ThemeHelper.shouldUseGridLayout;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.LinearLayout.LayoutParams;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.os.BundleCompat;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.snackbar.Snackbar;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry;
import org.schabi.newpipe.database.playlist.model.PlaylistEntity;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.databinding.DialogEditTextBinding;
import org.schabi.newpipe.databinding.LocalPlaylistHeaderBinding;
import org.schabi.newpipe.databinding.PlaylistControlBinding;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.MainFragment;
import org.schabi.newpipe.fragments.list.playlist.PlaylistControlViewHolder;
import org.schabi.newpipe.info_list.dialog.InfoItemDialog;
import org.schabi.newpipe.info_list.dialog.StreamDialogDefaultEntry;
import org.schabi.newpipe.local.BaseLocalListFragment;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.util.DeviceUtils;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.OnClickGesture;
import org.schabi.newpipe.util.PlayButtonHelper;
import org.schabi.newpipe.util.QueuePickerHelper;
import org.schabi.newpipe.util.debounce.DebounceSavable;
import org.schabi.newpipe.util.debounce.DebounceSaver;
import org.schabi.newpipe.util.external_communication.ShareUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
public class LocalPlaylistFragment extends BaseLocalListFragment<List<PlaylistStreamEntry>, Void>
        implements PlaylistControlViewHolder, DebounceSavable {
    private static final int MINIMUM_INITIAL_DRAG_VELOCITY = 12;
    private static final int UNDO_SNACKBAR_DURATION_MS = 5000;
    private static final String KEY_PLAYLIST_ID = "playlist_id";
    private static final String KEY_NAME = "name";
    private static final String KEY_ITEMS_LIST_STATE = "items_list_state";
    protected Long playlistId;
    protected String name;
    Parcelable itemsListState;
    private LocalPlaylistHeaderBinding headerBinding;
    private PlaylistControlBinding playlistControlBinding;
    private ItemTouchHelper itemTouchHelper;
    private LocalPlaylistManager playlistManager;
    private LocalPlaylistViewModel viewModel;
    private Subscription databaseSubscription;
    private CompositeDisposable disposables;
    /** Whether the playlist has been fully loaded from db. */
    private AtomicBoolean isLoadingComplete;
    /** Used to debounce saving playlist edits to disk. */ private DebounceSaver debounceSaver;
    /** FlipPipe: adapter position to refocus after an edit and its Room re-emission. */
    private int pendingFocusAdapterPosition = RecyclerView.NO_POSITION;
    @Nullable private PlaylistStreamEntry pendingDeletedItem;
    private int pendingDeletedIndex = -1;
    @Nullable private Snackbar pendingDeleteSnackbar;
    /** Pager adapter when used as frontpage ({@link #useAsFrontPage}). */
    @Nullable private MainFragment.SelectedTabsPagerAdapter tabsPagerAdapter = null;
    public static LocalPlaylistFragment getInstance(final long playlistId, final String name) {
        final var instance = new LocalPlaylistFragment(); instance.setInitialData(playlistId, name);
        return instance;
    }
    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        playlistManager = new LocalPlaylistManager(NewPipeDatabase.getInstance(requireContext()));
        viewModel = new ViewModelProvider(this).get(LocalPlaylistViewModel.class);
        viewModel.getWorkState().observe(this, state -> {
            if (state instanceof LocalPlaylistViewModel.WorkState.Loading) {
                showLoading();
            } else {
                hideLoading();
                if (state instanceof LocalPlaylistViewModel.WorkState.Error error) {
                    showError(new ErrorInfo(error.getThrowable(), UserAction.REQUESTED_BOOKMARK,
                            "Playlist operation")); viewModel.consumeWorkState();
                } else if (state instanceof LocalPlaylistViewModel.WorkState.Success success) {
                    showBulkOperationToast(success.getOperation(), success.getAffectedCount());
                    viewModel.consumeWorkState();
                }
            }
        }); disposables = new CompositeDisposable(); isLoadingComplete = new AtomicBoolean();
        debounceSaver = new DebounceSaver(this);
    }
    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        if (playlistId != null) {
            outState.putLong(KEY_PLAYLIST_ID, playlistId);
        }
        outState.putString(KEY_NAME, name);
        outState.putParcelable(KEY_ITEMS_LIST_STATE, itemsListState);
    }
    @Override
    protected void onRestoreInstanceState(@NonNull final Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        if (savedInstanceState.containsKey(KEY_PLAYLIST_ID)) {
            playlistId = savedInstanceState.getLong(KEY_PLAYLIST_ID);
        }
        name = savedInstanceState.getString(KEY_NAME);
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
                if (DEBUG) {
                    Log.d(TAG, "onCreateMenu() called with: "
                            + "menu = [" + menu + "], inflater = [" + inflater + "]");
                }
                inflater.inflate(R.menu.menu_local_playlist, menu);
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
    public void setTitle(final String title) {
        super.setTitle(title);
        if (headerBinding != null) {
            headerBinding.playlistTitleView.setText(title);
        }
    }
    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState); setTitle(name);
    }
    @Override
    protected Supplier<View> getListHeaderSupplier() {
        headerBinding = LocalPlaylistHeaderBinding.inflate(activity.getLayoutInflater(), itemsList,
            false); playlistControlBinding = headerBinding.playlistControl;
        headerBinding.playlistTitleView.setSelected(true); return headerBinding::getRoot;
    }
    @Override
    protected void initListeners() {
        super.initListeners();
        headerBinding.playlistTitleView.setOnClickListener(view -> createRenameDialog());
        itemTouchHelper = new ItemTouchHelper(getItemTouchCallback());
        itemTouchHelper.attachToRecyclerView(itemsList);
        itemListAdapter.setSelectedListener(new OnClickGesture<>() {
            @Override
            public void selected(final LocalItem selectedItem) {
                if (selectedItem instanceof PlaylistStreamEntry entry) {
                    NavigationHelper.openStreamByPreferredAction(requireContext(), getFM(),
                            entry.toStreamInfoItem(), getPlayQueueStartingAt(entry),
                            () -> showInfoItemDialog(entry));
                }
            }
            @Override
            public void held(final LocalItem selectedItem) {
                if (selectedItem instanceof PlaylistStreamEntry) {
                    showInfoItemDialog((PlaylistStreamEntry) selectedItem);
                }
            }
            @Override
            public void drag(final LocalItem selectedItem,
                             final RecyclerView.ViewHolder viewHolder) {
                if (itemTouchHelper != null && !isFilterActive()) {
                    itemTouchHelper.startDrag(viewHolder);
                }
            }
            @Override
            public boolean delete(final LocalItem selectedItem) {
                if (selectedItem instanceof PlaylistStreamEntry) {
                    deleteItem((PlaylistStreamEntry) selectedItem); return true;
                }
                return false;
            }
        });
    }
    @Override
    public void showLoading() {
        super.showLoading();
        if (headerBinding != null) {
            animate(headerBinding.getRoot(), false, 200);
            animate(playlistControlBinding.getRoot(), false, 200);
        }
    }
    @Override
    public void hideLoading() {
        super.hideLoading();
        if (headerBinding != null) {
            animate(headerBinding.getRoot(), true, 200);
            animate(playlistControlBinding.getRoot(), true, 200);
        }
    }
    @Override
    public void startLoading(final boolean forceLoad) {
        super.startLoading(forceLoad);
        if (disposables != null) {
            disposables.clear();
        }
        if (debounceSaver != null) {
            disposables.add(debounceSaver.getDebouncedSaver()); debounceSaver.setNoChangesToSave();
        }
        isLoadingComplete.set(false);
        playlistManager.getPlaylistStreams(playlistId).onBackpressureLatest()
                .distinctUntilChanged().observeOn(AndroidSchedulers.mainThread())
                .subscribe(getPlaylistObserver());
    }
    @Override
    public void onPause() {
        super.onPause(); commitPendingDeletion();
        itemsListState = itemsList.getLayoutManager().onSaveInstanceState(); saveImmediate();
    }
    @Override
    public void onDestroyView() {
        commitPendingDeletion(); super.onDestroyView();
        if (itemListAdapter != null) {
            itemListAdapter.unsetSelectedListener();
        }
        headerBinding = null; playlistControlBinding = null;
        if (databaseSubscription != null) {
            databaseSubscription.cancel();
        }
        if (disposables != null) {
            disposables.clear();
        }
        databaseSubscription = null; itemTouchHelper = null;
        pendingFocusAdapterPosition = RecyclerView.NO_POSITION;
    }
    @Override
    public void onDestroy() {
        super.onDestroy();
        if (debounceSaver != null) {
            debounceSaver.getDebouncedSaveSignal().onComplete();
        }
        if (disposables != null) {
            disposables.dispose();
        }
        if (tabsPagerAdapter != null) {
            tabsPagerAdapter.getLocalPlaylistFragments().remove(this);
        }
        debounceSaver = null; playlistManager = null; disposables = null; isLoadingComplete = null;
    } private Subscriber<List<PlaylistStreamEntry>> getPlaylistObserver() {
        return new Subscriber<>() {
            @Override
            public void onSubscribe(final Subscription s) {
                showLoading(); isLoadingComplete.set(false);
                if (databaseSubscription != null) {
                    databaseSubscription.cancel();
                }
                databaseSubscription = s; databaseSubscription.request(1);
            }
            @Override
            public void onNext(final List<PlaylistStreamEntry> streams) {
                if ((debounceSaver == null || !debounceSaver.getIsModified())
                        && pendingDeletedItem == null) {
                    handleResult(streams); isLoadingComplete.set(true);
                }
                if (databaseSubscription != null) {
                    databaseSubscription.request(1);
                }
            }
            @Override
            public void onError(final Throwable exception) {
                showError(new ErrorInfo(exception, UserAction.REQUESTED_BOOKMARK,
                        "Loading local playlist"));
            }
            @Override
            public void onComplete() {
            }
        };
    } private boolean handleMenuItemSelected(@NonNull final MenuItem item) {
        final int itemId = item.getItemId();
        if (itemId == R.id.menu_item_playlist_play_all_background) {
            QueuePickerHelper.executeQueueAction(requireContext(),
                    getPlayQueue(), QueuePickerHelper.QueueAction.PLAY);
        } else if (itemId == R.id.menu_item_playlist_queue_options) {
            openQueueOptionsPicker();
        } else if (itemId == R.id.menu_item_share_playlist) {
            createShareConfirmationDialog();
        } else if (itemId == R.id.menu_item_rename_playlist) {
            createRenameDialog();
        } else if (itemId == R.id.menu_item_playlist_sort) {
            openSortPicker();
        } else if (itemId == R.id.menu_item_playlist_clean_up) {
            openCleanUpPicker();
        } else if (itemId == R.id.menu_item_playlist_reorder) {
            openReorderPicker();
        } else {
            return false;
        }
        return true;
    } private void openQueueOptionsPicker() {
        QueuePickerHelper.showStandardDurationSlicePicker(
                requireContext(), R.string.queue_options_title, (slice, action) -> {
                    if (slice == QueuePickerHelper.DurationSlice.ALL) {
                        QueuePickerHelper.executeQueueAction(
                                requireContext(), getPlayQueue(), action);
                    } else {
                        final List<StreamInfoItem> streams = new ArrayList<>();
                        if (itemListAdapter != null) {
                            for (final LocalItem localItem : itemListAdapter.getItemsList()) {
                                if (localItem instanceof PlaylistStreamEntry) {
                                    streams.add(
                                            ((PlaylistStreamEntry) localItem).toStreamInfoItem());
                                }
                            }
                        }
                        final List<StreamInfoItem> sliced =
                                QueuePickerHelper.sliceStreams(streams, slice);
                        QueuePickerHelper.executeQueueAction(requireContext(), sliced, action);
                    }
                });
    } private void openSortPicker() {
        QueuePickerHelper.showActionPicker(requireContext(),
                R.string.sort_picker_title, Arrays.asList(
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_title,
                                this::openSortByTitleDialog),
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_title_desc,
                                this::openSortByTitleDescendingDialog),
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_artist,
                                this::openSortByArtistDialog),
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_artist_desc,
                                this::openSortByArtistDescendingDialog),
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_duration,
                                this::openSortByDurationDialog),
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_duration_desc,
                                this::openSortByDurationDescendingDialog),
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_view_count,
                                this::openSortByViewCountDialog),
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_view_count_desc,
                                this::openSortByViewCountDescendingDialog),
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_upload_date,
                                this::openSortByUploadDateDialog),
                        new QueuePickerHelper.ActionItem(R.string.sort_playlist_by_upload_date_desc,
                                this::openSortByUploadDateDescendingDialog)));
    } private void openCleanUpPicker() {
        QueuePickerHelper.showActionPicker(
                requireContext(), R.string.clean_up_picker_title, Arrays.asList(
                        new QueuePickerHelper.ActionItem(R.string.remove_watched,
                                this::openRemoveWatchedConfirmationDialog),
                        new QueuePickerHelper.ActionItem(R.string.remove_duplicates,
                                this::openRemoveDuplicatesDialog),
                        new QueuePickerHelper.ActionItem(R.string.remove_short_tracks_playlist,
                                () -> openRemoveDialog(R.string.remove_short_tracks_playlist,
                                        R.string.remove_short_tracks_playlist_message,
                                        () -> viewModel.removeShortTracks(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.remove_medium_tracks_playlist,
                                () -> openRemoveDialog(R.string.remove_medium_tracks_playlist,
                                        R.string.remove_medium_tracks_playlist_message,
                                        () -> viewModel.removeMediumTracks(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.remove_long_tracks_playlist,
                                () -> openRemoveDialog(R.string.remove_long_tracks_playlist,
                                        R.string.remove_long_tracks_playlist_message,
                                        () -> viewModel.removeLongTracks(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.remove_live_tracks_playlist,
                                () -> openRemoveDialog(R.string.remove_live_tracks_playlist,
                                        R.string.remove_live_tracks_playlist_message,
                                        () -> viewModel.removeLiveTracks(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.keep_one_per_artist_playlist,
                                () -> openRemoveDialog(R.string.keep_one_per_artist_playlist,
                                        R.string.keep_one_per_artist_playlist_message,
                                        () -> viewModel.keepOneTrackPerArtist(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.remove_duplicate_titles_playlist,
                                () -> openRemoveDialog(R.string.remove_duplicate_titles_playlist,
                                        R.string.remove_duplicate_titles_playlist_message,
                                        () -> viewModel.removeDuplicateTitles(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.remove_unwatched_playlist,
                                this::openRemoveUnwatchedDialog),
                        new QueuePickerHelper.ActionItem(R.string.keep_one_per_duration_playlist,
                                this::openKeepOnePerDurationDialog),
                        new QueuePickerHelper.ActionItem(R.string.keep_only_short_tracks_playlist,
                                this::openKeepOnlyShortTracksDialog),
                        new QueuePickerHelper.ActionItem(R.string.keep_only_medium_tracks_playlist,
                                this::openKeepOnlyMediumTracksDialog),
                        new QueuePickerHelper.ActionItem(R.string.keep_only_long_tracks_playlist,
                                this::openKeepOnlyLongTracksDialog),
                        new QueuePickerHelper.ActionItem(R.string.keep_only_live_tracks_playlist,
                                this::openKeepOnlyLiveTracksDialog),
                        new QueuePickerHelper.ActionItem(R.string.remove_no_artist_tracks_playlist,
                                this::openRemoveNoArtistTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.keep_only_no_artist_tracks_playlist,
                                this::openKeepOnlyNoArtistTracksDialog),
                        new QueuePickerHelper.ActionItem(R.string.remove_no_title_tracks_playlist,
                                this::openRemoveNoTitleTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.keep_only_no_title_tracks_playlist,
                                this::openKeepOnlyNoTitleTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_no_thumbnail_tracks_playlist,
                                this::openRemoveNoThumbnailTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.keep_only_no_thumbnail_tracks_playlist,
                                this::openKeepOnlyNoThumbnailTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_no_uploader_link_tracks_playlist,
                                this::openRemoveNoUploaderLinkTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.keep_only_no_uploader_link_tracks_playlist,
                                this::openKeepOnlyNoUploaderLinkTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_no_view_count_tracks_playlist,
                                this::openRemoveNoViewCountTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.keep_only_no_view_count_tracks_playlist,
                                this::openKeepOnlyNoViewCountTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_no_upload_date_tracks_playlist,
                                this::openRemoveNoUploadDateTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.keep_only_no_upload_date_tracks_playlist,
                                this::openKeepOnlyNoUploadDateTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.remove_no_stream_link_tracks_playlist,
                                this::openRemoveNoStreamLinkTracksDialog),
                        new QueuePickerHelper.ActionItem(
                                R.string.keep_only_no_stream_link_tracks_playlist,
                                this::openKeepOnlyNoStreamLinkTracksDialog)));
    } private void openReorderPicker() {
        QueuePickerHelper.showActionPicker(requireContext(),
                R.string.reorder_picker_title, Arrays.asList(
                        new QueuePickerHelper.ActionItem(R.string.reverse_playlist, () -> {
                                    commitPendingDeletion(); viewModel.reversePlaylist(playlistId);
                                }),
                        new QueuePickerHelper.ActionItem(R.string.shuffle_playlist,
                                this::openShufflePlaylistDialog),
                        new QueuePickerHelper.ActionItem(R.string.spread_playlist_artists,
                                this::openSpreadArtistsDialog),
                        new QueuePickerHelper.ActionItem(R.string.group_playlist_artists,
                                this::openGroupArtistsDialog),
                        new QueuePickerHelper.ActionItem(R.string.move_first_track_to_end_playlist,
                                this::openMoveFirstTrackToEndDialog),
                        new QueuePickerHelper.ActionItem(R.string.move_last_track_to_start_playlist,
                                this::openMoveLastTrackToStartDialog),
                        new QueuePickerHelper.ActionItem(R.string.swap_playlist_halves,
                                this::openSwapPlaylistHalvesDialog),
                        new QueuePickerHelper.ActionItem(R.string.interleave_playlist_halves,
                                this::openInterleavePlaylistHalvesDialog),
                        new QueuePickerHelper.ActionItem(R.string.alternate_playlist_ends,
                                this::openAlternatePlaylistEndsDialog),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_quarter,
                                () -> openRotateDialog(R.string.rotate_playlist_by_quarter,
                                        R.string.rotate_playlist_by_quarter_message,
                                        () -> viewModel.rotatePlaylistByQuarter(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_three_quarters,
                                () -> openRotateDialog(R.string.rotate_playlist_by_three_quarters,
                                        R.string.rotate_playlist_by_three_quarters_message,
                                        () -> viewModel.rotatePlaylistByThreeQuarters(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_third,
                                () -> openRotateDialog(R.string.rotate_playlist_by_third,
                                        R.string.rotate_playlist_by_third_message,
                                        () -> viewModel.rotatePlaylistByThird(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_two_thirds,
                                () -> openRotateDialog(R.string.rotate_playlist_by_two_thirds,
                                        R.string.rotate_playlist_by_two_thirds_message,
                                        () -> viewModel.rotatePlaylistByTwoThirds(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_fifth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_fifth,
                                        R.string.rotate_playlist_by_fifth_message,
                                        () -> viewModel.rotatePlaylistByFifth(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_two_fifths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_two_fifths,
                                        R.string.rotate_playlist_by_two_fifths_message,
                                        () -> viewModel.rotatePlaylistByTwoFifths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_three_fifths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_three_fifths,
                                        R.string.rotate_playlist_by_three_fifths_message,
                                        () -> viewModel.rotatePlaylistByThreeFifths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_four_fifths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_four_fifths,
                                        R.string.rotate_playlist_by_four_fifths_message,
                                        () -> viewModel.rotatePlaylistByFourFifths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_sixth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_sixth,
                                        R.string.rotate_playlist_by_sixth_message,
                                        () -> viewModel.rotatePlaylistBySixth(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_five_sixths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_five_sixths,
                                        R.string.rotate_playlist_by_five_sixths_message,
                                        () -> viewModel.rotatePlaylistByFiveSixths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_seventh,
                                () -> openRotateDialog(R.string.rotate_playlist_by_seventh,
                                        R.string.rotate_playlist_by_seventh_message,
                                        () -> viewModel.rotatePlaylistBySeventh(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_six_sevenths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_six_sevenths,
                                        R.string.rotate_playlist_by_six_sevenths_message,
                                        () -> viewModel.rotatePlaylistBySixSevenths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_eighth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_eighth,
                                        R.string.rotate_playlist_by_eighth_message,
                                        () -> viewModel.rotatePlaylistByEighth(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_seven_eighths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_seven_eighths,
                                        R.string.rotate_playlist_by_seven_eighths_message,
                                        () -> viewModel.rotatePlaylistBySevenEighths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_ninth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_ninth,
                                        R.string.rotate_playlist_by_ninth_message,
                                        () -> viewModel.rotatePlaylistByNinth(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_eight_ninths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_eight_ninths,
                                        R.string.rotate_playlist_by_eight_ninths_message,
                                        () -> viewModel.rotatePlaylistByEightNinths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_tenth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_tenth,
                                        R.string.rotate_playlist_by_tenth_message,
                                        () -> viewModel.rotatePlaylistByTenth(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_nine_tenths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_nine_tenths,
                                        R.string.rotate_playlist_by_nine_tenths_message,
                                        () -> viewModel.rotatePlaylistByNineTenths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_eleventh,
                                () -> openRotateDialog(R.string.rotate_playlist_by_eleventh,
                                        R.string.rotate_playlist_by_eleventh_message,
                                        () -> viewModel.rotatePlaylistByEleventh(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_ten_elevenths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_ten_elevenths,
                                        R.string.rotate_playlist_by_ten_elevenths_message,
                                        () -> viewModel.rotatePlaylistByTenElevenths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twelfth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twelfth,
                                        R.string.rotate_playlist_by_twelfth_message,
                                        () -> viewModel.rotatePlaylistByTwelfth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_eleven_twelfths,
                                () -> openRotateDialog(R.string.rotate_playlist_by_eleven_twelfths,
                                    R.string.rotate_playlist_by_eleven_twelfths_message,
                                    () -> viewModel.rotatePlaylistByElevenTwelfths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirteenth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirteenth,
                                        R.string.rotate_playlist_by_thirteenth_message,
                                        () -> viewModel.rotatePlaylistByThirteenth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twelve_thirteenths,
                                () -> openRotateDialog(
                                        R.string.rotate_playlist_by_twelve_thirteenths,
                                        R.string.rotate_playlist_by_twelve_thirteenths_message,
                                        () -> viewModel.rotatePlaylistByTwelveThirteenths(
                                                playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_fourteenth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_fourteenth,
                                        R.string.rotate_playlist_by_fourteenth_message,
                                        () -> viewModel.rotatePlaylistByFourteenth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirteen_fourteenths,
                                () -> openRotateDialog(
                                        R.string.rotate_playlist_by_thirteen_fourteenths,
                                        R.string.rotate_playlist_by_thirteen_fourteenths_message,
                                () -> viewModel.rotatePlaylistByThirteenFourteenths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_fifteenth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_fifteenth,
                                        R.string.rotate_playlist_by_fifteenth_message,
                                        () -> viewModel.rotatePlaylistByFifteenth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_fourteen_fifteenths,
                                () -> openRotateDialog(
                                        R.string.rotate_playlist_by_fourteen_fifteenths,
                                        R.string.rotate_playlist_by_fourteen_fifteenths_message,
                                () -> viewModel.rotatePlaylistByFourteenFifteenths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_sixteenth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_sixteenth,
                                        R.string.rotate_playlist_by_sixteenth_message,
                                        () -> viewModel.rotatePlaylistBySixteenth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_fifteen_sixteenths,
                                () -> openRotateDialog(
                                        R.string.rotate_playlist_by_fifteen_sixteenths,
                                        R.string.rotate_playlist_by_fifteen_sixteenths_message,
                                () -> viewModel.rotatePlaylistByFifteenSixteenths(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_seventeenth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_seventeenth,
                                        R.string.rotate_playlist_by_seventeenth_message,
                                        () -> viewModel.rotatePlaylistBySeventeenth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_sixteen_seventeenths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_sixteen_seventeenths,
                                    R.string.rotate_playlist_by_sixteen_seventeenths_message,
                                    () -> viewModel.rotatePlaylistBySixteenSeventeenths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_eighteenth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_eighteenth,
                                        R.string.rotate_playlist_by_eighteenth_message,
                                        () -> viewModel.rotatePlaylistByEighteenth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_seventeen_eighteenths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_seventeen_eighteenths,
                                    R.string.rotate_playlist_by_seventeen_eighteenths_message,
                                    () -> viewModel.rotatePlaylistBySeventeenEighteenths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_nineteenth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_nineteenth,
                                        R.string.rotate_playlist_by_nineteenth_message,
                                        () -> viewModel.rotatePlaylistByNineteenth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_eighteen_nineteenths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_eighteen_nineteenths,
                                    R.string.rotate_playlist_by_eighteen_nineteenths_message,
                                    () -> viewModel.rotatePlaylistByEighteenNineteenths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twentieth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twentieth,
                                        R.string.rotate_playlist_by_twentieth_message,
                                        () -> viewModel.rotatePlaylistByTwentieth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_nineteen_twentieths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_nineteen_twentieths,
                                    R.string.rotate_playlist_by_nineteen_twentieths_message,
                                    () -> viewModel.rotatePlaylistByNineteenTwentieths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twenty_first,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twenty_first,
                                        R.string.rotate_playlist_by_twenty_first_message,
                                        () -> viewModel.rotatePlaylistByTwentyFirst(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_twenty_firsts,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_twenty_twenty_firsts,
                                    R.string.rotate_playlist_by_twenty_twenty_firsts_message,
                                    () -> viewModel.rotatePlaylistByTwentyTwentyFirsts(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twenty_second,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twenty_second,
                                        R.string.rotate_playlist_by_twenty_second_message,
                                        () -> viewModel.rotatePlaylistByTwentySecond(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_one_twenty_seconds,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_twenty_one_twenty_seconds,
                                    R.string.rotate_playlist_by_twenty_one_twenty_seconds_message,
                                    () -> viewModel.rotatePlaylistByTwentyOneTwentySeconds(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twenty_third,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twenty_third,
                                        R.string.rotate_playlist_by_twenty_third_message,
                                        () -> viewModel.rotatePlaylistByTwentyThird(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_two_twenty_thirds,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_twenty_two_twenty_thirds,
                                    R.string.rotate_playlist_by_twenty_two_twenty_thirds_message,
                                    () -> viewModel.rotatePlaylistByTwentyTwoTwentyThirds(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twenty_fourth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twenty_fourth,
                                        R.string.rotate_playlist_by_twenty_fourth_message,
                                        () -> viewModel.rotatePlaylistByTwentyFourth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_three_twenty_fourths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_twenty_three_twenty_fourths,
                                    R.string.rotate_playlist_by_twenty_three_twenty_fourths_message,
                                    () -> viewModel.rotatePlaylistByTwentyThreeTwentyFourths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twenty_fifth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twenty_fifth,
                                        R.string.rotate_playlist_by_twenty_fifth_message,
                                        () -> viewModel.rotatePlaylistByTwentyFifth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_four_twenty_fifths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_twenty_four_twenty_fifths,
                                    R.string.rotate_playlist_by_twenty_four_twenty_fifths_message,
                                    () -> viewModel.rotatePlaylistByTwentyFourTwentyFifths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twenty_sixth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twenty_sixth,
                                        R.string.rotate_playlist_by_twenty_sixth_message,
                                        () -> viewModel.rotatePlaylistByTwentySixth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_five_twenty_sixths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_twenty_five_twenty_sixths,
                                    R.string.rotate_playlist_by_twenty_five_twenty_sixths_message,
                                    () -> viewModel.rotatePlaylistByTwentyFiveTwentySixths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twenty_seventh,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twenty_seventh,
                                        R.string.rotate_playlist_by_twenty_seventh_message,
                                        () -> viewModel.rotatePlaylistByTwentySeventh(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_six_twenty_sevenths,
                                this::openRotatePlaylistByTwentySixTwentySeventhsDialog),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twenty_eighth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twenty_eighth,
                                        R.string.rotate_playlist_by_twenty_eighth_message,
                                        () -> viewModel.rotatePlaylistByTwentyEighth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_seven_twenty_eighths,
                                this::openRotatePlaylistByTwentySevenTwentyEighthsDialog),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_twenty_ninth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_twenty_ninth,
                                        R.string.rotate_playlist_by_twenty_ninth_message,
                                        () -> viewModel.rotatePlaylistByTwentyNinth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_eight_twenty_ninths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_twenty_eight_twenty_ninths,
                                    R.string.rotate_playlist_by_twenty_eight_twenty_ninths_message,
                                    () -> viewModel.rotatePlaylistByTwentyEightTwentyNinths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirtieth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirtieth,
                                        R.string.rotate_playlist_by_thirtieth_message,
                                        () -> viewModel.rotatePlaylistByThirtieth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_twenty_nine_thirtieths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_twenty_nine_thirtieths,
                                    R.string.rotate_playlist_by_twenty_nine_thirtieths_message,
                                    () -> viewModel.rotatePlaylistByTwentyNineThirtieths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirty_first,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirty_first,
                                        R.string.rotate_playlist_by_thirty_first_message,
                                        () -> viewModel.rotatePlaylistByThirtyFirst(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_thirty_firsts,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_thirty_firsts,
                                    R.string.rotate_playlist_by_thirty_thirty_firsts_message,
                                    () -> viewModel.rotatePlaylistByThirtyThirtyFirsts(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirty_second,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirty_second,
                                        R.string.rotate_playlist_by_thirty_second_message,
                                        () -> viewModel.rotatePlaylistByThirtySecond(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_one_thirty_seconds,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_one_thirty_seconds,
                                    R.string.rotate_playlist_by_thirty_one_thirty_seconds_message,
                                    () -> viewModel.rotatePlaylistByThirtyOneThirtySeconds(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirty_third,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirty_third,
                                        R.string.rotate_playlist_by_thirty_third_message,
                                        () -> viewModel.rotatePlaylistByThirtyThird(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_two_thirty_thirds,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_two_thirty_thirds,
                                    R.string.rotate_playlist_by_thirty_two_thirty_thirds_message,
                                    () -> viewModel.rotatePlaylistByThirtyTwoThirtyThirds(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirty_fourth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirty_fourth,
                                        R.string.rotate_playlist_by_thirty_fourth_message,
                                        () -> viewModel.rotatePlaylistByThirtyFourth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_three_thirty_fourths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_three_thirty_fourths,
                                    R.string.rotate_playlist_by_thirty_three_thirty_fourths_message,
                                    () -> viewModel.rotatePlaylistByThirtyThreeThirtyFourths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirty_fifth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirty_fifth,
                                        R.string.rotate_playlist_by_thirty_fifth_message,
                                        () -> viewModel.rotatePlaylistByThirtyFifth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_four_thirty_fifths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_four_thirty_fifths,
                                    R.string.rotate_playlist_by_thirty_four_thirty_fifths_message,
                                    () -> viewModel.rotatePlaylistByThirtyFourThirtyFifths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirty_sixth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirty_sixth,
                                        R.string.rotate_playlist_by_thirty_sixth_message,
                                        () -> viewModel.rotatePlaylistByThirtySixth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_five_thirty_sixths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_five_thirty_sixths,
                                    R.string.rotate_playlist_by_thirty_five_thirty_sixths_message,
                                    () -> viewModel.rotatePlaylistByThirtyFiveThirtySixths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirty_seventh,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirty_seventh,
                                        R.string.rotate_playlist_by_thirty_seventh_message,
                                        () -> viewModel.rotatePlaylistByThirtySeventh(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_six_thirty_sevenths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_six_thirty_sevenths,
                                    R.string.rotate_playlist_by_thirty_six_thirty_sevenths_message,
                                    () -> viewModel.rotatePlaylistByThirtySixThirtySevenths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirty_eighth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirty_eighth,
                                        R.string.rotate_playlist_by_thirty_eighth_message,
                                        () -> viewModel.rotatePlaylistByThirtyEighth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_seven_thirty_eighths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_seven_thirty_eighths,
                                    R.string.rotate_playlist_by_thirty_seven_thirty_eighths_message,
                                    () -> viewModel.rotatePlaylistByThirtySevenThirtyEighths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_thirty_ninth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_thirty_ninth,
                                        R.string.rotate_playlist_by_thirty_ninth_message,
                                        () -> viewModel.rotatePlaylistByThirtyNinth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_eight_thirty_ninths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_eight_thirty_ninths,
                                    R.string.rotate_playlist_by_thirty_eight_thirty_ninths_message,
                                    () -> viewModel.rotatePlaylistByThirtyEightThirtyNinths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_fortieth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_fortieth,
                                        R.string.rotate_playlist_by_fortieth_message,
                                        () -> viewModel.rotatePlaylistByFortieth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_thirty_nine_fortieths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_thirty_nine_fortieths,
                                    R.string.rotate_playlist_by_thirty_nine_fortieths_message,
                                    () -> viewModel.rotatePlaylistByThirtyNineFortieths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_forty_first,
                                () -> openRotateDialog(R.string.rotate_playlist_by_forty_first,
                                        R.string.rotate_playlist_by_forty_first_message,
                                        () -> viewModel.rotatePlaylistByFortyFirst(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_forty_firsts,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_forty_firsts,
                                    R.string.rotate_playlist_by_forty_forty_firsts_message,
                                    () -> viewModel.rotatePlaylistByFortyFortyFirsts(playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_forty_second,
                                () -> openRotateDialog(R.string.rotate_playlist_by_forty_second,
                                        R.string.rotate_playlist_by_forty_second_message,
                                        () -> viewModel.rotatePlaylistByFortySecond(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_one_forty_seconds,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_one_forty_seconds,
                                    R.string.rotate_playlist_by_forty_one_forty_seconds_message,
                                    () -> viewModel.rotatePlaylistByFortyOneFortySeconds(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_forty_third,
                                () -> openRotateDialog(R.string.rotate_playlist_by_forty_third,
                                        R.string.rotate_playlist_by_forty_third_message,
                                        () -> viewModel.rotatePlaylistByFortyThird(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_two_forty_thirds,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_two_forty_thirds,
                                    R.string.rotate_playlist_by_forty_two_forty_thirds_message,
                                    () -> viewModel.rotatePlaylistByFortyTwoFortyThirds(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_forty_fourth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_forty_fourth,
                                        R.string.rotate_playlist_by_forty_fourth_message,
                                        () -> viewModel.rotatePlaylistByFortyFourth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_three_forty_fourths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_three_forty_fourths,
                                    R.string.rotate_playlist_by_forty_three_forty_fourths_message,
                                    () -> viewModel.rotatePlaylistByFortyThreeFortyFourths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_forty_fifth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_forty_fifth,
                                        R.string.rotate_playlist_by_forty_fifth_message,
                                        () -> viewModel.rotatePlaylistByFortyFifth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_four_forty_fifths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_four_forty_fifths,
                                    R.string.rotate_playlist_by_forty_four_forty_fifths_message,
                                    () -> viewModel.rotatePlaylistByFortyFourFortyFifths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_forty_sixth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_forty_sixth,
                                        R.string.rotate_playlist_by_forty_sixth_message,
                                        () -> viewModel.rotatePlaylistByFortySixth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_five_forty_sixths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_five_forty_sixths,
                                    R.string.rotate_playlist_by_forty_five_forty_sixths_message,
                                    () -> viewModel.rotatePlaylistByFortyFiveFortySixths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_forty_seventh,
                                () -> openRotateDialog(R.string.rotate_playlist_by_forty_seventh,
                                    R.string.rotate_playlist_by_forty_seventh_message,
                                    () -> viewModel.rotatePlaylistByFortySeventh(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_six_forty_sevenths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_six_forty_sevenths,
                                    R.string.rotate_playlist_by_forty_six_forty_sevenths_message,
                                    () -> viewModel.rotatePlaylistByFortySixFortySevenths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_forty_eighth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_forty_eighth,
                                    R.string.rotate_playlist_by_forty_eighth_message,
                                    () -> viewModel.rotatePlaylistByFortyEighth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_seven_forty_eighths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_seven_forty_eighths,
                                    R.string.rotate_playlist_by_forty_seven_forty_eighths_message,
                                    () -> viewModel.rotatePlaylistByFortySevenFortyEighths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_forty_ninth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_forty_ninth,
                                    R.string.rotate_playlist_by_forty_ninth_message,
                                    () -> viewModel.rotatePlaylistByFortyNinth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_eight_forty_ninths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_eight_forty_ninths,
                                    R.string.rotate_playlist_by_forty_eight_forty_ninths_message,
                                    () -> viewModel.rotatePlaylistByFortyEightFortyNinths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_fiftieth,
                                () -> openRotateDialog(R.string.rotate_playlist_by_fiftieth,
                                    R.string.rotate_playlist_by_fiftieth_message,
                                    () -> viewModel.rotatePlaylistByFiftieth(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_forty_nine_fiftieths,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_forty_nine_fiftieths,
                                    R.string.rotate_playlist_by_forty_nine_fiftieths_message,
                                    () -> viewModel.rotatePlaylistByFortyNineFiftieths(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_fifty_first,
                                () -> openRotateDialog(R.string.rotate_playlist_by_fifty_first,
                                    R.string.rotate_playlist_by_fifty_first_message,
                                    () -> viewModel.rotatePlaylistByFiftyFirst(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_fifty_fifty_firsts,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_fifty_fifty_firsts,
                                    R.string.rotate_playlist_by_fifty_fifty_firsts_message,
                                    () -> viewModel.rotatePlaylistByFiftyFiftyFirsts(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_fifty_second,
                                () -> openRotateDialog(R.string.rotate_playlist_by_fifty_second,
                                    R.string.rotate_playlist_by_fifty_second_message,
                                    () -> viewModel.rotatePlaylistByFiftySecond(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_fifty_one_fifty_seconds,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_fifty_one_fifty_seconds,
                                    R.string.rotate_playlist_by_fifty_one_fifty_seconds_message,
                                    () -> viewModel.rotatePlaylistByFiftyOneFiftySeconds(
                                            playlistId))),
                        new QueuePickerHelper.ActionItem(R.string.rotate_playlist_by_fifty_third,
                                () -> openRotateDialog(R.string.rotate_playlist_by_fifty_third,
                                    R.string.rotate_playlist_by_fifty_third_message,
                                    () -> viewModel.rotatePlaylistByFiftyThird(playlistId))),
                        new QueuePickerHelper.ActionItem(
                                R.string.rotate_playlist_by_fifty_two_fifty_thirds,
                                () -> openRotateDialog(
                                    R.string.rotate_playlist_by_fifty_two_fifty_thirds,
                                    R.string.rotate_playlist_by_fifty_two_fifty_thirds_message,
                                    () -> viewModel.rotatePlaylistByFiftyTwoFiftyThirds(
                                            playlistId)))));
    }
    private void sharePlaylist(final PlayListShareMode shareMode) {
        final Context context = requireContext();
        disposables.add(playlistManager.getPlaylistStreams(playlistId)
            .flatMapSingle(playlist -> Single.just(export(shareMode, playlist, context)))
            .observeOn(AndroidSchedulers.mainThread()).subscribe(urlsText -> {
                    final String content = shareMode == WITH_TITLES
                        ? context.getString(R.string.share_playlist_content_details, name, urlsText)
                        : urlsText; ShareUtils.shareText(context, name, content);
                }, throwable -> showUiErrorSnackbar(this, "Sharing playlist", throwable)));
    }
    public void removeWatchedStreams(final boolean removePartiallyWatched) {
        viewModel.removeWatchedStreams(playlistId, removePartiallyWatched);
    }
    @Override
    protected boolean shouldFocusFirstItemOnResult() {
        return pendingFocusAdapterPosition == RecyclerView.NO_POSITION;
    }
    @Override
    public void handleResult(@NonNull final List<PlaylistStreamEntry> result) {
        final int targetAdapterPosition = pendingFocusAdapterPosition;
        final boolean hasPendingFocus = targetAdapterPosition != RecyclerView.NO_POSITION;
        super.handleResult(result); pendingFocusAdapterPosition = RecyclerView.NO_POSITION;
        if (itemListAdapter == null) {
            return;
        }
        final boolean canRestoreFocus = hasPendingFocus && isResumed()
                && KeyHelper.isFocusInOrUnanchored(activity, itemsList);
        itemListAdapter.clearStreamItemList();
        if (result.isEmpty()) {
            updateEmptyFilterState(); showEmptyState(); return;
        }
        itemListAdapter.addItems(result); updateEmptyFilterState();
        if (itemsListState != null) {
            itemsList.getLayoutManager().onRestoreInstanceState(itemsListState);
            itemsListState = null;
        }
        setStreamCountAndOverallDuration(itemListAdapter.getItemsList());
        PlayButtonHelper.initPlaylistControlClickListener(activity, playlistControlBinding, this);
        hideLoading();
        if (canRestoreFocus) {
            final int headerOffset = itemListAdapter.hasHeader() ? 1 : 0;
            KeyHelper.focusClampedItem(itemsList, targetAdapterPosition - headerOffset,
                    result.size(), headerOffset, null);
        }
    }
    @Override
    protected void resetFragment() {
        super.resetFragment();
        if (databaseSubscription != null) {
            databaseSubscription.cancel();
        }
    } private void createRenameDialog() {
        if (playlistId == null || name == null || getContext() == null) {
            return;
        }
        final var dialogBinding = DialogEditTextBinding.inflate(getLayoutInflater());
        dialogBinding.dialogEditText.setHint(R.string.name);
        dialogBinding.dialogEditText.setInputType(InputType.TYPE_CLASS_TEXT);
        dialogBinding.dialogEditText.setSelection(dialogBinding.dialogEditText.getText().length());
        dialogBinding.dialogEditText.setText(name);
        KeyHelper.showKeyboardForced(dialogBinding.dialogEditText);
        new AlertDialog.Builder(getContext()).setTitle(R.string.rename_playlist)
                .setView(dialogBinding.getRoot()).setCancelable(true)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.rename, (dialogInterface, i) ->
                        changePlaylistName(dialogBinding.dialogEditText.getText().toString()))
                .show();
    } private void changePlaylistName(final String title) {
        if (playlistManager == null) {
            return;
        }
        this.name = title; setTitle(title);
        if (DEBUG) {
            Log.d(TAG, "Updating playlist id=[" + playlistId + "] "
                    + "with new title=[" + title + "] items");
        }
        final Disposable disposable = playlistManager.renamePlaylist(playlistId, title)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(longs -> { /*Do nothing on success*/ }, throwable ->
                        showError(new ErrorInfo(throwable, UserAction.REQUESTED_BOOKMARK,
                                "Renaming playlist"))); disposables.add(disposable);
    }
    private void changeThumbnailStreamId(final long thumbnailStreamId, final boolean isPermanent) {
        if (playlistManager == null || (!isPermanent && playlistManager
                .getIsPlaylistThumbnailPermanent(playlistId))) {
            return;
        }
        final Toast successToast = Toast.makeText(getActivity(),
                R.string.playlist_thumbnail_change_success, Toast.LENGTH_SHORT);
        if (DEBUG) {
            Log.d(TAG, "Updating playlist id=[" + playlistId + "] "
                    + "with new thumbnail stream id=[" + thumbnailStreamId + "]");
        }
        final Disposable disposable = playlistManager
                .changePlaylistThumbnail(playlistId, thumbnailStreamId, isPermanent)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(ignore -> successToast.show(), throwable ->
                        showError(new ErrorInfo(throwable, UserAction.REQUESTED_BOOKMARK,
                                "Changing playlist thumbnail"))); disposables.add(disposable);
    } private void updateThumbnailUrl() {
        if (playlistManager.getIsPlaylistThumbnailPermanent(playlistId)) {
            return;
        }
        final long thumbnailStreamId;
        if (!itemListAdapter.getItemsList().isEmpty()) {
            thumbnailStreamId = ((PlaylistStreamEntry) itemListAdapter.getItemsList().get(0))
                    .getStreamEntity().getUid();
        } else {
            thumbnailStreamId = PlaylistEntity.DEFAULT_THUMBNAIL_ID;
        }
        changeThumbnailStreamId(thumbnailStreamId, false);
    } private void openRemoveDuplicatesDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.remove_duplicates_title,
                R.string.remove_duplicates_message, R.string.remove,
                (dialog, i) -> removeDuplicatesInPlaylist());
    } private void removeDuplicatesInPlaylist() {
                commitPendingDeletion(); viewModel.removeDuplicates(playlistId);
    } private void openSortByTitleDialog() {
        openConfirmDialog(R.string.sort_playlist_by_title,
                R.string.sort_playlist_by_title_message, R.string.sort,
                () -> viewModel.sortByTitle(playlistId));
    } private void openSortByTitleDescendingDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.sort_playlist_by_title_desc,
                R.string.sort_playlist_by_title_desc_message, R.string.sort, (dialog, i) -> {
                            commitPendingDeletion(); viewModel.sortByTitleDescending(playlistId);
                });
    } private void openSortByArtistDialog() {
        openConfirmDialog(R.string.sort_playlist_by_artist,
                R.string.sort_playlist_by_artist_message, R.string.sort,
                () -> viewModel.sortByArtist(playlistId));
    } private void openSortByArtistDescendingDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.sort_playlist_by_artist_desc,
                R.string.sort_playlist_by_artist_desc_message, R.string.sort, (dialog, i) -> {
                            commitPendingDeletion(); viewModel.sortByArtistDescending(playlistId);
                });
    }
    private void openSortByDurationDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.sort_playlist_by_duration,
                R.string.sort_playlist_by_duration_message, R.string.sort, (dialog, i) -> {
                            commitPendingDeletion(); viewModel.sortByDuration(playlistId);
                });
    }
    private void openSortByDurationDescendingDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.sort_playlist_by_duration_desc,
                R.string.sort_playlist_by_duration_desc_message, R.string.sort, (dialog, i) -> {
                            commitPendingDeletion(); viewModel.sortByDurationDescending(playlistId);
                });
    }
    private void openSortByViewCountDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.sort_playlist_by_view_count,
                R.string.sort_playlist_by_view_count_message, R.string.sort, (dialog, i) -> {
                            commitPendingDeletion(); viewModel.sortByViewCount(playlistId);
                });
    }
    private void openSortByViewCountDescendingDialog() {
        KeyHelper.showConfirmationDialog(requireContext(),
                R.string.sort_playlist_by_view_count_desc,
                R.string.sort_playlist_by_view_count_desc_message, R.string.sort, (dialog, i) -> {
                            commitPendingDeletion();
                            viewModel.sortByViewCountDescending(playlistId); });
    }
    private void openSortByUploadDateDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.sort_playlist_by_upload_date,
                R.string.sort_playlist_by_upload_date_message, R.string.sort, (dialog, i) -> {
                            commitPendingDeletion(); viewModel.sortByUploadDate(playlistId);
                });
    }
    private void openSortByUploadDateDescendingDialog() {
        KeyHelper.showConfirmationDialog(requireContext(),
                R.string.sort_playlist_by_upload_date_desc,
                R.string.sort_playlist_by_upload_date_desc_message, R.string.sort, (dialog, i) -> {
                            commitPendingDeletion();
                            viewModel.sortByUploadDateDescending(playlistId); });
    }
    private void openShufflePlaylistDialog() {
        openConfirmDialog(R.string.shuffle_playlist,
                R.string.shuffle_playlist_message, R.string.shuffle,
                () -> viewModel.shufflePlaylist(playlistId));
    }
    private void openSpreadArtistsDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.spread_playlist_artists,
                R.string.spread_playlist_artists_message, R.string.spread, (dialog, i) -> {
                    commitPendingDeletion(); viewModel.spreadArtists(playlistId); });
    }
    private void openGroupArtistsDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.group_playlist_artists,
                R.string.group_playlist_artists_message, R.string.group, (dialog, i) -> {
                    commitPendingDeletion(); viewModel.groupArtists(playlistId);
                });
    }
    private void openMoveFirstTrackToEndDialog() {
        KeyHelper.showConfirmationDialog(requireContext(),
                R.string.move_first_track_to_end_playlist,
                R.string.move_first_track_to_end_playlist_message, R.string.move, (dialog, i) -> {
                    commitPendingDeletion(); viewModel.moveFirstTrackToEnd(playlistId);
                });
    }
    private void openMoveLastTrackToStartDialog() {
        KeyHelper.showConfirmationDialog(requireContext(),
                R.string.move_last_track_to_start_playlist,
                R.string.move_last_track_to_start_playlist_message, R.string.move, (dialog, i) -> {
                    commitPendingDeletion(); viewModel.moveLastTrackToStart(playlistId);
                });
    }
    private void openSwapPlaylistHalvesDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.swap_playlist_halves,
                R.string.swap_playlist_halves_message, R.string.swap, (dialog, i) -> {
                    commitPendingDeletion(); viewModel.swapPlaylistHalves(playlistId);
                });
    }
    private void openInterleavePlaylistHalvesDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.interleave_playlist_halves,
                R.string.interleave_playlist_halves_message, R.string.interleave, (dialog, i) -> {
                    commitPendingDeletion(); viewModel.interleavePlaylistHalves(playlistId);
                });
    }
    private void openAlternatePlaylistEndsDialog() {
        KeyHelper.showConfirmationDialog(requireContext(), R.string.alternate_playlist_ends,
                R.string.alternate_playlist_ends_message, R.string.alternate, (dialog, i) -> {
                    commitPendingDeletion(); viewModel.alternatePlaylistEnds(playlistId);
                });
    }
    private void openRotatePlaylistByTwentySixTwentySeventhsDialog() {
        openRotateDialog(R.string.rotate_playlist_by_twenty_six_twenty_sevenths,
                R.string.rotate_playlist_by_twenty_six_twenty_sevenths_message,
                () -> viewModel.rotatePlaylistByTwentySixTwentySevenths(playlistId));
    }
    private void openRotatePlaylistByTwentySevenTwentyEighthsDialog() {
        openRotateDialog(R.string.rotate_playlist_by_twenty_seven_twenty_eighths,
                R.string.rotate_playlist_by_twenty_seven_twenty_eighths_message,
                () -> viewModel.rotatePlaylistByTwentySevenTwentyEighths(playlistId));
    }
    private String bulkMessage(final int count, final int done, final int none) {
        return count > 0 ? getString(done, count) : getString(none);
    }
    private String rotatedMessage(final int rotated, final int affectedCount) {
        return affectedCount > 0 ? getString(rotated, affectedCount)
                : getString(R.string.playlist_nothing_to_rotate);
    }
    private int rotatedStringRes(final LocalPlaylistViewModel.BulkOperation operation) {
        switch (operation) {
            case ROTATE_BY_QUARTER: return R.string.playlist_rotated_by_quarter;
            case ROTATE_BY_THREE_QUARTERS: return R.string.playlist_rotated_by_three_quarters;
            case ROTATE_BY_THIRD: return R.string.playlist_rotated_by_third;
            case ROTATE_BY_TWO_THIRDS: return R.string.playlist_rotated_by_two_thirds;
            case ROTATE_BY_FIFTH: return R.string.playlist_rotated_by_fifth;
            case ROTATE_BY_TWO_FIFTHS: return R.string.playlist_rotated_by_two_fifths;
            case ROTATE_BY_THREE_FIFTHS: return R.string.playlist_rotated_by_three_fifths;
            case ROTATE_BY_FOUR_FIFTHS: return R.string.playlist_rotated_by_four_fifths;
            case ROTATE_BY_SIXTH: return R.string.playlist_rotated_by_sixth;
            case ROTATE_BY_FIVE_SIXTHS: return R.string.playlist_rotated_by_five_sixths;
            case ROTATE_BY_SEVENTH: return R.string.playlist_rotated_by_seventh;
            case ROTATE_BY_SIX_SEVENTHS: return R.string.playlist_rotated_by_six_sevenths;
            case ROTATE_BY_EIGHTH: return R.string.playlist_rotated_by_eighth;
            case ROTATE_BY_SEVEN_EIGHTHS: return R.string.playlist_rotated_by_seven_eighths;
            case ROTATE_BY_NINTH: return R.string.playlist_rotated_by_ninth;
            case ROTATE_BY_EIGHT_NINTHS: return R.string.playlist_rotated_by_eight_ninths;
            case ROTATE_BY_TENTH: return R.string.playlist_rotated_by_tenth;
            case ROTATE_BY_NINE_TENTHS: return R.string.playlist_rotated_by_nine_tenths;
            case ROTATE_BY_ELEVENTH: return R.string.playlist_rotated_by_eleventh;
            case ROTATE_BY_TEN_ELEVENTHS: return R.string.playlist_rotated_by_ten_elevenths;
            case ROTATE_BY_TWELFTH: return R.string.playlist_rotated_by_twelfth;
            case ROTATE_BY_ELEVEN_TWELFTHS: return R.string.playlist_rotated_by_eleven_twelfths;
            case ROTATE_BY_THIRTEENTH: return R.string.playlist_rotated_by_thirteenth;
            case ROTATE_BY_TWELVE_THIRTEENTHS:
                return R.string.playlist_rotated_by_twelve_thirteenths;
            case ROTATE_BY_FOURTEENTH: return R.string.playlist_rotated_by_fourteenth;
            case ROTATE_BY_THIRTEEN_FOURTEENTHS:
                return R.string.playlist_rotated_by_thirteen_fourteenths;
            case ROTATE_BY_FIFTEENTH: return R.string.playlist_rotated_by_fifteenth;
            case ROTATE_BY_FOURTEEN_FIFTEENTHS:
                return R.string.playlist_rotated_by_fourteen_fifteenths;
            case ROTATE_BY_SIXTEENTH: return R.string.playlist_rotated_by_sixteenth;
            case ROTATE_BY_FIFTEEN_SIXTEENTHS:
                return R.string.playlist_rotated_by_fifteen_sixteenths;
            case ROTATE_BY_SEVENTEENTH: return R.string.playlist_rotated_by_seventeenth;
            case ROTATE_BY_SIXTEEN_SEVENTEENTHS:
                return R.string.playlist_rotated_by_sixteen_seventeenths;
            case ROTATE_BY_EIGHTEENTH: return R.string.playlist_rotated_by_eighteenth;
            case ROTATE_BY_SEVENTEEN_EIGHTEENTHS:
                return R.string.playlist_rotated_by_seventeen_eighteenths;
            case ROTATE_BY_NINETEENTH: return R.string.playlist_rotated_by_nineteenth;
            case ROTATE_BY_EIGHTEEN_NINETEENTHS:
                return R.string.playlist_rotated_by_eighteen_nineteenths;
            case ROTATE_BY_TWENTIETH: return R.string.playlist_rotated_by_twentieth;
            case ROTATE_BY_NINETEEN_TWENTIETHS:
                return R.string.playlist_rotated_by_nineteen_twentieths;
            case ROTATE_BY_TWENTY_FIRST: return R.string.playlist_rotated_by_twenty_first;
            case ROTATE_BY_TWENTY_TWENTY_FIRSTS:
                return R.string.playlist_rotated_by_twenty_twenty_firsts;
            case ROTATE_BY_TWENTY_SECOND: return R.string.playlist_rotated_by_twenty_second;
            case ROTATE_BY_TWENTY_ONE_TWENTY_SECONDS:
                return R.string.playlist_rotated_by_twenty_one_twenty_seconds;
            case ROTATE_BY_TWENTY_THIRD: return R.string.playlist_rotated_by_twenty_third;
            case ROTATE_BY_TWENTY_TWO_TWENTY_THIRDS:
                return R.string.playlist_rotated_by_twenty_two_twenty_thirds;
            case ROTATE_BY_TWENTY_FOURTH: return R.string.playlist_rotated_by_twenty_fourth;
            case ROTATE_BY_TWENTY_THREE_TWENTY_FOURTHS:
                return R.string.playlist_rotated_by_twenty_three_twenty_fourths;
            case ROTATE_BY_TWENTY_FIFTH: return R.string.playlist_rotated_by_twenty_fifth;
            case ROTATE_BY_TWENTY_FOUR_TWENTY_FIFTHS:
                return R.string.playlist_rotated_by_twenty_four_twenty_fifths;
            case ROTATE_BY_TWENTY_SIXTH: return R.string.playlist_rotated_by_twenty_sixth;
            case ROTATE_BY_TWENTY_FIVE_TWENTY_SIXTHS:
                return R.string.playlist_rotated_by_twenty_five_twenty_sixths;
            case ROTATE_BY_TWENTY_SEVENTH: return R.string.playlist_rotated_by_twenty_seventh;
            case ROTATE_BY_TWENTY_SIX_TWENTY_SEVENTHS:
                return R.string.playlist_rotated_by_twenty_six_twenty_sevenths;
            case ROTATE_BY_TWENTY_EIGHTH: return R.string.playlist_rotated_by_twenty_eighth;
            case ROTATE_BY_TWENTY_SEVEN_TWENTY_EIGHTHS:
                return R.string.playlist_rotated_by_twenty_seven_twenty_eighths;
            case ROTATE_BY_TWENTY_NINTH: return R.string.playlist_rotated_by_twenty_ninth;
            case ROTATE_BY_TWENTY_EIGHT_TWENTY_NINTHS:
                return R.string.playlist_rotated_by_twenty_eight_twenty_ninths;
            case ROTATE_BY_THIRTIETH: return R.string.playlist_rotated_by_thirtieth;
            case ROTATE_BY_TWENTY_NINE_THIRTIETHS:
                return R.string.playlist_rotated_by_twenty_nine_thirtieths;
            case ROTATE_BY_THIRTY_FIRST: return R.string.playlist_rotated_by_thirty_first;
            case ROTATE_BY_THIRTY_THIRTY_FIRSTS:
                return R.string.playlist_rotated_by_thirty_thirty_firsts;
            case ROTATE_BY_THIRTY_SECOND: return R.string.playlist_rotated_by_thirty_second;
            case ROTATE_BY_THIRTY_ONE_THIRTY_SECONDS:
                return R.string.playlist_rotated_by_thirty_one_thirty_seconds;
            case ROTATE_BY_THIRTY_THIRD: return R.string.playlist_rotated_by_thirty_third;
            case ROTATE_BY_THIRTY_FOURTH: return R.string.playlist_rotated_by_thirty_fourth;
            case ROTATE_BY_THIRTY_FIFTH: return R.string.playlist_rotated_by_thirty_fifth;
            case ROTATE_BY_THIRTY_SIXTH: return R.string.playlist_rotated_by_thirty_sixth;
            case ROTATE_BY_THIRTY_SEVENTH: return R.string.playlist_rotated_by_thirty_seventh;
            case ROTATE_BY_THIRTY_THREE_THIRTY_FOURTHS:
                return R.string.playlist_rotated_by_thirty_three_thirty_fourths;
            case ROTATE_BY_THIRTY_FOUR_THIRTY_FIFTHS:
                return R.string.playlist_rotated_by_thirty_four_thirty_fifths;
            case ROTATE_BY_THIRTY_FIVE_THIRTY_SIXTHS:
                return R.string.playlist_rotated_by_thirty_five_thirty_sixths;
            case ROTATE_BY_THIRTY_SIX_THIRTY_SEVENTHS:
                return R.string.playlist_rotated_by_thirty_six_thirty_sevenths;
            case ROTATE_BY_THIRTY_EIGHTH: return R.string.playlist_rotated_by_thirty_eighth;
            case ROTATE_BY_THIRTY_SEVEN_THIRTY_EIGHTHS:
                return R.string.playlist_rotated_by_thirty_seven_thirty_eighths;
            case ROTATE_BY_THIRTY_NINTH: return R.string.playlist_rotated_by_thirty_ninth;
            case ROTATE_BY_THIRTY_EIGHT_THIRTY_NINTHS:
                return R.string.playlist_rotated_by_thirty_eight_thirty_ninths;
            case ROTATE_BY_FORTIETH: return R.string.playlist_rotated_by_fortieth;
            case ROTATE_BY_THIRTY_NINE_FORTIETHS:
                return R.string.playlist_rotated_by_thirty_nine_fortieths;
            case ROTATE_BY_FORTY_FIRST: return R.string.playlist_rotated_by_forty_first;
            case ROTATE_BY_FORTY_FORTY_FIRSTS:
                return R.string.playlist_rotated_by_forty_forty_firsts;
            case ROTATE_BY_FORTY_SECOND: return R.string.playlist_rotated_by_forty_second;
            case ROTATE_BY_FORTY_ONE_FORTY_SECONDS:
                return R.string.playlist_rotated_by_forty_one_forty_seconds;
            case ROTATE_BY_FORTY_THIRD: return R.string.playlist_rotated_by_forty_third;
            case ROTATE_BY_FORTY_FOURTH: return R.string.playlist_rotated_by_forty_fourth;
            case ROTATE_BY_FORTY_TWO_FORTY_THIRDS:
                return R.string.playlist_rotated_by_forty_two_forty_thirds;
            case ROTATE_BY_FORTY_THREE_FORTY_FOURTHS:
                return R.string.playlist_rotated_by_forty_three_forty_fourths;
            case ROTATE_BY_FORTY_FIFTH: return R.string.playlist_rotated_by_forty_fifth;
            case ROTATE_BY_FORTY_FOUR_FORTY_FIFTHS:
                return R.string.playlist_rotated_by_forty_four_forty_fifths;
            case ROTATE_BY_FORTY_SIXTH: return R.string.playlist_rotated_by_forty_sixth;
            case ROTATE_BY_FORTY_FIVE_FORTY_SIXTHS:
                return R.string.playlist_rotated_by_forty_five_forty_sixths;
            case ROTATE_BY_FORTY_SEVENTH: return R.string.playlist_rotated_by_forty_seventh;
            case ROTATE_BY_FORTY_SIX_FORTY_SEVENTHS:
                return R.string.playlist_rotated_by_forty_six_forty_sevenths;
            case ROTATE_BY_FORTY_EIGHTH: return R.string.playlist_rotated_by_forty_eighth;
            case ROTATE_BY_FORTY_SEVEN_FORTY_EIGHTHS:
                return R.string.playlist_rotated_by_forty_seven_forty_eighths;
            case ROTATE_BY_FORTY_NINTH: return R.string.playlist_rotated_by_forty_ninth;
            case ROTATE_BY_FORTY_EIGHT_FORTY_NINTHS:
                return R.string.playlist_rotated_by_forty_eight_forty_ninths;
            case ROTATE_BY_FIFTIETH: return R.string.playlist_rotated_by_fiftieth;
            case ROTATE_BY_FORTY_NINE_FIFTIETHS:
                return R.string.playlist_rotated_by_forty_nine_fiftieths;
            case ROTATE_BY_FIFTY_FIRST: return R.string.playlist_rotated_by_fifty_first;
            case ROTATE_BY_FIFTY_FIFTY_FIRSTS:
                return R.string.playlist_rotated_by_fifty_fifty_firsts;
            case ROTATE_BY_FIFTY_SECOND: return R.string.playlist_rotated_by_fifty_second;
            case ROTATE_BY_FIFTY_ONE_FIFTY_SECONDS:
                return R.string.playlist_rotated_by_fifty_one_fifty_seconds;
            case ROTATE_BY_FIFTY_THIRD: return R.string.playlist_rotated_by_fifty_third;
            case ROTATE_BY_FIFTY_TWO_FIFTY_THIRDS:
                return R.string.playlist_rotated_by_fifty_two_fifty_thirds;
            case ROTATE_BY_THIRTY_TWO_THIRTY_THIRDS:
                return R.string.playlist_rotated_by_thirty_two_thirty_thirds;
            default: return R.string.playlist_nothing_to_rotate;
        }
    }
    private void openConfirmDialog(final int title, final int message,
            final int positive, final Runnable action) {
        KeyHelper.showConfirmationDialog(requireContext(), title, message,
                positive, (dialog, i) -> {
                    commitPendingDeletion(); action.run();
                });
    }
    private void openRotateDialog(final int title, final int message, final Runnable action) {
        openConfirmDialog(title, message, R.string.rotate, action);
    }
    private void openRemoveDialog(final int title, final int message, final Runnable action) {
        openConfirmDialog(title, message, R.string.remove, action);
    }
    private void openRemoveUnwatchedDialog() {
        openRemoveDialog(R.string.remove_unwatched_playlist,
                R.string.remove_unwatched_playlist_message,
                () -> viewModel.removeUnwatchedStreams(playlistId));
    }
    private void openKeepOnePerDurationDialog() {
        openRemoveDialog(R.string.keep_one_per_duration_playlist,
                R.string.keep_one_per_duration_playlist_message,
                () -> viewModel.keepOneTrackPerDuration(playlistId));
    }
    private void openKeepOnlyShortTracksDialog() {
        openRemoveDialog(R.string.keep_only_short_tracks_playlist,
                R.string.keep_only_short_tracks_playlist_message,
                () -> viewModel.keepOnlyShortTracks(playlistId));
    }
    private void openKeepOnlyMediumTracksDialog() {
        openRemoveDialog(R.string.keep_only_medium_tracks_playlist,
                R.string.keep_only_medium_tracks_playlist_message,
                () -> viewModel.keepOnlyMediumTracks(playlistId));
    }
    private void openKeepOnlyLongTracksDialog() {
        openRemoveDialog(R.string.keep_only_long_tracks_playlist,
                R.string.keep_only_long_tracks_playlist_message,
                () -> viewModel.keepOnlyLongTracks(playlistId));
    }
    private void openKeepOnlyLiveTracksDialog() {
        openRemoveDialog(R.string.keep_only_live_tracks_playlist,
                R.string.keep_only_live_tracks_playlist_message,
                () -> viewModel.keepOnlyLiveTracks(playlistId));
    }
    private void openRemoveNoArtistTracksDialog() {
        openRemoveDialog(R.string.remove_no_artist_tracks_playlist,
                R.string.remove_no_artist_tracks_playlist_message,
                () -> viewModel.removeNoArtistTracks(playlistId));
    }
    private void openKeepOnlyNoArtistTracksDialog() {
        openRemoveDialog(R.string.keep_only_no_artist_tracks_playlist,
                R.string.keep_only_no_artist_tracks_playlist_message,
                () -> viewModel.keepOnlyNoArtistTracks(playlistId));
    }
    private void openRemoveNoTitleTracksDialog() {
        openRemoveDialog(R.string.remove_no_title_tracks_playlist,
                R.string.remove_no_title_tracks_playlist_message,
                () -> viewModel.removeNoTitleTracks(playlistId));
    }
    private void openKeepOnlyNoTitleTracksDialog() {
        openRemoveDialog(R.string.keep_only_no_title_tracks_playlist,
                R.string.keep_only_no_title_tracks_playlist_message,
                () -> viewModel.keepOnlyNoTitleTracks(playlistId));
    }
    private void openRemoveNoThumbnailTracksDialog() {
        openRemoveDialog(R.string.remove_no_thumbnail_tracks_playlist,
                R.string.remove_no_thumbnail_tracks_playlist_message,
                () -> viewModel.removeNoThumbnailTracks(playlistId));
    }
    private void openKeepOnlyNoThumbnailTracksDialog() {
        openRemoveDialog(R.string.keep_only_no_thumbnail_tracks_playlist,
                R.string.keep_only_no_thumbnail_tracks_playlist_message,
                () -> viewModel.keepOnlyNoThumbnailTracks(playlistId));
    }
    private void openRemoveNoUploaderLinkTracksDialog() {
        openRemoveDialog(R.string.remove_no_uploader_link_tracks_playlist,
                R.string.remove_no_uploader_link_tracks_playlist_message,
                () -> viewModel.removeNoUploaderLinkTracks(playlistId));
    }
    private void openKeepOnlyNoUploaderLinkTracksDialog() {
        openRemoveDialog(R.string.keep_only_no_uploader_link_tracks_playlist,
                R.string.keep_only_no_uploader_link_tracks_playlist_message,
                () -> viewModel.keepOnlyNoUploaderLinkTracks(playlistId));
    }
    private void openRemoveNoViewCountTracksDialog() {
        openRemoveDialog(R.string.remove_no_view_count_tracks_playlist,
                R.string.remove_no_view_count_tracks_playlist_message,
                () -> viewModel.removeNoViewCountTracks(playlistId));
    }
    private void openKeepOnlyNoViewCountTracksDialog() {
        openRemoveDialog(R.string.keep_only_no_view_count_tracks_playlist,
                R.string.keep_only_no_view_count_tracks_playlist_message,
                () -> viewModel.keepOnlyNoViewCountTracks(playlistId));
    }
    private void openRemoveNoUploadDateTracksDialog() {
        openRemoveDialog(R.string.remove_no_upload_date_tracks_playlist,
                R.string.remove_no_upload_date_tracks_playlist_message,
                () -> viewModel.removeNoUploadDateTracks(playlistId));
    }
    private void openKeepOnlyNoUploadDateTracksDialog() {
        openRemoveDialog(R.string.keep_only_no_upload_date_tracks_playlist,
                R.string.keep_only_no_upload_date_tracks_playlist_message,
                () -> viewModel.keepOnlyNoUploadDateTracks(playlistId));
    }
    private void openRemoveNoStreamLinkTracksDialog() {
        openRemoveDialog(R.string.remove_no_stream_link_tracks_playlist,
                R.string.remove_no_stream_link_tracks_playlist_message,
                () -> viewModel.removeNoStreamLinkTracks(playlistId));
    }
    private void openKeepOnlyNoStreamLinkTracksDialog() {
        openRemoveDialog(R.string.keep_only_no_stream_link_tracks_playlist,
                R.string.keep_only_no_stream_link_tracks_playlist_message,
                () -> viewModel.keepOnlyNoStreamLinkTracks(playlistId));
    }
    private void showBulkOperationToast(
            final LocalPlaylistViewModel.BulkOperation operation, final int affectedCount) {
        final Context context = getContext();
        if (context == null) {
            return;
        }
        final String message;
        switch (operation) {
            case REMOVE_WATCHED:
                message = bulkMessage(affectedCount, R.string.playlist_watched_removed,
                        R.string.no_watched_in_playlist); break;
            case REMOVE_DUPLICATES:
                message = bulkMessage(affectedCount, R.string.duplicates_removed,
                        R.string.no_duplicates_in_playlist); break;
            case SORT_BY_TITLE: case SORT_BY_TITLE_DESC:
                message = bulkMessage(affectedCount, R.string.playlist_sorted_by_title,
                        R.string.playlist_already_sorted); break;
            case SORT_BY_ARTIST: case SORT_BY_ARTIST_DESC:
                message = bulkMessage(affectedCount, R.string.playlist_sorted_by_artist,
                        R.string.playlist_already_sorted); break;
            case SORT_BY_VIEW_COUNT: case SORT_BY_VIEW_COUNT_DESC:
                message = bulkMessage(affectedCount, R.string.playlist_sorted_by_view_count,
                        R.string.playlist_already_sorted); break;
            case SORT_BY_UPLOAD_DATE: case SORT_BY_UPLOAD_DATE_DESC:
                message = bulkMessage(affectedCount, R.string.playlist_sorted_by_upload_date,
                        R.string.playlist_already_sorted); break;
            case SORT_BY_DURATION: case SORT_BY_DURATION_DESC:
                message = bulkMessage(affectedCount, R.string.playlist_sorted_by_duration,
                        R.string.playlist_already_sorted); break;
            case REVERSE: message = bulkMessage(affectedCount, R.string.playlist_reversed,
                        R.string.playlist_nothing_to_reverse); break;
            case SHUFFLE: message = bulkMessage(affectedCount, R.string.playlist_shuffled,
                        R.string.playlist_nothing_to_shuffle); break;
            case SPREAD_ARTISTS:
                message = bulkMessage(affectedCount, R.string.playlist_artists_spread,
                        R.string.playlist_artists_already_spread); break;
            case GROUP_ARTISTS:
                message = bulkMessage(affectedCount, R.string.playlist_artists_grouped,
                        R.string.playlist_artists_already_grouped); break;
            case MOVE_FIRST_TO_END:
                message = bulkMessage(affectedCount, R.string.playlist_first_track_moved_to_end,
                        R.string.playlist_nothing_to_move_to_end); break;
            case MOVE_LAST_TO_START:
                message = bulkMessage(affectedCount, R.string.playlist_last_track_moved_to_start,
                        R.string.playlist_nothing_to_move_to_start); break;
            case SWAP_HALVES: message = bulkMessage(affectedCount, R.string.playlist_halves_swapped,
                        R.string.playlist_nothing_to_swap); break;
            case INTERLEAVE_HALVES:
                message = bulkMessage(affectedCount, R.string.playlist_halves_interleaved,
                        R.string.playlist_nothing_to_interleave); break;
            case ALTERNATE_ENDS:
                message = bulkMessage(affectedCount, R.string.playlist_ends_alternated,
                        R.string.playlist_nothing_to_alternate); break;
            case ROTATE_BY_QUARTER: case ROTATE_BY_THREE_QUARTERS: case ROTATE_BY_THIRD:
            case ROTATE_BY_TWO_THIRDS: case ROTATE_BY_FIFTH: case ROTATE_BY_TWO_FIFTHS:
            case ROTATE_BY_THREE_FIFTHS: case ROTATE_BY_FOUR_FIFTHS: case ROTATE_BY_SIXTH:
            case ROTATE_BY_FIVE_SIXTHS: case ROTATE_BY_SEVENTH: case ROTATE_BY_SIX_SEVENTHS:
            case ROTATE_BY_EIGHTH: case ROTATE_BY_SEVEN_EIGHTHS: case ROTATE_BY_NINTH:
            case ROTATE_BY_EIGHT_NINTHS: case ROTATE_BY_TENTH: case ROTATE_BY_NINE_TENTHS:
            case ROTATE_BY_TWELVE_THIRTEENTHS: case ROTATE_BY_ELEVENTH:
            case ROTATE_BY_TEN_ELEVENTHS: case ROTATE_BY_TWELFTH: case ROTATE_BY_ELEVEN_TWELFTHS:
            case ROTATE_BY_THIRTEENTH: case ROTATE_BY_FOURTEENTH:
            case ROTATE_BY_THIRTEEN_FOURTEENTHS: case ROTATE_BY_FIFTEENTH:
            case ROTATE_BY_FOURTEEN_FIFTEENTHS: case ROTATE_BY_SIXTEENTH:
            case ROTATE_BY_FIFTEEN_SIXTEENTHS: case ROTATE_BY_SEVENTEENTH:
            case ROTATE_BY_SIXTEEN_SEVENTEENTHS: case ROTATE_BY_EIGHTEENTH:
            case ROTATE_BY_SEVENTEEN_EIGHTEENTHS: case ROTATE_BY_NINETEENTH:
            case ROTATE_BY_EIGHTEEN_NINETEENTHS: case ROTATE_BY_TWENTIETH:
            case ROTATE_BY_NINETEEN_TWENTIETHS: case ROTATE_BY_TWENTY_FIRST:
            case ROTATE_BY_TWENTY_TWENTY_FIRSTS: case ROTATE_BY_TWENTY_SECOND:
            case ROTATE_BY_TWENTY_ONE_TWENTY_SECONDS: case ROTATE_BY_TWENTY_THIRD:
            case ROTATE_BY_TWENTY_TWO_TWENTY_THIRDS: case ROTATE_BY_TWENTY_FOURTH:
            case ROTATE_BY_TWENTY_THREE_TWENTY_FOURTHS: case ROTATE_BY_TWENTY_FIFTH:
            case ROTATE_BY_TWENTY_FOUR_TWENTY_FIFTHS: case ROTATE_BY_TWENTY_SIXTH:
            case ROTATE_BY_TWENTY_FIVE_TWENTY_SIXTHS: case ROTATE_BY_TWENTY_SEVENTH:
            case ROTATE_BY_TWENTY_SIX_TWENTY_SEVENTHS: case ROTATE_BY_TWENTY_EIGHTH:
            case ROTATE_BY_TWENTY_SEVEN_TWENTY_EIGHTHS: case ROTATE_BY_TWENTY_NINTH:
            case ROTATE_BY_TWENTY_EIGHT_TWENTY_NINTHS: case ROTATE_BY_THIRTIETH:
            case ROTATE_BY_TWENTY_NINE_THIRTIETHS: case ROTATE_BY_THIRTY_FIRST:
            case ROTATE_BY_THIRTY_THIRTY_FIRSTS: case ROTATE_BY_THIRTY_SECOND:
            case ROTATE_BY_THIRTY_ONE_THIRTY_SECONDS: case ROTATE_BY_THIRTY_THIRD:
            case ROTATE_BY_THIRTY_TWO_THIRTY_THIRDS: case ROTATE_BY_THIRTY_FOURTH:
            case ROTATE_BY_THIRTY_THREE_THIRTY_FOURTHS: case ROTATE_BY_THIRTY_FIFTH:
            case ROTATE_BY_THIRTY_FOUR_THIRTY_FIFTHS: case ROTATE_BY_THIRTY_SIXTH:
            case ROTATE_BY_THIRTY_FIVE_THIRTY_SIXTHS: case ROTATE_BY_THIRTY_SEVENTH:
            case ROTATE_BY_THIRTY_SIX_THIRTY_SEVENTHS: case ROTATE_BY_THIRTY_EIGHTH:
            case ROTATE_BY_THIRTY_SEVEN_THIRTY_EIGHTHS: case ROTATE_BY_THIRTY_NINTH:
            case ROTATE_BY_THIRTY_EIGHT_THIRTY_NINTHS: case ROTATE_BY_FORTIETH:
            case ROTATE_BY_THIRTY_NINE_FORTIETHS: case ROTATE_BY_FORTY_FIRST:
            case ROTATE_BY_FORTY_FORTY_FIRSTS: case ROTATE_BY_FORTY_SECOND:
            case ROTATE_BY_FORTY_ONE_FORTY_SECONDS: case ROTATE_BY_FORTY_THIRD:
            case ROTATE_BY_FORTY_TWO_FORTY_THIRDS: case ROTATE_BY_FORTY_FOURTH:
            case ROTATE_BY_FORTY_THREE_FORTY_FOURTHS:
            case ROTATE_BY_FORTY_FIFTH: case ROTATE_BY_FORTY_FOUR_FORTY_FIFTHS:
            case ROTATE_BY_FORTY_SIXTH: case ROTATE_BY_FORTY_FIVE_FORTY_SIXTHS:
            case ROTATE_BY_FORTY_SEVENTH: case ROTATE_BY_FORTY_SIX_FORTY_SEVENTHS:
            case ROTATE_BY_FORTY_EIGHTH: case ROTATE_BY_FORTY_SEVEN_FORTY_EIGHTHS:
            case ROTATE_BY_FORTY_NINTH: case ROTATE_BY_FORTY_EIGHT_FORTY_NINTHS:
            case ROTATE_BY_FIFTIETH: case ROTATE_BY_FORTY_NINE_FIFTIETHS:
            case ROTATE_BY_FIFTY_FIRST: case ROTATE_BY_FIFTY_FIFTY_FIRSTS:
            case ROTATE_BY_FIFTY_SECOND: case ROTATE_BY_FIFTY_ONE_FIFTY_SECONDS:
            case ROTATE_BY_FIFTY_THIRD: case ROTATE_BY_FIFTY_TWO_FIFTY_THIRDS:
                message = rotatedMessage(rotatedStringRes(operation), affectedCount); break;
            case REMOVE_SHORT_TRACKS:
                message = bulkMessage(affectedCount, R.string.short_tracks_removed,
                        R.string.no_short_tracks_in_playlist); break;
            case REMOVE_MEDIUM_TRACKS:
                message = bulkMessage(affectedCount, R.string.medium_tracks_removed,
                        R.string.no_medium_tracks_in_playlist); break;
            case REMOVE_LONG_TRACKS:
                message = bulkMessage(affectedCount, R.string.long_tracks_removed,
                        R.string.no_long_tracks_in_playlist); break;
            case REMOVE_LIVE_TRACKS:
                message = bulkMessage(affectedCount, R.string.live_tracks_removed,
                        R.string.no_live_tracks_in_playlist); break;
            case KEEP_ONE_PER_ARTIST:
                message = bulkMessage(affectedCount, R.string.one_per_artist_removed,
                        R.string.already_one_per_artist_in_playlist); break;
            case REMOVE_DUPLICATE_TITLES:
                message = bulkMessage(affectedCount, R.string.duplicate_titles_removed,
                        R.string.no_duplicate_titles_in_playlist); break;
            case REMOVE_UNWATCHED:
                message = bulkMessage(affectedCount, R.string.playlist_unwatched_removed,
                        R.string.no_unwatched_in_playlist); break;
            case KEEP_ONE_PER_DURATION:
                message = bulkMessage(affectedCount, R.string.one_per_duration_removed,
                        R.string.already_one_per_duration_in_playlist); break;
            case KEEP_ONLY_SHORT_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_short_tracks_kept,
                        R.string.already_only_short_tracks_in_playlist); break;
            case KEEP_ONLY_MEDIUM_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_medium_tracks_kept,
                        R.string.already_only_medium_tracks_in_playlist); break;
            case KEEP_ONLY_LONG_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_long_tracks_kept,
                        R.string.already_only_long_tracks_in_playlist); break;
            case KEEP_ONLY_LIVE_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_live_tracks_kept,
                        R.string.already_only_live_tracks_in_playlist); break;
            case REMOVE_NO_ARTIST_TRACKS:
                message = bulkMessage(affectedCount, R.string.no_artist_tracks_removed,
                        R.string.no_no_artist_tracks_in_playlist); break;
            case KEEP_ONLY_NO_ARTIST_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_no_artist_tracks_kept,
                        R.string.already_only_no_artist_tracks_in_playlist); break;
            case REMOVE_NO_TITLE_TRACKS:
                message = bulkMessage(affectedCount, R.string.no_title_tracks_removed,
                        R.string.no_no_title_tracks_in_playlist); break;
            case KEEP_ONLY_NO_TITLE_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_no_title_tracks_kept,
                        R.string.already_only_no_title_tracks_in_playlist); break;
            case REMOVE_NO_THUMBNAIL_TRACKS:
                message = bulkMessage(affectedCount, R.string.no_thumbnail_tracks_removed,
                        R.string.no_no_thumbnail_tracks_in_playlist); break;
            case KEEP_ONLY_NO_THUMBNAIL_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_no_thumbnail_tracks_kept,
                        R.string.already_only_no_thumbnail_tracks_in_playlist); break;
            case REMOVE_NO_UPLOADER_LINK_TRACKS:
                message = bulkMessage(affectedCount, R.string.no_uploader_link_tracks_removed,
                        R.string.no_no_uploader_link_tracks_in_playlist); break;
            case KEEP_ONLY_NO_UPLOADER_LINK_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_no_uploader_link_tracks_kept,
                        R.string.already_only_no_uploader_link_tracks_in_playlist); break;
            case REMOVE_NO_VIEW_COUNT_TRACKS:
                message = bulkMessage(affectedCount, R.string.no_view_count_tracks_removed,
                        R.string.no_no_view_count_tracks_in_playlist); break;
            case KEEP_ONLY_NO_VIEW_COUNT_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_no_view_count_tracks_kept,
                        R.string.already_only_no_view_count_tracks_in_playlist); break;
            case REMOVE_NO_UPLOAD_DATE_TRACKS:
                message = bulkMessage(affectedCount, R.string.no_upload_date_tracks_removed,
                        R.string.no_no_upload_date_tracks_in_playlist); break;
            case KEEP_ONLY_NO_UPLOAD_DATE_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_no_upload_date_tracks_kept,
                        R.string.already_only_no_upload_date_tracks_in_playlist); break;
            case REMOVE_NO_STREAM_LINK_TRACKS:
                message = bulkMessage(affectedCount, R.string.no_stream_link_tracks_removed,
                        R.string.no_no_stream_link_tracks_in_playlist); break;
            case KEEP_ONLY_NO_STREAM_LINK_TRACKS:
                message = bulkMessage(affectedCount, R.string.only_no_stream_link_tracks_kept,
                        R.string.already_only_no_stream_link_tracks_in_playlist); break;
            default: return;
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }
    private void deleteItem(final PlaylistStreamEntry item) {
        if (itemListAdapter == null) {
            return;
        }
        commitPendingDeletion(); final int index = itemListAdapter.getItemsList().indexOf(item);
        if (index < 0) {
            pendingFocusAdapterPosition = RecyclerView.NO_POSITION; return;
        }
        final int headerOffset = itemListAdapter.hasHeader() ? 1 : 0;
        final int remainingCount = itemListAdapter.getItemsList().size() - 1;
        pendingFocusAdapterPosition = KeyHelper.clampAdapterPosition(
                index, remainingCount, headerOffset); itemListAdapter.removeItem(item);
        setStreamCountAndOverallDuration(itemListAdapter.getItemsList()); updateEmptyFilterState();
        final View rootView = getView();
        if (rootView == null) {
            if (pendingFocusAdapterPosition != RecyclerView.NO_POSITION) {
                KeyHelper.focusItem(itemsList, pendingFocusAdapterPosition);
            }
            commitDeletedItem(item); return;
        }
        pendingDeletedItem = item; pendingDeletedIndex = index;
        final Snackbar snackbar = Snackbar.make(
                rootView, R.string.one_item_deleted, UNDO_SNACKBAR_DURATION_MS);
        snackbar.setAction(R.string.undo, v -> undoPendingDeletion());
        snackbar.addCallback(new Snackbar.Callback() {
            @Override
            public void onDismissed(final Snackbar transientBottomBar, final int event) {
                if (pendingDeleteSnackbar == transientBottomBar) {
                    pendingDeleteSnackbar = null;
                    if (pendingDeletedItem != null) {
                        commitPendingDeletion();
                    }
                }
            }
        });
        pendingDeleteSnackbar = snackbar; KeyHelper.focusSnackbarAction(snackbar); snackbar.show();
    }
    private void undoPendingDeletion() {
        final PlaylistStreamEntry item = pendingDeletedItem;
        final int index = pendingDeletedIndex;
        pendingDeletedItem = null; pendingDeletedIndex = -1; pendingDeleteSnackbar = null;
        pendingFocusAdapterPosition = RecyclerView.NO_POSITION;
        if (item == null || itemListAdapter == null) {
            return;
        }
        final int restoredIndex = itemListAdapter.insertItem(index, item);
        setStreamCountAndOverallDuration(itemListAdapter.getItemsList()); updateEmptyFilterState();
        if (itemsList != null) {
            final int adapterPos = itemListAdapter.getAdapterPositionForItemIndex(restoredIndex);
            if (adapterPos != RecyclerView.NO_POSITION) {
                KeyHelper.focusItem(itemsList, adapterPos);
            }
        }
    }
    private void commitPendingDeletion() {
        final PlaylistStreamEntry itemToCommit = pendingDeletedItem;
        final Snackbar snackbarToDismiss = pendingDeleteSnackbar;
        pendingDeletedItem = null; pendingDeletedIndex = -1; pendingDeleteSnackbar = null;
        if (snackbarToDismiss != null) {
            snackbarToDismiss.dismiss();
        }
        if (itemToCommit != null) {
            commitDeletedItem(itemToCommit);
        }
    }
    private void commitDeletedItem(@NonNull final PlaylistStreamEntry item) {
        if (playlistManager != null
                && playlistManager.getPlaylistThumbnailStreamId(playlistId) == item.getStreamId()) {
            updateThumbnailUrl();
        }
        if (debounceSaver != null) {
            debounceSaver.setHasChangesToSave();
        }
        saveImmediate();
    }
    /** Commit changes immediately if modified, so the database stays up to date. */
    @Override
    public void saveImmediate() {
        if (playlistManager == null || itemListAdapter == null) {
            return;
        }
        if (isLoadingComplete == null || debounceSaver == null
                || !isLoadingComplete.get() || !debounceSaver.getIsModified()) {
            return;
        }
        final List<LocalItem> items = itemListAdapter.getItemsList();
        final List<Long> streamIds = new ArrayList<>(items.size());
        for (final LocalItem item : items) {
            if (item instanceof PlaylistStreamEntry entry) {
                streamIds.add(entry.getStreamId());
            }
        }
        if (DEBUG) {
            Log.d(TAG, "Updating playlist id=[" + playlistId + "] "
                    + "with [" + streamIds.size() + "] items");
        }
        final Disposable disposable = playlistManager.updateJoin(playlistId, streamIds)
                .observeOn(AndroidSchedulers.mainThread()).subscribe(() -> {
                            if (debounceSaver != null) {
                                debounceSaver.setNoChangesToSave();
                            }
                        }, throwable -> showError(new ErrorInfo(throwable,
                                UserAction.REQUESTED_BOOKMARK, "Saving playlist"))
                ); disposables.add(disposable);
    } private ItemTouchHelper.SimpleCallback getItemTouchCallback() {
        int directions = ItemTouchHelper.UP | ItemTouchHelper.DOWN;
        if (shouldUseGridLayout(requireContext())) {
            directions |= ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT;
        }
        return new ItemTouchHelper.SimpleCallback(directions, ItemTouchHelper.ACTION_STATE_IDLE) {
            @Override
            public int interpolateOutOfBoundsScroll(@NonNull final RecyclerView recyclerView,
                                                    final int viewSize,
                                                    final int viewSizeOutOfBounds,
                                                    final int totalSize,
                                                    final long msSinceStartScroll) {
                final int standardSpeed = super.interpolateOutOfBoundsScroll(recyclerView,
                        viewSize, viewSizeOutOfBounds, totalSize, msSinceStartScroll);
                final int minimumAbsVelocity = Math.max(MINIMUM_INITIAL_DRAG_VELOCITY,
                        Math.abs(standardSpeed));
                return minimumAbsVelocity * (int) Math.signum(viewSizeOutOfBounds);
            }
            @Override
            public boolean onMove(@NonNull final RecyclerView recyclerView,
                                  @NonNull final RecyclerView.ViewHolder source,
                                  @NonNull final RecyclerView.ViewHolder target) {
                if (source.getItemViewType() != target.getItemViewType()
                        || itemListAdapter == null || isFilterActive()) {
                    return false;
                }
                final int sourceIndex = source.getBindingAdapterPosition();
                final int targetIndex = target.getBindingAdapterPosition();
                final boolean isSwapped = itemListAdapter.swapItems(sourceIndex, targetIndex);
                if (isSwapped) {
                    debounceSaver.setHasChangesToSave();
                }
                return isSwapped;
            }
            @Override
            public void clearView(@NonNull final RecyclerView recyclerView,
                                  @NonNull final RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder); saveImmediate();
            }
            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }
            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }
            @Override
            public void onSwiped(@NonNull final RecyclerView.ViewHolder viewHolder,
                                 final int swipeDir) {
            }
        };
    } private PlayQueue getPlayQueueStartingAt(final PlaylistStreamEntry infoItem) {
        return getPlayQueue(Math.max(itemListAdapter.getItemsList().indexOf(infoItem), 0));
    } protected void showInfoItemDialog(final PlaylistStreamEntry item) {
        final StreamInfoItem infoItem = item.toStreamInfoItem();
        try {
            final Context context = getContext();
            final InfoItemDialog.Builder dialogBuilder =
                    new InfoItemDialog.Builder(getActivity(), context, this, infoItem);
            dialogBuilder.addAllEntries(StreamDialogDefaultEntry.SET_AS_PLAYLIST_THUMBNAIL,
                    StreamDialogDefaultEntry.DELETE);
            if (!isFilterActive()) {
                final int itemIndex = itemListAdapter.getItemsList().indexOf(item);
                final int itemCount = itemListAdapter.getItemsList().size();
                if (itemIndex > 0) {
                    dialogBuilder.addEntry(StreamDialogDefaultEntry.MOVE_UP);
                }
                if (itemIndex >= 0 && itemIndex < itemCount - 1) {
                    dialogBuilder.addEntry(StreamDialogDefaultEntry.MOVE_DOWN);
                }
                if (itemIndex > 1) {
                    dialogBuilder.addEntry(StreamDialogDefaultEntry.MOVE_TO_START);
                }
                if (itemIndex >= 0 && itemIndex < itemCount - 2) {
                    dialogBuilder.addEntry(StreamDialogDefaultEntry.MOVE_TO_END);
                }
            }
            dialogBuilder.setAction(StreamDialogDefaultEntry.START_HERE_ON_BACKGROUND,
                            (f, i) -> NavigationHelper.playOnBackgroundPlayer(
                                    context, getPlayQueueStartingAt(item), true))
                    .setAction(StreamDialogDefaultEntry.SET_AS_PLAYLIST_THUMBNAIL, (f, i) ->
                            changeThumbnailStreamId(item.getStreamEntity().getUid(), true))
                    .setAction(StreamDialogDefaultEntry.DELETE, (f, i) -> deleteItem(item))
                    .setAction(StreamDialogDefaultEntry.MOVE_UP, (f, i) -> moveItemBy(item, -1))
                    .setAction(StreamDialogDefaultEntry.MOVE_DOWN, (f, i) -> moveItemBy(item, 1))
                    .setAction(
                            StreamDialogDefaultEntry.MOVE_TO_START, (f, i) -> moveItemTo(item, 0))
                    .setAction(StreamDialogDefaultEntry.MOVE_TO_END, (f, i) -> moveItemTo(item,
                            itemListAdapter.getItemsList().size() - 1))
                    .create().show();
        } catch (final IllegalArgumentException e) {
            InfoItemDialog.Builder.reportErrorDuringInitialization(e, infoItem);
        }
    } private void moveItemBy(final PlaylistStreamEntry item, final int delta) {
        if (itemListAdapter == null) {
            return;
        }
        moveItemTo(item, itemListAdapter.getItemsList().indexOf(item) + delta);
    } private void moveItemTo(final PlaylistStreamEntry item, final int targetIndex) {
        if (itemListAdapter == null || isFilterActive()) {
            return;
        }
        commitPendingDeletion(); final int index = itemListAdapter.getItemsList().indexOf(item);
        final int itemCount = itemListAdapter.getItemsList().size();
        final int headerOffset = itemListAdapter.hasHeader() ? 1 : 0;
        if (index >= 0 && itemListAdapter.moveItem(index, targetIndex)) {
            pendingFocusAdapterPosition = KeyHelper.clampAdapterPosition(
                    targetIndex, itemCount, headerOffset);
            if (pendingFocusAdapterPosition != RecyclerView.NO_POSITION) {
                KeyHelper.focusItem(itemsList, pendingFocusAdapterPosition);
            }
            if (debounceSaver != null) {
                debounceSaver.setHasChangesToSave(); saveImmediate();
            }
        }
    } private void setInitialData(final long pid, final String title) {
        this.playlistId = pid; this.name = !TextUtils.isEmpty(title) ? title : "";
    } private void setStreamCountAndOverallDuration(final ArrayList<LocalItem> itemsList) {
        if (activity != null && headerBinding != null) {
            final long streamCount = itemsList.size();
            final long playlistOverallDurationSeconds = itemsList.stream()
                    .filter(PlaylistStreamEntry.class::isInstance)
                    .map(PlaylistStreamEntry.class::cast).map(PlaylistStreamEntry::getStreamEntity)
                    .mapToLong(StreamEntity::getDuration).sum();
            headerBinding.playlistStreamCount.setText(Localization.concatenateStrings(
                            Localization.localizeStreamCount(activity, streamCount),
                            Localization.getDurationString(playlistOverallDurationSeconds,
                                                            true, true)));
        }
    }
    @Override
    public PlayQueue getPlayQueue() {
        return getPlayQueue(0);
    } private PlayQueue getPlayQueue(final int index) {
        if (itemListAdapter == null) {
            return new SinglePlayQueue(Collections.emptyList(), 0);
        }
        final List<LocalItem> infoItems = itemListAdapter.getItemsList();
        final List<StreamInfoItem> streamInfoItems = new ArrayList<>(infoItems.size());
        for (final LocalItem item : infoItems) {
            if (item instanceof PlaylistStreamEntry) {
                streamInfoItems.add(((PlaylistStreamEntry) item).toStreamInfoItem());
            }
        }
        return new SinglePlayQueue(streamInfoItems, index);
    }
    /** Dialog to confirm sharing the playlist (details or just URLs). */
    private void createShareConfirmationDialog() {
        KeyHelper.focusDialogButton(new AlertDialog.Builder(requireContext())
                .setTitle(R.string.share_playlist).setCancelable(true)
                .setPositiveButton(R.string.share_playlist_with_titles, (dialog, which) ->
                    sharePlaylist(WITH_TITLES)
                )
                .setNeutralButton(R.string.share_playlist_as_youtube_temporary_playlist,
                    (dialog, which) -> sharePlaylist(YOUTUBE_TEMP_PLAYLIST))
                .setNegativeButton(R.string.share_playlist_with_list, (dialog, which) ->
                    sharePlaylist(JUST_URLS)
                )
                .show(), DialogInterface.BUTTON_POSITIVE);
    }
    /** Opens a confirmation dialog to remove watched streams. */
    private void openRemoveWatchedConfirmationDialog() {
        final android.widget.CheckBox removePartiallyWatchedCheckbox =
                new android.widget.CheckBox(requireContext());
        removePartiallyWatchedCheckbox.setText(
                R.string.remove_watched_popup_partially_watched_streams);
        KeyHelper.applyFocusForeground(removePartiallyWatchedCheckbox);
        final LinearLayout checkboxContainer = new LinearLayout(requireContext());
        checkboxContainer.setOrientation(LinearLayout.VERTICAL);
        final int padding = DeviceUtils.dpToPx(20, requireContext());
        checkboxContainer.setPadding(padding, padding, padding, 0);
        checkboxContainer.addView(removePartiallyWatchedCheckbox,
                new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        KeyHelper.showConfirmationDialog(requireContext(), R.string.remove_watched_popup_title,
                R.string.remove_watched_popup_warning, checkboxContainer,
                R.string.remove, (d, id) -> {
                    commitPendingDeletion();
                    removeWatchedStreams(removePartiallyWatchedCheckbox.isChecked());
                });
    } public void setTabsPagerAdapter(
            @Nullable final MainFragment.SelectedTabsPagerAdapter tabsPagerAdapter) {
        this.tabsPagerAdapter = tabsPagerAdapter;
    }
}

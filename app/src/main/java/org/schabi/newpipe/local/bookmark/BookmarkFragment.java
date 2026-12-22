package org.schabi.newpipe.local.bookmark;

import static org.schabi.newpipe.local.bookmark.MergedPlaylistManager.getMergedOrderedPlaylists;
import static org.schabi.newpipe.util.ThemeHelper.shouldUseGridLayout;

import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.InputType;
import android.util.Log;
import android.util.Pair;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.os.BundleCompat;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.AppDatabase;
import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.playlist.PlaylistLocalItem;
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry;
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity;
import org.schabi.newpipe.databinding.DialogEditTextBinding;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.local.BaseLocalListFragment;
import org.schabi.newpipe.local.holder.LocalBookmarkPlaylistItemHolder;
import org.schabi.newpipe.local.holder.RemoteBookmarkPlaylistItemHolder;
import org.schabi.newpipe.local.playlist.LocalPlaylistManager;
import org.schabi.newpipe.local.playlist.RemotePlaylistManager;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.OnClickGesture;
import org.schabi.newpipe.util.QueuePickerHelper;
import org.schabi.newpipe.util.ServiceHelper;
import org.schabi.newpipe.util.debounce.DebounceSavable;
import org.schabi.newpipe.util.debounce.DebounceSaver;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;

public final class BookmarkFragment extends BaseLocalListFragment<List<PlaylistLocalItem>, Void>
        implements DebounceSavable {

    private static final int MINIMUM_INITIAL_DRAG_VELOCITY = 12;
    private static final String KEY_ITEMS_LIST_STATE = "items_list_state";

    Parcelable itemsListState;

    private Subscription databaseSubscription;
    private CompositeDisposable disposables = new CompositeDisposable();
    private LocalPlaylistManager localPlaylistManager;
    private RemotePlaylistManager remotePlaylistManager;
    private ItemTouchHelper itemTouchHelper;

    /* Have the bookmarked playlists been fully loaded from db */
    private AtomicBoolean isLoadingComplete;

    /* Gives enough time to avoid interrupting user sorting operations */
    @Nullable
    private DebounceSaver debounceSaver;

    private List<Pair<Long, LocalItem.LocalItemType>> deletedItems;

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Creation
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (activity == null) {
            return;
        }
        final AppDatabase database = NewPipeDatabase.getInstance(activity);
        localPlaylistManager = new LocalPlaylistManager(database);
        remotePlaylistManager = new RemotePlaylistManager(database);
        disposables = new CompositeDisposable();

        isLoadingComplete = new AtomicBoolean();
        debounceSaver = new DebounceSaver(3000, this);

        deletedItems = new ArrayList<>();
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

    @Nullable
    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             final Bundle savedInstanceState) {

        if (!useAsFrontPage) {
            setTitle(activity.getString(R.string.tab_bookmarks));
        }
        return inflater.inflate(R.layout.fragment_bookmarks, container, false);
    }

    @Override
    public void onViewCreated(@NonNull final View rootView, final Bundle savedInstanceState) {
        super.onViewCreated(rootView, savedInstanceState);
        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull final Menu menu,
                                     @NonNull final MenuInflater inflater) {
                inflater.inflate(R.menu.menu_bookmarks, menu);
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
            setTitle(activity.getString(R.string.tab_bookmarks));
        }
    }

    ///////////////////////////////////////////////////////////////////////////
    // Menu
    ///////////////////////////////////////////////////////////////////////////

    private boolean handleMenuItemSelected(@NonNull final MenuItem item) {
        if (item.getItemId() == R.id.menu_item_bookmarks_sort) {
            openSortPicker();
            return true;
        } else if (item.getItemId() == R.id.menu_item_bookmarks_reorder) {
            openReorderPicker();
            return true;
        }
        return false;
    }

    private void openSortPicker() {
        QueuePickerHelper.showActionPicker(
                activity,
                R.string.sort_picker_title,
                Arrays.asList(
                        new QueuePickerHelper.ActionItem(
                                R.string.sort_bookmarks_by_title,
                                () -> openSortBookmarksDialog(false)),
                        new QueuePickerHelper.ActionItem(
                                R.string.sort_bookmarks_by_title_desc,
                                () -> openSortBookmarksDialog(true)),
                        new QueuePickerHelper.ActionItem(
                                R.string.sort_bookmarks_by_uploader,
                                () -> openSortBookmarksByUploaderDialog(false)),
                        new QueuePickerHelper.ActionItem(
                                R.string.sort_bookmarks_by_uploader_desc,
                                () -> openSortBookmarksByUploaderDialog(true)),
                        new QueuePickerHelper.ActionItem(
                                R.string.sort_bookmarks_by_size,
                                () -> openSortBookmarksBySizeDialog(false)),
                        new QueuePickerHelper.ActionItem(
                                R.string.sort_bookmarks_by_size_desc,
                                () -> openSortBookmarksBySizeDialog(true))
                ));
    }

    private void openReorderPicker() {
        QueuePickerHelper.showActionPicker(
                activity,
                R.string.reorder_picker_title,
                Arrays.asList(
                        new QueuePickerHelper.ActionItem(
                                R.string.reverse_bookmarks,
                                this::reverseBookmarks),
                        new QueuePickerHelper.ActionItem(
                                R.string.shuffle_bookmarks,
                                this::openShuffleBookmarksDialog)
                ));
    }

    private void openSortBookmarksDialog(final boolean descending) {
        // FlipPipe: sorting cannot be undone, so focus Cancel, like
        // the local-playlist sort confirmations.
        KeyHelper.focusDialogButton(new AlertDialog.Builder(activity)
                .setTitle(descending ? R.string.sort_bookmarks_by_title_desc
                        : R.string.sort_bookmarks_by_title)
                .setMessage(descending ? R.string.sort_bookmarks_by_title_desc_message
                        : R.string.sort_bookmarks_by_title_message)
                .setPositiveButton(R.string.ok, (dialog, i) -> sortBookmarksByTitle(descending))
                .setNeutralButton(R.string.cancel, null)
                .show(), DialogInterface.BUTTON_NEUTRAL);
    }

    /**
     * FlipPipe: alphabetical order makes a long bookmarks list a
     * predictable D-pad walk instead of a hunt through display order.
     * Uses the same debounced save as drag/Move reordering.
     *
     * @param descending true for Z-A, false for A-Z
     */
    private void sortBookmarksByTitle(final boolean descending) {
        if (itemListAdapter == null || debounceSaver == null) {
            return;
        }
        final Comparator<LocalItem> byTitle = Comparator.comparing(
                item -> item instanceof PlaylistLocalItem
                        && ((PlaylistLocalItem) item).getOrderingName() != null
                        ? ((PlaylistLocalItem) item).getOrderingName() : "",
                String.CASE_INSENSITIVE_ORDER);
        Collections.sort(itemListAdapter.getItemsList(),
                descending ? byTitle.reversed() : byTitle);
        itemListAdapter.refreshFilter();
        debounceSaver.setHasChangesToSave();
    }

    private void openSortBookmarksByUploaderDialog(final boolean descending) {
        // FlipPipe: sorting cannot be undone, so focus Cancel, like
        // the title sort confirmations.
        KeyHelper.focusDialogButton(new AlertDialog.Builder(activity)
                .setTitle(descending ? R.string.sort_bookmarks_by_uploader_desc
                        : R.string.sort_bookmarks_by_uploader)
                .setMessage(descending ? R.string.sort_bookmarks_by_uploader_desc_message
                        : R.string.sort_bookmarks_by_uploader_message)
                .setPositiveButton(R.string.ok,
                        (dialog, i) -> sortBookmarksByUploader(descending))
                .setNeutralButton(R.string.cancel, null)
                .show(), DialogInterface.BUTTON_NEUTRAL);
    }

    /**
     * FlipPipe: groups bookmarked playlists by uploader, so every
     * list from one channel sits together in the D-pad walk. Local
     * playlists have no uploader and stay last either way; title
     * breaks ties. Uses the same debounced save as drag/Move
     * reordering.
     *
     * @param descending true for Z-A, false for A-Z
     */
    private void sortBookmarksByUploader(final boolean descending) {
        if (itemListAdapter == null || debounceSaver == null) {
            return;
        }
        final Comparator<LocalItem> byUploader = (first, second) -> {
            final String firstUploader = uploaderOf(first);
            final String secondUploader = uploaderOf(second);
            if (firstUploader.isEmpty() != secondUploader.isEmpty()) {
                return firstUploader.isEmpty() ? 1 : -1;
            }
            int result = String.CASE_INSENSITIVE_ORDER.compare(
                    firstUploader, secondUploader);
            if (result == 0) {
                result = String.CASE_INSENSITIVE_ORDER.compare(
                        titleOf(first), titleOf(second));
            }
            return descending ? -result : result;
        };
        Collections.sort(itemListAdapter.getItemsList(), byUploader);
        itemListAdapter.refreshFilter();
        debounceSaver.setHasChangesToSave();
    }

    private static String uploaderOf(final LocalItem item) {
        if (item instanceof PlaylistRemoteEntity
                && ((PlaylistRemoteEntity) item).getUploader() != null) {
            return ((PlaylistRemoteEntity) item).getUploader();
        }
        return "";
    }

    private static String titleOf(final LocalItem item) {
        if (item instanceof PlaylistLocalItem
                && ((PlaylistLocalItem) item).getOrderingName() != null) {
            return ((PlaylistLocalItem) item).getOrderingName();
        }
        return "";
    }

    /**
     * FlipPipe: flips the bookmarks order in one press, so the last
     * bookmark is the first D-pad stop. Reversing again restores the
     * original order exactly. Uses the same debounced save as
     * drag/Move reordering.
     */
    private void reverseBookmarks() {
        if (itemListAdapter == null || debounceSaver == null) {
            return;
        }
        Collections.reverse(itemListAdapter.getItemsList());
        itemListAdapter.refreshFilter();
        debounceSaver.setHasChangesToSave();
    }

    private void openSortBookmarksBySizeDialog(final boolean descending) {
        // FlipPipe: sorting cannot be undone, so focus Cancel, like
        // the title sort confirmations.
        KeyHelper.focusDialogButton(new AlertDialog.Builder(activity)
                .setTitle(descending ? R.string.sort_bookmarks_by_size_desc
                        : R.string.sort_bookmarks_by_size)
                .setMessage(descending ? R.string.sort_bookmarks_by_size_desc_message
                        : R.string.sort_bookmarks_by_size_message)
                .setPositiveButton(R.string.ok,
                        (dialog, i) -> sortBookmarksBySize(descending))
                .setNeutralButton(R.string.cancel, null)
                .show(), DialogInterface.BUTTON_NEUTRAL);
    }

    /**
     * FlipPipe: orders bookmarked playlists by track count, so the
     * short lists (or the big ones) are the first D-pad stops.
     * Playlists with an unknown count stay last either way; title
     * breaks ties. Uses the same debounced save as drag/Move
     * reordering.
     *
     * @param descending true for largest first, false for smallest
     */
    private void sortBookmarksBySize(final boolean descending) {
        if (itemListAdapter == null || debounceSaver == null) {
            return;
        }
        final Comparator<LocalItem> bySize = (first, second) -> {
            final long firstCount = streamCountOf(first);
            final long secondCount = streamCountOf(second);
            if ((firstCount < 0) != (secondCount < 0)) {
                return firstCount < 0 ? 1 : -1;
            }
            int result = Long.compare(firstCount, secondCount);
            if (result == 0) {
                result = String.CASE_INSENSITIVE_ORDER.compare(
                        titleOf(first), titleOf(second));
            }
            return descending ? -result : result;
        };
        Collections.sort(itemListAdapter.getItemsList(), bySize);
        itemListAdapter.refreshFilter();
        debounceSaver.setHasChangesToSave();
    }

    private static long streamCountOf(final LocalItem item) {
        if (item instanceof PlaylistMetadataEntry) {
            return ((PlaylistMetadataEntry) item).getStreamCount();
        }
        if (item instanceof PlaylistRemoteEntity
                && ((PlaylistRemoteEntity) item).getStreamCount() != null) {
            return ((PlaylistRemoteEntity) item).getStreamCount();
        }
        return -1;
    }

    private void openShuffleBookmarksDialog() {
        // FlipPipe: shuffling the saved order cannot be undone, so
        // focus Cancel, like the sort confirmations.
        KeyHelper.focusDialogButton(new AlertDialog.Builder(activity)
                .setTitle(R.string.shuffle_bookmarks)
                .setMessage(R.string.shuffle_bookmarks_message)
                .setPositiveButton(R.string.ok, (dialog, i) -> shuffleBookmarks())
                .setNeutralButton(R.string.cancel, null)
                .show(), DialogInterface.BUTTON_NEUTRAL);
    }

    /**
     * FlipPipe: shuffles the saved bookmarks order itself, so a
     * long list gets a fresh D-pad walk in one press instead of
     * repeated Move up/down. Uses the same debounced save as
     * drag/Move reordering.
     */
    private void shuffleBookmarks() {
        if (itemListAdapter == null || debounceSaver == null) {
            return;
        }
        Collections.shuffle(itemListAdapter.getItemsList());
        itemListAdapter.refreshFilter();
        debounceSaver.setHasChangesToSave();
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Views
    ///////////////////////////////////////////////////////////////////////////

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        itemListAdapter.setUseItemHandle(true);
        configureEmptyState(
                R.string.empty_bookmarks_title,
                R.string.empty_bookmarks_hint,
                R.string.empty_action_search_music,
                v -> NavigationHelper.openSearchFragment(
                        getFM(), ServiceHelper.getSelectedServiceId(activity), ""),
                R.string.empty_action_trending_music,
                v -> NavigationHelper.openTrendingMusic(getFM(), activity)
        );
    }

    @Override
    protected void initListeners() {
        super.initListeners();

        itemTouchHelper = new ItemTouchHelper(getItemTouchCallback());
        itemTouchHelper.attachToRecyclerView(itemsList);

        itemListAdapter.setSelectedListener(new OnClickGesture<>() {
            @Override
            public void selected(final LocalItem selectedItem) {
                final FragmentManager fragmentManager = getFM();

                if (selectedItem instanceof PlaylistMetadataEntry) {
                    final PlaylistMetadataEntry entry = ((PlaylistMetadataEntry) selectedItem);
                    NavigationHelper.openLocalPlaylistFragment(fragmentManager, entry.getUid(),
                            entry.getOrderingName());

                } else if (selectedItem instanceof PlaylistRemoteEntity) {
                    final PlaylistRemoteEntity entry = ((PlaylistRemoteEntity) selectedItem);
                    NavigationHelper.openPlaylistFragment(
                            fragmentManager,
                            entry.getServiceId(),
                            entry.getUrl(),
                            entry.getOrderingName());
                }
            }

            @Override
            public void held(final LocalItem selectedItem) {
                if (selectedItem instanceof PlaylistMetadataEntry) {
                    showLocalDialog((PlaylistMetadataEntry) selectedItem);
                } else if (selectedItem instanceof PlaylistRemoteEntity) {
                    showRemoteDeleteDialog((PlaylistRemoteEntity) selectedItem);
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
                // FlipPipe: Del opens the same delete confirmation
                // the held/Menu dialog leads to; never deletes outright.
                if (selectedItem instanceof PlaylistLocalItem) {
                    final PlaylistLocalItem item = (PlaylistLocalItem) selectedItem;
                    showDeleteDialog(item.getOrderingName(), item);
                    return true;
                }
                return false;
            }
        });
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Loading
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void startLoading(final boolean forceLoad) {
        super.startLoading(forceLoad);

        if (debounceSaver != null) {
            disposables.add(debounceSaver.getDebouncedSaver());
            debounceSaver.setNoChangesToSave();
        }
        isLoadingComplete.set(false);

        getMergedOrderedPlaylists(localPlaylistManager, remotePlaylistManager)
                .onBackpressureLatest()
                .distinctUntilChanged()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(getPlaylistsSubscriber());
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Destruction
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void onPause() {
        super.onPause();
        itemsListState = itemsList.getLayoutManager().onSaveInstanceState();

        // Save on exit
        saveImmediate();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();

        if (disposables != null) {
            disposables.clear();
        }
        if (databaseSubscription != null) {
            databaseSubscription.cancel();
        }

        databaseSubscription = null;
        itemTouchHelper = null;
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

        debounceSaver = null;
        disposables = null;
        localPlaylistManager = null;
        remotePlaylistManager = null;
        itemsListState = null;

        isLoadingComplete = null;
        deletedItems = null;
    }

    ///////////////////////////////////////////////////////////////////////////
    // Subscriptions Loader
    ///////////////////////////////////////////////////////////////////////////

    private Subscriber<List<PlaylistLocalItem>> getPlaylistsSubscriber() {
        return new Subscriber<>() {
            @Override
            public void onSubscribe(final Subscription s) {
                showLoading();
                isLoadingComplete.set(false);

                if (databaseSubscription != null) {
                    databaseSubscription.cancel();
                }
                databaseSubscription = s;
                databaseSubscription.request(1);
            }

            @Override
            public void onNext(final List<PlaylistLocalItem> subscriptions) {
                if (debounceSaver == null || !debounceSaver.getIsModified()) {
                    handleResult(subscriptions);
                    isLoadingComplete.set(true);
                }
                if (databaseSubscription != null) {
                    databaseSubscription.request(1);
                }
            }

            @Override
            public void onError(final Throwable exception) {
                showError(new ErrorInfo(exception,
                        UserAction.REQUESTED_BOOKMARK, "Loading playlists"));
            }

            @Override
            public void onComplete() {
            }
        };
    }

    @Override
    public void handleResult(@NonNull final List<PlaylistLocalItem> result) {
        super.handleResult(result);

        itemListAdapter.clearStreamItemList();

        if (result.isEmpty()) {
            updateEmptyFilterState();
            showEmptyState();
            return;
        }

        itemListAdapter.addItems(result);
        updateEmptyFilterState();
        if (itemsListState != null) {
            itemsList.getLayoutManager().onRestoreInstanceState(itemsListState);
            itemsListState = null;
        }
        hideLoading();
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment Error Handling
    ///////////////////////////////////////////////////////////////////////////

    @Override
    protected void resetFragment() {
        super.resetFragment();
        if (disposables != null) {
            disposables.clear();
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Playlist Metadata Manipulation
    //////////////////////////////////////////////////////////////////////////*/

    private void changeLocalPlaylistName(final long id, final String name) {
        if (localPlaylistManager == null) {
            return;
        }

        if (DEBUG) {
            Log.d(TAG, "Updating playlist id=[" + id + "] "
                    + "with new name=[" + name + "] items");
        }

        final Disposable disposable = localPlaylistManager.renamePlaylist(id, name)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(longs -> { /*Do nothing on success*/ }, throwable -> showError(
                        new ErrorInfo(throwable,
                                UserAction.REQUESTED_BOOKMARK,
                                "Changing playlist name")));
        disposables.add(disposable);
    }

    private void deleteItem(final PlaylistLocalItem item) {
        if (itemListAdapter == null) {
            return;
        }
        itemListAdapter.removeItem(item);
        updateEmptyFilterState();

        if (item instanceof PlaylistMetadataEntry) {
            deletedItems.add(new Pair<>(item.getUid(),
                    LocalItem.LocalItemType.PLAYLIST_LOCAL_ITEM));
        } else if (item instanceof PlaylistRemoteEntity) {
            deletedItems.add(new Pair<>(item.getUid(),
                    LocalItem.LocalItemType.PLAYLIST_REMOTE_ITEM));
        }

        if (debounceSaver != null) {
            debounceSaver.setHasChangesToSave();
            saveImmediate();
        }
    }

    @Override
    public void saveImmediate() {
        if (itemListAdapter == null) {
            return;
        }

        // List must be loaded and modified in order to save
        if (isLoadingComplete == null || debounceSaver == null
                || !isLoadingComplete.get() || !debounceSaver.getIsModified()) {
            return;
        }

        final List<LocalItem> items = itemListAdapter.getItemsList();
        final List<PlaylistMetadataEntry> localItemsUpdate = new ArrayList<>();
        final List<Long> localItemsDeleteUid = new ArrayList<>();
        final List<PlaylistRemoteEntity> remoteItemsUpdate = new ArrayList<>();
        final List<Long> remoteItemsDeleteUid = new ArrayList<>();

        // Calculate display index
        for (int i = 0; i < items.size(); i++) {
            final LocalItem item = items.get(i);

            if (item instanceof PlaylistMetadataEntry
                    && ((PlaylistMetadataEntry) item).getDisplayIndex() != i) {
                ((PlaylistMetadataEntry) item).setDisplayIndex((long) i);
                localItemsUpdate.add((PlaylistMetadataEntry) item);
            } else if (item instanceof PlaylistRemoteEntity
                    && ((PlaylistRemoteEntity) item).getDisplayIndex() != i) {
                ((PlaylistRemoteEntity) item).setDisplayIndex((long) i);
                remoteItemsUpdate.add((PlaylistRemoteEntity) item);
            }
        }

        // Find deleted items
        for (final Pair<Long, LocalItem.LocalItemType> item : deletedItems) {
            if (item.second.equals(LocalItem.LocalItemType.PLAYLIST_LOCAL_ITEM)) {
                localItemsDeleteUid.add(item.first);
            } else if (item.second.equals(LocalItem.LocalItemType.PLAYLIST_REMOTE_ITEM)) {
                remoteItemsDeleteUid.add(item.first);
            }
        }

        deletedItems.clear();

        // 1. Update local playlists
        // 2. Update remote playlists
        // 3. Set NoChangesToSave
        disposables.add(localPlaylistManager.updatePlaylists(localItemsUpdate, localItemsDeleteUid)
                .mergeWith(remotePlaylistManager.updatePlaylists(
                        remoteItemsUpdate, remoteItemsDeleteUid))
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(() -> {
                            if (debounceSaver != null) {
                                debounceSaver.setNoChangesToSave();
                            }
                        },
                        throwable -> showError(new ErrorInfo(throwable,
                                UserAction.REQUESTED_BOOKMARK, "Saving playlist"))
                ));

    }

    private ItemTouchHelper.SimpleCallback getItemTouchCallback() {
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

                // Allow swap LocalBookmarkPlaylistItemHolder and RemoteBookmarkPlaylistItemHolder.
                if (itemListAdapter == null || isFilterActive()
                        || source.getItemViewType() != target.getItemViewType()
                        && !(
                        (
                                (source instanceof LocalBookmarkPlaylistItemHolder)
                                        || (source instanceof RemoteBookmarkPlaylistItemHolder)
                        )
                                && (
                                (target instanceof LocalBookmarkPlaylistItemHolder)
                                        || (target instanceof RemoteBookmarkPlaylistItemHolder)
                        ))
                ) {
                    return false;
                }

                final int sourceIndex = source.getBindingAdapterPosition();
                final int targetIndex = target.getBindingAdapterPosition();
                final boolean isSwapped = itemListAdapter.swapItems(sourceIndex, targetIndex);
                if (isSwapped && debounceSaver != null) {
                    debounceSaver.setHasChangesToSave();
                }
                return isSwapped;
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
                // Do nothing.
            }
        };
    }

    ///////////////////////////////////////////////////////////////////////////
    // Utils
    ///////////////////////////////////////////////////////////////////////////

    private void showRemoteDeleteDialog(final PlaylistRemoteEntity item) {
        // FlipPipe: reordering was drag-handle only, so the held/Menu
        // dialog offers Move up/down (and Move to start/end for long
        // lists) alongside Delete.
        final String moveUp = getString(R.string.move_up);
        final String moveDown = getString(R.string.move_down);
        final String moveToStart = getString(R.string.move_to_start);
        final String moveToEnd = getString(R.string.move_to_end);
        final String delete = getString(R.string.delete);

        final ArrayList<String> items = new ArrayList<>();
        addMoveItems(items, item, moveUp, moveDown, moveToStart, moveToEnd);
        items.add(delete);

        final DialogInterface.OnClickListener action = (d, index) -> {
            if (items.get(index).equals(moveUp)) {
                moveItemBy(item, -1);
            } else if (items.get(index).equals(moveDown)) {
                moveItemBy(item, 1);
            } else if (items.get(index).equals(moveToStart)) {
                moveItemTo(item, 0);
            } else if (items.get(index).equals(moveToEnd)) {
                moveItemTo(item, itemListAdapter.getItemsList().size() - 1);
            } else if (items.get(index).equals(delete)) {
                showDeleteDialog(item.getOrderingName(), item);
            }
        };

        KeyHelper.focusDialogList(new AlertDialog.Builder(activity)
                .setItems(items.toArray(new String[0]), action)
                .show(), 0);
    }

    private void addMoveItems(final ArrayList<String> items, final LocalItem item,
                              final String moveUp, final String moveDown,
                              final String moveToStart, final String moveToEnd) {
        if (itemListAdapter == null || isFilterActive()) {
            return;
        }
        final int index = itemListAdapter.getItemsList().indexOf(item);
        final int itemCount = itemListAdapter.getItemsList().size();
        if (index > 0) {
            items.add(moveUp);
        }
        if (index >= 0 && index < itemCount - 1) {
            items.add(moveDown);
        }
        // FlipPipe: jumps are omitted where they would only repeat
        // Move up/down.
        if (index > 1) {
            items.add(moveToStart);
        }
        if (index >= 0 && index < itemCount - 2) {
            items.add(moveToEnd);
        }
    }

    /**
     * FlipPipe: move a bookmarked playlist one position, using the
     * same swap and debounced save as drag reordering.
     *
     * @param item  the playlist to move
     * @param delta -1 to move up, 1 to move down
     */
    private void moveItemBy(final LocalItem item, final int delta) {
        if (itemListAdapter == null) {
            return;
        }
        moveItemTo(item, itemListAdapter.getItemsList().indexOf(item) + delta);
    }

    /**
     * FlipPipe: move a bookmarked playlist to an absolute position
     * (Move to start/end), using the same move and debounced save
     * as {@link #moveItemBy(LocalItem, int)}, with D-pad focus
     * landing on the moved playlist.
     *
     * @param item        the playlist to move
     * @param targetIndex the list index to move it to
     */
    private void moveItemTo(final LocalItem item, final int targetIndex) {
        if (itemListAdapter == null || isFilterActive()) {
            return;
        }
        final int index = itemListAdapter.getItemsList().indexOf(item);
        final int itemCount = itemListAdapter.getItemsList().size();
        final int headerOffset = itemListAdapter.hasHeader() ? 1 : 0;
        if (index >= 0 && itemListAdapter.moveItem(index, targetIndex)) {
            final int focusPosition = KeyHelper.clampAdapterPosition(
                    targetIndex, itemCount, headerOffset);
            if (focusPosition != RecyclerView.NO_POSITION) {
                KeyHelper.focusItem(itemsList, focusPosition);
            }
            if (debounceSaver != null) {
                debounceSaver.setHasChangesToSave();
            }
        }
    }

    private void showLocalDialog(final PlaylistMetadataEntry selectedItem) {
        final String rename = getString(R.string.rename);
        final String delete = getString(R.string.delete);
        final String moveUp = getString(R.string.move_up);
        final String moveDown = getString(R.string.move_down);
        final String moveToStart = getString(R.string.move_to_start);
        final String moveToEnd = getString(R.string.move_to_end);
        final String unsetThumbnail = getString(R.string.unset_playlist_thumbnail);
        final boolean isThumbnailPermanent = localPlaylistManager
                .getIsPlaylistThumbnailPermanent(selectedItem.getUid());

        final ArrayList<String> items = new ArrayList<>();
        items.add(rename);
        items.add(delete);
        // FlipPipe: key-driven reordering (drag handle is touch-only).
        addMoveItems(items, selectedItem, moveUp, moveDown, moveToStart, moveToEnd);
        if (isThumbnailPermanent) {
            items.add(unsetThumbnail);
        }

        final DialogInterface.OnClickListener action = (d, index) -> {
            if (items.get(index).equals(moveUp)) {
                moveItemBy(selectedItem, -1);
            } else if (items.get(index).equals(moveDown)) {
                moveItemBy(selectedItem, 1);
            } else if (items.get(index).equals(moveToStart)) {
                moveItemTo(selectedItem, 0);
            } else if (items.get(index).equals(moveToEnd)) {
                moveItemTo(selectedItem, itemListAdapter.getItemsList().size() - 1);
            } else if (items.get(index).equals(rename)) {
                showRenameDialog(selectedItem);
            } else if (items.get(index).equals(delete)) {
                showDeleteDialog(selectedItem.getOrderingName(), selectedItem);
            } else if (isThumbnailPermanent && items.get(index).equals(unsetThumbnail)) {
                final long thumbnailStreamId = localPlaylistManager
                        .getAutomaticPlaylistThumbnailStreamId(selectedItem.getUid());
                localPlaylistManager
                        .changePlaylistThumbnail(selectedItem.getUid(), thumbnailStreamId, false)
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe();
            }
        };

        KeyHelper.focusDialogList(new AlertDialog.Builder(activity)
                .setItems(items.toArray(new String[0]), action)
                .show(), 0);
    }

    private void showRenameDialog(final PlaylistMetadataEntry selectedItem) {
        final DialogEditTextBinding dialogBinding =
                DialogEditTextBinding.inflate(getLayoutInflater());
        dialogBinding.dialogEditText.setHint(R.string.name);
        dialogBinding.dialogEditText.setInputType(InputType.TYPE_CLASS_TEXT);
        dialogBinding.dialogEditText.setText(selectedItem.getOrderingName());
        // FlipPipe: force the keypad IME up so letters type, not digits.
        KeyHelper.showKeyboardForced(dialogBinding.dialogEditText);

        new AlertDialog.Builder(activity)
                .setView(dialogBinding.getRoot())
                .setPositiveButton(R.string.rename_playlist, (dialog, which) ->
                        changeLocalPlaylistName(
                                selectedItem.getUid(),
                                dialogBinding.dialogEditText.getText().toString()))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showDeleteDialog(final String name, final PlaylistLocalItem item) {
        if (activity == null || disposables == null) {
            return;
        }

        // FlipPipe: focus Cancel, so Center cannot delete by accident.
        KeyHelper.focusDialogButton(new AlertDialog.Builder(activity)
                .setTitle(name)
                .setMessage(R.string.delete_playlist_prompt)
                .setCancelable(true)
                .setPositiveButton(R.string.delete, (dialog, i) -> deleteItem(item))
                .setNegativeButton(R.string.cancel, null)
                .show(), DialogInterface.BUTTON_NEGATIVE);
    }
}

package org.schabi.newpipe.local.dialog;

import static org.schabi.newpipe.database.playlist.model.PlaylistEntity.DEFAULT_THUMBNAIL_ID;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.playlist.PlaylistDuplicatesEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.local.LocalItemListAdapter;
import org.schabi.newpipe.local.playlist.LocalPlaylistManager;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.ListFilterHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;

public final class PlaylistAppendDialog extends PlaylistDialog {
    private static final String TAG = PlaylistAppendDialog.class.getCanonicalName();

    private RecyclerView playlistRecyclerView;
    private View newPlaylistButton;
    private View filterButton;
    // FlipPipe: inline filter bar state for the playlist list;
    // allPlaylists holds the full loaded list.
    private InlineFilterBarController filterBarController;
    private String filterQuery = "";
    private List<PlaylistDuplicatesEntry> allPlaylists = Collections.emptyList();
    private LocalItemListAdapter playlistAdapter;
    private TextView playlistDuplicateIndicator;

    private final CompositeDisposable playlistDisposables = new CompositeDisposable();

    /**
     * Create a new instance of {@link PlaylistAppendDialog}.
     *
     * @param streamEntities    a list of {@link StreamEntity} to be added to playlists
     * @return a new instance of {@link PlaylistAppendDialog}
     */
    public static PlaylistAppendDialog newInstance(final List<StreamEntity> streamEntities) {
        final PlaylistAppendDialog dialog = new PlaylistAppendDialog();
        dialog.setStreamEntities(streamEntities);
        return dialog;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle - Creation
    //////////////////////////////////////////////////////////////////////////*/

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable final Bundle savedInstanceState) {
        final Dialog dialog = super.onCreateDialog(savedInstanceState);
        // FlipPipe: Back clears and closes an open filter bar before
        // it dismisses the add-to-playlist dialog.
        dialog.setOnKeyListener((d, keyCode, event) -> keyCode == KeyEvent.KEYCODE_BACK
                && event.getAction() == KeyEvent.ACTION_DOWN
                && filterBarController != null
                && filterBarController.handleBackPressed());
        return dialog;
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater, final ViewGroup container,
                             final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_playlists, container);
    }

    @Override
    public void onViewCreated(@NonNull final View view, @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        final LocalPlaylistManager playlistManager =
                new LocalPlaylistManager(NewPipeDatabase.getInstance(requireContext()));

        playlistAdapter = new LocalItemListAdapter(getActivity());
        playlistAdapter.setSelectedListener(selectedItem -> {
            final List<StreamEntity> entities = getStreamEntities();
            if (selectedItem instanceof PlaylistDuplicatesEntry && entities != null) {
                onPlaylistSelected(playlistManager,
                        (PlaylistDuplicatesEntry) selectedItem, entities);
            }
        });

        playlistRecyclerView = view.findViewById(R.id.playlist_list);
        playlistRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        playlistRecyclerView.setAdapter(playlistAdapter);

        // FlipPipe: the dialog has no options menu, so the Filter
        // button above the list opens the inline filter bar, narrowing
        // the playlists by name as you type.
        filterQuery = "";
        filterBarController = new InlineFilterBarController(
                view, playlistRecyclerView,
                query -> {
                    filterQuery = query;
                    applyFilter();
                },
                () -> 0);
        filterButton = view.findViewById(R.id.filter_items_button);
        filterButton.setOnClickListener(ignored -> {
            if (filterBarController != null) {
                filterBarController.open();
            }
        });

        playlistDuplicateIndicator = view.findViewById(R.id.playlist_duplicate);

        newPlaylistButton = view.findViewById(R.id.newPlaylist);
        newPlaylistButton.setOnClickListener(ignored -> openCreatePlaylistDialog());

        playlistDisposables.add(playlistManager
                .getPlaylistDuplicates(getStreamEntities().get(0).getUrl())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::onPlaylistsReceived));
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle - Destruction
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        playlistDisposables.dispose();
        if (playlistAdapter != null) {
            playlistAdapter.unsetSelectedListener();
        }

        playlistDisposables.clear();
        filterBarController = null;
        filterButton = null;
        playlistRecyclerView = null;
        newPlaylistButton = null;
        playlistAdapter = null;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Helper
    //////////////////////////////////////////////////////////////////////////*/

    /** Display create playlist dialog. */
    public void openCreatePlaylistDialog() {
        if (getStreamEntities() == null || !isAdded()) {
            return;
        }

        final PlaylistCreationDialog playlistCreationDialog =
                PlaylistCreationDialog.newInstance(getStreamEntities());
        // Move the dismissListener to the new dialog.
        playlistCreationDialog.setOnDismissListener(this.getOnDismissListener());
        this.setOnDismissListener(null);

        playlistCreationDialog.show(getParentFragmentManager(), TAG);
        requireDialog().dismiss();
    }

    private void onPlaylistsReceived(@NonNull final List<PlaylistDuplicatesEntry> playlists) {
        if (playlistAdapter != null
                && playlistRecyclerView != null
                && playlistDuplicateIndicator != null) {
            allPlaylists = playlists;
            if (filterButton != null) {
                filterButton.setVisibility(
                        playlists.isEmpty() ? View.GONE : View.VISIBLE);
            }
            playlistRecyclerView.setVisibility(View.VISIBLE);
            applyFilter();
            playlistDuplicateIndicator.setVisibility(
                    anyPlaylistContainsDuplicates(playlists) ? View.VISIBLE : View.GONE);
            // FlipPipe: the dialog opened with D-pad focus nowhere, so
            // the first press landed wherever focus search went. Start
            // on the first playlist, or on Create playlist when the
            // list is empty and that row is the only choice.
            if (playlists.isEmpty()) {
                if (newPlaylistButton != null) {
                    newPlaylistButton.post(newPlaylistButton::requestFocus);
                }
            } else if (filterBarController == null || !filterBarController.isOpen()) {
                KeyHelper.focusFirstItem(playlistRecyclerView);
            }
        }
    }

    // FlipPipe: narrow the playlist list to the active filter query.
    private void applyFilter() {
        if (playlistAdapter == null) {
            return;
        }
        final List<PlaylistDuplicatesEntry> matches;
        if (filterQuery.isEmpty()) {
            matches = allPlaylists;
        } else {
            matches = new ArrayList<>();
            for (final PlaylistDuplicatesEntry playlist : allPlaylists) {
                if (ListFilterHelper.matchesText(
                        playlist.getOrderingName(), filterQuery)) {
                    matches.add(playlist);
                }
            }
        }
        playlistAdapter.clearStreamItemList();
        playlistAdapter.addItems(matches);
        if (filterBarController != null) {
            filterBarController.updateEmptyState(
                    !filterQuery.isEmpty() && !allPlaylists.isEmpty()
                            && matches.isEmpty());
        }
    }

    private boolean anyPlaylistContainsDuplicates(final List<PlaylistDuplicatesEntry> playlists) {
        return playlists.stream()
                .anyMatch(playlist -> playlist.getTimesStreamIsContained() > 0);
    }

    private void onPlaylistSelected(@NonNull final LocalPlaylistManager manager,
                                    @NonNull final PlaylistDuplicatesEntry playlist,
                                    @NonNull final List<StreamEntity> streams) {
        if (streams.size() == 1) {
            if (playlistAdapter != null) {
                playlistAdapter.unsetSelectedListener();
            }
            final Context appContext = requireContext().getApplicationContext();
            playlistDisposables.add(manager
                    .toggleStreamInPlaylist(playlist.getUid(), streams.get(0))
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(
                            added -> {
                                Toast.makeText(
                                        appContext,
                                        added ? R.string.playlist_add_stream_success
                                                : R.string.playlist_remove_stream_success,
                                        Toast.LENGTH_SHORT
                                ).show();
                                if (getDialog() != null) {
                                    getDialog().dismiss();
                                }
                            },
                            throwable -> {
                                Log.e(TAG, "Could not toggle stream in playlist", throwable);
                                if (getDialog() != null) {
                                    getDialog().dismiss();
                                }
                            }
                    ));
            return;
        }

        final String toastText;
        if (playlist.getTimesStreamIsContained() > 0) {
            toastText = getString(R.string.playlist_add_stream_success_duplicate,
                    playlist.getTimesStreamIsContained());
        } else {
            toastText = getString(R.string.playlist_add_stream_success);
        }

        final Toast successToast = Toast.makeText(getContext(), toastText, Toast.LENGTH_SHORT);

        playlistDisposables.add(manager.appendToPlaylist(playlist.getUid(), streams)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(ignored -> {
                    successToast.show();

                    if (playlist.getThumbnailStreamId() != null
                            && playlist.getThumbnailStreamId() == DEFAULT_THUMBNAIL_ID
                    ) {
                        playlistDisposables.add(manager
                                .changePlaylistThumbnail(playlist.getUid(), streams.get(0).getUid(),
                                        false)
                                .observeOn(AndroidSchedulers.mainThread())
                                .subscribe(ignore -> successToast.show()));
                    }
                }));

        requireDialog().dismiss();
    }
}

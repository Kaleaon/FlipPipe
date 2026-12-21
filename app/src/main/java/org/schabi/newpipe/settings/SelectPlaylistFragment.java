package org.schabi.newpipe.settings;

import static org.schabi.newpipe.local.bookmark.MergedPlaylistManager.getMergedOrderedPlaylists;

import androidx.annotation.NonNull;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.AppDatabase;
import org.schabi.newpipe.database.playlist.PlaylistLocalItem;
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry;
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.ErrorUtil;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.local.playlist.LocalPlaylistManager;
import org.schabi.newpipe.local.playlist.RemotePlaylistManager;
import org.schabi.newpipe.util.image.CoilHelper;

import java.util.List;

import io.reactivex.rxjava3.core.Flowable;

public class SelectPlaylistFragment extends BaseSelectItemFragment<PlaylistLocalItem> {

    private OnSelectedListener onSelectedListener = null;

    public void setOnSelectedListener(final OnSelectedListener listener) {
        onSelectedListener = listener;
    }

    @Override
    protected boolean useMinWidthDialogTheme() {
        return false;
    }

    @Override
    protected int getDialogLayoutRes() {
        return R.layout.select_playlist_fragment;
    }

    @Override
    protected int getItemLayoutRes() {
        return R.layout.list_playlist_mini_item;
    }

    @NonNull
    @Override
    protected Flowable<List<PlaylistLocalItem>> loadItems() {
        final AppDatabase database = NewPipeDatabase.getInstance(requireContext());
        final LocalPlaylistManager localPlaylistManager = new LocalPlaylistManager(database);
        final RemotePlaylistManager remotePlaylistManager = new RemotePlaylistManager(database);
        return getMergedOrderedPlaylists(localPlaylistManager, remotePlaylistManager);
    }

    @Override
    protected void bindItem(@NonNull final SelectItemViewHolder holder,
                            @NonNull final PlaylistLocalItem item) {
        holder.titleView.setText(item.getOrderingName());
        CoilHelper.INSTANCE.loadPlaylistThumbnail(holder.thumbnailView, item.getThumbnailUrl());
    }

    @Override
    protected String getFilterText(@NonNull final PlaylistLocalItem item) {
        return item.getOrderingName();
    }

    @Override
    protected void onItemSelected(@NonNull final PlaylistLocalItem selectedItem) {
        if (onSelectedListener != null) {
            if (selectedItem instanceof PlaylistMetadataEntry entry) {
                onSelectedListener.onLocalPlaylistSelected(entry.getUid(), entry.getOrderingName());
            } else if (selectedItem instanceof PlaylistRemoteEntity entry) {
                onSelectedListener.onRemotePlaylistSelected(
                        entry.getServiceId(), entry.getUrl(), entry.getOrderingName());
            }
        }
    }

    @Override
    protected void onError(@NonNull final Throwable e) {
        ErrorUtil.showSnackbar(requireActivity(), new ErrorInfo(e,
                UserAction.UI_ERROR, "Loading playlists"));
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Interfaces
    //////////////////////////////////////////////////////////////////////////*/

    public interface OnSelectedListener {
        void onLocalPlaylistSelected(long id, String name);
        void onRemotePlaylistSelected(int serviceId, String url, String name);
    }
}

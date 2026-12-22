package org.schabi.newpipe;

import static org.schabi.newpipe.util.SparseItemUtil.fetchStreamInfoAndSaveToDatabase;
import static org.schabi.newpipe.util.external_communication.ShareUtils.shareText;

import android.content.Context;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.download.DownloadDialog;
import org.schabi.newpipe.local.dialog.PlaylistDialog;
import org.schabi.newpipe.local.playlist.LocalPlaylistManager;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.SparseItemUtil;

import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.Disposable;

public final class QueueItemMenuUtil {
    private static final String TAG = QueueItemMenuUtil.class.getSimpleName();

    private QueueItemMenuUtil() {
    }

    public static Disposable toggleFavorite(@NonNull final Context context,
                                            @NonNull final StreamEntity stream) {
        final Context appContext = context.getApplicationContext();
        return new LocalPlaylistManager(NewPipeDatabase.getInstance(appContext))
                .toggleFavoriteStream(appContext, stream)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        added -> Toast.makeText(
                                appContext,
                                added ? R.string.favorites_add_stream_success
                                        : R.string.favorites_remove_stream_success,
                                Toast.LENGTH_SHORT
                        ).show(),
                        throwable -> Log.e(TAG, "Could not toggle favorite", throwable)
                );
    }

    public static void openPopupMenu(final PlayQueue playQueue,
                                     final PlayQueueItem item,
                                     final View view,
                                     final boolean hideDetails,
                                     final FragmentManager fragmentManager,
                                     final Context context) {
        openPopupMenu(playQueue, item, view, hideDetails, fragmentManager, context,
                null, null, true);
    }

    public static void openPopupMenu(final PlayQueue playQueue,
                                     final PlayQueueItem item,
                                     final View view,
                                     final boolean hideDetails,
                                     final FragmentManager fragmentManager,
                                     final Context context,
                                     @Nullable final RecyclerView recyclerView,
                                     @Nullable final View emptyFallback) {
        openPopupMenu(playQueue, item, view, hideDetails, fragmentManager, context,
                recyclerView, emptyFallback, true);
    }

    public static void openPopupMenu(final PlayQueue playQueue,
                                     final PlayQueueItem item,
                                     final View view,
                                     final boolean hideDetails,
                                     final FragmentManager fragmentManager,
                                     final Context context,
                                     @Nullable final RecyclerView recyclerView,
                                     @Nullable final View emptyFallback,
                                     final boolean allowReorder) {
        final ContextThemeWrapper themeWrapper =
                new ContextThemeWrapper(context, R.style.DarkPopupMenu);

        final PopupMenu popupMenu = new PopupMenu(themeWrapper, view);
        popupMenu.inflate(R.menu.menu_play_queue_item);

        if (hideDetails || item.isLocal()) {
            popupMenu.getMenu().findItem(R.id.menu_item_details).setVisible(false);
        }
        if (item.isLocal()) {
            popupMenu.getMenu().findItem(R.id.menu_item_toggle_favorite).setVisible(false);
            popupMenu.getMenu().findItem(R.id.menu_item_append_playlist).setVisible(false);
            popupMenu.getMenu().findItem(R.id.menu_item_channel_details).setVisible(false);
            popupMenu.getMenu().findItem(R.id.menu_item_share).setVisible(false);
            popupMenu.getMenu().findItem(R.id.menu_item_download).setVisible(false);
        }

        // FlipPipe: queue reordering is drag-only upstream; the popup
        // (opened with Menu/* on a focused item) is the key path, so it
        // carries move up/down, hidden at the ends of the queue.
        final int queueIndex = playQueue.indexOf(item);
        // FlipPipe: Play next is the one-step version of repeated
        // Move up; hidden for the playing track and the one already
        // queued right after it.
        popupMenu.getMenu().findItem(R.id.menu_item_play_next)
                .setVisible(queueIndex >= 0
                        && queueIndex != playQueue.getIndex()
                        && queueIndex != playQueue.getIndex() + 1);
        // FlipPipe: Move to end is the one-step version of repeated
        // Move down; hidden for the playing track and the one
        // already last.
        popupMenu.getMenu().findItem(R.id.menu_item_move_to_end)
                .setVisible(queueIndex >= 0
                        && queueIndex != playQueue.getIndex()
                        && queueIndex != playQueue.size() - 1);
        // FlipPipe: Move to start is the one-step version of
        // repeated Move up; hidden for the playing track and the
        // one already first.
        popupMenu.getMenu().findItem(R.id.menu_item_move_to_start)
                .setVisible(queueIndex >= 0
                        && queueIndex != playQueue.getIndex()
                        && queueIndex != 0);
        popupMenu.getMenu().findItem(R.id.menu_item_move_up)
                .setVisible(allowReorder && queueIndex > 0);
        popupMenu.getMenu().findItem(R.id.menu_item_move_down)
                .setVisible(allowReorder && queueIndex >= 0 && queueIndex < playQueue.size() - 1);

        popupMenu.setOnMenuItemClickListener(menuItem -> {
            final int itemId = menuItem.getItemId();
            if (itemId == R.id.menu_item_play_next) {
                final int index = playQueue.indexOf(item);
                if (playQueue.moveToPlayNext(index)) {
                    KeyHelper.focusClampedItem(recyclerView, playQueue.getIndex() + 1,
                            playQueue.size(), emptyFallback);
                }
                return true;
            } else if (itemId == R.id.menu_item_move_to_end) {
                final int index = playQueue.indexOf(item);
                if (playQueue.moveToEnd(index)) {
                    KeyHelper.focusClampedItem(recyclerView, playQueue.size() - 1,
                            playQueue.size(), emptyFallback);
                }
                return true;
            } else if (itemId == R.id.menu_item_move_to_start) {
                final int index = playQueue.indexOf(item);
                if (playQueue.moveToStart(index)) {
                    KeyHelper.focusClampedItem(recyclerView, 0,
                            playQueue.size(), emptyFallback);
                }
                return true;
            } else if (itemId == R.id.menu_item_queue_again) {
                // FlipPipe: queue a fresh copy at the end so the track
                // plays again later; the copy lands out of sight on a
                // long queue, so confirm with the usual toast.
                if (playQueue.queueAgain(playQueue.indexOf(item))) {
                    Toast.makeText(context, R.string.enqueued,
                            Toast.LENGTH_SHORT).show();
                }
                return true;
            } else if (itemId == R.id.menu_item_queue_again_next) {
                // FlipPipe: same fresh copy, but right after the
                // playing track; on the playing track itself this is
                // a one-pick repeat.
                if (playQueue.queueAgainNext(playQueue.indexOf(item))) {
                    Toast.makeText(context, R.string.enqueued_next,
                            Toast.LENGTH_SHORT).show();
                }
                return true;
            } else if (itemId == R.id.menu_item_move_up) {
                final int index = playQueue.indexOf(item);
                if (index > 0) {
                    playQueue.move(index, index - 1);
                    KeyHelper.focusClampedItem(recyclerView, index - 1,
                            playQueue.size(), emptyFallback);
                }
                return true;
            } else if (itemId == R.id.menu_item_move_down) {
                final int index = playQueue.indexOf(item);
                if (index >= 0 && index < playQueue.size() - 1) {
                    playQueue.move(index, index + 1);
                    KeyHelper.focusClampedItem(recyclerView, index + 1,
                            playQueue.size(), emptyFallback);
                }
                return true;
            } else if (itemId == R.id.menu_item_remove) {
                final int index = playQueue.indexOf(item);
                if (index != -1) {
                    playQueue.remove(index);
                    KeyHelper.focusClampedItem(recyclerView, index,
                            playQueue.size(), emptyFallback);
                }
                return true;
            } else if (itemId == R.id.menu_item_details) {
                // playQueue is null since we don't want any queue change
                NavigationHelper.openVideoDetail(context, item.getServiceId(),
                        item.getUrl(), item.getTitle(), null,
                        false);
                return true;
            } else if (itemId == R.id.menu_item_toggle_favorite) {
                toggleFavorite(context, new StreamEntity(item));
                return true;
            } else if (itemId == R.id.menu_item_append_playlist) {
                PlaylistDialog.createCorrespondingDialog(
                        context,
                        List.of(new StreamEntity(item)),
                        dialog -> dialog.show(
                                fragmentManager,
                                "QueueItemMenuUtil@append_playlist"
                        )
                );

                return true;
            } else if (itemId == R.id.menu_item_channel_details) {
                SparseItemUtil.fetchUploaderUrlIfSparse(context, item.getServiceId(),
                        item.getUrl(), item.getUploaderUrl(),
                        // An intent must be used here.
                        // Opening with FragmentManager transactions is not working,
                        // as PlayQueueActivity doesn't use fragments.
                        uploaderUrl -> NavigationHelper.openChannelFragmentUsingIntent(
                                context, item.getServiceId(), uploaderUrl, item.getUploader()
                        ));
                return true;
            } else if (itemId == R.id.menu_item_share) {
                shareText(context, item.getTitle(), item.getUrl(),
                        item.getThumbnails());
                return true;
            } else if (itemId == R.id.menu_item_download) {
                fetchStreamInfoAndSaveToDatabase(context, item.getServiceId(), item.getUrl(),
                        info -> {
                            final DownloadDialog downloadDialog = new DownloadDialog(context,
                                    info);
                            downloadDialog.show(fragmentManager, "downloadDialog");
                        });
                return true;
            }
            return false;
        });

        popupMenu.show();
    }
}

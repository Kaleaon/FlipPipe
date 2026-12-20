package org.schabi.newpipe.player.mediasource;

import android.os.Handler;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.exoplayer2.source.ConcatenatingMediaSource;
import com.google.android.exoplayer2.source.ShuffleOrder;

import org.schabi.newpipe.player.mediaitem.MediaItemTag;

import java.util.Collections;

public class ManagedMediaSourcePlaylist {
    @NonNull
    private final ConcatenatingMediaSource internalSource;

    public ManagedMediaSourcePlaylist() {
        internalSource = new ConcatenatingMediaSource(/*isPlaylistAtomic=*/false,
                new ShuffleOrder.UnshuffledShuffleOrder(0));
    }

    /*//////////////////////////////////////////////////////////////////////////
    // MediaSource Delegations
    //////////////////////////////////////////////////////////////////////////*/

    public int size() {
        return internalSource.getSize();
    }

    /**
     * Returns the {@link ManagedMediaSource} at the given index of the playlist.
     * If the index is invalid, then null is returned.
     *
     * @param index index of {@link ManagedMediaSource} to get from the playlist
     * @return the {@link ManagedMediaSource} at the given index of the playlist
     */
    @Nullable
    public ManagedMediaSource get(final int index) {
        if (index < 0 || index >= size()) {
            return null;
        }

        return MediaItemTag
                .from(internalSource.getMediaSource(index).getMediaItem())
                .flatMap(tag -> tag.getMaybeExtras(ManagedMediaSource.class))
                .orElse(null);
    }

    @NonNull
    public ConcatenatingMediaSource getParentMediaSource() {
        return internalSource;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Playlist Manipulation
    //////////////////////////////////////////////////////////////////////////*/

    /**
     * Expands the {@link ConcatenatingMediaSource} by appending it with a
     * {@link PlaceholderMediaSource}.
     *
     * @see #append(ManagedMediaSource)
     */
    public synchronized void expand() {
        append(PlaceholderMediaSource.COPY);
    }

    /**
     * Appends a {@link ManagedMediaSource} to the end of {@link ConcatenatingMediaSource}.
     *
     * @see ConcatenatingMediaSource#addMediaSource
     * @param source {@link ManagedMediaSource} to append
     */
    public synchronized void append(@NonNull final ManagedMediaSource source) {
        internalSource.addMediaSource(source);
    }

    /**
     * Removes a {@link ManagedMediaSource} from {@link ConcatenatingMediaSource}
     * at the given index. If this index is out of bound, then the removal is ignored.
     *
     * @see ConcatenatingMediaSource#removeMediaSource(int)
     * @param index of {@link ManagedMediaSource} to be removed
     */
    public synchronized void remove(final int index) {
        if (index < 0 || index > internalSource.getSize()) {
            return;
        }

        internalSource.removeMediaSource(index);
    }

    /**
     * Moves a {@link ManagedMediaSource} in {@link ConcatenatingMediaSource}
     * from the given source index to the target index. If either index is out of bound,
     * then the call is ignored.
     *
     * @see ConcatenatingMediaSource#moveMediaSource(int, int)
     * @param source original index of {@link ManagedMediaSource}
     * @param target new index of {@link ManagedMediaSource}
     */
    public synchronized void move(final int source, final int target) {
        if (source < 0 || target < 0 || source == target) {
            return;
        }
        if (source >= internalSource.getSize() || target >= internalSource.getSize()) {
            return;
        }

        internalSource.moveMediaSource(source, target);
    }

    /**
     * Inserts {@code count} {@link PlaceholderMediaSource} entries at {@code index}
     * in a single {@link ConcatenatingMediaSource#addMediaSources} call, leaving
     * existing {@link ManagedMediaSource} entries (including the playing source) untouched.
     *
     * @param index insertion index in the playlist
     * @param count number of placeholders to insert
     */
    public synchronized void insertPlaceholders(final int index, final int count) {
        if (count <= 0) {
            return;
        }
        final int clampedIndex = Math.max(0, Math.min(index, internalSource.getSize()));
        internalSource.addMediaSources(clampedIndex,
                Collections.nCopies(count, PlaceholderMediaSource.COPY));
    }

    /**
     * Resizes {@link ConcatenatingMediaSource} around the currently playing item so its
     * index shifts from {@code oldSelectedIndex} to {@code newSelectedIndex} and the total
     * playlist size becomes {@code newSize}, without ever removing or moving the playing
     * {@link ManagedMediaSource}.
     *
     * @param oldSelectedIndex previous index of the currently playing item
     * @param newSelectedIndex new index of the currently playing item
     * @param newSize          target size of the playlist
     */
    public synchronized void resizeAroundCurrent(final int oldSelectedIndex,
                                                 final int newSelectedIndex,
                                                 final int newSize) {
        final int oldSize = internalSource.getSize();
        if (newSize <= 0) {
            if (oldSize > 0) {
                internalSource.removeMediaSourceRange(0, oldSize);
            }
            return;
        }
        if (oldSize == 0) {
            insertPlaceholders(0, newSize);
            return;
        }

        final int clampedOldIndex = Math.max(0, Math.min(oldSelectedIndex, oldSize - 1));
        final int clampedNewIndex = Math.max(0, Math.min(newSelectedIndex, newSize - 1));

        if (clampedOldIndex > clampedNewIndex) {
            internalSource.removeMediaSourceRange(0, clampedOldIndex - clampedNewIndex);
        } else if (clampedNewIndex > clampedOldIndex) {
            insertPlaceholders(0, clampedNewIndex - clampedOldIndex);
        }

        final int currentSize = internalSource.getSize();
        if (currentSize > newSize) {
            internalSource.removeMediaSourceRange(newSize, currentSize);
        } else if (currentSize < newSize) {
            insertPlaceholders(clampedNewIndex + 1, newSize - currentSize);
        }
    }

    /**
     * Invalidates the {@link ManagedMediaSource} at the given index by replacing it
     * with a {@link PlaceholderMediaSource}.
     *
     * @see #update(int, ManagedMediaSource, Handler, Runnable)
     * @param index            index of {@link ManagedMediaSource} to invalidate
     * @param handler          the {@link Handler} to run {@code finalizingAction}
     * @param finalizingAction a {@link Runnable} which is executed immediately
     *                         after the media source has been removed from the playlist
     */
    public synchronized void invalidate(final int index,
                                        @Nullable final Handler handler,
                                        @Nullable final Runnable finalizingAction) {
        if (get(index) == PlaceholderMediaSource.COPY) {
            return;
        }
        update(index, PlaceholderMediaSource.COPY, handler, finalizingAction);
    }

    /**
     * Updates the {@link ManagedMediaSource} in {@link ConcatenatingMediaSource}
     * at the given index with a given {@link ManagedMediaSource}.
     *
     * @see #update(int, ManagedMediaSource, Handler, Runnable)
     * @param index  index of {@link ManagedMediaSource} to update
     * @param source new {@link ManagedMediaSource} to use
     */
    public synchronized void update(final int index, @NonNull final ManagedMediaSource source) {
        update(index, source, null, /*doNothing=*/null);
    }

    /**
     * Updates the {@link ManagedMediaSource} in {@link ConcatenatingMediaSource}
     * at the given index with a given {@link ManagedMediaSource}. If the index is out of bound,
     * then the replacement is ignored.
     *
     * @see ConcatenatingMediaSource#addMediaSource
     * @see ConcatenatingMediaSource#removeMediaSource(int, Handler, Runnable)
     * @param index            index of {@link ManagedMediaSource} to update
     * @param source           new {@link ManagedMediaSource} to use
     * @param handler          the {@link Handler} to run {@code finalizingAction}
     * @param finalizingAction a {@link Runnable} which is executed immediately
     *                         after the media source has been removed from the playlist
     */
    public synchronized void update(final int index, @NonNull final ManagedMediaSource source,
                                    @Nullable final Handler handler,
                                    @Nullable final Runnable finalizingAction) {
        if (index < 0 || index >= internalSource.getSize()) {
            return;
        }

        // Add and remove are sequential on the same thread, therefore here, the exoplayer
        // message queue must receive and process add before remove, effectively treating them
        // as atomic.

        // Since the finalizing action occurs strictly after the timeline has completed
        // all its changes on the playback thread, thus, it is possible, in the meantime,
        // other calls that modifies the playlist media source occur in between. This makes
        // it unsafe to call remove as the finalizing action of add.
        internalSource.addMediaSource(index + 1, source);

        // Because of the above race condition, it is thus only safe to synchronize the player
        // in the finalizing action AFTER the removal is complete and the timeline has changed.
        internalSource.removeMediaSource(index, handler, finalizingAction);
    }
}

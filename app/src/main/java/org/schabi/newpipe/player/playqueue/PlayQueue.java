package org.schabi.newpipe.player.playqueue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.MainActivity;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.AppendEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.ErrorEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.InitEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.MoveEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.RecoveryEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.RemoveEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.ReorderEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.SelectEvent;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.subjects.PublishSubject;

/**
 * PlayQueue is responsible for keeping track of a list of streams and the index of
 * the stream that should be currently playing.
 * <p>
 * This class contains basic manipulation of a playlist while also functions as a
 * message bus, providing all listeners with new updates to the play queue.
 * </p>
 * <p>
 * This class can be serialized for passing intents, but in order to start the
 * message bus, it must be initialized.
 * </p>
 */
public abstract class PlayQueue implements Serializable {
    public static final boolean DEBUG = MainActivity.DEBUG;
    @NonNull
    private final AtomicInteger queueIndex;
    private final List<PlayQueueItem> history = new ArrayList<>();

    private List<PlayQueueItem> backup;
    private List<PlayQueueItem> streams;

    private transient PublishSubject<PlayQueueEvent> eventBroadcast;
    private transient Flowable<PlayQueueEvent> broadcastReceiver;
    private transient boolean disposed = false;

    PlayQueue(final int index, final List<PlayQueueItem> startWith) {
        streams = new ArrayList<>(startWith);

        if (streams.size() > index) {
            history.add(streams.get(index));
        }

        queueIndex = new AtomicInteger(index);
    }

    protected PlayQueue(@NonNull final PlayQueue source) {
        synchronized (source) {
            final IdentityHashMap<PlayQueueItem, PlayQueueItem> itemMap =
                    new IdentityHashMap<>(source.streams.size());
            this.queueIndex = new AtomicInteger(source.queueIndex.get());
            this.streams = copyItemList(source.streams, itemMap);
            this.backup = source.backup != null
                    ? copyItemList(source.backup, itemMap) : null;
            this.history.addAll(copyItemList(source.history, itemMap));
        }
    }

    @NonNull
    private static List<PlayQueueItem> copyItemList(
            @NonNull final List<PlayQueueItem> sourceList,
            @NonNull final IdentityHashMap<PlayQueueItem, PlayQueueItem> itemMap) {
        final List<PlayQueueItem> copied = new ArrayList<>(sourceList.size());
        for (final PlayQueueItem item : sourceList) {
            if (item == null) {
                copied.add(null);
            } else {
                copied.add(itemMap.computeIfAbsent(item, PlayQueueItem::snapshotCopy));
            }
        }
        return copied;
    }

    @NonNull
    public abstract PlayQueue snapshotCopy();

    /*//////////////////////////////////////////////////////////////////////////
    // Playlist actions
    //////////////////////////////////////////////////////////////////////////*/

    /**
     * Initializes the play queue message buses.
     * <p>
     * Also starts a self reporter for logging if debug mode is enabled.
     * </p>
     */
    public void init() {
        eventBroadcast = PublishSubject.create();

        broadcastReceiver = eventBroadcast.toFlowable(BackpressureStrategy.BUFFER)
                .observeOn(AndroidSchedulers.mainThread())
                .startWithItem(new InitEvent());
    }

    /**
     * Dispose the play queue by stopping all message buses.
     */
    public void dispose() {
        if (eventBroadcast != null) {
            eventBroadcast.onComplete();
        }

        eventBroadcast = null;
        broadcastReceiver = null;
        disposed = true;
    }

    /**
     * Checks if the queue is complete.
     * <p>
     * A queue is complete if it has loaded all items in an external playlist
     * single stream or local queues are always complete.
     * </p>
     *
     * @return whether the queue is complete
     */
    public abstract boolean isComplete();

    /**
     * Load partial queue in the background, does nothing if the queue is complete.
     */
    public abstract void fetch();

    /*//////////////////////////////////////////////////////////////////////////
    // Readonly ops
    //////////////////////////////////////////////////////////////////////////*/

    /**
     * @return the current index that should be played
     */
    public int getIndex() {
        return queueIndex.get();
    }

    /**
     * Changes the current playing index to a new index.
     * <p>
     * This method is guarded using in a circular manner for index exceeding the play queue size.
     * </p>
     * <p>
     * Will emit a {@link SelectEvent} if the index is not the current playing index.
     * </p>
     *
     * @param index the index to be set
     */
    public synchronized void setIndex(final int index) {
        final int oldIndex = getIndex();

        final int newIndex;

        if (index < 0) {
            newIndex = 0;
        } else if (index < streams.size()) {
            // Regular assignment for index in bounds
            newIndex = index;
        } else if (streams.isEmpty()) {
            // Out of bounds from here on
            // Need to check if stream is empty to prevent arithmetic error and negative index
            newIndex = 0;
        } else if (isComplete()) {
            // Circular indexing
            newIndex = index % streams.size();
        } else {
            // Index of last element
            newIndex = streams.size() - 1;
        }

        queueIndex.set(newIndex);

        if (oldIndex != newIndex) {
            history.add(streams.get(newIndex));
        }

        /*
        TODO: Documentation states that a SelectEvent will only be emitted if the new index is...
        different from the old one but this is emitted regardless? Not sure what this what it does
        exactly so I won't touch it
         */
        broadcast(new SelectEvent(oldIndex, newIndex));
    }

    /**
     * @return the current item that should be played, or null if the queue is empty
     */
    @Nullable
    public PlayQueueItem getItem() {
        return getItem(getIndex());
    }

    /**
     * @param index the index of the item to return
     * @return the item at the given index, or null if the index is out of bounds
     */
    @Nullable
    public PlayQueueItem getItem(final int index) {
        if (index < 0 || index >= streams.size()) {
            return null;
        }
        return streams.get(index);
    }

    /**
     * Returns the index of the given item using referential equality.
     * May be null despite play queue contains identical item.
     *
     * @param item the item to find the index of
     * @return the index of the given item
     */
    public int indexOf(@NonNull final PlayQueueItem item) {
        return streams.indexOf(item);
    }

    /**
     * @return the current size of play queue.
     */
    public int size() {
        return streams.size();
    }

    /**
     * Checks if the play queue is empty.
     *
     * @return whether the play queue is empty
     */
    public boolean isEmpty() {
        return streams.isEmpty();
    }

    /**
     * Determines if the current play queue is shuffled.
     *
     * @return whether the play queue is shuffled
     */
    public boolean isShuffled() {
        return backup != null;
    }

    /**
     * @return an immutable view of the play queue
     */
    @NonNull
    public List<PlayQueueItem> getStreams() {
        return Collections.unmodifiableList(streams);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Write ops
    //////////////////////////////////////////////////////////////////////////*/

    /**
     * Returns the play queue's update broadcast.
     * May be null if the play queue message bus is not initialized.
     *
     * @return the play queue's update broadcast
     */
    @Nullable
    public Flowable<PlayQueueEvent> getBroadcastReceiver() {
        return broadcastReceiver;
    }

    /**
     * Changes the current playing index by an offset amount.
     * <p>
     * Will emit a {@link SelectEvent} if offset is non-zero.
     * </p>
     *
     * @param offset the offset relative to the current index
     */
    public synchronized void offsetIndex(final int offset) {
        setIndex(getIndex() + offset);
    }

    /**
     * Notifies that a change has occurred.
     */
    public synchronized void notifyChange() {
        broadcast(new AppendEvent(0));
    }

    /**
     * Appends the given {@link PlayQueueItem}s to the current play queue.
     * <p>
     * If the play queue is shuffled, then append the items to the backup queue as is and
     * append the shuffle items to the play queue.
     * </p>
     * <p>
     * Will emit a {@link AppendEvent} on any given context.
     * </p>
     *
     * @param items {@link PlayQueueItem}s to append
     */
    public synchronized void append(@NonNull final List<PlayQueueItem> items) {
        final List<PlayQueueItem> itemList = new ArrayList<>(items);

        if (isShuffled()) {
            backup.addAll(itemList);
            Collections.shuffle(itemList);
        }
        if (!streams.isEmpty() && streams.get(streams.size() - 1).isAutoQueued()
                && !itemList.get(0).isAutoQueued()) {
            streams.remove(streams.size() - 1);
        }
        streams.addAll(itemList);

        broadcast(new AppendEvent(itemList.size()));
    }

    /**
     * Add the given item after the current stream.
     *
     * @param item item to add.
     * @param skipIfSame if set, skip adding if the next stream is the same stream.
     */
    public void enqueueNext(@NonNull final PlayQueueItem item, final boolean skipIfSame) {
        final int currentIndex = getIndex();
        // if the next item is the same item as the one we want to enqueue, skip if flag is true
        if (skipIfSame && item.isSameItem(getItem(currentIndex + 1))) {
            return;
        }
        append(List.of(item));
        move(size() - 1, currentIndex + 1);
    }

    /**
     * Add the given items, in order, after the current stream.
     * FlipPipe: enqueue-next for a whole playlist; the single-item
     * variant would silently drop every track after the first.
     *
     * @param items items to add
     */
    public void enqueueNext(@NonNull final List<PlayQueueItem> items) {
        if (items.isEmpty()) {
            return;
        }
        final int currentIndex = getIndex();
        append(items);
        // The appended block is the last items.size() entries; move it
        // behind the current stream one entry at a time, in order.
        for (int i = 0; i < items.size(); i++) {
            move(size() - items.size() + i, currentIndex + 1 + i);
        }
    }

    /**
     * Removes the item at the given index from the play queue.
     * <p>
     * The current playing index will decrement if it is greater than the index being removed.
     * On cases where the current playing index exceeds the playlist range, it is set to 0.
     * </p>
     * <p>
     * Will emit a {@link RemoveEvent} if the index is within the play queue index range.
     * </p>
     *
     * @param index the index of the item to remove
     */
    public synchronized void remove(final int index) {
        if (index >= streams.size() || index < 0) {
            return;
        }
        removeInternal(index);
        broadcast(new RemoveEvent(index, getIndex()));
    }

    /**
     * Removes every item except the currently playing one, which stays
     * playing and becomes the only item in the queue. FlipPipe: after
     * enqueueing a whole list, clearing it again meant pressing Del on
     * every track but one. Each removal emits its own {@link RemoveEvent},
     * exactly as removing the items one by one would, so the media
     * source playlist and the queue list stay in sync.
     */
    public synchronized void removeAllExceptCurrent() {
        if (size() <= 1) {
            return;
        }
        for (int i = size() - 1; i > getIndex(); i--) {
            remove(i);
        }
        while (getIndex() > 0) {
            remove(0);
        }
        // The one-by-one removals leave duplicate current entries in
        // the history; previous() must not "go back" to the same track.
        history.clear();
        if (getItem() != null) {
            history.add(getItem());
        }
    }

    /**
     * Removes duplicate items, keeping the first copy of each stream.
     * FlipPipe: enqueueing whole lists that overlap (a channel after
     * its playlist, the feed twice) filled the queue with repeats, and
     * removing them meant pressing Del on every repeat. The currently
     * playing copy is always the one kept for its stream, even when an
     * earlier copy exists, so playback is never interrupted. Each
     * removal emits its own {@link RemoveEvent}, exactly as removing
     * the items one by one would.
     *
     * @return how many duplicate items were removed
     */
    public synchronized int removeDuplicates() {
        if (size() <= 1) {
            return 0;
        }
        final int currentIndex = getIndex();
        final PlayQueueItem current = getItem();
        final Set<String> seen = new HashSet<>();
        if (current != null) {
            seen.add(current.getServiceId() + "\n" + current.getUrl());
        }
        final List<Integer> duplicates = new ArrayList<>();
        for (int i = 0; i < size(); i++) {
            if (i == currentIndex) {
                continue;
            }
            final PlayQueueItem item = streams.get(i);
            if (!seen.add(item.getServiceId() + "\n" + item.getUrl())) {
                duplicates.add(i);
            }
        }
        for (int i = duplicates.size() - 1; i >= 0; i--) {
            remove(duplicates.get(i));
        }
        if (!duplicates.isEmpty()) {
            // Each one-by-one removal appends the current item to the
            // history again; collapse those repeats so previous()
            // does not "go back" to the track already playing.
            final List<PlayQueueItem> collapsed = new ArrayList<>();
            for (final PlayQueueItem item : history) {
                if (collapsed.isEmpty()
                        || collapsed.get(collapsed.size() - 1) != item) {
                    collapsed.add(item);
                }
            }
            history.clear();
            history.addAll(collapsed);
        }
        return duplicates.size();
    }

    /**
     * Removes every item before the currently playing one, keeping the
     * current track and everything after it. FlipPipe: after playing
     * through part of a long queue, the already-played tracks sat above
     * the current one and removing them meant pressing Del on each.
     * Safe while the queue is still fetching: fetched tracks append
     * after the current one, never before it. Each removal emits its
     * own {@link RemoveEvent}, exactly as removing the items one by
     * one would.
     *
     * @return how many played items were removed
     */
    public synchronized int removePlayed() {
        final int played = getIndex();
        if (played <= 0) {
            return 0;
        }
        while (getIndex() > 0) {
            remove(0);
        }
        // The one-by-one removals leave duplicate current entries in
        // the history; previous() must not "go back" to a removed
        // track or to the track already playing.
        history.clear();
        if (getItem() != null) {
            history.add(getItem());
        }
        return played;
    }

    /**
     * Removes every item after the currently playing one, keeping the
     * played items and the current track. FlipPipe: ending playback
     * after this track meant pressing Del on every upcoming track, or
     * clearing the whole queue and losing the played history Previous
     * walks back through. Each removal emits its own
     * {@link RemoveEvent}, exactly as removing the items one by one
     * would.
     *
     * @return how many upcoming items were removed
     */
    public synchronized int removeUpcoming() {
        final int upcoming = size() - getIndex() - 1;
        if (upcoming <= 0) {
            return 0;
        }
        for (int i = size() - 1; i > getIndex(); i--) {
            remove(i);
        }
        // Each one-by-one removal appends the current item to the
        // history again; collapse those repeats so previous() goes
        // back to the last played track, not the one already playing.
        final List<PlayQueueItem> collapsed = new ArrayList<>();
        for (final PlayQueueItem item : history) {
            if (collapsed.isEmpty()
                    || collapsed.get(collapsed.size() - 1) != item) {
                collapsed.add(item);
            }
        }
        history.clear();
        history.addAll(collapsed);
        return upcoming;
    }

    /**
     * Removes every short item (under a minute) except the currently
     * playing one. FlipPipe: queueing a whole channel or playlist
     * mixes shorts, intros and interludes in with the music, and
     * removing them meant pressing Del on each one. Tracks with
     * unknown duration (live streams report none) are kept, and the
     * playing track is never removed, so playback is not
     * interrupted. Each removal emits its own {@link RemoveEvent},
     * exactly as removing the items one by one would.
     *
     * @return how many short items were removed
     */
    public synchronized int removeShortTracks() {
        if (size() <= 1) {
            return 0;
        }
        final int currentIndex = getIndex();
        final List<Integer> shortTracks = new ArrayList<>();
        for (int i = 0; i < size(); i++) {
            if (i == currentIndex) {
                continue;
            }
            final long duration = streams.get(i).getDuration();
            if (duration > 0 && duration < 60) {
                shortTracks.add(i);
            }
        }
        for (int i = shortTracks.size() - 1; i >= 0; i--) {
            remove(shortTracks.get(i));
        }
        if (!shortTracks.isEmpty()) {
            // Each one-by-one removal appends the current item to the
            // history again; collapse those repeats so previous()
            // does not "go back" to the track already playing.
            final List<PlayQueueItem> collapsed = new ArrayList<>();
            for (final PlayQueueItem item : history) {
                if (collapsed.isEmpty()
                        || collapsed.get(collapsed.size() - 1) != item) {
                    collapsed.add(item);
                }
            }
            history.clear();
            history.addAll(collapsed);
        }
        return shortTracks.size();
    }

    /**
     * Removes every long item (over ten minutes) except the
     * currently playing one. FlipPipe: queueing a whole channel or
     * playlist mixes compilations, podcasts and full-album uploads
     * in with the songs, and removing them meant pressing Del on
     * each one. Tracks with unknown duration (live streams report
     * none) are kept, and the playing track is never removed, so
     * playback is not interrupted. Each removal emits its own
     * {@link RemoveEvent}, exactly as removing the items one by
     * one would.
     *
     * @return how many long items were removed
     */
    public synchronized int removeLongTracks() {
        if (size() <= 1) {
            return 0;
        }
        final int currentIndex = getIndex();
        final List<Integer> longTracks = new ArrayList<>();
        for (int i = 0; i < size(); i++) {
            if (i == currentIndex) {
                continue;
            }
            final long duration = streams.get(i).getDuration();
            if (duration > 600) {
                longTracks.add(i);
            }
        }
        for (int i = longTracks.size() - 1; i >= 0; i--) {
            remove(longTracks.get(i));
        }
        if (!longTracks.isEmpty()) {
            // Each one-by-one removal appends the current item to the
            // history again; collapse those repeats so previous()
            // does not "go back" to the track already playing.
            final List<PlayQueueItem> collapsed = new ArrayList<>();
            for (final PlayQueueItem item : history) {
                if (collapsed.isEmpty()
                        || collapsed.get(collapsed.size() - 1) != item) {
                    collapsed.add(item);
                }
            }
            history.clear();
            history.addAll(collapsed);
        }
        return longTracks.size();
    }

    /**
     * Removes every item with unknown duration (live streams report
     * none) except the currently playing one. FlipPipe: queueing a
     * whole channel mixes live streams in with the songs, and a live
     * stream reached in a music queue never ends; removing them
     * meant pressing Del on each one. The playing track is never
     * removed, so playback is not interrupted. Each removal emits
     * its own {@link RemoveEvent}, exactly as removing the items
     * one by one would.
     *
     * @return how many live items were removed
     */
    public synchronized int removeLiveTracks() {
        if (size() <= 1) {
            return 0;
        }
        final int currentIndex = getIndex();
        final List<Integer> liveTracks = new ArrayList<>();
        for (int i = 0; i < size(); i++) {
            if (i == currentIndex) {
                continue;
            }
            if (streams.get(i).getDuration() <= 0) {
                liveTracks.add(i);
            }
        }
        for (int i = liveTracks.size() - 1; i >= 0; i--) {
            remove(liveTracks.get(i));
        }
        if (!liveTracks.isEmpty()) {
            // Each one-by-one removal appends the current item to the
            // history again; collapse those repeats so previous()
            // does not "go back" to the track already playing.
            final List<PlayQueueItem> collapsed = new ArrayList<>();
            for (final PlayQueueItem item : history) {
                if (collapsed.isEmpty()
                        || collapsed.get(collapsed.size() - 1) != item) {
                    collapsed.add(item);
                }
            }
            history.clear();
            history.addAll(collapsed);
        }
        return liveTracks.size();
    }

    /**
     * Removes every item by a different artist (uploader) than the
     * currently playing one, keeping that artist's tracks and the
     * playing track. FlipPipe: queueing a mixed playlist or search
     * results and then wanting only the artist now playing meant
     * pressing Del on every other track. Artists match by uploader
     * URL when both tracks have one, otherwise by name
     * case-insensitively; when the playing track's artist is
     * unknown nothing is removed, since there is no artist to keep.
     * Each removal emits its own {@link RemoveEvent}, exactly as
     * removing the items one by one would.
     *
     * @return how many items by other artists were removed
     */
    public synchronized int keepOnlyCurrentArtist() {
        if (size() <= 1 || getItem() == null) {
            return 0;
        }
        final PlayQueueItem current = getItem();
        final String currentUrl = current.getUploaderUrl();
        final boolean hasUrl = currentUrl != null && !currentUrl.isEmpty();
        final String currentName = current.getUploader();
        if (!hasUrl && currentName.isEmpty()) {
            return 0;
        }
        final int currentIndex = getIndex();
        final List<Integer> otherArtists = new ArrayList<>();
        for (int i = 0; i < size(); i++) {
            if (i == currentIndex) {
                continue;
            }
            final PlayQueueItem item = streams.get(i);
            final String itemUrl = item.getUploaderUrl();
            final boolean sameArtist;
            if (hasUrl && itemUrl != null && !itemUrl.isEmpty()) {
                sameArtist = currentUrl.equals(itemUrl);
            } else {
                sameArtist = !currentName.isEmpty()
                        && currentName.equalsIgnoreCase(item.getUploader());
            }
            if (!sameArtist) {
                otherArtists.add(i);
            }
        }
        for (int i = otherArtists.size() - 1; i >= 0; i--) {
            remove(otherArtists.get(i));
        }
        if (!otherArtists.isEmpty()) {
            // Each one-by-one removal appends the current item to the
            // history again; collapse those repeats so previous()
            // does not "go back" to the track already playing.
            final List<PlayQueueItem> collapsed = new ArrayList<>();
            for (final PlayQueueItem item : history) {
                if (collapsed.isEmpty()
                        || collapsed.get(collapsed.size() - 1) != item) {
                    collapsed.add(item);
                }
            }
            history.clear();
            history.addAll(collapsed);
        }
        return otherArtists.size();
    }

    /**
     * Removes every other item by the same artist (uploader) as the
     * currently playing one, which keeps playing. FlipPipe: the
     * inverse of {@link #keepOnlyCurrentArtist()} - in a mixed queue,
     * hearing enough of one artist meant pressing Del on each of
     * their remaining tracks. Artists match by uploader URL when
     * both tracks have one, otherwise by name case-insensitively;
     * when the playing track's artist is unknown nothing is removed,
     * since there is no artist to remove. Each removal emits its own
     * {@link RemoveEvent}, exactly as removing the items one by one
     * would.
     *
     * @return how many items by the current artist were removed
     */
    public synchronized int removeCurrentArtist() {
        if (size() <= 1 || getItem() == null) {
            return 0;
        }
        final PlayQueueItem current = getItem();
        final String currentUrl = current.getUploaderUrl();
        final boolean hasUrl = currentUrl != null && !currentUrl.isEmpty();
        final String currentName = current.getUploader();
        if (!hasUrl && currentName.isEmpty()) {
            return 0;
        }
        final int currentIndex = getIndex();
        final List<Integer> sameArtist = new ArrayList<>();
        for (int i = 0; i < size(); i++) {
            if (i == currentIndex) {
                continue;
            }
            final PlayQueueItem item = streams.get(i);
            final String itemUrl = item.getUploaderUrl();
            final boolean same;
            if (hasUrl && itemUrl != null && !itemUrl.isEmpty()) {
                same = currentUrl.equals(itemUrl);
            } else {
                same = !currentName.isEmpty()
                        && currentName.equalsIgnoreCase(item.getUploader());
            }
            if (same) {
                sameArtist.add(i);
            }
        }
        for (int i = sameArtist.size() - 1; i >= 0; i--) {
            remove(sameArtist.get(i));
        }
        if (!sameArtist.isEmpty()) {
            // Each one-by-one removal appends the current item to the
            // history again; collapse those repeats so previous()
            // does not "go back" to the track already playing.
            final List<PlayQueueItem> collapsed = new ArrayList<>();
            for (final PlayQueueItem item : history) {
                if (collapsed.isEmpty()
                        || collapsed.get(collapsed.size() - 1) != item) {
                    collapsed.add(item);
                }
            }
            history.clear();
            history.addAll(collapsed);
        }
        return sameArtist.size();
    }

    /**
     * Moves every upcoming item by the same artist (uploader) as the
     * currently playing one to play next, in their existing relative
     * order, ahead of the other upcoming items. FlipPipe: in a mixed
     * queue, hearing more of the artist now playing without removing
     * anyone meant Move up on each of their tracks. Played items stay
     * where they are. Artists match by uploader URL when both tracks
     * have one, otherwise by name case-insensitively; when the
     * playing track's artist is unknown nothing moves. Implemented
     * as one {@link #move(int, int)} per misplaced item, so each
     * {@link MoveEvent} keeps the media source playlist and the
     * queue list in sync exactly as manual moves would.
     *
     * @return how many upcoming items by the current artist were
     *         brought next, or 0 when there were none, they were
     *         already next, or the current artist is unknown
     */
    public synchronized int moveCurrentArtistNext() {
        return moveCurrentArtist(true);
    }

    /**
     * Moves every upcoming item by the same artist (uploader) as the
     * currently playing one to the end of the queue, in their
     * existing relative order, behind the other upcoming items.
     * FlipPipe: the inverse of {@link #moveCurrentArtistNext()} - in
     * a mixed queue, hearing the rest before more of the artist now
     * playing, without removing anyone, meant Move down on each of
     * their tracks. Played items stay where they are. Artists match
     * by uploader URL when both tracks have one, otherwise by name
     * case-insensitively; when the playing track's artist is unknown
     * nothing moves. Implemented as one {@link #move(int, int)} per
     * misplaced item, so each {@link MoveEvent} keeps the media
     * source playlist and the queue list in sync exactly as manual
     * moves would.
     *
     * @return how many upcoming items by the current artist were
     *         moved last, or 0 when there were none, they were
     *         already last, or the current artist is unknown
     */
    public synchronized int moveCurrentArtistLast() {
        return moveCurrentArtist(false);
    }

    /**
     * Shared core of {@link #moveCurrentArtistNext()} and
     * {@link #moveCurrentArtistLast()}.
     *
     * @param next true to bring the current artist's upcoming items
     *             next, false to move them last
     * @return how many upcoming items by the current artist moved,
     *         or 0 when none needed to
     */
    private synchronized int moveCurrentArtist(final boolean next) {
        final int start = getIndex() + 1;
        if (size() - start <= 1 || getItem() == null) {
            return 0;
        }
        final PlayQueueItem current = getItem();
        final String currentUrl = current.getUploaderUrl();
        final boolean hasUrl = currentUrl != null && !currentUrl.isEmpty();
        final String currentName = current.getUploader();
        if (!hasUrl && currentName.isEmpty()) {
            return 0;
        }
        final List<PlayQueueItem> wanted = new ArrayList<>();
        final List<PlayQueueItem> others = new ArrayList<>();
        for (int i = start; i < size(); i++) {
            final PlayQueueItem item = streams.get(i);
            final String itemUrl = item.getUploaderUrl();
            final boolean same;
            if (hasUrl && itemUrl != null && !itemUrl.isEmpty()) {
                same = currentUrl.equals(itemUrl);
            } else {
                same = !currentName.isEmpty()
                        && currentName.equalsIgnoreCase(item.getUploader());
            }
            (same ? wanted : others).add(item);
        }
        if (wanted.isEmpty() || others.isEmpty()) {
            return 0;
        }
        final List<PlayQueueItem> ordered =
                new ArrayList<>(next ? wanted : others);
        ordered.addAll(next ? others : wanted);
        boolean alreadyOrdered = true;
        for (int i = 0; i < ordered.size(); i++) {
            if (streams.get(start + i) != ordered.get(i)) {
                alreadyOrdered = false;
                break;
            }
        }
        if (alreadyOrdered) {
            return 0;
        }
        for (int i = 0; i < ordered.size(); i++) {
            final PlayQueueItem item = ordered.get(i);
            int at = start + i;
            while (streams.get(at) != item) {
                at++;
            }
            if (at != start + i) {
                move(at, start + i);
            }
        }
        return wanted.size();
    }

    /**
     * Reverses the order of the items after the currently playing one,
     * which keeps playing where it is. FlipPipe: a newest-first
     * playlist or channel queued whole plays backwards for a music
     * queue, and reversing it by hand meant Move up/down on every
     * track. Implemented as one {@link #move(int, int)} per item, so
     * each {@link MoveEvent} keeps the media source playlist and the
     * queue list in sync exactly as manual moves would. Reversing
     * again restores the original order.
     *
     * @return how many upcoming items were reversed
     */
    public synchronized int reverseUpcoming() {
        final int upcoming = size() - getIndex() - 1;
        if (upcoming <= 1) {
            return 0;
        }
        for (int i = 0; i < upcoming - 1; i++) {
            move(size() - 1, getIndex() + 1 + i);
        }
        return upcoming;
    }

    /**
     * Sorts the items after the currently playing one by title,
     * case-insensitively, keeping the current and played items where
     * they are. FlipPipe: a channel or playlist queued whole arrives
     * in upload order, and finding a track in it by D-pad means
     * scrolling the whole list; alphabetical upcoming tracks are
     * findable. The sort is stable, so tracks sharing a title keep
     * their relative order. Implemented as one {@link #move(int, int)}
     * per misplaced item, so each {@link MoveEvent} keeps the media
     * source playlist and the queue list in sync exactly as manual
     * moves would.
     *
     * @return how many upcoming items were sorted, or 0 when there
     *         were at most one or they were already in title order
     */
    public synchronized int sortUpcomingByTitle() {
        return sortUpcoming(Comparator.comparing(PlayQueueItem::getTitle,
                String.CASE_INSENSITIVE_ORDER));
    }

    /**
     * Sorts the items after the currently playing one by title in
     * reverse alphabetical order, case-insensitively, keeping the
     * current and played items where they are. FlipPipe: the
     * complement of the A-to-Z sort, for queues whose wanted tracks
     * cluster at the end of the alphabet without scrolling past
     * everything before them. The sort is stable, so tracks sharing
     * a title keep their relative order.
     *
     * @return how many upcoming items were sorted, or 0 when there
     *         were at most one or they were already in reverse
     *         title order
     */
    public synchronized int sortUpcomingByTitleDescending() {
        return sortUpcoming((first, second) -> String.CASE_INSENSITIVE_ORDER
                .compare(second.getTitle(), first.getTitle()));
    }

    /**
     * Sorts the items after the currently playing one by artist
     * (uploader), then by title within each artist, both
     * case-insensitively, keeping the current and played items
     * where they are. FlipPipe: a queue built from several channels
     * interleaves artists in the order tracks were added, and
     * hearing one artist's tracks together meant moving each by
     * hand; this groups them. The sort is stable, so tracks sharing
     * artist and title keep their relative order.
     *
     * @return how many upcoming items were sorted, or 0 when there
     *         were at most one or they were already in artist order
     */
    public synchronized int sortUpcomingByArtist() {
        return sortUpcoming(Comparator
                .comparing(PlayQueueItem::getUploader,
                        Comparator.nullsFirst(
                                String.CASE_INSENSITIVE_ORDER))
                .thenComparing(PlayQueueItem::getTitle,
                        String.CASE_INSENSITIVE_ORDER));
    }

    /**
     * Sorts the items after the currently playing one by artist
     * (uploader) in reverse alphabetical order, then by title
     * within each artist, both case-insensitively, keeping the
     * current and played items where they are. FlipPipe: the
     * complement of the A-to-Z artist grouping, for queues whose
     * wanted artists cluster at the end of the alphabet. Tracks
     * with no uploader go last rather than first. The sort is
     * stable, so tracks sharing artist and title keep their
     * relative order.
     *
     * @return how many upcoming items were sorted, or 0 when there
     *         were at most one or they were already in reverse
     *         artist order
     */
    public synchronized int sortUpcomingByArtistDescending() {
        return sortUpcoming(Comparator
                .comparing(PlayQueueItem::getUploader,
                        Comparator.nullsLast(
                                String.CASE_INSENSITIVE_ORDER.reversed()))
                .thenComparing(PlayQueueItem::getTitle,
                        String.CASE_INSENSITIVE_ORDER));
    }

    /**
     * Sorts the items after the currently playing one by duration,
     * shortest first, keeping the current and played items where
     * they are. FlipPipe: a queue mixing short tracks with long
     * mixes or streams is easier to plan around on a flip phone
     * when the short ones come first. Tracks with unknown duration
     * (live streams report none) go last rather than first, and
     * equal durations fall back to title order. The sort is stable.
     *
     * @return how many upcoming items were sorted, or 0 when there
     *         were at most one or they were already in duration order
     */
    public synchronized int sortUpcomingByDuration() {
        return sortUpcoming(Comparator
                .comparingLong((PlayQueueItem item) -> item.getDuration() > 0
                        ? item.getDuration() : Long.MAX_VALUE)
                .thenComparing(PlayQueueItem::getTitle,
                        String.CASE_INSENSITIVE_ORDER));
    }

    /**
     * Sorts the items after the currently playing one by duration,
     * longest first, keeping the current and played items where
     * they are. FlipPipe: the complement of the shortest-first
     * sort, for putting long mixes or streams up front and letting
     * the short tracks tail off. Tracks with unknown duration
     * (live streams report none) go last rather than first, and
     * equal durations fall back to title order. The sort is stable.
     *
     * @return how many upcoming items were sorted, or 0 when there
     *         were at most one or they were already in duration order
     */
    public synchronized int sortUpcomingByDurationDescending() {
        return sortUpcoming(Comparator
                .comparingLong((PlayQueueItem item) -> item.getDuration() > 0
                        ? -item.getDuration() : Long.MAX_VALUE)
                .thenComparing(PlayQueueItem::getTitle,
                        String.CASE_INSENSITIVE_ORDER));
    }

    private synchronized int sortUpcoming(
            @NonNull final Comparator<PlayQueueItem> comparator) {
        final int start = getIndex() + 1;
        final int upcoming = size() - start;
        if (upcoming <= 1) {
            return 0;
        }
        final List<PlayQueueItem> sorted =
                new ArrayList<>(streams.subList(start, size()));
        sorted.sort(comparator);
        boolean alreadySorted = true;
        for (int i = 0; i < upcoming; i++) {
            if (streams.get(start + i) != sorted.get(i)) {
                alreadySorted = false;
                break;
            }
        }
        if (alreadySorted) {
            return 0;
        }
        for (int i = 0; i < upcoming; i++) {
            final PlayQueueItem wanted = sorted.get(i);
            int at = start + i;
            while (streams.get(at) != wanted) {
                at++;
            }
            if (at != start + i) {
                move(at, start + i);
            }
        }
        return upcoming;
    }

    /**
     * Shuffles the items after the currently playing one into a random
     * order, keeping the current and played items where they are.
     * FlipPipe: shuffle mode reorders playback invisibly and the queue
     * list keeps showing the original order, which is hard to follow
     * by D-pad; this one-time shuffle makes the visible queue itself
     * the random order, so what the list shows is what plays next.
     * Implemented as one {@link #move(int, int)} per misplaced item,
     * so each {@link MoveEvent} keeps the media source playlist and
     * the queue list in sync exactly as manual moves would.
     *
     * @return how many upcoming items were shuffled, or 0 when there
     *         were at most one
     */
    public synchronized int shuffleUpcoming() {
        return shuffleUpcoming(new Random());
    }

    /**
     * Shuffles the upcoming items using the given random source.
     *
     * @param random the random source for the shuffle
     * @return how many upcoming items were shuffled, or 0 when there
     *         were at most one
     */
    public synchronized int shuffleUpcoming(@NonNull final Random random) {
        final int start = getIndex() + 1;
        final int upcoming = size() - start;
        if (upcoming <= 1) {
            return 0;
        }
        final List<PlayQueueItem> shuffled =
                new ArrayList<>(streams.subList(start, size()));
        Collections.shuffle(shuffled, random);
        for (int i = 0; i < upcoming; i++) {
            final PlayQueueItem wanted = shuffled.get(i);
            int at = start + i;
            while (streams.get(at) != wanted) {
                at++;
            }
            if (at != start + i) {
                move(at, start + i);
            }
        }
        return upcoming;
    }

    /**
     * Reorders the items after the currently playing one so tracks
     * by the same artist are spread out instead of playing
     * back-to-back, keeping the current and played items where they
     * are. FlipPipe: a queue built by adding whole channels or
     * playlists arrives in artist blocks, and breaking those blocks
     * up by hand meant Move up/down on track after track; shuffle
     * mode does it invisibly, this makes the visible queue itself
     * the spread order. The next track also avoids the playing
     * artist when another artist is queued. At each step the artist
     * with the most tracks still to place goes next (earliest track
     * first on a tie), which spreads as evenly as the counts allow
     * and keeps each artist's tracks in their relative order.
     * Artists match by uploader URL when a track has one, otherwise
     * by name case-insensitively; tracks with neither are treated as
     * their own artist. Implemented as one {@link #move(int, int)}
     * per misplaced item, so each {@link MoveEvent} keeps the media
     * source playlist and the queue list in sync exactly as manual
     * moves would.
     *
     * @return how many upcoming items were spread, or 0 when there
     *         were at most one or they were already spread out
     */
    public synchronized int spreadUpcomingArtists() {
        final int start = getIndex() + 1;
        final int upcoming = size() - start;
        if (upcoming <= 1) {
            return 0;
        }
        final List<PlayQueueItem> remaining =
                new ArrayList<>(streams.subList(start, size()));
        final List<PlayQueueItem> spread = new ArrayList<>(upcoming);
        String previousArtist = getItem() == null ? null
                : artistKey(getItem());
        while (!remaining.isEmpty()) {
            PlayQueueItem chosen = null;
            int chosenCount = -1;
            for (final PlayQueueItem candidate : remaining) {
                final String artist = artistKey(candidate);
                if (artist != null && artist.equals(previousArtist)) {
                    continue;
                }
                int count = 0;
                for (final PlayQueueItem other : remaining) {
                    if (artist == null ? other == candidate
                            : artist.equals(artistKey(other))) {
                        count++;
                    }
                }
                if (count > chosenCount) {
                    chosen = candidate;
                    chosenCount = count;
                }
            }
            if (chosen == null) {
                // Only the previous artist is left; back-to-back is
                // unavoidable, so keep the remaining order.
                spread.addAll(remaining);
                break;
            }
            spread.add(chosen);
            remaining.remove(chosen);
            previousArtist = artistKey(chosen);
        }
        boolean alreadySpread = true;
        for (int i = 0; i < upcoming; i++) {
            if (streams.get(start + i) != spread.get(i)) {
                alreadySpread = false;
                break;
            }
        }
        if (alreadySpread) {
            return 0;
        }
        for (int i = 0; i < upcoming; i++) {
            final PlayQueueItem wanted = spread.get(i);
            int at = start + i;
            while (streams.get(at) != wanted) {
                at++;
            }
            if (at != start + i) {
                move(at, start + i);
            }
        }
        return upcoming;
    }

    /**
     * Removes upcoming items so only one track per artist remains
     * after the currently playing one, which counts as that artist's
     * one track. FlipPipe: queueing whole channels or playlists for
     * variety still left several tracks by each artist, and thinning
     * them to one apiece meant pressing Del on every repeat. The
     * first upcoming track by each other artist is kept, played
     * items stay where they are, and tracks with no artist are each
     * treated as their own artist and kept. Artists match by
     * uploader URL when a track has one, otherwise by name
     * case-insensitively. Each removal emits its own
     * {@link RemoveEvent}, exactly as removing the items one by one
     * would.
     *
     * @return how many upcoming items were removed
     */
    public synchronized int keepOneTrackPerArtist() {
        final int start = getIndex() + 1;
        if (size() - start <= 0 || getItem() == null) {
            return 0;
        }
        final Set<String> seen = new HashSet<>();
        final String currentArtist = artistKey(getItem());
        if (currentArtist != null) {
            seen.add(currentArtist);
        }
        final List<Integer> repeats = new ArrayList<>();
        for (int i = start; i < size(); i++) {
            final String artist = artistKey(streams.get(i));
            if (artist != null && !seen.add(artist)) {
                repeats.add(i);
            }
        }
        for (int i = repeats.size() - 1; i >= 0; i--) {
            remove(repeats.get(i));
        }
        if (!repeats.isEmpty()) {
            // Each one-by-one removal appends the current item to the
            // history again; collapse those repeats so previous()
            // does not "go back" to the track already playing.
            final List<PlayQueueItem> collapsed = new ArrayList<>();
            for (final PlayQueueItem item : history) {
                if (collapsed.isEmpty()
                        || collapsed.get(collapsed.size() - 1) != item) {
                    collapsed.add(item);
                }
            }
            history.clear();
            history.addAll(collapsed);
        }
        return repeats.size();
    }

    /**
     * Removes upcoming items whose title repeats the playing
     * track's or an earlier upcoming track's title, keeping the
     * first copy. FlipPipe: queueing a whole channel or playlist
     * mixes the same song from different uploads in, which
     * remove-duplicates does not catch because the streams differ,
     * and removing them meant pressing Del on each repeat. Titles
     * match trimmed and case-insensitively, played items stay where
     * they are, and tracks with a blank title are all kept. Each
     * removal emits its own {@link RemoveEvent}, exactly as removing
     * the items one by one would.
     *
     * @return how many upcoming items were removed
     */
    public synchronized int removeDuplicateTitles() {
        final int start = getIndex() + 1;
        if (size() - start <= 0 || getItem() == null) {
            return 0;
        }
        final Set<String> seen = new HashSet<>();
        final String currentTitle = titleKey(getItem());
        if (currentTitle != null) {
            seen.add(currentTitle);
        }
        final List<Integer> repeats = new ArrayList<>();
        for (int i = start; i < size(); i++) {
            final String title = titleKey(streams.get(i));
            if (title != null && !seen.add(title)) {
                repeats.add(i);
            }
        }
        for (int i = repeats.size() - 1; i >= 0; i--) {
            remove(repeats.get(i));
        }
        if (!repeats.isEmpty()) {
            // Each one-by-one removal appends the current item to the
            // history again; collapse those repeats so previous()
            // does not "go back" to the track already playing.
            final List<PlayQueueItem> collapsed = new ArrayList<>();
            for (final PlayQueueItem item : history) {
                if (collapsed.isEmpty()
                        || collapsed.get(collapsed.size() - 1) != item) {
                    collapsed.add(item);
                }
            }
            history.clear();
            history.addAll(collapsed);
        }
        return repeats.size();
    }

    @Nullable
    private static String titleKey(@NonNull final PlayQueueItem item) {
        final String title = item.getTitle().trim();
        if (title.isEmpty()) {
            return null;
        }
        return title.toLowerCase(Locale.ROOT);
    }

    @Nullable
    private static String artistKey(@NonNull final PlayQueueItem item) {
        final String url = item.getUploaderUrl();
        if (url != null && !url.isEmpty()) {
            return "url:" + url;
        }
        final String name = item.getUploader();
        if (!name.isEmpty()) {
            return "name:" + name.toLowerCase(Locale.ROOT);
        }
        return null;
    }

    /**
     * Moves the item at the given index to play right after the
     * currently playing one. FlipPipe: picking the next track out of
     * a long queue by D-pad meant Move up once per track in between;
     * this is the one-step version. A played item moved forward
     * lands after the current one too, and the current item keeps
     * playing either way. Implemented as one
     * {@link #move(int, int)}, so the {@link MoveEvent} keeps the
     * media source playlist and the queue list in sync exactly as a
     * manual move would.
     *
     * @param index the index of the item to play next
     * @return true when the item moved, false when it is already
     *         playing, already next, or out of range
     */
    public synchronized boolean moveToPlayNext(final int index) {
        final int current = getIndex();
        if (index < 0 || index >= size() || index == current
                || index == current + 1) {
            return false;
        }
        // move() shifts the current index when an item crosses it,
        // so a played item targets the current slot itself to land
        // immediately after the track that keeps playing.
        move(index, index < current ? current : current + 1);
        return true;
    }

    /**
     * Moves the item at the given index to the end of the queue.
     * FlipPipe: pushing a track to the back of a long queue by
     * D-pad meant Move down once per track in between; this is the
     * one-step version, the mirror of {@link #moveToPlayNext(int)}.
     * A played item moved to the end queues up again, and the
     * current item keeps playing either way. Implemented as one
     * {@link #move(int, int)}, so the {@link MoveEvent} keeps the
     * media source playlist and the queue list in sync exactly as
     * a manual move would.
     *
     * @param index the index of the item to move to the end
     * @return true when the item moved, false when it is already
     *         playing, already last, or out of range
     */
    public synchronized boolean moveToEnd(final int index) {
        if (index < 0 || index >= size() || index == getIndex()
                || index == size() - 1) {
            return false;
        }
        move(index, size() - 1);
        return true;
    }

    /**
     * Queues a fresh copy of the item at the given index at the end
     * of the queue, so the same track plays again later without
     * losing its place. FlipPipe: repeating a song from the queue
     * otherwise meant leaving the queue, finding the track again,
     * and enqueueing it from its own page. Implemented through
     * {@link #append(List)}, so the {@code AppendEvent} keeps the
     * media source playlist and the queue list in sync exactly as
     * enqueueing from elsewhere would.
     *
     * @param index the index of the item to queue again
     * @return true when a copy was queued, false when out of range
     */
    public synchronized boolean queueAgain(final int index) {
        if (index < 0 || index >= size()) {
            return false;
        }
        append(List.of(streams.get(index).copy()));
        return true;
    }

    /**
     * Queues a fresh copy of the item at the given index right after
     * the currently playing one, so the same track plays again next
     * without losing its place. FlipPipe: the near-end mirror of
     * {@link #queueAgain(int)}; on the playing track itself it is a
     * one-pick repeat. Implemented through
     * {@link #enqueueNext(PlayQueueItem, boolean)}, so the append and
     * move events keep the media source playlist and the queue list
     * in sync exactly as enqueueing next from elsewhere would.
     *
     * @param index the index of the item to queue again next
     * @return true when a copy was queued, false when out of range
     */
    public synchronized boolean queueAgainNext(final int index) {
        if (index < 0 || index >= size()) {
            return false;
        }
        enqueueNext(streams.get(index).copy(), false);
        return true;
    }

    /**
     * Report an exception for the item at the current index in order and skip to the next one
     * <p>
     * This is done as a separate event as the underlying manager may have
     * different implementation regarding exceptions.
     * </p>
     */
    public synchronized void error() {
        final int oldIndex = getIndex();
        queueIndex.incrementAndGet();
        if (streams.size() > queueIndex.get()) {
            history.add(streams.get(queueIndex.get()));
        }
        broadcast(new ErrorEvent(oldIndex, getIndex()));
    }

    private synchronized void removeInternal(final int removeIndex) {
        final int currentIndex = queueIndex.get();
        final int size = size();

        if (currentIndex > removeIndex) {
            queueIndex.decrementAndGet();

        } else if (currentIndex >= size) {
            queueIndex.set(currentIndex % (size - 1));

        } else if (currentIndex == removeIndex && currentIndex == size - 1) {
            queueIndex.set(0);
        }

        if (backup != null) {
            backup.remove(getItem(removeIndex));
        }

        history.remove(streams.remove(removeIndex));
        if (streams.size() > queueIndex.get()) {
            history.add(streams.get(queueIndex.get()));
        }
    }

    /**
     * Moves a queue item at the source index to the target index.
     * <p>
     * If the item being moved is the currently playing, then the current playing index is set
     * to that of the target.
     * If the moved item is not the currently playing and moves to an index <b>AFTER</b> the
     * current playing index, then the current playing index is decremented.
     * Vice versa if an item after the currently playing is moved <b>BEFORE</b>.
     * </p>
     *
     * @param source the original index of the item
     * @param target the new index of the item
     */
    public synchronized void move(final int source, final int target) {
        if (source < 0 || target < 0) {
            return;
        }
        if (source >= streams.size() || target >= streams.size()) {
            return;
        }

        final int current = getIndex();
        if (source == current) {
            queueIndex.set(target);
        } else if (source < current && target >= current) {
            queueIndex.decrementAndGet();
        } else if (source > current && target <= current) {
            queueIndex.incrementAndGet();
        }

        final PlayQueueItem playQueueItem = streams.remove(source);
        playQueueItem.setAutoQueued(false);
        streams.add(target, playQueueItem);
        broadcast(new MoveEvent(source, target));
    }

    /**
     * Sets the recovery record of the item at the index.
     * <p>
     * Broadcasts a recovery event.
     * </p>
     *
     * @param index    index of the item
     * @param position the recovery position
     */
    public synchronized void setRecovery(final int index, final long position) {
        if (index < 0 || index >= streams.size()) {
            return;
        }

        streams.get(index).setRecoveryPosition(position);
        broadcast(new RecoveryEvent(index, position));
    }

    /**
     * Revoke the recovery record of the item at the index.
     * <p>
     * Broadcasts a recovery event.
     * </p>
     *
     * @param index index of the item
     */
    public synchronized void unsetRecovery(final int index) {
        setRecovery(index, PlayQueueItem.RECOVERY_UNSET);
    }

    /**
     * Shuffles the current play queue
     * <p>
     * This method first backs up the existing play queue and item being played. Then a newly
     * shuffled play queue will be generated along with currently playing item placed at the
     * beginning of the queue. This item will also be added to the history.
     * </p>
     * <p>
     * Will emit a {@link ReorderEvent} if shuffled.
     * </p>
     *
     * @implNote Does nothing if the queue has a size <= 2 (the currently playing video must stay on
     * top, so shuffling a size-2 list does nothing)
     */
    public synchronized void shuffle() {
        // Create a backup if it doesn't already exist
        // Note: The backup-list has to be created at all cost (even when size <= 2).
        // Otherwise it's not possible to enter shuffle-mode!
        if (backup == null) {
            backup = new ArrayList<>(streams);
        }
        // Can't shuffle a list that's empty or only has one element
        if (size() <= 2) {
            return;
        }

        final int originalIndex = getIndex();
        final PlayQueueItem currentItem = getItem();

        Collections.shuffle(streams);

        // Move currentItem to the head of the queue
        streams.remove(currentItem);
        streams.add(0, currentItem);
        queueIndex.set(0);

        history.add(currentItem);

        broadcast(new ReorderEvent(originalIndex, 0));
    }

    /**
     * Unshuffles the current play queue if a backup play queue exists.
     * <p>
     * This method undoes shuffling and index will be set to the previously playing item if found,
     * otherwise, the index will reset to 0.
     * </p>
     * <p>
     * Will emit a {@link ReorderEvent} if a backup exists.
     * </p>
     */
    public synchronized void unshuffle() {
        if (backup == null) {
            return;
        }
        final int originIndex = getIndex();
        final PlayQueueItem current = getItem();

        streams = backup;
        backup = null;

        final int newIndex = streams.indexOf(current);
        if (newIndex != -1) {
            queueIndex.set(newIndex);
        } else {
            queueIndex.set(0);
        }
        if (streams.size() > queueIndex.get()) {
            history.add(streams.get(queueIndex.get()));
        }

        broadcast(new ReorderEvent(originIndex, queueIndex.get()));
    }

    /**
     * Selects previous played item.
     *
     * This method removes currently playing item from history and
     * starts playing the last item from history if it exists
     *
     * @return true if history is not empty and the item can be played
     * */
    public synchronized boolean previous() {
        if (history.size() <= 1) {
            return false;
        }

        history.remove(history.size() - 1);

        final PlayQueueItem last = history.remove(history.size() - 1);
        setIndex(indexOf(last));

        return true;
    }

    /*
     * Compares two PlayQueues. Useful when a user switches players but queue is the same so
     * we don't have to do anything with new queue.
     * This method also gives a chance to track history of items in a queue in
     * VideoDetailFragment without duplicating items from two identical queues
     */
    public boolean equalStreams(@Nullable final PlayQueue other) {
        if (other == null) {
            return false;
        }
        if (size() != other.size()) {
            return false;
        }
        for (int i = 0; i < size(); i++) {
            final PlayQueueItem stream = streams.get(i);
            final PlayQueueItem otherStream = other.streams.get(i);
            // Check is based on serviceId and URL
            if (!stream.isSameItem(otherStream)) {
                return false;
            }
        }
        return true;
    }

    public boolean equalStreamsAndIndex(@Nullable final PlayQueue other) {
        if (equalStreams(other)) {
            //noinspection ConstantConditions
            return other.getIndex() == getIndex(); //NOSONAR: other is not null
        }
        return false;
    }

    public boolean isDisposed() {
        return disposed;
    }
    /*//////////////////////////////////////////////////////////////////////////
    // Rx Broadcast
    //////////////////////////////////////////////////////////////////////////*/

    private void broadcast(@NonNull final PlayQueueEvent event) {
        if (eventBroadcast != null) {
            eventBroadcast.onNext(event);
        }
    }
}


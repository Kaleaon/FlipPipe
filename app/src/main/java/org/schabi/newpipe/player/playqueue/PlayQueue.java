package org.schabi.newpipe.player.playqueue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.MainActivity;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.AppendEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.BulkChangeEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.ErrorEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.InitEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.MoveEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.RecoveryEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.RemoveEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.ReorderEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.SelectEvent;
import org.schabi.newpipe.util.ArtistSpreadHelper;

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
import java.util.function.Function;
import java.util.function.Predicate;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.subjects.PublishSubject;

/**
 * PlayQueue is responsible for keeping track of a list of streams and the index of
 * the stream that should be currently playing. <p>
 * This class contains basic manipulation of a playlist while also functions as a
 * message bus, providing all listeners with new updates to the play queue. * </p> * <p>
 * This class can be serialized for passing intents, but in order to start the
 * message bus, it must be initialized. * </p> */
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
            this.backup = source.backup != null ? copyItemList(source.backup, itemMap) : null;
            this.history.addAll(copyItemList(source.history, itemMap));
        }
    }

    @NonNull
    private static List<PlayQueueItem> copyItemList(@NonNull final List<PlayQueueItem> sourceList,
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
     * Initializes the play queue message buses. <p>
     * Also starts a self reporter for logging if debug mode is enabled.</p> */
    public void init() {
        eventBroadcast = PublishSubject.create();

        broadcastReceiver = eventBroadcast.toFlowable(BackpressureStrategy.BUFFER)
                .observeOn(AndroidSchedulers.mainThread()).startWithItem(new InitEvent());
    }

    /** Dispose the play queue by stopping all message buses. */
    public void dispose() {
        if (eventBroadcast != null) {
            eventBroadcast.onComplete();
        }

        eventBroadcast = null;
        broadcastReceiver = null;
        disposed = true;
    }

    /**
     * Checks if the queue is complete. <p>
     * A queue is complete if it has loaded all items in an external playlist
     * single stream or local queues are always complete.</p>
     * @return whether the queue is complete */
    public abstract boolean isComplete();

    /** Load partial queue in the background, does nothing if the queue is complete. */
    public abstract void fetch();

    /*//////////////////////////////////////////////////////////////////////////
    // Readonly ops
    //////////////////////////////////////////////////////////////////////////*/

    /**
     * @return the current index that should be played */
    public int getIndex() {
        return queueIndex.get();
    }

    /**
     * Changes the current playing index to a new index. <p>
     * This method is guarded using in a circular manner for index exceeding the play queue size.
     * </p> * <p> Will emit a {@link SelectEvent} if the index is not the current playing index.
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
     * @return whether the play queue is empty
     */
    public boolean isEmpty() {
        return streams.isEmpty();
    }

    /**
     * Determines if the current play queue is shuffled.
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

    /**
     * @return a copy of the unshuffled backup list if the queue is shuffled, or {@code null}
     */
    @Nullable
    public synchronized List<PlayQueueItem> getBackup() {
        return backup == null ? null : new ArrayList<>(backup);
    }

    /**
     * Restores the unshuffled backup list for a reconstructed shuffled queue.
     *
     * @param backupItems the unshuffled items, or {@code null} if not shuffled
     */
    protected synchronized void setBackup(@Nullable final List<PlayQueueItem> backupItems) {
        this.backup = backupItems == null ? null : new ArrayList<>(backupItems);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Write ops
    //////////////////////////////////////////////////////////////////////////*/

    /**
     * Returns the play queue's update broadcast.
     * May be null if the play queue message bus is not initialized.
     * @return the play queue's update broadcast
     */
    @Nullable
    public Flowable<PlayQueueEvent> getBroadcastReceiver() {
        return broadcastReceiver;
    }

    /**
     * Changes the current playing index by an offset amount. <p>
     * Will emit a {@link SelectEvent} if offset is non-zero. </p>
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
     * Appends the given {@link PlayQueueItem}s to the current play queue. <p>
     * If the play queue is shuffled, then append the items to the backup queue as is and
     * append the shuffle items to the play queue. </p> <p>
     * Will emit a {@link AppendEvent} on any given context. </p>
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
    public synchronized void enqueueNext(@NonNull final List<PlayQueueItem> items) {
        if (items.isEmpty()) {
            return;
        }
        final List<PlayQueueItem> itemList = new ArrayList<>(items);
        if (isShuffled()) {
            backup.addAll(itemList);
            Collections.shuffle(itemList);
        }
        final int currentIndex = getIndex();
        if (!streams.isEmpty() && streams.size() - 1 > currentIndex
                && streams.get(streams.size() - 1).isAutoQueued()
                && !itemList.get(0).isAutoQueued()) {
            streams.remove(streams.size() - 1);
        }
        for (final PlayQueueItem item : itemList) {
            item.setAutoQueued(false);
        }
        final int insertIndex = Math.min(currentIndex + 1, streams.size());
        streams.addAll(insertIndex, itemList);
        broadcast(new BulkChangeEvent(currentIndex, currentIndex, streams.size()));
    }

    /**
     * Removes the item at the given index from the play queue. <p>
     * The current playing index will decrement if it is greater than the index being removed.
     * On cases where the current playing index exceeds the playlist range, it is set to 0. </p> <p>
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
     * FlipPipe: inserts a {@link PlayQueueItem} at the given index (clamped to
     * {@code [0, size()]}), broadcasting {@link AppendEvent} and, when needed,
     * {@link MoveEvent} so the media source playlist and queue adapter stay in
     * sync. If the item is inserted at or before the current playing index,
     * {@link #move(int, int)} shifts the current index forward so active
     * playback remains uninterrupted.
     *
     * @param index the desired index at which to insert the item
     * @param item  the item to insert
     * @return the actual index where the item was inserted
     */
    public synchronized int insert(final int index, @NonNull final PlayQueueItem item) {
        final int targetIndex = Math.max(0, Math.min(index, streams.size()));
        if (isShuffled()) {
            backup.add(item);
        }
        streams.add(item);
        broadcast(new AppendEvent(1));
        final int appendedIndex = streams.size() - 1;
        if (targetIndex < appendedIndex) {
            move(appendedIndex, targetIndex);
        }
        return targetIndex;
    }

    /** Removes every item except the currently playing one, which stays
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
        final int currentIndex = getIndex();
        final boolean[] removeFlags = new boolean[size()];
        for (int i = 0; i < removeFlags.length; i++) {
            removeFlags[i] = i != currentIndex;
        }
        removeBulk(removeFlags, true);
    }

    /** Removes duplicate items, keeping the first copy of each stream.
     * FlipPipe: enqueueing whole lists that overlap (a channel after
     * its playlist, the feed twice) filled the queue with repeats, and
     * removing them meant pressing Del on every repeat. The currently
     * playing copy is always the one kept for its stream, even when an
     * earlier copy exists, so playback is never interrupted.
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
        final boolean[] removeFlags = new boolean[size()];
        for (int i = 0; i < size(); i++) {
            if (i == currentIndex) {
                continue;
            }
            final PlayQueueItem item = streams.get(i);
            if (!seen.add(item.getServiceId() + "\n" + item.getUrl())) {
                removeFlags[i] = true;
            }
        }
        return removeBulk(removeFlags, false);
    }

    /** Removes every item before the currently playing one, keeping the
     * current track and everything after it. FlipPipe: after playing
     * through part of a long queue, the already-played tracks sat above
     * the current one and removing them meant pressing Del on each.
     * Safe while the queue is still fetching: fetched tracks append
     * after the current one, never before it.
     * @return how many played items were removed
     */
    public synchronized int removePlayed() {
        final int played = getIndex();
        if (played <= 0) {
            return 0;
        }
        final boolean[] removeFlags = new boolean[size()];
        for (int i = 0; i < played; i++) {
            removeFlags[i] = true;
        }
        return removeBulk(removeFlags, true);
    }

    /** Removes every item after the currently playing one, keeping the
     * played items and the current track. FlipPipe: ending playback
     * after this track meant pressing Del on every upcoming track, or
     * clearing the whole queue and losing the played history Previous walks back through.
     *
     * @return how many upcoming items were removed
     */
    public synchronized int removeUpcoming() {
        final int currentIndex = getIndex();
        final int upcoming = size() - currentIndex - 1;
        if (upcoming <= 0) {
            return 0;
        }
        final boolean[] removeFlags = new boolean[size()];
        for (int i = currentIndex + 1; i < size(); i++) {
            removeFlags[i] = true;
        }
        return removeBulk(removeFlags, false);
    }

    /** Removes every short item (under a minute) except the currently
     * playing one. FlipPipe: queueing a whole channel or playlist
     * mixes shorts, intros and interludes in with the music, and
     * removing them meant pressing Del on each one. Tracks with
     * unknown duration (live streams report none) are kept, and the
     * playing track is never removed, so playback is not interrupted.
     *
     * @return how many short items were removed
     */
    public synchronized int removeShortTracks() {
        return removeMatchingExceptCurrent(item -> {
            final long duration = item.getDuration();
            return duration > 0 && duration < 60;
        });
    }

    /** Removes every long item (over ten minutes) except the playing
     * one. FlipPipe: queueing a whole channel or playlist mixes
     * compilations, podcasts and full-album uploads in with the
     * songs, and removing them meant pressing Del on each one.
     * Tracks with unknown duration (live streams report none) are
     * kept, and the playing track is never removed.
     *
     * @return how many long items were removed
     */
    public synchronized int removeLongTracks() {
        return removeMatchingExceptCurrent(item -> item.getDuration() > 600);
    }

    /** Removes every item longer than the currently playing one,
     * which keeps playing. FlipPipe: the playing track sets the
     * length wanted right now - a three-minute song queue should
     * not be followed by the hour-long mixes a whole-channel queue
     * mixed in, and removing them meant pressing Del on each one.
     * Tracks with unknown duration (live streams report none) are
     * kept, and when the playing track's own duration is unknown
     * nothing is removed, since there is no length to compare against.
     *
     * @return how many longer items were removed
     */
    public synchronized int removeLongerThanCurrent() {
        final PlayQueueItem current = getItem();
        if (size() <= 1 || current == null || current.getDuration() <= 0) {
            return 0;
        }
        final long currentDuration = current.getDuration();
        return removeMatchingExceptCurrent(item -> item.getDuration() > currentDuration);
    }

    /** Removes every item shorter than the currently playing one,
     * which keeps playing. FlipPipe: the playing track sets the
     * length wanted right now - a long mix or podcast queue should
     * not be broken up by the short songs and interludes a
     * whole-channel queue mixed in, and removing them meant
     * pressing Del on each one. Tracks with unknown duration
     * (live streams report none) are kept, and an unknown playing duration removes nothing.
     *
     * @return how many shorter items were removed
     */
    public synchronized int removeShorterThanCurrent() {
        final PlayQueueItem current = getItem();
        if (size() <= 1 || current == null || current.getDuration() <= 0) {
            return 0;
        }
        final long currentDuration = current.getDuration();
        return removeMatchingExceptCurrent(item -> {
            final long duration = item.getDuration();
            return duration > 0 && duration < currentDuration;
        });
    }

    /** Removes unknown-duration (live) items except the playing one.
     * @return how many live items were removed */
    public synchronized int removeLiveTracks() {
        return removeMatchingExceptCurrent(item -> item.getDuration() <= 0);
    }

    /** Removes items whose stream failed to load except the playing one.
     * @return how many failed items were removed */
    public synchronized int removeFailedTracks() {
        return removeMatchingExceptCurrent(item -> item.getError() != null);
    }

    /** Removes auto-queued items except the playing one.
     * @return how many auto-queued items were removed */
    public synchronized int removeAutoQueuedTracks() {
        return removeMatchingExceptCurrent(PlayQueueItem::isAutoQueued);
    }

    /** Removes chosen items except the playing one, keeping autoplay.
     * @return how many chosen items were removed */
    public synchronized int removeChosenTracks() {
        return removeMatchingExceptCurrent(item -> !item.isAutoQueued());
    }

    /** Removes local items except the playing one, keeping streamed.
     * @return how many local items were removed */
    public synchronized int removeLocalTracks() {
        return removeMatchingExceptCurrent(PlayQueueItem::isLocal);
    }

    /** Removes streamed items except the playing one, keeping local.
     * @return how many streamed items were removed */
    public synchronized int removeStreamedTracks() {
        return removeMatchingExceptCurrent(item -> !item.isLocal());
    }

    /** Removes every item by a different artist (uploader) than the
     * currently playing one, keeping that artist's tracks and the
     * playing track. FlipPipe: queueing a mixed playlist or search
     * results and then wanting only the artist now playing meant
     * pressing Del on every other track. Artists match by uploader
     * URL when both tracks have one, otherwise by name
     * case-insensitively; when the playing track's artist is
     * unknown nothing is removed, since there is no artist to keep.
     *
     * @return how many items by other artists were removed
     */
    public synchronized int keepOnlyCurrentArtist() {
        final PlayQueueItem current = getItem();
        if (size() <= 1 || !hasKnownArtist(current)) {
            return 0;
        }
        return removeMatchingExceptCurrent(item -> !isSameArtist(current, item));
    }

    /**
     * Removes every other item by the same artist (uploader) as the
     * currently playing one, which keeps playing. FlipPipe: the
     * inverse of {@link #keepOnlyCurrentArtist()} - in a mixed queue,
     * hearing enough of one artist meant pressing Del on each of
     * their remaining tracks. Artists match by uploader URL when
     * both tracks have one, otherwise by name case-insensitively;
     * when the playing track's artist is unknown nothing is removed,
     * since there is no artist to remove.
     *
     * @return how many items by the current artist were removed
     */
    public synchronized int removeCurrentArtist() {
        final PlayQueueItem current = getItem();
        if (size() <= 1 || !hasKnownArtist(current)) {
            return 0;
        }
        return removeMatchingExceptCurrent(item -> isSameArtist(current, item));
    }

    /**
     * Removes every item from a different service than the currently
     * playing one, keeping that service's tracks and the playing
     * track. FlipPipe: a local playlist can mix services (YouTube,
     * SoundCloud, PeerTube and others), and queueing one then
     * wanting only the service now playing meant pressing Del on
     * every other track. The playing track is never removed, so playback is not interrupted.
     *
     * @return how many items from other services were removed
     */
    public synchronized int keepOnlyCurrentService() {
        final PlayQueueItem current = getItem();
        if (size() <= 1 || current == null) {
            return 0;
        }
        final int serviceId = current.getServiceId();
        return removeMatchingExceptCurrent(item -> item.getServiceId() != serviceId);
    }

    /**
     * Removes every other item from the same service as the currently
     * playing one, which keeps playing. FlipPipe: the inverse of
     * {@link #keepOnlyCurrentService()} - in a mixed-service queue,
     * hearing enough of one service meant pressing Del on each of
     * its remaining tracks. The playing track is never removed, so playback is not interrupted.
     *
     * @return how many items from the current service were removed
     */
    public synchronized int removeCurrentService() {
        final PlayQueueItem current = getItem();
        if (size() <= 1 || current == null) {
            return 0;
        }
        final int serviceId = current.getServiceId();
        return removeMatchingExceptCurrent(item -> item.getServiceId() == serviceId);
    }

    /**
     * Removes every item whose known duration differs from the playing one, keeping
     * tracks of exactly that length. FlipPipe: the playing track sets the length
     * wanted right now, and keeping only tracks of that length meant pressing Del on
     * every other one. Unknown durations are kept, and an unknown playing duration removes nothing.
     *
     * @return how many items of other durations were removed
     */
    public synchronized int keepOnlyCurrentDuration() {
        final PlayQueueItem current = getItem();
        if (size() <= 1 || current == null || current.getDuration() <= 0) {
            return 0;
        }
        final long currentDuration = current.getDuration();
        return removeMatchingExceptCurrent(item -> {
            final long duration = item.getDuration();
            return duration > 0 && duration != currentDuration;
        });
    }

    /**
     * Removes every other item of exactly the same known duration as the playing
     * one. FlipPipe: the inverse of {@link #keepOnlyCurrentDuration()} - hearing
     * enough tracks of one length meant pressing Del on each remaining one. Unknown
     * durations are kept, and an unknown playing duration removes nothing.
     *
     * @return how many items of the current duration were removed
     */
    public synchronized int removeCurrentDuration() {
        final PlayQueueItem current = getItem();
        if (size() <= 1 || current == null || current.getDuration() <= 0) {
            return 0;
        }
        final long currentDuration = current.getDuration();
        return removeMatchingExceptCurrent(item -> {
            final long duration = item.getDuration();
            return duration > 0 && duration == currentDuration;
        });
    }

    /**
     * Removes every item whose known title differs from the playing one, keeping
     * tracks with that title. FlipPipe: wanting only the song now playing, from
     * every upload of it, meant pressing Del on every other track. Titles match
     * trimmed and case-insensitively; blank titles are kept, and a blank playing
     * title removes nothing.
     * @return how many items with other titles were removed
     */
    public synchronized int keepOnlyCurrentTitle() {
        return removeByCurrentKey(false, PlayQueue::titleKey);
    }

    /**
     * Removes every other item with the same title as the playing one, which keeps
     * playing. FlipPipe: the inverse of {@link #keepOnlyCurrentTitle()} - hearing
     * enough uploads of one song meant pressing Del on each remaining one. Titles
     * match trimmed and case-insensitively; blank titles are kept, and a blank
     * playing title removes nothing.
     * @return how many items with the current title were removed
     */
    public synchronized int removeCurrentTitle() {
        return removeByCurrentKey(true, PlayQueue::titleKey);
    }

    /**
     * Removes every item of a different stream type (audio, video, or live) than
     * the playing one. FlipPipe: wanting only the audio (or only the video) from
     * a mixed queue meant pressing Del on every other track. Typeless tracks are
     * kept, and a typeless playing track removes nothing.
     * @return how many items of other types were removed
     */
    public synchronized int keepOnlyCurrentType() {
        return removeByCurrentKey(false, PlayQueue::typeKey);
    }

    /**
     * Removes every other item of the same stream type as the playing one, which
     * keeps playing. FlipPipe: the inverse of {@link #keepOnlyCurrentType()} -
     * hearing enough audio (or video) meant pressing Del on each remaining one.
     * Typeless tracks are kept, and a typeless playing track removes nothing.
     * @return how many items of the current type were removed
     */
    public synchronized int removeCurrentType() {
        return removeByCurrentKey(true, PlayQueue::typeKey);
    }

    private synchronized int removeByCurrentKey(final boolean removeMatching,
            @NonNull final Function<PlayQueueItem, String> keyExtractor) {
        final PlayQueueItem current = getItem();
        if (size() <= 1 || current == null) {
            return 0;
        }
        final String currentKey = keyExtractor.apply(current);
        if (currentKey == null) {
            return 0;
        }
        return removeMatchingExceptCurrent(item -> {
            final String key = keyExtractor.apply(item);
            return key != null && key.equals(currentKey) == removeMatching;
        });
    }

    /** Moves upcoming items by the playing artist to play next, in existing order.
     * FlipPipe: hearing more of the artist now playing without removing anyone meant
     * Move up on each of their tracks. Played items stay. Artists match by uploader
     * URL when both tracks have one, otherwise by name case-insensitively; an unknown
     * playing artist moves nothing. One {@link #move(int, int)} per misplaced item.
     * @return upcoming items by the current artist brought next, or 0 */
    public synchronized int moveCurrentArtistNext() {
        final PlayQueueItem current = getItem();
        return hasKnownArtist(current) ? moveCurrentMatching(true,
                item -> isSameArtist(current, item)) : 0;
    }

    /**
     * Moves every upcoming item by the same artist (uploader) as the currently playing one to
     * the end of the queue, in their existing relative order, behind the other upcoming items.
     * FlipPipe: the inverse of {@link #moveCurrentArtistNext()} - in a mixed queue, hearing the
     * rest before more of the artist now playing, without removing anyone, meant Move down on each
     * of their tracks. Played items stay where they are. Artists match by uploader URL when both
     * tracks have one, otherwise by name case-insensitively; when the playing track's artist is
     * unknown nothing moves. Implemented as one {@link #move(int, int)} per misplaced item, so
     * each {@link MoveEvent} keeps the media source playlist and the queue list in sync exactly as
     * manual moves would.
     *
     * @return how many upcoming items by the current artist were
     *         moved last, or 0 when there were none, they were
     *         already last, or the current artist is unknown
     */
    public synchronized int moveCurrentArtistLast() {
        final PlayQueueItem current = getItem();
        return hasKnownArtist(current) ? moveCurrentMatching(false,
                item -> isSameArtist(current, item)) : 0;
    }

    /**
     * Moves every upcoming item from the same service as the
     * currently playing one to play next, in their existing relative
     * order, ahead of the other upcoming items. FlipPipe: in a
     * mixed-service queue, hearing more from the service now playing
     * without removing anyone meant Move up on each of its tracks.
     * Played items stay where they are. Implemented as one
     * {@link #move(int, int)} per misplaced item, so each
     * {@link MoveEvent} keeps the media source playlist and the
     * queue list in sync exactly as manual moves would.
     *
     * @return how many upcoming items from the current service were
     *         brought next, or 0 when there were none or they were         already next
     */
    public synchronized int moveCurrentServiceNext() {
        final PlayQueueItem current = getItem();
        return current == null ? 0 : moveCurrentMatching(true,
                item -> item.getServiceId() == current.getServiceId());
    }

    /**
     * Moves every upcoming item from the same service as the
     * currently playing one to the end of the queue, in their
     * existing relative order, behind the other upcoming items.
     * FlipPipe: the inverse of {@link #moveCurrentServiceNext()} -
     * in a mixed-service queue, hearing the rest before more from
     * the service now playing, without removing anyone, meant Move
     * down on each of its tracks. Played items stay where they are.
     * Implemented as one {@link #move(int, int)} per misplaced item,
     * so each {@link MoveEvent} keeps the media source playlist and
     * the queue list in sync exactly as manual moves would.
     *
     * @return how many upcoming items from the current service were
     *         moved last, or 0 when there were none or they were         already last
     */
    public synchronized int moveCurrentServiceLast() {
        final PlayQueueItem current = getItem();
        return current == null ? 0 : moveCurrentMatching(false,
                item -> item.getServiceId() == current.getServiceId());
    }

    /**
     * Moves every upcoming item of exactly the same known duration
     * as the currently playing one to play next, in their existing
     * relative order, ahead of the other upcoming items. FlipPipe:
     * in a mixed queue, hearing more tracks of the length now
     * playing without removing anyone meant Move up on each of
     * them. Played items stay where they are. Tracks with unknown
     * duration (live streams report none) count as other tracks,
     * and when the playing track's own duration is unknown nothing
     * moves, since there is no length to bring next. Implemented
     * as one {@link #move(int, int)} per misplaced item, so each
     * {@link MoveEvent} keeps the media source playlist and the
     * queue list in sync exactly as manual moves would.
     *
     * @return how many upcoming items of the current duration were
     *         brought next, or 0 when there were none, they were
     *         already next, or the current duration is unknown
     */
    public synchronized int moveCurrentDurationNext() {
        final PlayQueueItem current = getItem();
        return current == null || current.getDuration() <= 0 ? 0
                : moveCurrentMatching(true, item -> item.getDuration() == current.getDuration());
    }

    /**
     * Moves every upcoming item of exactly the same known duration
     * as the currently playing one to the end of the queue, in
     * their existing relative order, behind the other upcoming items. FlipPipe: the inverse of
     * {@link #moveCurrentDurationNext()} - in a mixed queue,
     * hearing the rest before more tracks of the length now
     * playing, without removing anyone, meant Move down on each
     * of them. Played items stay where they are. Tracks with
     * unknown duration (live streams report none) count as other
     * tracks, and when the playing track's own duration is
     * unknown nothing moves, since there is no length to move
     * last. Implemented as one {@link #move(int, int)} per
     * misplaced item, so each {@link MoveEvent} keeps the media
     * source playlist and the queue list in sync exactly as manual moves would.
     *
     * @return how many upcoming items of the current duration were
     *         moved last, or 0 when there were none, they were
     *         already last, or the current duration is unknown
     */
    public synchronized int moveCurrentDurationLast() {
        final PlayQueueItem current = getItem();
        return current == null || current.getDuration() <= 0 ? 0
                : moveCurrentMatching(false, item -> item.getDuration() == current.getDuration());
    }

    /** Moves upcoming items sharing the playing title to play next.
     * @return matching upcoming items brought next, or 0 */
    public synchronized int moveCurrentTitleNext() {
        return moveCurrentByKey(true, PlayQueue::titleKey);
    }

    /** Moves upcoming items sharing the playing title to the end.
     * @return matching upcoming items moved last, or 0 */
    public synchronized int moveCurrentTitleLast() {
        return moveCurrentByKey(false, PlayQueue::titleKey);
    }

    /** Moves upcoming items of the playing stream type to play next.
     * @return matching upcoming items brought next, or 0 */
    public synchronized int moveCurrentTypeNext() {
        return moveCurrentByKey(true, PlayQueue::typeKey);
    }

    /** Moves upcoming items of the playing stream type to the end.
     * @return matching upcoming items moved last, or 0 */
    public synchronized int moveCurrentTypeLast() {
        return moveCurrentByKey(false, PlayQueue::typeKey);
    }

    /** Moves upcoming local items to play next, ahead of streamed.
     * @return local upcoming items brought next, or 0 */
    public synchronized int moveLocalTracksNext() {
        return moveCurrentMatching(true, PlayQueueItem::isLocal);
    }

    /** Moves upcoming streamed items to play next, ahead of local.
     * @return streamed upcoming items brought next, or 0 */
    public synchronized int moveStreamedTracksNext() {
        return moveCurrentMatching(true, item -> !item.isLocal());
    }

    /** Moves upcoming local items to the end, behind streamed.
     * @return local upcoming items moved last, or 0 */
    public synchronized int moveLocalTracksLast() {
        return moveCurrentMatching(false, PlayQueueItem::isLocal);
    }

    /** Moves upcoming streamed items to the end, behind local.
     * @return streamed upcoming items moved last, or 0 */
    public synchronized int moveStreamedTracksLast() {
        return moveCurrentMatching(false, item -> !item.isLocal());
    }

    /** Moves upcoming chosen items to play next, ahead of auto-queued.
     * @return chosen upcoming items brought next, or 0 */
    public synchronized int moveChosenTracksNext() {
        return moveCurrentMatching(true, item -> !item.isAutoQueued());
    }

    /** Moves upcoming chosen items to the end, behind auto-queued.
     * @return chosen upcoming items moved last, or 0 */
    public synchronized int moveChosenTracksLast() {
        return moveCurrentMatching(false, item -> !item.isAutoQueued());
    }

    /** Moves upcoming auto-queued items to play next, ahead of chosen.
     * @return auto-queued upcoming items brought next, or 0 */
    public synchronized int moveAutoQueuedTracksNext() {
        return moveCurrentMatching(true, PlayQueueItem::isAutoQueued);
    }

    /** Moves upcoming auto-queued items to the end, behind chosen.
     * @return auto-queued upcoming items moved last, or 0 */
    public synchronized int moveAutoQueuedTracksLast() {
        return moveCurrentMatching(false, PlayQueueItem::isAutoQueued);
    }

    /** Moves upcoming short items (under a minute) to play next, ahead of longer ones.
     * @return short upcoming items brought next, or 0 */
    public synchronized int moveShortTracksNext() {
        return moveCurrentMatching(true, PlayQueue::isShort);
    }

    /** Moves upcoming short items (under a minute) to the end, behind longer ones.
     * @return short upcoming items moved last, or 0 */
    public synchronized int moveShortTracksLast() {
        return moveCurrentMatching(false, PlayQueue::isShort);
    }

    /** Moves upcoming long items (over ten minutes) to play next, ahead of shorter ones.
     * @return long upcoming items brought next, or 0 */
    public synchronized int moveLongTracksNext() {
        return moveCurrentMatching(true, PlayQueue::isLong);
    }

    /** Moves upcoming long items (over ten minutes) to the end, behind shorter ones.
     * @return long upcoming items moved last, or 0 */
    public synchronized int moveLongTracksLast() {
        return moveCurrentMatching(false, PlayQueue::isLong);
    }

    /** Moves upcoming live/unknown-duration items to play next.
     * @return live upcoming items brought next, or 0 */
    public synchronized int moveLiveTracksNext() {
        return moveCurrentMatching(true, item -> item.getDuration() <= 0);
    }

    /** Moves upcoming live/unknown-duration items to the end, behind others.
     * @return live upcoming items moved last, or 0 */
    public synchronized int moveLiveTracksLast() {
        return moveCurrentMatching(false, item -> item.getDuration() <= 0);
    }

    /** Moves upcoming items longer than the playing one to play next; unknown
     * durations count as not longer, unknown playing duration moves nothing.
     * @return longer upcoming items brought next, or 0 */
    public synchronized int moveLongerThanCurrentNext() {
        final PlayQueueItem current = getItem();
        return current == null || current.getDuration() <= 0 ? 0
                : moveCurrentMatching(true, item -> item.getDuration() > current.getDuration());
    }

    /** Moves upcoming items longer than the playing one to the end; unknown
     * durations count as not longer, unknown playing duration moves nothing.
     * @return longer upcoming items moved last, or 0 */
    public synchronized int moveLongerThanCurrentLast() {
        final PlayQueueItem current = getItem();
        return current == null || current.getDuration() <= 0 ? 0
                : moveCurrentMatching(false, item -> item.getDuration() > current.getDuration());
    }

    /** Moves upcoming items shorter than the playing one to play next; unknown
     * durations count as not shorter, unknown playing duration moves nothing.
     * @return shorter upcoming items brought next, or 0 */
    public synchronized int moveShorterThanCurrentNext() {
        final PlayQueueItem current = getItem();
        return current == null || current.getDuration() <= 0 ? 0
                : moveCurrentMatching(true, item -> item.getDuration() > 0
                        && item.getDuration() < current.getDuration());
    }

    /** Moves upcoming items shorter than the playing one to the end; unknown
     * durations count as not shorter, unknown playing duration moves nothing.
     * @return shorter upcoming items moved last, or 0 */
    public synchronized int moveShorterThanCurrentLast() {
        final PlayQueueItem current = getItem();
        return current == null || current.getDuration() <= 0 ? 0
                : moveCurrentMatching(false, item -> item.getDuration() > 0
                        && item.getDuration() < current.getDuration());
    }

    private static boolean isShort(@NonNull final PlayQueueItem item) {
        final long duration = item.getDuration();
        return duration > 0 && duration < 60;
    }

    private static boolean isLong(@NonNull final PlayQueueItem item) {
        return item.getDuration() > 600;
    }

    private synchronized int moveCurrentByKey(final boolean next,
            @NonNull final Function<PlayQueueItem, String> keyExtractor) {
        final PlayQueueItem current = getItem();
        final String key = current == null ? null : keyExtractor.apply(current);
        return key == null ? 0 : moveCurrentMatching(next,
                item -> key.equals(keyExtractor.apply(item)));
    }

    /** Shared core: partitions upcoming into matching and other.
     * @param next true to bring matching upcoming items next, false last
     * @param matching tests whether an upcoming item matches
     * @return how many matching upcoming items moved, or 0 */
    private synchronized int moveCurrentMatching(final boolean next,
            @NonNull final Predicate<PlayQueueItem> matching) {
        final int start = getIndex() + 1;
        if (size() - start <= 1) {
            return 0;
        }
        final List<PlayQueueItem> wanted = new ArrayList<>();
        final List<PlayQueueItem> others = new ArrayList<>();
        for (int i = start; i < size(); i++) {
            final PlayQueueItem item = streams.get(i);
            (matching.test(item) ? wanted : others).add(item);
        }
        if (wanted.isEmpty() || others.isEmpty()) {
            return 0;
        }
        final List<PlayQueueItem> ordered = new ArrayList<>(next ? wanted : others);
        ordered.addAll(next ? others : wanted);
        return applyUpcomingOrder(start, ordered) ? wanted.size() : 0;
    }

    /**
     * Reverses the order of the items after the currently playing one,
     * which keeps playing where it is. FlipPipe: a newest-first
     * playlist or channel queued whole plays backwards for a music
     * queue, and reversing it by hand meant Move up/down on every
     * track. Reversing again restores the original order.
     *
     * @return how many upcoming items were reversed
     */
    public synchronized int reverseUpcoming() {
        final int start = getIndex() + 1;
        final int upcoming = size() - start;
        if (upcoming <= 1) {
            return 0;
        }
        final List<PlayQueueItem> reversed = new ArrayList<>(streams.subList(start, size()));
        Collections.reverse(reversed);
        replaceUpcoming(start, reversed);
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
     * source playlist and the queue list in sync exactly as manual moves would.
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
     *         were at most one or they were already in reverse         title order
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
        return sortUpcoming(Comparator.comparing(PlayQueueItem::getUploader,
                        Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(PlayQueueItem::getTitle, String.CASE_INSENSITIVE_ORDER));
    }

    /**
     * Sorts the items after the currently playing one by artist
     * (uploader) in reverse alphabetical order, then by title
     * within each artist, both case-insensitively, keeping the
     * current and played items where they are. FlipPipe: the
     * complement of the A-to-Z artist grouping, for queues whose
     * wanted artists cluster at the end of the alphabet. Tracks
     * with no uploader go last rather than first. The sort is
     * stable, so tracks sharing artist and title keep their relative order.
     *
     * @return how many upcoming items were sorted, or 0 when there
     *         were at most one or they were already in reverse         artist order
     */
    public synchronized int sortUpcomingByArtistDescending() {
        return sortUpcoming(Comparator.comparing(PlayQueueItem::getUploader,
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER.reversed()))
                .thenComparing(PlayQueueItem::getTitle, String.CASE_INSENSITIVE_ORDER));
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
        return sortUpcoming(Comparator.comparingLong((PlayQueueItem item) ->
                        item.getDuration() > 0 ? item.getDuration() : Long.MAX_VALUE)
                .thenComparing(PlayQueueItem::getTitle, String.CASE_INSENSITIVE_ORDER));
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
        return sortUpcoming(Comparator.comparingLong((PlayQueueItem item) ->
                        item.getDuration() > 0 ? -item.getDuration() : Long.MAX_VALUE)
                .thenComparing(PlayQueueItem::getTitle, String.CASE_INSENSITIVE_ORDER));
    }

    /**
     * Sorts upcoming items by service, then title within each service,
     * keeping current and played items put. FlipPipe: grouping a mixed
     * YouTube/SoundCloud/PeerTube queue by hand meant moving each track.
     *
     * @return how many upcoming items were sorted, or 0 if already sorted
     */
    public synchronized int sortUpcomingByService() {
        return sortUpcoming(Comparator.comparingInt(PlayQueueItem::getServiceId)
                .thenComparing(PlayQueueItem::getTitle, String.CASE_INSENSITIVE_ORDER));
    }

    /**
     * Sorts upcoming items by service in reverse order, then title
     * within each service. FlipPipe: complement of the service sort.
     *
     * @return how many upcoming items were sorted, or 0 if already sorted
     */
    public synchronized int sortUpcomingByServiceDescending() {
        return sortUpcoming(Comparator.comparingInt((PlayQueueItem item) -> -item.getServiceId())
                .thenComparing(PlayQueueItem::getTitle, String.CASE_INSENSITIVE_ORDER));
    }

    /** Sorts upcoming by type (audio, video, live, typeless last), then title.
     * @return how many upcoming items were sorted, or 0 if already sorted */
    public synchronized int sortUpcomingByType() {
        return sortUpcoming(Comparator.comparingInt(PlayQueue::typeRank)
                .thenComparing(PlayQueueItem::getTitle, String.CASE_INSENSITIVE_ORDER));
    }

    /** Sorts upcoming by type in reverse (live, video, audio, typeless last).
     * @return how many upcoming items were sorted, or 0 if already sorted */
    public synchronized int sortUpcomingByTypeDescending() {
        return sortUpcoming(Comparator.comparingInt((PlayQueueItem item) ->
                        typeRank(item) == 3 ? 3 : -typeRank(item))
                .thenComparing(PlayQueueItem::getTitle, String.CASE_INSENSITIVE_ORDER));
    }

    private static int typeRank(@NonNull final PlayQueueItem item) {
        if (item.getStreamType() == null) {
            return 3;
        }
        switch (item.getStreamType().name()) {
            case "AUDIO_STREAM":
                return 0;
            case "VIDEO_STREAM":
                return 1;
            default:
                return 2;
        }
    }

    private synchronized int sortUpcoming(@NonNull final Comparator<PlayQueueItem> comparator) {
        final int start = getIndex() + 1;
        final int upcoming = size() - start;
        if (upcoming <= 1) {
            return 0;
        }
        final List<PlayQueueItem> sorted = new ArrayList<>(streams.subList(start, size()));
        sorted.sort(comparator);
        return applyUpcomingOrder(start, sorted) ? upcoming : 0;
    }

    /**
     * Shuffles upcoming items visibly, keeping current/played put.
     *
     * @return how many upcoming items were shuffled, or 0 if at most one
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
        final List<PlayQueueItem> shuffled = new ArrayList<>(streams.subList(start, size()));
        Collections.shuffle(shuffled, random);
        applyUpcomingOrder(start, shuffled);
        return upcoming;
    }

    /** Spreads by artist.
     * @return how many upcoming items were spread, or 0 */
    public synchronized int spreadUpcomingArtists() {
        return spreadUpcoming(PlayQueue::artistKey);
    }

    /** Spreads by service.
     * @return how many upcoming items were spread, or 0 */
    public synchronized int spreadUpcomingServices() {
        return spreadUpcoming(PlayQueue::serviceKey);
    }

    /** Spreads by duration; unknown are each their own length.
     * @return how many upcoming items were spread, or 0 */
    public synchronized int spreadUpcomingDurations() {
        return spreadUpcoming(PlayQueue::durationKey);
    }

    /** Spreads by title (trimmed, case-insensitive; blank own).
     * @return how many upcoming items were spread, or 0 */
    public synchronized int spreadUpcomingTitles() {
        return spreadUpcoming(PlayQueue::titleKey);
    }

    /** Spreads by stream type (audio/video/live).
     * @return how many upcoming items were spread, or 0 */
    public synchronized int spreadUpcomingTypes() {
        return spreadUpcoming(PlayQueue::typeKey);
    }

    /** Groups upcoming by artist, first-appearance order.
     * @return how many upcoming items were grouped, or 0 */
    public synchronized int groupUpcomingArtists() {
        return groupUpcoming(PlayQueue::artistKey);
    }

    /** Groups upcoming by service, first-appearance order.
     * @return how many upcoming items were grouped, or 0 */
    public synchronized int groupUpcomingServices() {
        return groupUpcoming(PlayQueue::serviceKey);
    }

    /** Groups by duration; unknown are each their own length.
     * @return how many upcoming items were grouped, or 0 */
    public synchronized int groupUpcomingDurations() {
        return groupUpcoming(PlayQueue::durationKey);
    }

    /** Groups by title (trimmed, case-insensitive; blank own).
     * @return how many upcoming items were grouped, or 0 */
    public synchronized int groupUpcomingTitles() {
        return groupUpcoming(PlayQueue::titleKey);
    }

    /** Groups by stream type (audio/video/live), first-appearance.
     * @return how many upcoming items were grouped, or 0 */
    public synchronized int groupUpcomingTypes() {
        return groupUpcoming(PlayQueue::typeKey);
    }

    private int groupUpcoming(@NonNull final Function<PlayQueueItem, String> keyExtractor) {
        final int start = getIndex() + 1;
        final int upcoming = size() - start;
        if (upcoming <= 1) {
            return 0;
        }
        final List<PlayQueueItem> grouped = ArtistSpreadHelper.group(
                streams.subList(start, size()), keyExtractor);
        return applyUpcomingOrder(start, grouped) ? upcoming : 0;
    }

    /** Spreads upcoming tracks sharing a key so they do not play
     * back-to-back; the next track also avoids the playing key.
     * @param keyExtractor extracts a track's spread key
     * @return how many upcoming items were spread, or 0 */
    private int spreadUpcoming(@NonNull final Function<PlayQueueItem, String> keyExtractor) {
        final int start = getIndex() + 1;
        final int upcoming = size() - start;
        if (upcoming <= 1) {
            return 0;
        }
        final String previousKey = getItem() == null ? null : keyExtractor.apply(getItem());
        final List<PlayQueueItem> spread = ArtistSpreadHelper.spread(streams.subList(start, size()),
                previousKey, keyExtractor);
        return applyUpcomingOrder(start, spread) ? upcoming : 0;
    }

    /**
     * Removes upcoming items so only one track per artist remains after
     * the playing one, which counts as that artist's one. FlipPipe:
     * thinning a whole-channel queue meant Del on every repeat. Played
     * and artistless tracks stay; artists match by URL, else name.
     *
     * @return how many upcoming items were removed
     */
    public synchronized int keepOneTrackPerArtist() {
        return removeUpcomingDuplicatesByKey(PlayQueue::artistKey);
    }

    /**
     * Service counterpart of {@link #keepOneTrackPerArtist()}.
     *
     * @return how many upcoming items were removed
     */
    public synchronized int keepOneTrackPerService() {
        return removeUpcomingDuplicatesByKey(PlayQueue::serviceKey);
    }

    /**
     * Duration counterpart of {@link #keepOneTrackPerArtist()};
     * unknown-duration tracks kept.
     *
     * @return how many upcoming items were removed
     */
    public synchronized int keepOneTrackPerDuration() {
        return removeUpcomingDuplicatesByKey(item -> item.getDuration() > 0
                ? Long.toString(item.getDuration()) : null);
    }

    /**
     * Type counterpart of {@link #keepOneTrackPerArtist()};
     * typeless tracks kept.
     *
     * @return how many upcoming items were removed
     */
    public synchronized int keepOneTrackPerType() {
        return removeUpcomingDuplicatesByKey(PlayQueue::typeKey);
    }

    /**
     * Removes upcoming items whose title repeats the playing track's
     * or an earlier upcoming title, keeping the first copy. FlipPipe:
     * the same song from different uploads slips past remove-duplicates.
     * Titles match trimmed/case-insensitively; played/blank stay.
     *
     * @return how many upcoming items were removed
     */
    public synchronized int removeDuplicateTitles() {
        return removeUpcomingDuplicatesByKey(PlayQueue::titleKey);
    }

    private int removeMatchingExceptCurrent(@NonNull final Predicate<PlayQueueItem> shouldRemove) {
        if (size() <= 1) {
            return 0;
        }
        final int currentIndex = getIndex();
        final boolean[] removeFlags = new boolean[size()];
        for (int i = 0; i < size(); i++) {
            if (i == currentIndex) {
                continue;
            }
            if (shouldRemove.test(streams.get(i))) {
                removeFlags[i] = true;
            }
        }
        return removeBulk(removeFlags, false);
    }

    private int removeUpcomingDuplicatesByKey(
            @NonNull final Function<PlayQueueItem, String> keyExtractor) {
        final int start = getIndex() + 1;
        final PlayQueueItem current = getItem();
        if (size() - start <= 0 || current == null) {
            return 0;
        }
        final Set<String> seen = new HashSet<>();
        final String currentKey = keyExtractor.apply(current);
        if (currentKey != null) {
            seen.add(currentKey);
        }
        final boolean[] removeFlags = new boolean[size()];
        for (int i = start; i < size(); i++) {
            final String key = keyExtractor.apply(streams.get(i));
            if (key != null && !seen.add(key)) {
                removeFlags[i] = true;
            }
        }
        return removeBulk(removeFlags, false);
    }

    private boolean applyUpcomingOrder(final int start,
            @NonNull final List<PlayQueueItem> ordered) {
        if (isUpcomingOrderUnchanged(start, ordered)) {
            return false;
        }
        replaceUpcoming(start, ordered);
        return true;
    }

    private boolean isUpcomingOrderUnchanged(final int start,
                                             @NonNull final List<PlayQueueItem> ordered) {
        for (int i = 0; i < ordered.size(); i++) {
            if (streams.get(start + i) != ordered.get(i)) {
                return false;
            }
        }
        return true;
    }

    private void replaceUpcoming(final int start, @NonNull final List<PlayQueueItem> ordered) {
        for (int i = 0; i < ordered.size(); i++) {
            final PlayQueueItem item = ordered.get(i);
            if (streams.get(start + i) != item) {
                item.setAutoQueued(false);
            }
            streams.set(start + i, item);
        }
        final int currentIndex = getIndex();
        broadcast(new ReorderEvent(currentIndex, currentIndex));
    }

    private int removeBulk(@NonNull final boolean[] removeFlags, final boolean resetHistory) {
        final int oldSize = streams.size();
        final int oldIndex = getIndex();
        int removedCount = 0;
        for (int i = 0; i < oldSize; i++) {
            if (i != oldIndex && removeFlags[i]) {
                removedCount++;
            }
        }
        if (removedCount == 0) {
            return 0;
        }

        final PlayQueueItem currentItem = getItem();
        final List<PlayQueueItem> kept = new ArrayList<>(oldSize - removedCount);
        final Set<PlayQueueItem> removedSet =
                Collections.newSetFromMap(new IdentityHashMap<>(removedCount));
        int newIndex = 0;
        for (int i = 0; i < oldSize; i++) {
            final PlayQueueItem item = streams.get(i);
            if (i != oldIndex && removeFlags[i]) {
                removedSet.add(item);
            } else {
                if (i == oldIndex) {
                    newIndex = kept.size();
                }
                kept.add(item);
            }
        }
        streams = kept;
        queueIndex.set(newIndex);

        if (backup != null) {
            final List<PlayQueueItem> keptBackup = new ArrayList<>(backup.size());
            for (final PlayQueueItem item : backup) {
                if (!removedSet.contains(item)) {
                    keptBackup.add(item);
                }
            }
            backup = keptBackup;
        }

        if (resetHistory) {
            history.clear();
            if (currentItem != null) {
                history.add(currentItem);
            }
        } else {
            final List<PlayQueueItem> collapsed = new ArrayList<>(history.size());
            for (final PlayQueueItem item : history) {
                if (removedSet.contains(item)) {
                    continue;
                }
                if (collapsed.isEmpty() || collapsed.get(collapsed.size() - 1) != item) {
                    collapsed.add(item);
                }
            }
            if (currentItem != null && (collapsed.isEmpty()
                    || collapsed.get(collapsed.size() - 1) != currentItem)) {
                collapsed.add(currentItem);
            }
            history.clear();
            history.addAll(collapsed);
        }

        broadcast(new BulkChangeEvent(oldIndex, newIndex, streams.size()));
        return removedCount;
    }

    private static boolean hasKnownArtist(@Nullable final PlayQueueItem item) {
        if (item == null) {
            return false;
        }
        final String url = item.getUploaderUrl();
        return (url != null && !url.isEmpty()) || !item.getUploader().isEmpty();
    }

    private static boolean isSameArtist(@NonNull final PlayQueueItem current,
                                        @NonNull final PlayQueueItem other) {
        final String currentUrl = current.getUploaderUrl();
        final String otherUrl = other.getUploaderUrl();
        if (currentUrl != null && !currentUrl.isEmpty()
                && otherUrl != null && !otherUrl.isEmpty()) {
            return currentUrl.equals(otherUrl);
        }
        final String currentName = current.getUploader();
        return !currentName.isEmpty() && currentName.equalsIgnoreCase(other.getUploader());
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

    @NonNull
    private static String serviceKey(@NonNull final PlayQueueItem item) {
        return "service:" + item.getServiceId();
    }

    @Nullable
    private static String durationKey(@NonNull final PlayQueueItem item) {
        return item.getDuration() > 0 ? "duration:" + item.getDuration() : null;
    }

    @Nullable
    private static String typeKey(@NonNull final PlayQueueItem item) {
        return item.getStreamType() == null ? null : "type:" + item.getStreamType().name();
    }

    /**
     * Moves the item at the given index to play right after the
     * currently playing one. FlipPipe: picking the next track out of
     * a long queue by D-pad meant Move up once per track in between;
     * this is the one-step version. A played item moved forward
     * lands after the current one too, and the current item keeps
     * playing either way. Implemented as one
     * {@link #move(int, int)}, so the {@link MoveEvent} keeps the
     * media source playlist and the queue list in sync exactly as a manual move would.
     *
     * @param index the index of the item to play next
     * @return true when the item moved, false when it is already
     *         playing, already next, or out of range
     */
    public synchronized boolean moveToPlayNext(final int index) {
        final int current = getIndex();
        if (index < 0 || index >= size() || index == current || index == current + 1) {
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
     * media source playlist and the queue list in sync exactly as a manual move would.
     *
     * @param index the index of the item to move to the end
     * @return true when the item moved, false when it is already
     *         playing, already last, or out of range
     */
    public synchronized boolean moveToEnd(final int index) {
        if (index < 0 || index >= size() || index == getIndex() || index == size() - 1) {
            return false;
        }
        move(index, size() - 1);
        return true;
    }

    /**
     * Moves the item at the given index to the start of the queue.
     * FlipPipe: sending a track to the front of a long queue by
     * D-pad meant Move up once per track in between; this is the
     * one-step version, the mirror of {@link #moveToEnd(int)}. The
     * current item keeps playing either way: an upcoming item moved
     * to the front lands in the played region, so Previous reaches
     * it and restarting the queue plays it first. Implemented as
     * one {@link #move(int, int)}, so the {@link MoveEvent} keeps
     * the media source playlist and the queue list in sync exactly as a manual move would.
     *
     * @param index the index of the item to move to the start
     * @return true when the item moved, false when it is already
     *         playing, already first, or out of range
     */
    public synchronized boolean moveToStart(final int index) {
        if (index < 0 || index >= size() || index == getIndex() || index == 0) {
            return false;
        }
        move(index, 0);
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
     * Report an exception for the item at the current index in order and skip to the next one <p>
     * This is done as a separate event as the underlying manager may have different
     * implementation regarding exceptions.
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
     * Moves a queue item at the source index to the target index. <p>
     * If the item being moved is the currently playing, then the current playing index is set to
     * that of the target.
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
     * Sets the recovery record of the item at the index. <p>
     * Broadcasts a recovery event. </p>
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
     * Revoke the recovery record of the item at the index. <p>
     * Broadcasts a recovery event. </p>
     *
     * @param index index of the item
     */
    public synchronized void unsetRecovery(final int index) {
        setRecovery(index, PlayQueueItem.RECOVERY_UNSET);
    }

    /**
     * Shuffles the current play queue <p>
     * This method first backs up the existing play queue and item being played. Then a newly
     * shuffled play queue will be generated along with currently playing item placed at the
     * beginning of the queue. This item will also be added to the history. </p> <p>
     * Will emit a {@link ReorderEvent} if shuffled. </p>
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

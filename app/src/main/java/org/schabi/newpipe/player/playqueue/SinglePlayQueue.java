package org.schabi.newpipe.player.playqueue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.List;
import java.util.stream.Collectors;

public final class SinglePlayQueue extends PlayQueue {
    public SinglePlayQueue(final StreamInfoItem item) {
        super(0, List.of(new PlayQueueItem(item)));
    }

    public SinglePlayQueue(final StreamInfo info) {
        super(0, List.of(new PlayQueueItem(info)));
    }
    public SinglePlayQueue(final PlayQueueItem item) {
        super(0, List.of(item));
    }
    public SinglePlayQueue(final StreamInfo info, final long startPosition) {
        super(0, List.of(new PlayQueueItem(info)));
        getItem().setRecoveryPosition(startPosition);
    }

    public SinglePlayQueue(@NonNull final List<StreamInfoItem> items, final int index) {
        super(index, playQueueItemsOf(items));
    }

    public SinglePlayQueue(final int index, @NonNull final List<PlayQueueItem> items) {
        this(index, items, null);
    }

    private SinglePlayQueue(final int index,
                            @NonNull final List<PlayQueueItem> items,
                            @Nullable final List<PlayQueueItem> backup) {
        super(index, items);
        if (backup != null) {
            setBackup(backup);
        }
    }

    @NonNull
    public static SinglePlayQueue fromPlayQueueItems(@NonNull final List<PlayQueueItem> items,
                                                     final int index) {
        return fromItems(items, index, null);
    }

    @NonNull
    public static SinglePlayQueue fromItems(@NonNull final List<PlayQueueItem> items,
                                            final int index) {
        return fromItems(items, index, null);
    }

    @NonNull
    public static SinglePlayQueue fromItems(@NonNull final List<PlayQueueItem> items,
                                            final int index,
                                            @Nullable final List<PlayQueueItem> backup) {
        return new SinglePlayQueue(index, items, backup);
    }

    private SinglePlayQueue(@NonNull final SinglePlayQueue source) {
        super(source);
    }

    @NonNull
    @Override
    public SinglePlayQueue snapshotCopy() {
        return new SinglePlayQueue(this);
    }

    private static List<PlayQueueItem> playQueueItemsOf(@NonNull final List<StreamInfoItem> items) {
        return items.stream().map(PlayQueueItem::new).collect(Collectors.toList());
    }

    @Override
    public boolean isComplete() {
        return true;
    }

    @Override
    public void fetch() {
        // Item was already passed in constructor.
        // No further items need to be fetched as this is a PlayQueue with only one item
    }
}

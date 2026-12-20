/*
 * SPDX-FileCopyrightText: 2016-2026 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.playqueue;

import android.content.Context;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.AppendEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.ErrorEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.MoveEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.RemoveEvent;
import org.schabi.newpipe.player.playqueue.PlayQueueEvent.SelectEvent;
import org.schabi.newpipe.util.FallbackViewHolder;
import org.schabi.newpipe.util.ListFilterHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.reactivex.rxjava3.core.Observer;
import io.reactivex.rxjava3.disposables.Disposable;

public class PlayQueueAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final String TAG = PlayQueueAdapter.class.toString();

    private static final int ITEM_VIEW_TYPE_ID = 0;
    private static final int FOOTER_VIEW_TYPE_ID = 1;

    private final PlayQueueItemBuilder playQueueItemBuilder;
    private final PlayQueue playQueue;
    private final List<Integer> filteredIndices = new ArrayList<>();
    private String filterQuery = "";
    @Nullable
    private Runnable onFilteredCountChanged;
    private boolean showFooter = false;
    private View footer = null;

    private Disposable playQueueReactor;

    public PlayQueueAdapter(final Context context, final PlayQueue playQueue) {
        if (playQueue.getBroadcastReceiver() == null) {
            throw new IllegalStateException("Play Queue has not been initialized.");
        }

        this.playQueueItemBuilder = new PlayQueueItemBuilder(context);
        this.playQueue = playQueue;

        playQueue.getBroadcastReceiver().toObservable().subscribe(getReactor());
    }

    private Observer<PlayQueueEvent> getReactor() {
        return new Observer<PlayQueueEvent>() {
            @Override
            public void onSubscribe(@NonNull final Disposable d) {
                if (playQueueReactor != null) {
                    playQueueReactor.dispose();
                }
                playQueueReactor = d;
            }

            @Override
            public void onNext(@NonNull final PlayQueueEvent playQueueMessage) {
                if (playQueueReactor != null) {
                    onPlayQueueChanged(playQueueMessage);
                }
            }

            @Override
            public void onError(@NonNull final Throwable e) { }

            @Override
            public void onComplete() {
                dispose();
            }
        };

    }

    private void onPlayQueueChanged(final PlayQueueEvent message) {
        if (isFilterActive()) {
            onFilteredPlayQueueChanged(message);
            return;
        }
        switch (message.type()) {
            case RECOVERY:
                // Do nothing.
                break;
            case SELECT:
                final SelectEvent selectEvent = (SelectEvent) message;
                notifyItemChanged(selectEvent.getOldIndex());
                notifyItemChanged(selectEvent.getNewIndex());
                break;
            case APPEND:
                final AppendEvent appendEvent = (AppendEvent) message;
                notifyItemRangeInserted(playQueue.size(), appendEvent.getAmount());
                break;
            case ERROR:
                final ErrorEvent errorEvent = (ErrorEvent) message;
                notifyItemChanged(errorEvent.getErrorIndex());
                notifyItemChanged(errorEvent.getQueueIndex());
                break;
            case REMOVE:
                final RemoveEvent removeEvent = (RemoveEvent) message;
                notifyItemRemoved(removeEvent.getRemoveIndex());
                notifyItemChanged(removeEvent.getQueueIndex());
                break;
            case MOVE:
                final MoveEvent moveEvent = (MoveEvent) message;
                notifyItemMoved(moveEvent.getFromIndex(), moveEvent.getToIndex());
                break;
            case INIT:
            case REORDER:
            case BULK_CHANGE:
            default:
                notifyDataSetChanged();
                break;
        }
    }

    private void onFilteredPlayQueueChanged(final PlayQueueEvent message) {
        switch (message.type()) {
            case RECOVERY:
                // Do nothing.
                break;
            case SELECT:
                final SelectEvent selectEvent = (SelectEvent) message;
                final int oldPos = getAdapterPositionForQueueIndex(selectEvent.getOldIndex());
                final int newPos = getAdapterPositionForQueueIndex(selectEvent.getNewIndex());
                if (oldPos != -1) {
                    notifyItemChanged(oldPos);
                }
                if (newPos != -1) {
                    notifyItemChanged(newPos);
                }
                break;
            case ERROR:
                final ErrorEvent errorEvent = (ErrorEvent) message;
                final int errorPos = getAdapterPositionForQueueIndex(errorEvent.getErrorIndex());
                final int queuePos = getAdapterPositionForQueueIndex(errorEvent.getQueueIndex());
                if (errorPos != -1) {
                    notifyItemChanged(errorPos);
                }
                if (queuePos != -1) {
                    notifyItemChanged(queuePos);
                }
                break;
            case APPEND:
            case REMOVE:
            case MOVE:
            case INIT:
            case REORDER:
            case BULK_CHANGE:
            default:
                rebuildFilteredIndices();
                notifyDataSetChanged();
                if (onFilteredCountChanged != null) {
                    onFilteredCountChanged.run();
                }
                break;
        }
    }

    /**
     * FlipPipe: filter visible queue rows without modifying the underlying
     * {@link PlayQueue}.
     *
     * @param query raw or normalized query string
     * @return true if the normalized query changed
     */
    public boolean setFilterQuery(@Nullable final String query) {
        final String normalized = ListFilterHelper.normalizeQuery(query);
        if (normalized.equals(filterQuery)) {
            return false;
        }
        filterQuery = normalized;
        rebuildFilteredIndices();
        notifyDataSetChanged();
        if (onFilteredCountChanged != null) {
            onFilteredCountChanged.run();
        }
        return true;
    }

    public boolean isFilterActive() {
        return !filterQuery.isEmpty();
    }

    public void setOnFilteredCountChangedListener(@Nullable final Runnable listener) {
        this.onFilteredCountChanged = listener;
    }

    public int getDisplayedItemCount() {
        return isFilterActive() ? filteredIndices.size() : playQueue.getStreams().size();
    }

    /**
     * Map a RecyclerView adapter position to the real index in {@link PlayQueue}.
     *
     * @param adapterPosition adapter position
     * @return real queue index, or -1 if out of bounds
     */
    public int getQueueIndexForAdapterPosition(final int adapterPosition) {
        if (isFilterActive()) {
            if (adapterPosition >= 0 && adapterPosition < filteredIndices.size()) {
                return filteredIndices.get(adapterPosition);
            }
            return -1;
        }
        if (adapterPosition >= 0 && adapterPosition < playQueue.getStreams().size()) {
            return adapterPosition;
        }
        return -1;
    }

    /**
     * Map a real {@link PlayQueue} index to its current RecyclerView adapter position.
     *
     * @param queueIndex real queue index
     * @return adapter position, or -1 if hidden by the active filter or out of bounds
     */
    public int getAdapterPositionForQueueIndex(final int queueIndex) {
        if (queueIndex < 0 || queueIndex >= playQueue.getStreams().size()) {
            return -1;
        }
        if (!isFilterActive()) {
            return queueIndex;
        }
        final int pos = Collections.binarySearch(filteredIndices, queueIndex);
        return pos >= 0 ? pos : -1;
    }

    private void rebuildFilteredIndices() {
        filteredIndices.clear();
        if (!isFilterActive()) {
            return;
        }
        final List<PlayQueueItem> streams = playQueue.getStreams();
        for (int i = 0; i < streams.size(); i++) {
            if (ListFilterHelper.matchesPlayQueueItem(streams.get(i), filterQuery)) {
                filteredIndices.add(i);
            }
        }
    }

    public void dispose() {
        if (playQueueReactor != null) {
            playQueueReactor.dispose();
        }
        playQueueReactor = null;
    }

    public void setSelectedListener(final PlayQueueItemBuilder.OnSelectedListener listener) {
        playQueueItemBuilder.setOnSelectedListener(listener);
    }

    public void unsetSelectedListener() {
        playQueueItemBuilder.setOnSelectedListener(null);
    }

    public void setFooter(final View footer) {
        this.footer = footer;
        notifyItemChanged(getDisplayedItemCount());
    }

    public void showFooter(final boolean show) {
        showFooter = show;
        notifyItemChanged(getDisplayedItemCount());
    }

    public List<PlayQueueItem> getItems() {
        return playQueue.getStreams();
    }

    @Override
    public int getItemCount() {
        int count = getDisplayedItemCount();
        if (footer != null && showFooter) {
            count++;
        }
        return count;
    }

    @Override
    public int getItemViewType(final int position) {
        if (footer != null && position == getDisplayedItemCount() && showFooter) {
            return FOOTER_VIEW_TYPE_ID;
        }

        return ITEM_VIEW_TYPE_ID;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                      final int type) {
        switch (type) {
            case FOOTER_VIEW_TYPE_ID:
                return new HFHolder(footer);
            case ITEM_VIEW_TYPE_ID:
                return new PlayQueueItemHolder(LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.play_queue_item, parent, false));
            default:
                Log.e(TAG, "Attempting to create view holder with undefined type: " + type);
                return new FallbackViewHolder(new View(parent.getContext()));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder,
                                 final int position) {
        if (holder instanceof PlayQueueItemHolder) {
            final PlayQueueItemHolder itemHolder = (PlayQueueItemHolder) holder;
            final int queueIndex = getQueueIndexForAdapterPosition(position);
            if (queueIndex < 0 || queueIndex >= playQueue.getStreams().size()) {
                return;
            }

            // Build the list item
            playQueueItemBuilder
                    .buildStreamInfoItem(itemHolder, playQueue.getStreams().get(queueIndex));

            // Check if the current item should be selected/highlighted
            final boolean isSelected = playQueue.getIndex() == queueIndex;
            itemHolder.itemView.setSelected(isSelected);
        } else if (holder instanceof HFHolder && position == getDisplayedItemCount()
                && footer != null && showFooter) {
            ((HFHolder) holder).view = footer;
        }
    }

    public static class HFHolder extends RecyclerView.ViewHolder {
        public View view;

        public HFHolder(final View v) {
            super(v);
            view = v;
        }
    }
}

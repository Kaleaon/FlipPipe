package org.schabi.newpipe.local;

import android.content.Context;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.stream.model.StreamStateEntity;
import org.schabi.newpipe.info_list.ItemViewMode;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.local.holder.LocalBookmarkPlaylistItemHolder;
import org.schabi.newpipe.local.holder.LocalItemHolder;
import org.schabi.newpipe.local.holder.LocalPlaylistCardItemHolder;
import org.schabi.newpipe.local.holder.LocalPlaylistGridItemHolder;
import org.schabi.newpipe.local.holder.LocalPlaylistItemHolder;
import org.schabi.newpipe.local.holder.LocalPlaylistStreamCardItemHolder;
import org.schabi.newpipe.local.holder.LocalPlaylistStreamGridItemHolder;
import org.schabi.newpipe.local.holder.LocalPlaylistStreamItemHolder;
import org.schabi.newpipe.local.holder.LocalStatisticStreamCardItemHolder;
import org.schabi.newpipe.local.holder.LocalStatisticStreamGridItemHolder;
import org.schabi.newpipe.local.holder.LocalStatisticStreamItemHolder;
import org.schabi.newpipe.local.holder.RemoteBookmarkPlaylistItemHolder;
import org.schabi.newpipe.local.holder.RemotePlaylistCardItemHolder;
import org.schabi.newpipe.local.holder.RemotePlaylistGridItemHolder;
import org.schabi.newpipe.local.holder.RemotePlaylistItemHolder;
import org.schabi.newpipe.util.FallbackViewHolder;
import org.schabi.newpipe.util.ListFilterHelper;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.OnClickGesture;

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/*
 * Created by Christian Schabesberger on 01.08.16.
 *
 * Copyright (C) Christian Schabesberger 2016 <chris.schabesberger@mailbox.org>
 * InfoListAdapter.java is part of NewPipe.
 *
 * NewPipe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * NewPipe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with NewPipe.  If not, see <http://www.gnu.org/licenses/>.
 */

public class LocalItemListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final String TAG = LocalItemListAdapter.class.getSimpleName();
    private static final boolean DEBUG = false;

    private static final int HEADER_TYPE = 0;
    private static final int FOOTER_TYPE = 1;

    private static final int STREAM_STATISTICS_HOLDER_TYPE = 0x1000;
    private static final int STREAM_PLAYLIST_HOLDER_TYPE = 0x1001;
    private static final int STREAM_STATISTICS_GRID_HOLDER_TYPE = 0x1002;
    private static final int STREAM_STATISTICS_CARD_HOLDER_TYPE = 0x1003;
    private static final int STREAM_PLAYLIST_GRID_HOLDER_TYPE = 0x1004;
    private static final int STREAM_PLAYLIST_CARD_HOLDER_TYPE = 0x1005;

    private static final int LOCAL_PLAYLIST_HOLDER_TYPE = 0x2000;
    private static final int LOCAL_PLAYLIST_GRID_HOLDER_TYPE = 0x2001;
    private static final int LOCAL_PLAYLIST_CARD_HOLDER_TYPE = 0x2002;
    private static final int LOCAL_BOOKMARK_PLAYLIST_HOLDER_TYPE = 0x2003;

    private static final int REMOTE_PLAYLIST_HOLDER_TYPE = 0x3000;
    private static final int REMOTE_PLAYLIST_GRID_HOLDER_TYPE = 0x3001;
    private static final int REMOTE_PLAYLIST_CARD_HOLDER_TYPE = 0x3002;
    private static final int REMOTE_BOOKMARK_PLAYLIST_HOLDER_TYPE = 0x3003;

    private final LocalItemBuilder localItemBuilder;
    private final ArrayList<LocalItem> localItems;
    private final ArrayList<LocalItem> displayedItems;
    private final HistoryRecordManager recordManager;
    private final DateTimeFormatter dateTimeFormatter;

    private String filterQuery = "";
    private boolean showFooter = false;
    private Supplier<View> headerSupplier = null;
    private View footer = null;
    private ItemViewMode itemViewMode = ItemViewMode.LIST;
    private boolean useItemHandle = false;

    public LocalItemListAdapter(final Context context) {
        recordManager = new HistoryRecordManager(context);
        localItemBuilder = new LocalItemBuilder(context);
        localItems = new ArrayList<>();
        displayedItems = new ArrayList<>();

        dateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
                .withLocale(Localization.getAppLocale());
    }

    public void setSelectedListener(final OnClickGesture<LocalItem> listener) {
        localItemBuilder.setOnItemSelectedListener(listener);
    }

    public void unsetSelectedListener() {
        localItemBuilder.setOnItemSelectedListener(null);
    }

    public void addItems(@Nullable final List<? extends LocalItem> data) {
        if (data == null) {
            return;
        }
        if (DEBUG) {
            Log.d(TAG, "addItems() before > localItems.size() = "
                    + localItems.size() + ", data.size() = " + data.size());
        }

        final int offsetStart = sizeConsideringHeader();
        localItems.addAll(data);

        final int addedDisplayCount;
        if (isFilterActive()) {
            int count = 0;
            for (final LocalItem item : data) {
                if (ListFilterHelper.matchesLocalItem(item, filterQuery)) {
                    displayedItems.add(item);
                    count++;
                }
            }
            addedDisplayCount = count;
        } else {
            displayedItems.addAll(data);
            addedDisplayCount = data.size();
        }

        if (DEBUG) {
            Log.d(TAG, "addItems() after > offsetStart = " + offsetStart + ", "
                    + "localItems.size() = " + localItems.size() + ", "
                    + "displayedItems.size() = " + displayedItems.size() + ", "
                    + "header = " + hasHeader() + ", footer = " + footer + ", "
                    + "showFooter = " + showFooter);
        }
        if (addedDisplayCount > 0) {
            notifyItemRangeInserted(offsetStart, addedDisplayCount);

            if (footer != null && showFooter) {
                final int footerNow = sizeConsideringHeader();
                notifyItemMoved(offsetStart, footerNow);

                if (DEBUG) {
                    Log.d(TAG, "addItems() footer from " + offsetStart
                            + " to " + footerNow);
                }
            }
        }
    }

    public void removeItem(final LocalItem data) {
        final int backingIndex = localItems.indexOf(data);
        if (backingIndex != -1) {
            localItems.remove(backingIndex);
        }
        final int displayIndex = displayedItems.indexOf(data);
        if (displayIndex != -1) {
            displayedItems.remove(displayIndex);
            notifyItemRemoved(displayIndex + (hasHeader() ? 1 : 0));
        } else {
            // this happens when
            // 1) removeItem is called on infoItemDuplicate as in showStreamItemDialog of
            // LocalPlaylistFragment in this case need to implement delete object by it's duplicate

            // OR

            // 2)data not in itemList and UI is still not updated so notifyDataSetChanged()
            notifyDataSetChanged();
        }
    }

    /**
     * FlipPipe: re-insert an item at its original list index (clamped to bounds),
     * used when undoing a deferred single-item deletion.
     *
     * @param index list index in {@link #getItemsList()} to insert at
     * @param data  the item to re-insert
     * @return the actual list index where the item was inserted
     */
    public int insertItem(final int index, final LocalItem data) {
        final int clampedIndex = Math.max(0, Math.min(index, localItems.size()));
        localItems.add(clampedIndex, data);
        if (isFilterActive()) {
            refreshFilter();
        } else {
            displayedItems.add(clampedIndex, data);
            notifyItemInserted(getAdapterPositionForItemIndex(clampedIndex));
        }
        return clampedIndex;
    }

    /**
     * Convert an index in {@link #getItemsList()} to its adapter position,
     * accounting for the optional header and any active filter.
     *
     * @param listIndex index in {@link #getItemsList()}
     * @return corresponding RecyclerView adapter position, or {@link RecyclerView#NO_POSITION}
     *         if hidden by the active filter or out of bounds
     */
    public int getAdapterPositionForItemIndex(final int listIndex) {
        if (!isFilterActive()) {
            return listIndex + (hasHeader() ? 1 : 0);
        }
        if (listIndex < 0 || listIndex >= localItems.size()) {
            return RecyclerView.NO_POSITION;
        }
        final int displayIndex = displayedItems.indexOf(localItems.get(listIndex));
        return displayIndex == -1
                ? RecyclerView.NO_POSITION
                : displayIndex + (hasHeader() ? 1 : 0);
    }

    public boolean swapItems(final int fromAdapterPosition, final int toAdapterPosition) {
        if (isFilterActive()) {
            return false;
        }
        final int actualFrom = adapterOffsetWithoutHeader(fromAdapterPosition);
        final int actualTo = adapterOffsetWithoutHeader(toAdapterPosition);

        if (actualFrom < 0 || actualTo < 0) {
            return false;
        }
        if (actualFrom >= localItems.size() || actualTo >= localItems.size()) {
            return false;
        }

        localItems.add(actualTo, localItems.remove(actualFrom));
        displayedItems.add(actualTo, displayedItems.remove(actualFrom));
        notifyItemMoved(fromAdapterPosition, toAdapterPosition);
        return true;
    }

    /**
     * FlipPipe: move an item by its index in {@link #getItemsList()},
     * accounting for the optional header. Key-driven reordering uses
     * this; drag reordering passes adapter positions to
     * {@link #swapItems(int, int)} directly.
     *
     * @param fromListIndex index in the items list to move from
     * @param toListIndex   index in the items list to move to
     * @return true if the item was moved
     */
    public boolean moveItem(final int fromListIndex, final int toListIndex) {
        if (isFilterActive()) {
            return false;
        }
        final int headerOffset = hasHeader() ? 1 : 0;
        return swapItems(fromListIndex + headerOffset, toListIndex + headerOffset);
    }

    public void clearStreamItemList() {
        if (localItems.isEmpty() && displayedItems.isEmpty()) {
            return;
        }
        localItems.clear();
        displayedItems.clear();
        notifyDataSetChanged();
    }

    /**
     * FlipPipe: update the active filter query without mutating the full
     * unfiltered backing list {@link #getItemsList()}.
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
        refreshFilter();
        return true;
    }

    /**
     * FlipPipe: rebuild {@code displayedItems} from {@code localItems} using
     * the current {@code filterQuery} and refresh the RecyclerView.
     */
    public void refreshFilter() {
        displayedItems.clear();
        if (filterQuery.isEmpty()) {
            displayedItems.addAll(localItems);
        } else {
            for (final LocalItem item : localItems) {
                if (ListFilterHelper.matchesLocalItem(item, filterQuery)) {
                    displayedItems.add(item);
                }
            }
        }
        notifyDataSetChanged();
    }

    public boolean isFilterActive() {
        return !filterQuery.isEmpty();
    }

    public int getDisplayedItemCount() {
        return displayedItems.size();
    }

    public int getFirstItemAdapterPosition() {
        return hasHeader() ? 1 : 0;
    }

    public void setItemViewMode(final ItemViewMode itemViewMode) {
        this.itemViewMode = itemViewMode;
    }

    public void setUseItemHandle(final boolean useItemHandle) {
        this.useItemHandle = useItemHandle;
    }

    public void setHeaderSupplier(@Nullable final Supplier<View> headerSupplier) {
        final boolean changed = headerSupplier != this.headerSupplier;
        this.headerSupplier = headerSupplier;
        if (changed) {
            notifyDataSetChanged();
        }
    }

    public void setFooter(final View view) {
        this.footer = view;
    }

    public boolean hasHeader() {
        return this.headerSupplier != null;
    }

    @Deprecated(since = "Calling this method with `true` may cause crashes, see "
            + "https://github.com/TeamNewPipe/NewPipe/pull/12996#pullrequestreview-3713317115")
    public void showFooter(final boolean show) {
        if (DEBUG) {
            Log.d(TAG, "showFooter() called with: show = [" + show + "]");
        }
        if (show == showFooter) {
            return;
        }

        showFooter = show;
        if (show) {
            Log.w(TAG, "Calling LocalItemListAdapter.showFooter(true) may cause crashes, see https"
                    + "://github.com/TeamNewPipe/NewPipe/pull/12996#pullrequestreview-3713317115");
            notifyItemInserted(sizeConsideringHeader());
        } else {
            notifyItemRemoved(sizeConsideringHeader());
        }
    }

    private int adapterOffsetWithoutHeader(final int offset) {
        return offset - (hasHeader() ? 1 : 0);
    }

    private int sizeConsideringHeader() {
        return displayedItems.size() + (hasHeader() ? 1 : 0);
    }

    public ArrayList<LocalItem> getItemsList() {
        return localItems;
    }

    @Override
    public int getItemCount() {
        int count = displayedItems.size();
        if (hasHeader()) {
            count++;
        }
        if (footer != null && showFooter) {
            count++;
        }

        if (DEBUG) {
            Log.d(TAG, "getItemCount() called, count = " + count + ", "
                    + "displayedItems.size() = " + displayedItems.size() + ", "
                    + "header = " + hasHeader() + ", footer = " + footer + ", "
                    + "showFooter = " + showFooter);
        }
        return count;
    }

    @SuppressWarnings("FinalParameters")
    @Override
    public int getItemViewType(int position) {
        if (DEBUG) {
            Log.d(TAG, "getItemViewType() called with: position = [" + position + "]");
        }

        if (hasHeader() && position == 0) {
            return HEADER_TYPE;
        } else if (hasHeader()) {
            position--;
        }
        if (footer != null && position == displayedItems.size() && showFooter) {
            return FOOTER_TYPE;
        }
        final LocalItem item = displayedItems.get(position);
        switch (item.getLocalItemType()) {
            case PLAYLIST_LOCAL_ITEM:
                if (useItemHandle) {
                    return LOCAL_BOOKMARK_PLAYLIST_HOLDER_TYPE;
                } else if (itemViewMode == ItemViewMode.CARD) {
                    return LOCAL_PLAYLIST_CARD_HOLDER_TYPE;
                } else if (itemViewMode == ItemViewMode.GRID) {
                    return LOCAL_PLAYLIST_GRID_HOLDER_TYPE;
                } else {
                    return LOCAL_PLAYLIST_HOLDER_TYPE;
                }
            case PLAYLIST_REMOTE_ITEM:
                if (useItemHandle) {
                    return REMOTE_BOOKMARK_PLAYLIST_HOLDER_TYPE;
                } else if (itemViewMode == ItemViewMode.CARD) {
                    return REMOTE_PLAYLIST_CARD_HOLDER_TYPE;
                } else if (itemViewMode == ItemViewMode.GRID) {
                    return REMOTE_PLAYLIST_GRID_HOLDER_TYPE;
                } else {
                    return REMOTE_PLAYLIST_HOLDER_TYPE;
                }
            case PLAYLIST_STREAM_ITEM:
                if (itemViewMode == ItemViewMode.CARD) {
                    return STREAM_PLAYLIST_CARD_HOLDER_TYPE;
                } else if (itemViewMode == ItemViewMode.GRID) {
                    return STREAM_PLAYLIST_GRID_HOLDER_TYPE;
                } else {
                    return STREAM_PLAYLIST_HOLDER_TYPE;
                }
            case STATISTIC_STREAM_ITEM:
                if (itemViewMode == ItemViewMode.CARD) {
                    return STREAM_STATISTICS_CARD_HOLDER_TYPE;
                } else if (itemViewMode == ItemViewMode.GRID) {
                    return STREAM_STATISTICS_GRID_HOLDER_TYPE;
                } else {
                    return STREAM_STATISTICS_HOLDER_TYPE;
                }
            default:
                Log.e(TAG, "No holder type has been considered for item: ["
                        + item.getLocalItemType() + "]");
                return -1;
        }
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                      final int type) {
        if (DEBUG) {
            Log.d(TAG, "onCreateViewHolder() called with: "
                    + "parent = [" + parent + "], type = [" + type + "]");
        }
        switch (type) {
            case HEADER_TYPE:
                return new HeaderFooterHolder(headerSupplier.get());
            case FOOTER_TYPE:
                return new HeaderFooterHolder(footer);
            case LOCAL_PLAYLIST_HOLDER_TYPE:
                return new LocalPlaylistItemHolder(localItemBuilder, parent);
            case LOCAL_PLAYLIST_GRID_HOLDER_TYPE:
                return new LocalPlaylistGridItemHolder(localItemBuilder, parent);
            case LOCAL_PLAYLIST_CARD_HOLDER_TYPE:
                return new LocalPlaylistCardItemHolder(localItemBuilder, parent);
            case LOCAL_BOOKMARK_PLAYLIST_HOLDER_TYPE:
                return new LocalBookmarkPlaylistItemHolder(localItemBuilder, parent);
            case REMOTE_PLAYLIST_HOLDER_TYPE:
                return new RemotePlaylistItemHolder(localItemBuilder, parent);
            case REMOTE_PLAYLIST_GRID_HOLDER_TYPE:
                return new RemotePlaylistGridItemHolder(localItemBuilder, parent);
            case REMOTE_PLAYLIST_CARD_HOLDER_TYPE:
                return new RemotePlaylistCardItemHolder(localItemBuilder, parent);
            case REMOTE_BOOKMARK_PLAYLIST_HOLDER_TYPE:
                return new RemoteBookmarkPlaylistItemHolder(localItemBuilder, parent);
            case STREAM_PLAYLIST_HOLDER_TYPE:
                return new LocalPlaylistStreamItemHolder(localItemBuilder, parent);
            case STREAM_PLAYLIST_GRID_HOLDER_TYPE:
                return new LocalPlaylistStreamGridItemHolder(localItemBuilder, parent);
            case STREAM_PLAYLIST_CARD_HOLDER_TYPE:
                return new LocalPlaylistStreamCardItemHolder(localItemBuilder, parent);
            case STREAM_STATISTICS_HOLDER_TYPE:
                return new LocalStatisticStreamItemHolder(localItemBuilder, parent);
            case STREAM_STATISTICS_GRID_HOLDER_TYPE:
                return new LocalStatisticStreamGridItemHolder(localItemBuilder, parent);
            case STREAM_STATISTICS_CARD_HOLDER_TYPE:
                return new LocalStatisticStreamCardItemHolder(localItemBuilder, parent);
            default:
                Log.e(TAG, "No view type has been considered for holder: [" + type + "]");
                return new FallbackViewHolder(new View(parent.getContext()));
        }
    }

    @SuppressWarnings("FinalParameters")
    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder, int position) {
        if (DEBUG) {
            Log.d(TAG, "onBindViewHolder() called with: "
                    + "holder = [" + holder.getClass().getSimpleName() + "], "
                    + "position = [" + position + "]");
        }

        if (holder instanceof LocalItemHolder) {
            // If header isn't null, offset the items by -1
            if (hasHeader()) {
                position--;
            }

            ((LocalItemHolder) holder)
                    .updateFromItem(displayedItems.get(position), recordManager, dateTimeFormatter);
        } else if (holder instanceof HeaderFooterHolder && position == 0 && hasHeader()) {
            ((HeaderFooterHolder) holder).view = headerSupplier.get();
        } else if (holder instanceof HeaderFooterHolder && position == sizeConsideringHeader()
                && footer != null && showFooter) {
            ((HeaderFooterHolder) holder).view = footer;
        }
    }

    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder, final int position,
                                 @NonNull final List<Object> payloads) {
        if (!payloads.isEmpty() && holder instanceof LocalItemHolder) {
            for (final Object payload : payloads) {
                if (payload instanceof StreamStateEntity) {
                    ((LocalItemHolder) holder).updateState(displayedItems
                            .get(hasHeader() ? position - 1 : position), recordManager);
                } else if (payload instanceof Boolean) {
                    ((LocalItemHolder) holder).updateState(displayedItems
                            .get(hasHeader() ? position - 1 : position), recordManager);
                }
            }
        } else {
            onBindViewHolder(holder, position);
        }
    }

    public GridLayoutManager.SpanSizeLookup getSpanSizeLookup(final int spanCount) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(final int position) {
                final int type = getItemViewType(position);
                return type == HEADER_TYPE || type == FOOTER_TYPE ? spanCount : 1;
            }
        };
    }
}

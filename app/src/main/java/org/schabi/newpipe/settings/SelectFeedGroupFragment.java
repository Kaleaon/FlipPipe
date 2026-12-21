/*
 * SPDX-FileCopyrightText: 2017-2025 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.settings;

import androidx.annotation.NonNull;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.AppDatabase;
import org.schabi.newpipe.database.feed.model.FeedGroupEntity;
import org.schabi.newpipe.error.ErrorUtil;

import java.util.List;

import io.reactivex.rxjava3.core.Flowable;

public class SelectFeedGroupFragment extends BaseSelectItemFragment<FeedGroupEntity> {

    private OnSelectedListener onSelectedListener = null;
    private OnCancelListener onCancelListener = null;

    public void setOnSelectedListener(final OnSelectedListener listener) {
        onSelectedListener = listener;
    }

    public void setOnCancelListener(final OnCancelListener listener) {
        onCancelListener = listener;
    }

    @Override
    protected int getDialogLayoutRes() {
        return R.layout.select_feed_group_fragment;
    }

    @Override
    protected int getItemLayoutRes() {
        return R.layout.select_feed_group_item;
    }

    @NonNull
    @Override
    protected Flowable<List<FeedGroupEntity>> loadItems() {
        final AppDatabase database = NewPipeDatabase.getInstance(requireContext());
        return database.feedGroupDAO().getAll();
    }

    @Override
    protected void bindItem(@NonNull final SelectItemViewHolder holder,
                            @NonNull final FeedGroupEntity item) {
        holder.titleView.setText(item.getName());
        holder.thumbnailView.setImageResource(item.getIcon().getDrawableResource());
    }

    @Override
    protected String getFilterText(@NonNull final FeedGroupEntity item) {
        return item.getName();
    }

    @Override
    protected void onItemSelected(@NonNull final FeedGroupEntity entry) {
        if (onSelectedListener != null) {
            onSelectedListener.onFeedGroupSelected(
                    entry.getUid(), entry.getName(), entry.getIcon().getDrawableResource());
        }
    }

    @Override
    protected void onDialogCancelled() {
        if (onCancelListener != null) {
            onCancelListener.onCancel();
        }
    }

    @Override
    protected void onError(@NonNull final Throwable exception) {
        ErrorUtil.showUiErrorSnackbar(this, "Loading Feed Groups", exception);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Interfaces
    //////////////////////////////////////////////////////////////////////////*/

    public interface OnSelectedListener {
        void onFeedGroupSelected(Long groupId, String name, int icon);
    }

    public interface OnCancelListener {
        void onCancel();
    }
}

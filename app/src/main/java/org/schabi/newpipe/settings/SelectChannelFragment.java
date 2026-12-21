/*
 * SPDX-FileCopyrightText: 2017-2025 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.settings;

import androidx.annotation.NonNull;

import org.schabi.newpipe.R;
import org.schabi.newpipe.database.subscription.SubscriptionEntity;
import org.schabi.newpipe.error.ErrorUtil;
import org.schabi.newpipe.local.subscription.SubscriptionManager;
import org.schabi.newpipe.util.image.CoilHelper;

import java.util.List;

import io.reactivex.rxjava3.core.Flowable;

public class SelectChannelFragment extends BaseSelectItemFragment<SubscriptionEntity> {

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
        return R.layout.select_channel_fragment;
    }

    @Override
    protected int getItemLayoutRes() {
        return R.layout.select_channel_item;
    }

    @NonNull
    @Override
    protected Flowable<List<SubscriptionEntity>> loadItems() {
        final SubscriptionManager subscriptionManager = new SubscriptionManager(requireContext());
        return subscriptionManager.subscriptions();
    }

    @Override
    protected void bindItem(@NonNull final SelectItemViewHolder holder,
                            @NonNull final SubscriptionEntity item) {
        holder.titleView.setText(item.getName());
        CoilHelper.INSTANCE.loadAvatar(holder.thumbnailView, item.getAvatarUrl());
    }

    @Override
    protected String getFilterText(@NonNull final SubscriptionEntity item) {
        return item.getName();
    }

    @Override
    protected void onItemSelected(@NonNull final SubscriptionEntity entry) {
        if (onSelectedListener != null) {
            onSelectedListener
                    .onChannelSelected(entry.getServiceId(), entry.getUrl(), entry.getName());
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
        ErrorUtil.showUiErrorSnackbar(this, "Loading subscription", exception);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Interfaces
    //////////////////////////////////////////////////////////////////////////*/

    public interface OnSelectedListener {
        void onChannelSelected(int serviceId, String url, String name);
    }

    public interface OnCancelListener {
        void onCancel();
    }
}

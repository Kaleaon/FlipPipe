/*
 * SPDX-FileCopyrightText: 2017-2025 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.settings;

import android.content.DialogInterface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.ThemeHelper;

import java.util.Collections;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

abstract class BaseSelectItemFragment<T> extends DialogFragment {

    private ProgressBar progressBar;
    private TextView emptyView;
    private RecyclerView recyclerView;
    @Nullable
    private Disposable disposable;

    private List<T> items = Collections.emptyList();

    /*//////////////////////////////////////////////////////////////////////////
    // Lifecycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (useMinWidthDialogTheme()) {
            setStyle(STYLE_NO_TITLE, ThemeHelper.getMinWidthDialogTheme(requireContext()));
        }
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        final View v = inflater.inflate(getDialogLayoutRes(), container, false);
        recyclerView = v.findViewById(R.id.items_list);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        recyclerView.setAdapter(new SelectItemAdapter());

        progressBar = v.findViewById(R.id.progressBar);
        emptyView = v.findViewById(R.id.empty_state_view);
        progressBar.setVisibility(View.VISIBLE);
        recyclerView.setVisibility(View.GONE);
        emptyView.setVisibility(View.GONE);

        disposable = loadItems()
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::displayItems, this::onError);

        return v;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (disposable != null) {
            disposable.dispose();
            disposable = null;
        }
    }

    @Override
    public void onCancel(@NonNull final DialogInterface dialogInterface) {
        super.onCancel(dialogInterface);
        onDialogCancelled();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Hooks
    //////////////////////////////////////////////////////////////////////////*/

    protected boolean useMinWidthDialogTheme() {
        return true;
    }

    protected void onDialogCancelled() {
    }

    @LayoutRes
    protected abstract int getDialogLayoutRes();

    @LayoutRes
    protected abstract int getItemLayoutRes();

    @NonNull
    protected abstract Flowable<List<T>> loadItems();

    protected abstract void bindItem(@NonNull SelectItemViewHolder holder, @NonNull T item);

    protected abstract void onItemSelected(@NonNull T item);

    protected abstract void onError(@NonNull Throwable exception);

    /*//////////////////////////////////////////////////////////////////////////
    // Item handling
    //////////////////////////////////////////////////////////////////////////*/

    private void displayItems(@NonNull final List<T> newItems) {
        items = newItems;
        progressBar.setVisibility(View.GONE);
        emptyView.setVisibility(newItems.isEmpty() ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(newItems.isEmpty() ? View.GONE : View.VISIBLE);
        // FlipPipe: D-pad focus starts on the first item.
        if (!newItems.isEmpty()) {
            KeyHelper.focusFirstItem(recyclerView);
        }
    }

    private void clickedItem(final int position) {
        onItemSelected(items.get(position));
        dismiss();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Adapter
    //////////////////////////////////////////////////////////////////////////*/

    private final class SelectItemAdapter extends RecyclerView.Adapter<SelectItemViewHolder> {
        @NonNull
        @Override
        public SelectItemViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                       final int viewType) {
            final View item = LayoutInflater.from(parent.getContext())
                    .inflate(getItemLayoutRes(), parent, false);
            return new SelectItemViewHolder(item);
        }

        @Override
        public void onBindViewHolder(@NonNull final SelectItemViewHolder holder,
                                     final int position) {
            final T item = items.get(position);
            holder.view.setOnClickListener(view -> clickedItem(position));
            bindItem(holder, item);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    protected static class SelectItemViewHolder extends RecyclerView.ViewHolder {
        public final View view;
        final ImageView thumbnailView;
        final TextView titleView;

        SelectItemViewHolder(@NonNull final View v) {
            super(v);
            this.view = v;
            thumbnailView = v.findViewById(R.id.itemThumbnailView);
            titleView = v.findViewById(R.id.itemTitleView);
        }
    }
}

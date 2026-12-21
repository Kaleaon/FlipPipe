/*
 * SPDX-FileCopyrightText: 2017-2025 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.settings;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.KeyEvent;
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
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.ListFilterHelper;
import org.schabi.newpipe.util.ThemeHelper;

import java.util.ArrayList;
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
    private View filterButton;
    // FlipPipe: inline filter bar state for the picker items; items
    // holds the visible matches, allItems the full loaded list.
    private InlineFilterBarController filterBarController;
    private String filterQuery = "";
    @Nullable
    private Disposable disposable;

    private List<T> items = Collections.emptyList();
    private List<T> allItems = Collections.emptyList();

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

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable final Bundle savedInstanceState) {
        final Dialog dialog = super.onCreateDialog(savedInstanceState);
        // FlipPipe: Back clears and closes an open filter bar before
        // it dismisses the picker dialog.
        dialog.setOnKeyListener((d, keyCode, event) -> keyCode == KeyEvent.KEYCODE_BACK
                && event.getAction() == KeyEvent.ACTION_DOWN
                && filterBarController != null
                && filterBarController.handleBackPressed());
        return dialog;
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        final View v = inflater.inflate(getDialogLayoutRes(), container, false);
        recyclerView = v.findViewById(R.id.items_list);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        recyclerView.setAdapter(new SelectItemAdapter());

        // FlipPipe: the picker dialogs have no options menu, so the
        // Filter button above the list opens the inline filter bar.
        filterQuery = "";
        filterBarController = new InlineFilterBarController(
                v, recyclerView,
                query -> {
                    filterQuery = query;
                    applyFilter();
                },
                () -> 0);
        filterButton = v.findViewById(R.id.filter_items_button);
        filterButton.setOnClickListener(view -> {
            if (filterBarController != null) {
                filterBarController.open();
            }
        });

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
        filterBarController = null;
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

    @Nullable
    protected abstract String getFilterText(@NonNull T item);

    protected abstract void onItemSelected(@NonNull T item);

    protected abstract void onError(@NonNull Throwable exception);

    /*//////////////////////////////////////////////////////////////////////////
    // Item handling
    //////////////////////////////////////////////////////////////////////////*/

    private void displayItems(@NonNull final List<T> newItems) {
        allItems = newItems;
        progressBar.setVisibility(View.GONE);
        emptyView.setVisibility(newItems.isEmpty() ? View.VISIBLE : View.GONE);
        filterButton.setVisibility(newItems.isEmpty() ? View.GONE : View.VISIBLE);
        applyFilter();
        // FlipPipe: D-pad focus starts on the first item, unless the
        // filter bar is already open and owns focus.
        if (!items.isEmpty()
                && (filterBarController == null || !filterBarController.isOpen())) {
            KeyHelper.focusFirstItem(recyclerView);
        }
    }

    // FlipPipe: narrow the picker items to the active filter query.
    private void applyFilter() {
        if (filterQuery.isEmpty()) {
            items = allItems;
        } else {
            final List<T> matches = new ArrayList<>();
            for (final T item : allItems) {
                if (ListFilterHelper.matchesText(getFilterText(item), filterQuery)) {
                    matches.add(item);
                }
            }
            items = matches;
        }
        recyclerView.setVisibility(allItems.isEmpty() ? View.GONE : View.VISIBLE);
        if (recyclerView.getAdapter() != null) {
            recyclerView.getAdapter().notifyDataSetChanged();
        }
        if (filterBarController != null) {
            filterBarController.updateEmptyState(
                    !filterQuery.isEmpty() && !allItems.isEmpty() && items.isEmpty());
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

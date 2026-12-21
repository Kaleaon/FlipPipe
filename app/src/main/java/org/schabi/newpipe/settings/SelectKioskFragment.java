/*
 * SPDX-FileCopyrightText: 2017-2022 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.settings;

import android.app.Dialog;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.error.ErrorUtil;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.KioskTranslator;
import org.schabi.newpipe.util.ListFilterHelper;
import org.schabi.newpipe.util.ServiceHelper;
import org.schabi.newpipe.util.ThemeHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

public class SelectKioskFragment extends DialogFragment {
    private SelectKioskAdapter selectKioskAdapter = null;

    private OnSelectedListener onSelectedListener = null;

    // FlipPipe: inline filter bar state for the kiosk list, mirroring
    // the channel/feed-group/playlist pickers (this dialog does not
    // extend BaseSelectItemFragment, so it wires the bar itself).
    private InlineFilterBarController filterBarController;
    private String filterQuery = "";

    public void setOnSelectedListener(final OnSelectedListener listener) {
        onSelectedListener = listener;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Init
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(STYLE_NO_TITLE, ThemeHelper.getMinWidthDialogTheme(requireContext()));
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
    public View onCreateView(final LayoutInflater inflater, final ViewGroup container,
                             final Bundle savedInstanceState) {
        final View v = inflater.inflate(R.layout.select_kiosk_fragment, container, false);
        final RecyclerView recyclerView = v.findViewById(R.id.items_list);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        try {
            selectKioskAdapter = new SelectKioskAdapter();
        } catch (final Exception e) {
            ErrorUtil.showUiErrorSnackbar(this, "Selecting kiosk", e);
        }
        recyclerView.setAdapter(selectKioskAdapter);

        // FlipPipe: the picker dialog has no options menu, so the
        // Filter button above the list opens the inline filter bar,
        // narrowing the kiosks by name as you type.
        filterQuery = "";
        filterBarController = new InlineFilterBarController(
                v, recyclerView,
                query -> {
                    filterQuery = query;
                    applyFilter();
                },
                () -> 0);
        final View filterButton = v.findViewById(R.id.filter_items_button);
        filterButton.setVisibility(selectKioskAdapter == null
                || selectKioskAdapter.getAllItemCount() == 0 ? View.GONE : View.VISIBLE);
        filterButton.setOnClickListener(view -> {
            if (filterBarController != null) {
                filterBarController.open();
            }
        });

        // FlipPipe: D-pad focus starts on the first kiosk.
        KeyHelper.focusFirstItem(recyclerView);

        return v;
    }

    @Override
    public void onDestroyView() {
        filterBarController = null;
        super.onDestroyView();
    }

    // FlipPipe: narrow the kiosk list to the active filter query.
    private void applyFilter() {
        if (selectKioskAdapter == null) {
            return;
        }
        selectKioskAdapter.setFilterQuery(filterQuery);
        if (filterBarController != null) {
            filterBarController.updateEmptyState(
                    !filterQuery.isEmpty()
                            && selectKioskAdapter.getAllItemCount() > 0
                            && selectKioskAdapter.getItemCount() == 0);
        }
    }

   /*//////////////////////////////////////////////////////////////////////////
    // Handle actions
    //////////////////////////////////////////////////////////////////////////*/

    private void clickedItem(final SelectKioskAdapter.Entry entry) {
        if (onSelectedListener != null) {
            onSelectedListener.onKioskSelected(entry.serviceId, entry.kioskId, entry.kioskName);
        }
        dismiss();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Interfaces
    //////////////////////////////////////////////////////////////////////////*/

    public interface OnSelectedListener {
        void onKioskSelected(int serviceId, String kioskId, String kioskName);
    }

    private class SelectKioskAdapter
            extends RecyclerView.Adapter<SelectKioskAdapter.SelectKioskItemHolder> {
        private final List<Entry> kioskList = new Vector<>();
        // FlipPipe: kioskList holds every kiosk; visibleList the
        // matches for the active filter query.
        private List<Entry> visibleList = kioskList;

        SelectKioskAdapter() throws Exception {
            for (final StreamingService service : NewPipe.getServices()) {
                for (final String kioskId : service.getKioskList().getAvailableKiosks()) {
                    final String name = String.format(getString(R.string.service_kiosk_string),
                            service.getServiceInfo().getName(),
                            KioskTranslator.getTranslatedKioskName(kioskId, getContext()));
                    kioskList.add(new Entry(ServiceHelper.getIcon(service.getServiceId()),
                            service.getServiceId(), kioskId, name));
                }
            }
        }

        // FlipPipe: narrow the visible kiosks to the filter query.
        void setFilterQuery(final String query) {
            if (query.isEmpty()) {
                visibleList = kioskList;
            } else {
                final List<Entry> matches = new ArrayList<>();
                for (final Entry entry : kioskList) {
                    if (ListFilterHelper.matchesText(entry.kioskName, query)) {
                        matches.add(entry);
                    }
                }
                visibleList = matches;
            }
            notifyDataSetChanged();
        }

        int getAllItemCount() {
            return kioskList.size();
        }

        public int getItemCount() {
            return visibleList.size();
        }

        @NonNull
        public SelectKioskItemHolder onCreateViewHolder(final ViewGroup parent, final int type) {
            final View item = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.select_kiosk_item, parent, false);
            return new SelectKioskItemHolder(item);
        }

        public void onBindViewHolder(final SelectKioskItemHolder holder, final int position) {
            final Entry entry = visibleList.get(position);
            holder.titleView.setText(entry.kioskName);
            holder.thumbnailView
                    .setImageDrawable(AppCompatResources.getDrawable(requireContext(), entry.icon));
            holder.view.setOnClickListener(view -> clickedItem(entry));
        }

        class Entry {
            final int icon;
            final int serviceId;
            final String kioskId;
            final String kioskName;

            Entry(final int i, final int si, final String ki, final String kn) {
                icon = i;
                serviceId = si;
                kioskId = ki;
                kioskName = kn;
            }
        }

        public class SelectKioskItemHolder extends RecyclerView.ViewHolder {
            public final View view;
            final ImageView thumbnailView;
            final TextView titleView;

            SelectKioskItemHolder(final View v) {
                super(v);
                this.view = v;
                thumbnailView = v.findViewById(R.id.itemThumbnailView);
                titleView = v.findViewById(R.id.itemTitleView);
            }
        }
    }
}

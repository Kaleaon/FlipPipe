/*
 * SPDX-FileCopyrightText: 2017-2024 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.fragments.list.kiosk;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.BundleCompat;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;

import org.schabi.newpipe.R;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.kiosk.KioskInfo;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandlerFactory;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.services.media_ccc.extractors.MediaCCCLiveStreamKiosk;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.BackPressable;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.KioskTranslator;
import org.schabi.newpipe.util.ListFilterHelper;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.QueuePickerHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.core.Single;

public class KioskFragment extends BaseListInfoFragment<StreamInfoItem, KioskInfo>
        implements BackPressable {
    // FlipPipe: menu ids for Play all and Queue options; activity
    // items use R.id values, so these cannot collide with them.
    private static final int MENU_PLAY_ALL_BACKGROUND = 1000;
    private static final int MENU_QUEUE_OPTIONS = 1001;

    private static final String KEY_KIOSK_ID = "kiosk_id";
    private static final String KEY_CONTENT_COUNTRY = "content_country";

    String kioskId = "";

    // FlipPipe: inline filter bar state. allKioskItems is every stream
    // loaded so far; the adapter shows only the streams matching
    // filterQuery, so Play all / queue options act on the matches
    // while a filter is active.
    private InlineFilterBarController filterBarController;
    private final List<StreamInfoItem> allKioskItems = new ArrayList<>();
    private String filterQuery = "";
    String kioskTranslatedName;
    ContentCountry contentCountry;

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    public static KioskFragment getInstance(final int serviceId) throws ExtractionException {
        return getInstance(serviceId, NewPipe.getService(serviceId)
                .getKioskList().getDefaultKioskId());
    }

    public static KioskFragment getInstance(final int serviceId, final String kioskId)
            throws ExtractionException {
        final KioskFragment instance = new KioskFragment();
        final StreamingService service = NewPipe.getService(serviceId);
        final ListLinkHandlerFactory kioskLinkHandlerFactory = service.getKioskList()
                .getListLinkHandlerFactoryByType(kioskId);
        instance.setInitialData(serviceId,
                kioskLinkHandlerFactory.fromId(kioskId).getUrl(), kioskId);
        instance.kioskId = kioskId;
        return instance;
    }

    public KioskFragment() {
        super(UserAction.REQUESTED_KIOSK);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        kioskTranslatedName = KioskTranslator.getTranslatedKioskName(kioskId, activity);
        name = kioskTranslatedName;
        contentCountry = Localization.getPreferredContentCountry(requireContext());
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_KIOSK_ID, kioskId);
        outState.putSerializable(KEY_CONTENT_COUNTRY, contentCountry);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull final Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        kioskId = savedInstanceState.getString(KEY_KIOSK_ID, kioskId);
        contentCountry = BundleCompat.getSerializable(
                savedInstanceState, KEY_CONTENT_COUNTRY, ContentCountry.class);
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        // A recreated view starts with an empty filter field, so drop
        // any stale query and restore the full loaded list.
        filterQuery = "";
        filterBarController = new InlineFilterBarController(
                rootView,
                itemsList,
                query -> {
                    filterQuery = query;
                    applyKioskFilter();
                },
                () -> 0);
        applyKioskFilter();
    }

    @Override
    public boolean onBackPressed() {
        return filterBarController != null && filterBarController.handleBackPressed();
    }

    @Override
    public void onDestroyView() {
        filterBarController = null;
        super.onDestroyView();
    }

    private void seedAllKioskItemsFromAdapter() {
        if (!allKioskItems.isEmpty()) {
            return;
        }
        for (final InfoItem item : infoListAdapter.getItemsList()) {
            if (item instanceof StreamInfoItem) {
                allKioskItems.add((StreamInfoItem) item);
            }
        }
    }

    private void applyKioskFilter() {
        if (infoListAdapter == null) {
            return;
        }
        seedAllKioskItemsFromAdapter();
        final List<StreamInfoItem> displayed = new ArrayList<>();
        for (final StreamInfoItem item : allKioskItems) {
            if (ListFilterHelper.matchesStreamInfoItem(item, filterQuery)) {
                displayed.add(item);
            }
        }
        infoListAdapter.clearStreamItemList();
        infoListAdapter.addInfoItemList(displayed);
        if (filterBarController != null) {
            filterBarController.updateEmptyState(
                    !filterQuery.isEmpty() && !allKioskItems.isEmpty()
                            && displayed.isEmpty());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!Localization.getPreferredContentCountry(requireContext()).equals(contentCountry)) {
            reloadContent();
        }
        if (useAsFrontPage && activity != null) {
            try {
                setTitle(kioskTranslatedName);
            } catch (final Exception e) {
                showSnackBarError(new ErrorInfo(e, UserAction.UI_ERROR, "Setting kiosk title"));
            }
        }
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_kiosk, container, false);
    }

    @Override
    public void onViewCreated(@NonNull final View rootView, final Bundle savedInstanceState) {
        super.onViewCreated(rootView, savedInstanceState);
        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull final Menu menu,
                                     @NonNull final MenuInflater inflater) {
                populateOptionsMenu(menu);
            }

            @Override
            public void onPrepareMenu(@NonNull final Menu menu) {
                updateActionBar();
            }

            @Override
            public boolean onMenuItemSelected(@NonNull final MenuItem item) {
                return handleMenuItemSelected(item);
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Menu
    //////////////////////////////////////////////////////////////////////////*/

    private void populateOptionsMenu(@NonNull final Menu menu) {
        // FlipPipe: Play all or open the two-step D-pad queue picker.
        menu.add(0, MENU_PLAY_ALL_BACKGROUND, 0,
                        R.string.kiosk_play_all_background)
                .setIcon(R.drawable.ic_playlist_play)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        menu.add(0, MENU_QUEUE_OPTIONS, 1, R.string.queue_options)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: inline filter bar narrows loaded streams by
        // title or uploader.
        menu.add(0, R.id.action_filter, 2, R.string.filter)
                .setIcon(R.drawable.ic_search)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
    }

    private boolean handleMenuItemSelected(@NonNull final MenuItem item) {
        if (item.getItemId() == R.id.action_filter) {
            if (filterBarController != null) {
                filterBarController.open();
            }
            return true;
        } else if (item.getItemId() == MENU_PLAY_ALL_BACKGROUND) {
            QueuePickerHelper.executeQueueAction(requireContext(),
                    getLoadedStreams(), QueuePickerHelper.QueueAction.PLAY);
            return true;
        } else if (item.getItemId() == MENU_QUEUE_OPTIONS) {
            QueuePickerHelper.showStandardDurationSlicePicker(
                    requireContext(),
                    R.string.queue_options_title,
                    (slice, action) -> {
                        final List<StreamInfoItem> streams =
                                QueuePickerHelper.sliceStreams(getLoadedStreams(), slice);
                        QueuePickerHelper.executeQueueAction(requireContext(), streams, action);
                    });
            return true;
        }
        return false;
    }

    private List<StreamInfoItem> getLoadedStreams() {
        return infoListAdapter.getItemsList().stream()
                .filter(StreamInfoItem.class::isInstance)
                .map(StreamInfoItem.class::cast)
                .collect(Collectors.toList());
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Load and handle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void startLoading(final boolean forceLoad) {
        // A fresh load replaces the loaded streams entirely.
        allKioskItems.clear();
        super.startLoading(forceLoad);
    }

    @Override
    public Single<KioskInfo> loadResult(final boolean forceReload) {
        contentCountry = Localization.getPreferredContentCountry(requireContext());
        return ExtractorHelper.getKioskInfo(serviceId, url, forceReload);
    }

    @Override
    public Single<ListExtractor.InfoItemsPage<StreamInfoItem>> loadMoreItemsLogic() {
        return ExtractorHelper.getMoreKioskItems(serviceId, url, currentNextPage);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void handleNextItems(
            final ListExtractor.InfoItemsPage<StreamInfoItem> result) {
        seedAllKioskItemsFromAdapter();
        super.handleNextItems(result);
        // Newly loaded streams join the full list, then the active
        // filter (if any) decides which of them are shown.
        allKioskItems.addAll(result.getItems());
        applyKioskFilter();
    }

    @Override
    public void handleResult(@NonNull final KioskInfo result) {
        final boolean adapterWasEmpty = infoListAdapter.getItemsList().isEmpty();
        super.handleResult(result);
        if (adapterWasEmpty) {
            // Fresh load: the first page is the full loaded list.
            allKioskItems.clear();
            allKioskItems.addAll(result.getRelatedItems());
        }
        applyKioskFilter();

        name = kioskTranslatedName;
        setTitle(kioskTranslatedName);
    }

    @Override
    public void showEmptyState() {
        // show "no live streams" for live stream kiosk
        super.showEmptyState();
        if (MediaCCCLiveStreamKiosk.KIOSK_ID.equals(currentInfo.getId())
                && ServiceList.MediaCCC.getServiceId() == currentInfo.getServiceId()) {
            setEmptyStateMessage(R.string.no_live_streams);
        }
    }
}

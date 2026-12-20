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
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.util.ActionPickerDialog;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.KioskTranslator;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.NavigationHelper;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.core.Single;

public class KioskFragment extends BaseListInfoFragment<StreamInfoItem, KioskInfo> {
    // FlipPipe: menu id for opening the kiosk play/queue picker; no
    // other menu items are added here, and activity items use R.id values.
    private static final int MENU_PLAY_QUEUE_KIOSK = 1000;

    private static final String KEY_KIOSK_ID = "kiosk_id";
    private static final String KEY_CONTENT_COUNTRY = "content_country";

    String kioskId = "";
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
        // FlipPipe: open a two-step keypad-indexed picker for all,
        // shortest 25, or longest 25 kiosk streams by playback mode.
        menu.add(0, MENU_PLAY_QUEUE_KIOSK, 0,
                        R.string.action_picker_play_queue)
                .setIcon(R.drawable.ic_playlist_play)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
    }

    private boolean handleMenuItemSelected(@NonNull final MenuItem item) {
        if (item.getItemId() == MENU_PLAY_QUEUE_KIOSK) {
            showKioskPlayQueuePicker();
            return true;
        }
        return false;
    }

    private void showKioskPlayQueuePicker() {
        final android.content.Context context = requireContext();
        ActionPickerDialog.showPlayQueuePicker(
                context,
                R.string.action_picker_play_queue,
                Arrays.asList(
                        ActionPickerDialog.PlaySlice.of(
                                context, R.string.all,
                                mode -> dispatchKioskPlayback(0, mode)),
                        ActionPickerDialog.PlaySlice.of(
                                context, R.string.action_picker_slice_shortest_25,
                                mode -> dispatchKioskPlayback(1, mode)),
                        ActionPickerDialog.PlaySlice.of(
                                context, R.string.action_picker_slice_longest_25,
                                mode -> dispatchKioskPlayback(2, mode))
                )
        );
    }

    private void dispatchKioskPlayback(final int sliceType,
                                       final ActionPickerDialog.PlayMode mode) {
        List<StreamInfoItem> streams = infoListAdapter.getItemsList().stream()
                .filter(StreamInfoItem.class::isInstance)
                .map(StreamInfoItem.class::cast)
                .collect(Collectors.toList());
        if (sliceType == 1) {
            streams = streams.stream()
                    .filter(stream -> stream.getDuration() > 0)
                    .sorted(Comparator
                            .comparingLong(StreamInfoItem::getDuration)
                            .thenComparing(stream ->
                                    stream.getName().toLowerCase(Locale.ROOT)))
                    .limit(25)
                    .collect(Collectors.toList());
        } else if (sliceType == 2) {
            streams = streams.stream()
                    .filter(stream -> stream.getDuration() > 0)
                    .sorted(Comparator
                            .comparingLong(StreamInfoItem::getDuration)
                            .reversed()
                            .thenComparing(stream ->
                                    stream.getName().toLowerCase(Locale.ROOT)))
                    .limit(25)
                    .collect(Collectors.toList());
        }
        if (streams.isEmpty()) {
            return;
        }
        final SinglePlayQueue queue = new SinglePlayQueue(streams, 0);
        switch (mode) {
            case ENQUEUE:
                NavigationHelper.enqueueOnPlayer(requireContext(), queue);
                break;
            case ENQUEUE_NEXT:
                NavigationHelper.enqueueNextOnPlayer(requireContext(), queue);
                break;
            case SHUFFLE:
                KeyHelper.shufflePlayInBackground(requireContext(), queue);
                break;
            case PLAY:
            default:
                NavigationHelper.playOnBackgroundPlayer(requireContext(), queue, false);
                break;
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Load and handle
    //////////////////////////////////////////////////////////////////////////*/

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
    public void handleResult(@NonNull final KioskInfo result) {
        super.handleResult(result);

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

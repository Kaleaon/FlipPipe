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
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.KioskTranslator;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.NavigationHelper;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.core.Single;

public class KioskFragment extends BaseListInfoFragment<StreamInfoItem, KioskInfo> {
    // FlipPipe: menu id for playing the whole kiosk list; no other
    // menu items are added here, and activity items use R.id values.
    private static final int MENU_PLAY_ALL_BACKGROUND = 1000;
    private static final int MENU_ENQUEUE_ALL = 1001;
    private static final int MENU_SHUFFLE_ALL = 1002;
    private static final int MENU_ENQUEUE_NEXT_ALL = 1003;
    private static final int MENU_PLAY_SHORTEST = 1004;
    private static final int MENU_SHUFFLE_SHORTEST = 1005;
    private static final int MENU_ENQUEUE_SHORTEST = 1006;
    private static final int MENU_ENQUEUE_NEXT_SHORTEST = 1007;
    private static final int MENU_PLAY_LONGEST = 1008;
    private static final int MENU_SHUFFLE_LONGEST = 1009;
    private static final int MENU_ENQUEUE_LONGEST = 1010;
    private static final int MENU_ENQUEUE_NEXT_LONGEST = 1011;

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
        // FlipPipe: play the whole kiosk list as a background queue,
        // like Play All on a playlist; trending could only be opened
        // one stream at a time before.
        menu.add(0, MENU_PLAY_ALL_BACKGROUND, 0,
                        R.string.kiosk_play_all_background)
                .setIcon(R.drawable.ic_playlist_play)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or append the whole list to the current queue
        // instead of replacing it.
        menu.add(0, MENU_ENQUEUE_ALL, 1,
                        R.string.kiosk_enqueue_all)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or insert the whole list right after the
        // current track.
        menu.add(0, MENU_ENQUEUE_NEXT_ALL, 2,
                        R.string.kiosk_enqueue_next)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or shuffle-play the whole list, like 9 on a play
        // button.
        menu.add(0, MENU_SHUFFLE_ALL, 3,
                        R.string.kiosk_shuffle_background)
                .setIcon(R.drawable.ic_shuffle)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or play the twenty-five shortest streams,
        // shortest first, for a quick listen; live/unknown
        // durations are left out.
        menu.add(0, MENU_PLAY_SHORTEST, 4,
                        R.string.kiosk_play_shortest)
                .setIcon(R.drawable.ic_playlist_play)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or shuffle-play that same shortest set.
        menu.add(0, MENU_SHUFFLE_SHORTEST, 5,
                        R.string.kiosk_shuffle_shortest)
                .setIcon(R.drawable.ic_shuffle)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or append that same shortest set to the queue.
        menu.add(0, MENU_ENQUEUE_SHORTEST, 6,
                        R.string.kiosk_enqueue_shortest)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or insert that same shortest set right after
        // the current track.
        menu.add(0, MENU_ENQUEUE_NEXT_SHORTEST, 7,
                        R.string.kiosk_enqueue_next_shortest)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or play the twenty-five longest streams,
        // longest first, for settling in; live/unknown
        // durations are left out.
        menu.add(0, MENU_PLAY_LONGEST, 8,
                        R.string.kiosk_play_longest)
                .setIcon(R.drawable.ic_playlist_play)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or shuffle-play that same longest set.
        menu.add(0, MENU_SHUFFLE_LONGEST, 9,
                        R.string.kiosk_shuffle_longest)
                .setIcon(R.drawable.ic_shuffle)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or append that same longest set to the queue.
        menu.add(0, MENU_ENQUEUE_LONGEST, 10,
                        R.string.kiosk_enqueue_longest)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or insert that same longest set right after
        // the current track.
        menu.add(0, MENU_ENQUEUE_NEXT_LONGEST, 11,
                        R.string.kiosk_enqueue_next_longest)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
    }

    private boolean handleMenuItemSelected(@NonNull final MenuItem item) {
        if (item.getItemId() == MENU_PLAY_ALL_BACKGROUND
                || item.getItemId() == MENU_ENQUEUE_ALL
                || item.getItemId() == MENU_ENQUEUE_NEXT_ALL
                || item.getItemId() == MENU_SHUFFLE_ALL
                || item.getItemId() == MENU_PLAY_SHORTEST
                || item.getItemId() == MENU_SHUFFLE_SHORTEST
                || item.getItemId() == MENU_ENQUEUE_SHORTEST
                || item.getItemId() == MENU_ENQUEUE_NEXT_SHORTEST
                || item.getItemId() == MENU_PLAY_LONGEST
                || item.getItemId() == MENU_SHUFFLE_LONGEST
                || item.getItemId() == MENU_ENQUEUE_LONGEST
                || item.getItemId() == MENU_ENQUEUE_NEXT_LONGEST) {
            List<StreamInfoItem> streams = infoListAdapter.getItemsList().stream()
                    .filter(StreamInfoItem.class::isInstance)
                    .map(StreamInfoItem.class::cast)
                    .collect(Collectors.toList());
            if (item.getItemId() == MENU_PLAY_SHORTEST
                    || item.getItemId() == MENU_SHUFFLE_SHORTEST
                    || item.getItemId() == MENU_ENQUEUE_SHORTEST
                    || item.getItemId() == MENU_ENQUEUE_NEXT_SHORTEST) {
                // FlipPipe: the twenty-five shortest known durations,
                // shortest first, title tiebreak; live/unknown out.
                streams = streams.stream()
                        .filter(stream -> stream.getDuration() > 0)
                        .sorted(Comparator
                                .comparingLong(StreamInfoItem::getDuration)
                                .thenComparing(stream ->
                                        stream.getName()
                                                .toLowerCase(Locale.ROOT)))
                        .limit(25)
                        .collect(Collectors.toList());
            } else if (item.getItemId() == MENU_PLAY_LONGEST
                    || item.getItemId() == MENU_SHUFFLE_LONGEST
                    || item.getItemId() == MENU_ENQUEUE_LONGEST
                    || item.getItemId() == MENU_ENQUEUE_NEXT_LONGEST) {
                // FlipPipe: the twenty-five longest known durations,
                // longest first, title tiebreak; live/unknown out.
                streams = streams.stream()
                        .filter(stream -> stream.getDuration() > 0)
                        .sorted(Comparator
                                .comparingLong(StreamInfoItem::getDuration)
                                .reversed()
                                .thenComparing(stream ->
                                        stream.getName()
                                                .toLowerCase(Locale.ROOT)))
                        .limit(25)
                        .collect(Collectors.toList());
            }
            if (!streams.isEmpty()) {
                if (item.getItemId() == MENU_ENQUEUE_ALL
                        || item.getItemId() == MENU_ENQUEUE_SHORTEST
                        || item.getItemId() == MENU_ENQUEUE_LONGEST) {
                    NavigationHelper.enqueueOnPlayer(requireContext(),
                            new SinglePlayQueue(streams, 0));
                } else if (item.getItemId() == MENU_ENQUEUE_NEXT_ALL
                        || item.getItemId() == MENU_ENQUEUE_NEXT_SHORTEST
                        || item.getItemId() == MENU_ENQUEUE_NEXT_LONGEST) {
                    NavigationHelper.enqueueNextOnPlayer(requireContext(),
                            new SinglePlayQueue(streams, 0));
                } else if (item.getItemId() == MENU_SHUFFLE_ALL
                        || item.getItemId() == MENU_SHUFFLE_SHORTEST
                        || item.getItemId() == MENU_SHUFFLE_LONGEST) {
                    KeyHelper.shufflePlayInBackground(requireContext(),
                            new SinglePlayQueue(streams, 0));
                } else {
                    NavigationHelper.playOnBackgroundPlayer(requireContext(),
                            new SinglePlayQueue(streams, 0), false);
                }
            }
            return true;
        }
        return false;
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

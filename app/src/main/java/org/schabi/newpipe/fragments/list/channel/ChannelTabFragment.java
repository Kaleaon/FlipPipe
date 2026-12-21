package org.schabi.newpipe.fragments.list.channel;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.BundleCompat;

import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.PlaylistControlBinding;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandlerFactory;
import org.schabi.newpipe.extractor.linkhandler.ReadyChannelTabListLinkHandler;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.BackPressable;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.fragments.list.playlist.PlaylistControlViewHolder;
import org.schabi.newpipe.player.playqueue.ChannelTabPlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.util.ChannelTabHelper;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.ListFilterHelper;
import org.schabi.newpipe.util.PlayButtonHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.core.Single;

public class ChannelTabFragment extends BaseListInfoFragment<InfoItem, ChannelTabInfo>
        implements PlaylistControlViewHolder, BackPressable {
    private static final String KEY_TAB_HANDLER = "tab_handler";
    private static final String KEY_CHANNEL_NAME = "channel_name";

    protected ListLinkHandler tabHandler;
    protected String channelName;

    private PlaylistControlBinding playlistControlBinding;

    // FlipPipe: inline filter bar state. allTabItems is every item
    // loaded so far; the adapter shows only the items matching
    // filterQuery, so the play controls act on the matches while a
    // filter is active.
    private InlineFilterBarController filterBarController;
    private final List<InfoItem> allTabItems = new ArrayList<>();
    private String filterQuery = "";

    /**
     * Replacement for {@code tabHandler} without the raw data it may contain.
     * Created on a background thread as {@code BandcampChannelLinkHandlerFactory}
     * performs network requests, which must not be performed on the main thread.
     */
    @Nullable
    private ListLinkHandler lightweightTabHandler;

    @NonNull
    public static ChannelTabFragment getInstance(final int serviceId,
                                                 final ListLinkHandler tabHandler,
                                                 final String channelName) {
        final ChannelTabFragment instance = new ChannelTabFragment();
        instance.serviceId = serviceId;
        instance.tabHandler = tabHandler;
        instance.channelName = channelName;
        return instance;
    }

    public ChannelTabFragment() {
        super(UserAction.REQUESTED_CHANNEL);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putSerializable(KEY_TAB_HANDLER, tabHandler);
        outState.putString(KEY_CHANNEL_NAME, channelName);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull final Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        tabHandler = BundleCompat.getSerializable(
                savedInstanceState, KEY_TAB_HANDLER, ListLinkHandler.class);
        channelName = savedInstanceState.getString(KEY_CHANNEL_NAME);
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_channel_tab, container, false);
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
                    applyTabFilter();
                },
                () -> infoListAdapter.hasHeader() ? 1 : 0);
        applyTabFilter();
    }

    // FlipPipe: called from the channel options menu (Filter) and from
    // the parent fragment's Back handling.
    public void openFilterBar() {
        if (filterBarController != null) {
            filterBarController.open();
        }
    }

    @Override
    public boolean onBackPressed() {
        return filterBarController != null && filterBarController.handleBackPressed();
    }

    private void seedAllTabItemsFromAdapter() {
        if (!allTabItems.isEmpty()) {
            return;
        }
        allTabItems.addAll(infoListAdapter.getItemsList());
    }

    private void applyTabFilter() {
        if (infoListAdapter == null) {
            return;
        }
        seedAllTabItemsFromAdapter();
        final List<InfoItem> displayed = new ArrayList<>();
        for (final InfoItem item : allTabItems) {
            if (ListFilterHelper.matchesInfoItem(item, filterQuery)) {
                displayed.add(item);
            }
        }
        infoListAdapter.clearStreamItemList();
        infoListAdapter.addInfoItemList(displayed);
        if (filterBarController != null) {
            filterBarController.updateEmptyState(
                    !filterQuery.isEmpty() && !allTabItems.isEmpty()
                            && displayed.isEmpty());
        }
    }

    @Override
    public void startLoading(final boolean forceLoad) {
        // A fresh load replaces the loaded items entirely.
        allTabItems.clear();
        super.startLoading(forceLoad);
    }

    @Override
    public void handleNextItems(final ListExtractor.InfoItemsPage<InfoItem> result) {
        seedAllTabItemsFromAdapter();
        super.handleNextItems(result);
        // Newly loaded items join the full list, then the active
        // filter (if any) decides which of them are shown.
        allTabItems.addAll(result.getItems());
        applyTabFilter();
    }

    @Override
    public void onDestroyView() {
        filterBarController = null;
        super.onDestroyView();
        playlistControlBinding = null;
    }

    @Override
    protected Supplier<View> getListHeaderSupplier() {
        if (ChannelTabHelper.isStreamsTab(tabHandler)) {
            playlistControlBinding = PlaylistControlBinding
                    .inflate(activity.getLayoutInflater(), itemsList, false);
            return playlistControlBinding::getRoot;
        }
        return null;
    }

    @Override
    protected Single<ChannelTabInfo> loadResult(final boolean forceLoad) {
        return ExtractorHelper.getChannelTab(serviceId, tabHandler, forceLoad)
                // Creating the lightweight handler may perform network requests, so it must not
                // happen on the main thread.
                .doOnSuccess(result ->
                        lightweightTabHandler = createLightweightTabHandler(result, tabHandler));
    }

    @Override
    protected Single<ListExtractor.InfoItemsPage<InfoItem>> loadMoreItemsLogic() {
        return ExtractorHelper.getMoreChannelTabItems(serviceId, tabHandler, currentNextPage);
    }

    @Override
    public void setTitle(final String title) {
        // The channel name is displayed as title in the toolbar.
        // The title is always a description of the content of the tab fragment.
        // It should be unique for each channel because multiple channel tabs
        // can be added to the main page. Therefore, the channel name is used.
        // Using the title variable would cause the title to be the same for all channel tabs.
        super.setTitle(channelName);
    }

    @Override
    protected void updateActionBar() {
        // Nothing to do - child tab should not alter parent ActionBar
    }

    /**
     * Creates a link handler with the same properties as {@code handler}, but without the raw
     * data a {@link ReadyChannelTabListLinkHandler} may contain. Must not be called on the main
     * thread, since some services perform network requests to build the link handler.
     *
     * @param result  the loaded tab info, used to get the service's channel tab factory
     * @param handler the link handler that was used to load the tab
     * @return the lightweight link handler, or {@code null} if it is not needed or could not
     *         be created
     */
    @Nullable
    private ListLinkHandler createLightweightTabHandler(final ChannelTabInfo result,
                                                        final ListLinkHandler handler) {
        // FIXME this is a really hacky workaround, to avoid storing useless data in the fragment
        //  state. The problem is, `ReadyChannelTabListLinkHandler` might contain raw JSON data that
        //  uses a lot of memory (e.g. ~800KB for YouTube). While 800KB doesn't seem much, if
        //  you combine just a couple of channel tab fragments you easily go over the 1MB
        //  save&restore transaction limit, and get `TransactionTooLargeException`s. A proper
        //  solution would require rethinking about `ReadyChannelTabListLinkHandler`s.
        if (handler instanceof ReadyChannelTabListLinkHandler) {
            try {
                // once the tab info has been loaded, the parsed data was already saved to cache, so
                // we can discard any raw data in ReadyChannelTabListLinkHandler and create a
                // link handler with identical properties, but without any raw data
                final ListLinkHandlerFactory channelTabLHFactory = result.getService()
                        .getChannelTabLHFactory();
                if (channelTabLHFactory != null) {
                    // some services do not have a ChannelTabLHFactory
                    return channelTabLHFactory.fromQuery(handler.getId(),
                            handler.getContentFilters(), handler.getSortFilter());
                }
            } catch (final ParsingException e) {
                // silently ignore the error, as the app can continue to function normally
                Log.w(TAG, "Could not recreate channel tab handler", e);
            }
        }
        return null;
    }

    @Override
    public void handleResult(@NonNull final ChannelTabInfo result) {
        final boolean adapterWasEmpty = infoListAdapter.getItemsList().isEmpty();
        super.handleResult(result);

        // Swap in the lightweight handler prepared in loadResult(), now that we are on main thread
        if (lightweightTabHandler != null) {
            tabHandler = lightweightTabHandler;
            lightweightTabHandler = null;
        }

        if (playlistControlBinding != null) {
            // PlaylistControls should be visible only if there is some item in
            // infoListAdapter other than header
            if (infoListAdapter.getItemCount() > 1) {
                playlistControlBinding.getRoot().setVisibility(View.VISIBLE);
            } else {
                playlistControlBinding.getRoot().setVisibility(View.GONE);
            }

            PlayButtonHelper.initPlaylistControlClickListener(
                    activity, playlistControlBinding, this);
        }

        if (adapterWasEmpty) {
            allTabItems.clear();
            // Fresh load: the first page is the full loaded list. (On a
            // re-handle the adapter already holds the items and
            // allTabItems is already in sync.)
            allTabItems.addAll(result.getRelatedItems());
        }
        applyTabFilter();
    }

    @Override
    public PlayQueue getPlayQueue() {
        final List<StreamInfoItem> streamItems = infoListAdapter.getItemsList().stream()
                .filter(StreamInfoItem.class::isInstance)
                .map(StreamInfoItem.class::cast)
                .collect(Collectors.toList());

        return new ChannelTabPlayQueue(currentInfo.getServiceId(), tabHandler,
                // While filtering, queue only the matches: do not let
                // the queue fetch further unfiltered tab pages.
                filterQuery.isEmpty() ? currentNextPage : null,
                streamItems, 0);
    }
}

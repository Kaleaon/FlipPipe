package org.schabi.newpipe.fragments.list.videos;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.RelatedItemsHeaderBinding;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.info_list.ItemViewMode;
import org.schabi.newpipe.info_list.dialog.InfoItemDialog;
import org.schabi.newpipe.ktx.ViewUtils;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.ListFilterHelper;
import org.schabi.newpipe.util.QueuePickerHelper;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.core.Single;

public class RelatedItemsFragment extends BaseListInfoFragment<InfoItem, RelatedItemsInfo>
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String INFO_KEY = "related_info_key";

    private RelatedItemsInfo relatedItemsInfo;

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    private RelatedItemsHeaderBinding headerBinding;

    // FlipPipe: inline filter bar state for the loaded related items.
    // allRelatedItems keeps the full list; the adapter shows only the
    // items matching relatedFilterQuery, so the header play/queue
    // actions act on the matches while a filter is active.
    private InlineFilterBarController filterBarController;
    private final List<InfoItem> allRelatedItems = new ArrayList<>();
    private String relatedFilterQuery = "";

    public static RelatedItemsFragment getInstance(final StreamInfo info) {
        final RelatedItemsFragment instance = new RelatedItemsFragment();
        instance.setInitialData(info);
        return instance;
    }

    public RelatedItemsFragment() {
        super(UserAction.REQUESTED_STREAM);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_related_items, container, false);
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        // A recreated view starts with an empty filter field, so drop
        // any stale query and restore the full loaded list.
        relatedFilterQuery = "";
        filterBarController = new InlineFilterBarController(
                rootView,
                itemsList,
                query -> {
                    relatedFilterQuery = query;
                    applyRelatedFilter();
                },
                () -> infoListAdapter.hasHeader() ? 1 : 0);
        applyRelatedFilter();
    }

    @Override
    public void onDestroyView() {
        headerBinding = null;
        filterBarController = null;
        super.onDestroyView();
    }

    /**
     * FlipPipe: let the parent detail fragment offer Back to the
     * filter bar before its own history/fullscreen handling.
     *
     * @return true if Back cleared and closed the filter bar
     */
    public boolean handleFilterBackPressed() {
        return filterBarController != null && filterBarController.handleBackPressed();
    }

    private void applyRelatedFilter() {
        if (infoListAdapter == null) {
            return;
        }
        if (allRelatedItems.isEmpty()) {
            allRelatedItems.addAll(infoListAdapter.getItemsList());
        }
        final List<InfoItem> displayed = new ArrayList<>();
        for (final InfoItem item : allRelatedItems) {
            if (ListFilterHelper.matchesInfoItem(item, relatedFilterQuery)) {
                displayed.add(item);
            }
        }
        infoListAdapter.clearStreamItemList();
        infoListAdapter.addInfoItemList(displayed);
        if (filterBarController != null) {
            filterBarController.updateEmptyState(
                    !relatedFilterQuery.isEmpty() && !allRelatedItems.isEmpty()
                            && displayed.isEmpty());
        }
    }

    @Override
    protected Supplier<View> getListHeaderSupplier() {
        if (relatedItemsInfo == null || relatedItemsInfo.getRelatedItems() == null) {
            return null;
        }

        headerBinding = RelatedItemsHeaderBinding
                .inflate(activity.getLayoutInflater(), itemsList, false);

        final SharedPreferences pref = PreferenceManager
                .getDefaultSharedPreferences(requireContext());
        final boolean autoplay = pref.getBoolean(getString(R.string.auto_queue_key), true);
        headerBinding.autoplaySwitch.setChecked(autoplay);
        headerBinding.autoplaySwitch.setOnCheckedChangeListener((compoundButton, b) ->
                PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
                        .putBoolean(getString(R.string.auto_queue_key), b).apply());

        // FlipPipe: Play all directly or open the two-step D-pad picker
        // for all, 25 shortest, and 25 longest slices.
        headerBinding.playRelatedBackground.setOnClickListener(view ->
                QueuePickerHelper.executeQueueAction(requireContext(),
                        getRelatedStreams(), QueuePickerHelper.QueueAction.PLAY));
        headerBinding.queueOptionsRelated.setOnClickListener(view ->
                QueuePickerHelper.showStandardDurationSlicePicker(
                        requireContext(),
                        R.string.queue_options_title,
                        (slice, action) -> {
                            final List<StreamInfoItem> streams =
                                    QueuePickerHelper.sliceStreams(getRelatedStreams(), slice);
                            QueuePickerHelper.executeQueueAction(
                                    requireContext(), streams, action);
                        }));

        // FlipPipe: this tab has no options menu, so the header Filter
        // button opens the inline filter bar above the list.
        headerBinding.filterRelated.setOnClickListener(view -> {
            if (filterBarController != null) {
                filterBarController.open();
            }
        });

        return headerBinding::getRoot;
    }

    private List<StreamInfoItem> getRelatedStreams() {
        if (infoListAdapter == null) {
            return Collections.emptyList();
        }
        return infoListAdapter.getItemsList().stream()
                .filter(StreamInfoItem.class::isInstance)
                .map(StreamInfoItem.class::cast)
                .collect(Collectors.toList());
    }

    @Override
    protected Single<ListExtractor.InfoItemsPage<InfoItem>> loadMoreItemsLogic() {
        return Single.fromCallable(ListExtractor.InfoItemsPage::emptyPage);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected Single<RelatedItemsInfo> loadResult(final boolean forceLoad) {
        return Single.fromCallable(() -> relatedItemsInfo);
    }

    @Override
    public void showLoading() {
        super.showLoading();
        if (headerBinding != null) {
            headerBinding.getRoot().setVisibility(View.INVISIBLE);
        }
    }

    @Override
    public void handleResult(@NonNull final RelatedItemsInfo result) {
        super.handleResult(result);
        // FlipPipe: seed the full list and re-apply any active filter.
        applyRelatedFilter();

        if (headerBinding != null) {
            headerBinding.getRoot().setVisibility(View.VISIBLE);
        }
        ViewUtils.slideUp(requireView(), 120, 96, 0.06f);

    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void setTitle(final String title) {
        // Nothing to do - override parent
    }

    @Override
    protected void updateActionBar() {
        // Nothing to do - override parent
    }

    private void setInitialData(final StreamInfo info) {
        super.setInitialData(info.getServiceId(), info.getUrl(), info.getName());
        if (this.relatedItemsInfo == null) {
            this.relatedItemsInfo = new RelatedItemsInfo(info);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putSerializable(INFO_KEY, relatedItemsInfo);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull final Bundle savedState) {
        super.onRestoreInstanceState(savedState);
        final Serializable serializable = savedState.getSerializable(INFO_KEY);
        if (serializable instanceof RelatedItemsInfo) {
            this.relatedItemsInfo = (RelatedItemsInfo) serializable;
        }
    }

    @Override
    public void onSharedPreferenceChanged(final SharedPreferences sharedPreferences,
                                          final String key) {
        if (headerBinding != null && getString(R.string.auto_queue_key).equals(key)) {
            headerBinding.autoplaySwitch.setChecked(sharedPreferences.getBoolean(key, false));
        }
    }

    @Override
    protected ItemViewMode getItemViewMode() {
        ItemViewMode mode = super.getItemViewMode();
        // Only list mode is supported. Either List or card will be used.
        if (mode != ItemViewMode.LIST && mode != ItemViewMode.CARD) {
            mode = ItemViewMode.LIST;
        }
        return mode;
    }

    @Override
    protected void showInfoItemDialog(final StreamInfoItem item) {
        // Try and attach the InfoItemDialog to the parent fragment of the RelatedItemsFragment
        // so that its context is not lost when the RelatedItemsFragment is reinitialized,
        // e.g. when a new stream is loaded in a parent VideoDetailFragment.
        final Fragment parentFragment = getParentFragment();
        if (parentFragment != null) {
            try {
                new InfoItemDialog.Builder(
                        parentFragment.getActivity(),
                        parentFragment.getContext(),
                        parentFragment,
                        item
                ).create().show();
            } catch (final IllegalArgumentException e) {
                InfoItemDialog.Builder.reportErrorDuringInitialization(e, item);
            }
        } else {
            super.showInfoItemDialog(item);
        }
    }

}

package org.schabi.newpipe.fragments.list.videos;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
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
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.util.ActionPickerDialog;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.NavigationHelper;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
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
    public void onDestroyView() {
        headerBinding = null;
        super.onDestroyView();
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

        // FlipPipe: open a two-step keypad-indexed picker for all,
        // shortest 25, or longest 25 related streams by playback mode.
        headerBinding.playRelatedActions.setOnClickListener(view -> showRelatedPlayPicker());

        return headerBinding::getRoot;
    }

    private void showRelatedPlayPicker() {
        final android.content.Context context = requireContext();
        ActionPickerDialog.showPlayQueuePicker(
                context,
                R.string.action_picker_play_related,
                Arrays.asList(
                        ActionPickerDialog.PlaySlice.of(
                                context,
                                R.string.action_picker_slice_all_related,
                                mode -> playRelated(relatedActionForMode(mode,
                                        RelatedAction.PLAY,
                                        RelatedAction.ENQUEUE,
                                        RelatedAction.ENQUEUE_NEXT,
                                        RelatedAction.SHUFFLE))
                        ),
                        ActionPickerDialog.PlaySlice.of(
                                context,
                                R.string.action_picker_slice_shortest_25,
                                mode -> playRelated(relatedActionForMode(mode,
                                        RelatedAction.PLAY_SHORTEST,
                                        RelatedAction.ENQUEUE_SHORTEST,
                                        RelatedAction.ENQUEUE_SHORTEST_NEXT,
                                        RelatedAction.SHUFFLE_SHORTEST))
                        ),
                        ActionPickerDialog.PlaySlice.of(
                                context,
                                R.string.action_picker_slice_longest_25,
                                mode -> playRelated(relatedActionForMode(mode,
                                        RelatedAction.PLAY_LONGEST,
                                        RelatedAction.ENQUEUE_LONGEST,
                                        RelatedAction.ENQUEUE_LONGEST_NEXT,
                                        RelatedAction.SHUFFLE_LONGEST))
                        )
                )
        );
    }

    private static RelatedAction relatedActionForMode(final ActionPickerDialog.PlayMode mode,
                                                      final RelatedAction play,
                                                      final RelatedAction enqueue,
                                                      final RelatedAction enqueueNext,
                                                      final RelatedAction shuffle) {
        switch (mode) {
            case ENQUEUE:
                return enqueue;
            case ENQUEUE_NEXT:
                return enqueueNext;
            case SHUFFLE:
                return shuffle;
            case PLAY:
            default:
                return play;
        }
    }

    private enum RelatedAction {
        PLAY, ENQUEUE, ENQUEUE_NEXT, SHUFFLE, PLAY_SHORTEST, SHUFFLE_SHORTEST,
        ENQUEUE_SHORTEST, ENQUEUE_SHORTEST_NEXT, PLAY_LONGEST, SHUFFLE_LONGEST,
        ENQUEUE_LONGEST, ENQUEUE_LONGEST_NEXT
    }

    private void playRelated(final RelatedAction action) {
        if (infoListAdapter == null) {
            return;
        }
        List<StreamInfoItem> streams = infoListAdapter.getItemsList().stream()
                .filter(StreamInfoItem.class::isInstance)
                .map(StreamInfoItem.class::cast)
                .collect(Collectors.toList());
        if (action == RelatedAction.PLAY_SHORTEST
                || action == RelatedAction.SHUFFLE_SHORTEST
                || action == RelatedAction.ENQUEUE_SHORTEST
                || action == RelatedAction.ENQUEUE_SHORTEST_NEXT
                || action == RelatedAction.PLAY_LONGEST
                || action == RelatedAction.SHUFFLE_LONGEST
                || action == RelatedAction.ENQUEUE_LONGEST
                || action == RelatedAction.ENQUEUE_LONGEST_NEXT) {
            // FlipPipe: twenty-five shortest related streams with a
            // known duration, shortest first; live/unknown left out.
            // Longest actions take the twenty-five longest instead,
            // longest first.
            Comparator<StreamInfoItem> byDuration =
                    Comparator.comparingLong(StreamInfoItem::getDuration);
            if (action == RelatedAction.PLAY_LONGEST
                    || action == RelatedAction.SHUFFLE_LONGEST
                    || action == RelatedAction.ENQUEUE_LONGEST
                    || action == RelatedAction.ENQUEUE_LONGEST_NEXT) {
                byDuration = byDuration.reversed();
            }
            streams = streams.stream()
                    .filter(stream -> stream.getDuration() > 0)
                    .sorted(byDuration
                            .thenComparing(stream -> stream.getName()
                                    .toLowerCase(Locale.ROOT)))
                    .limit(25)
                    .collect(Collectors.toCollection(ArrayList::new));
        }
        if (streams.isEmpty()) {
            return;
        }
        switch (action) {
            case ENQUEUE:
            case ENQUEUE_SHORTEST:
            case ENQUEUE_LONGEST:
                NavigationHelper.enqueueOnPlayer(requireContext(),
                        new SinglePlayQueue(streams, 0));
                break;
            case ENQUEUE_NEXT:
            case ENQUEUE_SHORTEST_NEXT:
            case ENQUEUE_LONGEST_NEXT:
                NavigationHelper.enqueueNextOnPlayer(requireContext(),
                        new SinglePlayQueue(streams, 0));
                break;
            case SHUFFLE:
            case SHUFFLE_SHORTEST:
            case SHUFFLE_LONGEST:
                KeyHelper.shufflePlayInBackground(requireContext(),
                        new SinglePlayQueue(streams, 0));
                break;
            case PLAY:
            default:
                NavigationHelper.playOnBackgroundPlayer(requireContext(),
                        new SinglePlayQueue(streams, 0), false);
                break;
        }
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
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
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

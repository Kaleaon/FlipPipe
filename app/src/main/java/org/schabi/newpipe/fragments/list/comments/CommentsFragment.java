package org.schabi.newpipe.fragments.list.comments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.R;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.comments.CommentsInfo;
import org.schabi.newpipe.extractor.comments.CommentsInfoItem;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.info_list.ItemViewMode;
import org.schabi.newpipe.ktx.ViewUtils;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.ListFilterHelper;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;

public class CommentsFragment extends BaseListInfoFragment<CommentsInfoItem, CommentsInfo> {
    private final CompositeDisposable disposables = new CompositeDisposable();

    private TextView emptyStateDesc;

    // FlipPipe: inline filter bar state for the loaded comments.
    // allComments keeps the full list; the adapter shows only the
    // comments matching commentFilterQuery by text or author.
    private InlineFilterBarController filterBarController;
    private final List<CommentsInfoItem> allComments = new ArrayList<>();
    private String commentFilterQuery = "";

    public static CommentsFragment getInstance(final int serviceId, final String url,
                                               final String name) {
        final CommentsFragment instance = new CommentsFragment();
        instance.setInitialData(serviceId, url, name);
        return instance;
    }

    public CommentsFragment() {
        super(UserAction.REQUESTED_COMMENTS);
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        emptyStateDesc = rootView.findViewById(R.id.empty_state_desc);

        // A recreated view starts with an empty filter field, so drop
        // any stale query and restore the full loaded list.
        commentFilterQuery = "";
        filterBarController = new InlineFilterBarController(
                rootView,
                itemsList,
                query -> {
                    commentFilterQuery = query;
                    applyCommentFilter();
                },
                () -> 0);
        // FlipPipe: this tab has no options menu, so the Filter button
        // above the list opens the inline filter bar.
        rootView.findViewById(R.id.filter_comments).setOnClickListener(view -> {
            if (filterBarController != null) {
                filterBarController.open();
            }
        });
        applyCommentFilter();
    }

    @Override
    public void onDestroyView() {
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

    // FlipPipe: the adapter's item list is typed as InfoItem, so copy
    // only the comment items into the full-list backing store.
    private void seedAllCommentsFromAdapter() {
        for (final InfoItem item : infoListAdapter.getItemsList()) {
            if (item instanceof CommentsInfoItem) {
                allComments.add((CommentsInfoItem) item);
            }
        }
    }

    private void applyCommentFilter() {
        if (infoListAdapter == null) {
            return;
        }
        if (allComments.isEmpty()) {
            seedAllCommentsFromAdapter();
        }
        final List<CommentsInfoItem> displayed = new ArrayList<>();
        for (final CommentsInfoItem item : allComments) {
            final String commentText = item.getCommentText() == null
                    ? null : item.getCommentText().content();
            if (ListFilterHelper.matchesCommentText(
                    commentText, item.getUploaderName(), commentFilterQuery)) {
                displayed.add(item);
            }
        }
        infoListAdapter.clearStreamItemList();
        infoListAdapter.addInfoItemList(displayed);
        if (filterBarController != null) {
            filterBarController.updateEmptyState(
                    !commentFilterQuery.isEmpty() && !allComments.isEmpty()
                            && displayed.isEmpty());
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_comments, container, false);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        disposables.clear();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Load and handle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected Single<ListExtractor.InfoItemsPage<CommentsInfoItem>> loadMoreItemsLogic() {
        return ExtractorHelper.getMoreCommentItems(serviceId, currentInfo, currentNextPage);
    }

    @Override
    protected Single<CommentsInfo> loadResult(final boolean forceLoad) {
        return ExtractorHelper.getCommentsInfo(serviceId, url, forceLoad);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void handleNextItems(
            final ListExtractor.InfoItemsPage<CommentsInfoItem> result) {
        super.handleNextItems(result);
        // FlipPipe: scrolled-in comments join the full list under the
        // active query instead of bypassing the filter.
        for (final CommentsInfoItem item : result.getItems()) {
            if (!allComments.contains(item)) {
                allComments.add(item);
            }
        }
        applyCommentFilter();
    }

    @Override
    public void handleResult(@NonNull final CommentsInfo result) {
        super.handleResult(result);
        // FlipPipe: seed the full list and re-apply any active filter.
        if (commentFilterQuery.isEmpty()) {
            allComments.clear();
            seedAllCommentsFromAdapter();
        }
        applyCommentFilter();

        emptyStateDesc.setText(
                result.isCommentsDisabled()
                        ? R.string.comments_are_disabled
                        : R.string.no_comments);

        ViewUtils.slideUp(requireView(), 120, 150, 0.06f);
        disposables.clear();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void setTitle(final String title) { }

    @Override
    protected void updateActionBar() { }

    @Override
    protected ItemViewMode getItemViewMode() {
        return ItemViewMode.LIST;
    }

    public boolean scrollToComment(final CommentsInfoItem comment) {
        // FlipPipe: a filtered-out target clears the filter first so
        // the jump can land on it.
        if (!infoListAdapter.getItemsList().contains(comment)
                && allComments.contains(comment) && filterBarController != null) {
            filterBarController.clearQuery();
        }
        final int position = infoListAdapter.getItemsList().indexOf(comment);
        if (position < 0) {
            return false;
        }

        itemsList.scrollToPosition(position);
        return true;
    }
}

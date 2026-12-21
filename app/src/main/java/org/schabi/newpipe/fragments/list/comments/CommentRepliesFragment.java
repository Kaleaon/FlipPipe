package org.schabi.newpipe.fragments.list.comments;

import static org.schabi.newpipe.util.ServiceHelper.getServiceById;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.text.HtmlCompat;

import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.CommentRepliesHeaderBinding;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.comments.CommentsInfoItem;
import org.schabi.newpipe.fragments.BackPressable;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.info_list.ItemViewMode;
import org.schabi.newpipe.util.DeviceUtils;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.ListFilterHelper;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.image.CoilHelper;
import org.schabi.newpipe.util.image.ImageStrategy;
import org.schabi.newpipe.util.text.TextLinkifier;
import org.schabi.newpipe.util.text.LongPressLinkMovementMethod;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.function.Supplier;

import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;

public final class CommentRepliesFragment
        extends BaseListInfoFragment<CommentsInfoItem, CommentRepliesInfo>
        implements BackPressable {

    public static final String TAG = CommentRepliesFragment.class.getSimpleName();

    CommentsInfoItem commentsInfoItem; // the comment to show replies of
    private final CompositeDisposable disposables = new CompositeDisposable();

    // FlipPipe: inline filter bar state for the loaded replies.
    // allReplies keeps the full list; the adapter shows only the
    // replies matching replyFilterQuery by text or author. The
    // parent comment header is not part of the adapter item list.
    private InlineFilterBarController filterBarController;
    private final List<CommentsInfoItem> allReplies = new ArrayList<>();
    private String replyFilterQuery = "";


    /*//////////////////////////////////////////////////////////////////////////
    // Constructors and lifecycle
    //////////////////////////////////////////////////////////////////////////*/

    // only called by the Android framework, after which readFrom is called and restores all data
    public CommentRepliesFragment() {
        super(UserAction.REQUESTED_COMMENT_REPLIES);
    }

    public CommentRepliesFragment(@NonNull final CommentsInfoItem commentsInfoItem) {
        this();
        this.commentsInfoItem = commentsInfoItem;
        // setting "" as title since the title will be properly set right after
        setInitialData(commentsInfoItem.getServiceId(), commentsInfoItem.getUrl(), "");
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_comments, container, false);
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        // A recreated view starts with an empty filter field, so drop
        // any stale query and restore the full loaded list.
        replyFilterQuery = "";
        filterBarController = new InlineFilterBarController(
                rootView,
                itemsList,
                query -> {
                    replyFilterQuery = query;
                    applyReplyFilter();
                },
                () -> infoListAdapter != null && infoListAdapter.hasHeader() ? 1 : 0);
        // FlipPipe: this screen has no options menu, so the Filter
        // button above the list (shared with the comments tab layout)
        // opens the inline filter bar.
        rootView.findViewById(R.id.filter_comments).setOnClickListener(view -> {
            if (filterBarController != null) {
                filterBarController.open();
            }
        });
        applyReplyFilter();
    }

    @Override
    public void onDestroyView() {
        filterBarController = null;
        disposables.clear();
        super.onDestroyView();
    }

    @Override
    public boolean onBackPressed() {
        // FlipPipe: Back clears and closes an open filter bar before
        // leaving the replies screen.
        return filterBarController != null && filterBarController.handleBackPressed();
    }

    // FlipPipe: the adapter's item list is typed as InfoItem, so copy
    // only the reply items into the full-list backing store.
    private void seedAllRepliesFromAdapter() {
        for (final InfoItem item : infoListAdapter.getItemsList()) {
            if (item instanceof CommentsInfoItem) {
                allReplies.add((CommentsInfoItem) item);
            }
        }
    }

    private void applyReplyFilter() {
        if (infoListAdapter == null) {
            return;
        }
        if (allReplies.isEmpty()) {
            seedAllRepliesFromAdapter();
        }
        final List<CommentsInfoItem> displayed = new ArrayList<>();
        for (final CommentsInfoItem item : allReplies) {
            final String commentText = item.getCommentText() == null
                    ? null : item.getCommentText().content();
            if (ListFilterHelper.matchesCommentText(
                    commentText, item.getUploaderName(), replyFilterQuery)) {
                displayed.add(item);
            }
        }
        infoListAdapter.clearStreamItemList();
        infoListAdapter.addInfoItemList(displayed);
        if (filterBarController != null) {
            filterBarController.updateEmptyState(
                    !replyFilterQuery.isEmpty() && !allReplies.isEmpty()
                            && displayed.isEmpty());
        }
    }

    @Override
    protected Supplier<View> getListHeaderSupplier() {
        return () -> {
            final CommentRepliesHeaderBinding binding = CommentRepliesHeaderBinding
                    .inflate(activity.getLayoutInflater(), itemsList, false);
            final CommentsInfoItem item = commentsInfoItem;

            // load the author avatar
            CoilHelper.INSTANCE.loadAvatar(binding.authorAvatar, item.getUploaderAvatars());
            binding.authorAvatar.setVisibility(ImageStrategy.shouldLoadImages()
                    ? View.VISIBLE : View.GONE);

            // setup author name and comment date
            binding.authorName.setText(item.getUploaderName());
            binding.uploadDate.setText(Localization.relativeTimeOrTextual(
                    getContext(), item.getUploadDate(), item.getTextualUploadDate()));
            binding.authorTouchArea.setOnClickListener(
                    v -> NavigationHelper.openCommentAuthorIfPresent(requireActivity(), item));

            // setup like count, hearted and pinned
            binding.thumbsUpCount.setText(
                    Localization.likeCount(requireContext(), item.getLikeCount()));
            // for heartImage goneMarginEnd was used, but there is no way to tell ConstraintLayout
            // not to use a different margin only when both the next two views are gone
            ((ConstraintLayout.LayoutParams) binding.thumbsUpCount.getLayoutParams())
                    .setMarginEnd(DeviceUtils.dpToPx(
                            (item.isHeartedByUploader() || item.isPinned() ? 8 : 16),
                            requireContext()));
            binding.heartImage.setVisibility(item.isHeartedByUploader() ? View.VISIBLE : View.GONE);
            binding.pinnedImage.setVisibility(item.isPinned() ? View.VISIBLE : View.GONE);

            // setup comment content
            TextLinkifier.fromDescription(binding.commentContent, item.getCommentText(),
                    HtmlCompat.FROM_HTML_MODE_LEGACY, getServiceById(item.getServiceId()),
                    item.getUrl(), disposables, null);
            binding.commentContent.setMovementMethod(LongPressLinkMovementMethod.getInstance());
            // FlipPipe: visible D-pad focus on the header comment text.
            KeyHelper.applyFocusForeground(binding.commentContent);
            return binding.getRoot();
        };
    }


    /*//////////////////////////////////////////////////////////////////////////
    // State saving
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void writeTo(final Queue<Object> objectsToSave) {
        super.writeTo(objectsToSave);
        objectsToSave.add(commentsInfoItem);
    }

    @Override
    public void readFrom(@NonNull final Queue<Object> savedObjects) throws Exception {
        super.readFrom(savedObjects);
        commentsInfoItem = (CommentsInfoItem) savedObjects.poll();
    }


    /*//////////////////////////////////////////////////////////////////////////
    // Data loading
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected Single<CommentRepliesInfo> loadResult(final boolean forceLoad) {
        return Single.fromCallable(() -> new CommentRepliesInfo(commentsInfoItem,
                // the reply count string will be shown as the activity title
                Localization.replyCount(requireContext(), commentsInfoItem.getReplyCount())));
    }

    @Override
    public void handleResult(@NonNull final CommentRepliesInfo result) {
        super.handleResult(result);
        // FlipPipe: seed the full list and re-apply any active filter.
        if (replyFilterQuery.isEmpty()) {
            allReplies.clear();
            seedAllRepliesFromAdapter();
        }
        applyReplyFilter();
    }

    @Override
    public void handleNextItems(
            final ListExtractor.InfoItemsPage<CommentsInfoItem> result) {
        super.handleNextItems(result);
        // FlipPipe: scrolled-in replies join the full list under the
        // active query instead of bypassing the filter.
        for (final CommentsInfoItem item : result.getItems()) {
            if (!allReplies.contains(item)) {
                allReplies.add(item);
            }
        }
        applyReplyFilter();
    }

    @Override
    protected Single<ListExtractor.InfoItemsPage<CommentsInfoItem>> loadMoreItemsLogic() {
        // commentsInfoItem.getUrl() should contain the url of the original
        // ListInfo<CommentsInfoItem>, which should be the stream url
        return ExtractorHelper.getMoreCommentItems(
                serviceId, commentsInfoItem.getUrl(), currentNextPage);
    }


    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected ItemViewMode getItemViewMode() {
        return ItemViewMode.LIST;
    }

    /**
     * @return the comment to which the replies are shown
     */
    public CommentsInfoItem getCommentsInfoItem() {
        return commentsInfoItem;
    }
}

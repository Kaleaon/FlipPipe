package org.schabi.newpipe.local.subscription.item

import android.view.View
import com.xwray.groupie.viewbinding.BindableItem
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.ListEmptyViewSubscriptionsBinding

/**
 * When there are no subscriptions, show a hint to the user about how to import subscriptions
 * along with focusable D-pad actions when callbacks are supplied.
 */
class ImportSubscriptionsHintPlaceholderItem(
    private val onImportClicked: (() -> Unit)? = null,
    private val onSearchClicked: (() -> Unit)? = null
) : BindableItem<ListEmptyViewSubscriptionsBinding>() {
    override fun getLayout(): Int = R.layout.list_empty_view_subscriptions

    override fun bind(viewBinding: ListEmptyViewSubscriptionsBinding, position: Int) {
        if (onImportClicked != null) {
            viewBinding.emptyStatePrimaryAction.visibility = View.VISIBLE
            viewBinding.emptyStatePrimaryAction.setOnClickListener { onImportClicked.invoke() }
        } else {
            viewBinding.emptyStatePrimaryAction.visibility = View.GONE
            viewBinding.emptyStatePrimaryAction.setOnClickListener(null)
        }

        if (onSearchClicked != null) {
            viewBinding.emptyStateSecondaryAction.visibility = View.VISIBLE
            viewBinding.emptyStateSecondaryAction.setOnClickListener { onSearchClicked.invoke() }
        } else {
            viewBinding.emptyStateSecondaryAction.visibility = View.GONE
            viewBinding.emptyStateSecondaryAction.setOnClickListener(null)
        }
    }

    override fun getSpanSize(spanCount: Int, position: Int): Int = spanCount

    override fun initializeViewBinding(view: View) = ListEmptyViewSubscriptionsBinding.bind(view)
}

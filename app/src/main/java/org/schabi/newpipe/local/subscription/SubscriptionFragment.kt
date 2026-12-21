package org.schabi.newpipe.local.subscription

import android.content.Context
import android.content.DialogInterface
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.SubMenu
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.os.BundleCompat
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.GridLayoutManager
import com.xwray.groupie.Group
import com.xwray.groupie.GroupAdapter
import com.xwray.groupie.Section
import com.xwray.groupie.viewbinding.GroupieViewHolder
import io.reactivex.rxjava3.disposables.CompositeDisposable
import org.schabi.newpipe.R
import org.schabi.newpipe.database.feed.model.FeedGroupEntity.Companion.GROUP_ALL_ID
import org.schabi.newpipe.databinding.DialogTitleBinding
import org.schabi.newpipe.databinding.FeedItemCarouselBinding
import org.schabi.newpipe.databinding.FragmentSubscriptionBinding
import org.schabi.newpipe.error.ErrorInfo
import org.schabi.newpipe.error.UserAction
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.fragments.BackPressable
import org.schabi.newpipe.fragments.BaseStateFragment
import org.schabi.newpipe.ktx.animate
import org.schabi.newpipe.local.subscription.SubscriptionViewModel.SubscriptionState
import org.schabi.newpipe.local.subscription.dialog.FeedGroupDialog
import org.schabi.newpipe.local.subscription.dialog.FeedGroupReorderDialog
import org.schabi.newpipe.local.subscription.item.ChannelItem
import org.schabi.newpipe.local.subscription.item.FeedGroupAddNewGridItem
import org.schabi.newpipe.local.subscription.item.FeedGroupAddNewItem
import org.schabi.newpipe.local.subscription.item.FeedGroupCardGridItem
import org.schabi.newpipe.local.subscription.item.FeedGroupCardItem
import org.schabi.newpipe.local.subscription.item.FeedGroupCarouselItem
import org.schabi.newpipe.local.subscription.item.GroupsHeader
import org.schabi.newpipe.local.subscription.item.Header
import org.schabi.newpipe.local.subscription.item.ImportSubscriptionsHintPlaceholderItem
import org.schabi.newpipe.util.InlineFilterBarController
import org.schabi.newpipe.util.KeyHelper
import org.schabi.newpipe.util.ListFilterHelper
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.OnClickGesture
import org.schabi.newpipe.util.ServiceHelper
import org.schabi.newpipe.util.ThemeHelper.getGridSpanCountChannels
import org.schabi.newpipe.util.external_communication.ShareUtils

class SubscriptionFragment : BaseStateFragment<SubscriptionState>(), BackPressable {
    private var _binding: FragmentSubscriptionBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: SubscriptionViewModel
    private lateinit var subscriptionManager: SubscriptionManager
    private lateinit var importExportHelper: SubscriptionsImportExportHelper
    private val disposables: CompositeDisposable = CompositeDisposable()

    private val groupAdapter = GroupAdapter<GroupieViewHolder<FeedItemCarouselBinding>>()
    private lateinit var carouselAdapter: GroupAdapter<GroupieViewHolder<FeedItemCarouselBinding>>
    private lateinit var feedGroupsCarousel: FeedGroupCarouselItem
    private lateinit var feedGroupsSortMenuItem: GroupsHeader
    private var feedGroupsTopSection: Section? = null
    private var isFeedGroupsSectionAdded = false
    private val subscriptionsSection = Section()
    private var allSubscriptions: List<Group> = emptyList()
    private var filteredSubscriptions: List<Group> = emptyList()
    private var filterBarController: InlineFilterBarController? = null

    @JvmField
    var itemsListState: Parcelable? = null

    @JvmField
    var feedGroupsCarouselState: Parcelable? = null

    // /////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle
    // /////////////////////////////////////////////////////////////////////////

    override fun onAttach(context: Context) {
        super.onAttach(context)
        subscriptionManager = SubscriptionManager(requireContext())
        importExportHelper = SubscriptionsImportExportHelper(this)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.fragment_subscription, container, false)
    }

    override fun onViewCreated(rootView: View, savedInstanceState: Bundle?) {
        super.onViewCreated(rootView, savedInstanceState)
        requireActivity().addMenuProvider(
            object : MenuProvider {
                override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                    menuInflater.inflate(R.menu.menu_list_filter, menu)
                    buildImportExportMenu(menu)
                }

                override fun onPrepareMenu(menu: Menu) {
                    activity?.supportActionBar?.setDisplayShowTitleEnabled(true)
                    activity?.supportActionBar?.setTitle(R.string.tab_subscriptions)
                }

                override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                    if (menuItem.itemId == R.id.action_filter) {
                        filterBarController?.open()
                        return true
                    }
                    return false
                }
            },
            viewLifecycleOwner,
            Lifecycle.State.RESUMED
        )
    }

    override fun onPause() {
        super.onPause()
        itemsListState = binding.itemsList.layoutManager?.onSaveInstanceState()
        feedGroupsCarouselState = feedGroupsCarousel.onSaveInstanceState()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(KEY_ITEMS_LIST_STATE, itemsListState)
        outState.putParcelable(KEY_FEED_GROUPS_CAROUSEL_STATE, feedGroupsCarouselState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        itemsListState = BundleCompat.getParcelable(
            savedInstanceState,
            KEY_ITEMS_LIST_STATE,
            Parcelable::class.java
        )
        feedGroupsCarouselState = BundleCompat.getParcelable(
            savedInstanceState,
            KEY_FEED_GROUPS_CAROUSEL_STATE,
            Parcelable::class.java
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        filterBarController = null
        feedGroupsTopSection = null
        isFeedGroupsSectionAdded = false
        _binding = null
    }

    override fun onDestroy() {
        super.onDestroy()
        disposables.dispose()
    }

    // ////////////////////////////////////////////////////////////////////////
    // Menu
    // ////////////////////////////////////////////////////////////////////////

    override fun onBackPressed(): Boolean {
        return filterBarController?.handleBackPressed() == true
    }

    private fun buildImportExportMenu(menu: Menu) {
        // -- Import --
        val importSubMenu = menu.addSubMenu(R.string.import_from)

        addMenuItemToSubmenu(importSubMenu, R.string.previous_export) { importExportHelper.onImportPreviousSelected() }
            .setIcon(R.drawable.ic_backup)

        for (service in ServiceList.all()) {
            val subscriptionExtractor = service.subscriptionExtractor ?: continue

            val supportedSources = subscriptionExtractor.supportedSources
            if (supportedSources.isEmpty()) continue

            addMenuItemToSubmenu(importSubMenu, service.serviceInfo.name) {
                onImportFromServiceSelected(service.serviceId)
            }
                .setIcon(ServiceHelper.getIcon(service.serviceId))
        }

        // -- Export --
        val exportSubMenu = menu.addSubMenu(R.string.export_to)

        addMenuItemToSubmenu(exportSubMenu, R.string.file) { importExportHelper.onExportSelected() }
            .setIcon(R.drawable.ic_save)
    }

    private fun addMenuItemToSubmenu(
        subMenu: SubMenu,
        @StringRes title: Int,
        onClick: Runnable
    ): MenuItem {
        return setClickListenerToMenuItem(subMenu.add(title), onClick)
    }

    private fun addMenuItemToSubmenu(
        subMenu: SubMenu,
        title: String,
        onClick: Runnable
    ): MenuItem {
        return setClickListenerToMenuItem(subMenu.add(title), onClick)
    }

    private fun setClickListenerToMenuItem(
        menuItem: MenuItem,
        onClick: Runnable
    ): MenuItem {
        menuItem.setOnMenuItemClickListener {
            onClick.run()
            true
        }
        return menuItem
    }

    private fun onImportFromServiceSelected(serviceId: Int) {
        val fragmentManager = fm
        NavigationHelper.openSubscriptionsImportFragment(fragmentManager, serviceId)
    }

    private fun showImportSubscriptionsDialog() {
        val ctx = context ?: return
        val labels = mutableListOf(getString(R.string.previous_export))
        val actions = mutableListOf<() -> Unit>({ importExportHelper.onImportPreviousSelected() })

        for (service in ServiceList.all()) {
            val subscriptionExtractor = service.subscriptionExtractor ?: continue
            if (subscriptionExtractor.supportedSources.isEmpty()) continue
            labels.add(service.serviceInfo.name)
            actions.add { onImportFromServiceSelected(service.serviceId) }
        }

        val dialog = AlertDialog.Builder(ctx)
            .setTitle(R.string.import_from)
            .setItems(labels.toTypedArray()) { _, which ->
                actions[which].invoke()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        KeyHelper.focusDialogList(dialog, 0)
    }

    private fun openChannelSearch() {
        val ctx = context ?: return
        NavigationHelper.openSearchFragment(
            fm,
            ServiceHelper.getSelectedServiceId(ctx),
            ""
        )
    }

    private fun openReorderDialog() {
        FeedGroupReorderDialog().show(parentFragmentManager, null)
    }

    // ////////////////////////////////////////////////////////////////////////
    // Fragment Views
    // ////////////////////////////////////////////////////////////////////////

    override fun initViews(rootView: View, savedInstanceState: Bundle?) {
        super.initViews(rootView, savedInstanceState)
        _binding = FragmentSubscriptionBinding.bind(rootView)

        groupAdapter.spanCount = if (SubscriptionViewModel.shouldUseGridForSubscription(requireContext())) getGridSpanCountChannels(context) else 1
        binding.itemsList.layoutManager = GridLayoutManager(requireContext(), groupAdapter.spanCount).apply {
            spanSizeLookup = groupAdapter.spanSizeLookup
        }
        binding.itemsList.adapter = groupAdapter
        binding.itemsList.itemAnimator = null

        viewModel = ViewModelProvider(this)[SubscriptionViewModel::class.java]
        viewModel.stateLiveData.observe(viewLifecycleOwner) { it?.let(this::handleResult) }
        viewModel.feedGroupsLiveData.observe(viewLifecycleOwner) {
            it?.let { (groups, listViewMode) ->
                handleFeedGroups(groups, listViewMode)
            }
        }

        setupInitialLayout()

        filterBarController = InlineFilterBarController(
            rootView,
            binding.itemsList,
            { applySubscriptionFilter() },
            { getFirstMatchingChannelPosition() }
        )
    }

    private fun setupInitialLayout() {
        val topSection = Section().apply {
            carouselAdapter = GroupAdapter<GroupieViewHolder<FeedItemCarouselBinding>>()

            carouselAdapter.setOnItemClickListener { item, _ ->
                when (item) {
                    is FeedGroupCardItem ->
                        NavigationHelper.openFeedFragment(fm, item.groupId, item.name)

                    is FeedGroupCardGridItem ->
                        NavigationHelper.openFeedFragment(fm, item.groupId, item.name)

                    is FeedGroupAddNewItem ->
                        FeedGroupDialog.newInstance().show(fm, null)

                    is FeedGroupAddNewGridItem ->
                        FeedGroupDialog.newInstance().show(fm, null)
                }
            }
            carouselAdapter.setOnItemLongClickListener { item, _ ->
                if ((item is FeedGroupCardItem && item.groupId == GROUP_ALL_ID) ||
                    (item is FeedGroupCardGridItem && item.groupId == GROUP_ALL_ID)
                ) {
                    return@setOnItemLongClickListener false
                }

                when (item) {
                    is FeedGroupCardItem ->
                        FeedGroupDialog.newInstance(item.groupId).show(fm, null)

                    is FeedGroupCardGridItem ->
                        FeedGroupDialog.newInstance(item.groupId).show(fm, null)
                }
                return@setOnItemLongClickListener true
            }

            feedGroupsCarousel = FeedGroupCarouselItem(
                carouselAdapter = carouselAdapter,
                listViewMode = viewModel.getListViewMode()
            )

            feedGroupsSortMenuItem = GroupsHeader(
                title = getString(R.string.feed_groups_header_title),
                onSortClicked = ::openReorderDialog,
                onToggleListViewModeClicked = ::toggleListViewMode,
                listViewMode = viewModel.getListViewMode()
            )

            add(Section(feedGroupsSortMenuItem, listOf(feedGroupsCarousel)))
            groupAdapter.clear()
            groupAdapter.add(this)
        }
        feedGroupsTopSection = topSection
        isFeedGroupsSectionAdded = true

        subscriptionsSection.setPlaceholder(
            ImportSubscriptionsHintPlaceholderItem(
                onImportClicked = ::showImportSubscriptionsDialog,
                onSearchClicked = ::openChannelSearch
            )
        )
        subscriptionsSection.setHideWhenEmpty(true)

        groupAdapter.add(
            Section(
                Header(getString(R.string.tab_subscriptions)),
                listOf(subscriptionsSection)
            )
        )
    }

    private fun toggleListViewMode() {
        viewModel.setListViewMode(!viewModel.getListViewMode())
    }

    private fun showLongTapDialog(selectedItem: ChannelInfoItem) {
        val commands = arrayOf(
            getString(R.string.share),
            getString(R.string.open_in_browser),
            getString(R.string.unsubscribe)
        )

        val actions = DialogInterface.OnClickListener { _, i ->
            when (i) {
                0 -> ShareUtils.shareText(
                    requireContext(),
                    selectedItem.name,
                    selectedItem.url,
                    selectedItem.thumbnails
                )

                1 -> ShareUtils.openUrlInBrowser(requireContext(), selectedItem.url)

                2 -> deleteChannel(selectedItem)
            }
        }

        val dialogTitleBinding = DialogTitleBinding.inflate(LayoutInflater.from(requireContext()))
        dialogTitleBinding.root.isSelected = true
        dialogTitleBinding.itemTitleView.text = selectedItem.name
        dialogTitleBinding.itemAdditionalDetails.visibility = View.GONE

        KeyHelper.focusDialogList(
            AlertDialog.Builder(requireContext())
                .setCustomTitle(dialogTitleBinding.root)
                .setItems(commands, actions)
                .show(),
            0
        )
    }

    private fun deleteChannel(selectedItem: ChannelInfoItem) {
        disposables.add(
            subscriptionManager.deleteSubscription(selectedItem.serviceId, selectedItem.url).subscribe {
                Toast.makeText(requireContext(), getString(R.string.channel_unsubscribed), Toast.LENGTH_SHORT).show()
            }
        )
    }

    override fun doInitialLoadLogic() = Unit
    override fun startLoading(forceLoad: Boolean) = Unit

    private val listenerChannelItem = object : OnClickGesture<ChannelInfoItem> {
        override fun selected(selectedItem: ChannelInfoItem) = NavigationHelper.openChannelFragment(
            fm,
            selectedItem.serviceId,
            selectedItem.url,
            selectedItem.name
        )

        override fun held(selectedItem: ChannelInfoItem) = showLongTapDialog(selectedItem)

        // FlipPipe: Del asks before unsubscribing; the long-press
        // dialog deletes outright with no undo, so a stray key press
        // must not do the same.
        override fun delete(selectedItem: ChannelInfoItem): Boolean {
            // FlipPipe: focus Cancel, so Center cannot unsubscribe
            // by accident.
            KeyHelper.focusDialogButton(
                AlertDialog.Builder(requireContext())
                    .setTitle(selectedItem.name)
                    .setMessage(R.string.unsubscribe)
                    .setPositiveButton(R.string.unsubscribe) { _, _ ->
                        deleteChannel(selectedItem)
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show(),
                DialogInterface.BUTTON_NEGATIVE
            )
            return true
        }
    }

    override fun handleResult(result: SubscriptionState) {
        super.handleResult(result)

        when (result) {
            is SubscriptionState.LoadedState -> {
                result.subscriptions.forEach {
                    if (it is ChannelItem) {
                        it.gesturesListener = listenerChannelItem
                        it.itemVersion = if (SubscriptionViewModel.shouldUseGridForSubscription(requireContext())) {
                            ChannelItem.ItemVersion.GRID
                        } else {
                            ChannelItem.ItemVersion.MINI
                        }
                    }
                }

                allSubscriptions = result.subscriptions
                applySubscriptionFilter()

                if (itemsListState != null) {
                    binding.itemsList.layoutManager?.onRestoreInstanceState(itemsListState)
                    itemsListState = null
                }

                // FlipPipe: when there are no subscriptions, focus the
                // Import subscriptions CTA directly; otherwise start on
                // the first item.
                if (isResumed) {
                    if (result.subscriptions.isEmpty()) {
                        focusEmptySubscriptionsPrimaryAction()
                    } else {
                        KeyHelper.focusFirstItemIfUnfocused(activity, binding.itemsList)
                    }
                }
            }

            is SubscriptionState.ErrorState -> {
                result.error?.let {
                    showError(ErrorInfo(result.error, UserAction.SOMETHING_ELSE, "Subscriptions"))
                }
            }
        }
    }

    private fun applySubscriptionFilter() {
        val query = filterBarController?.currentQuery ?: ""
        val filterActive = query.isNotEmpty()

        feedGroupsTopSection?.let { section ->
            if (filterActive && isFeedGroupsSectionAdded) {
                groupAdapter.remove(section)
                isFeedGroupsSectionAdded = false
            } else if (!filterActive && !isFeedGroupsSectionAdded) {
                groupAdapter.add(0, section)
                isFeedGroupsSectionAdded = true
            }
        }

        filteredSubscriptions = if (filterActive) {
            allSubscriptions.filter { group ->
                group is ChannelItem && ListFilterHelper.matchesChannelName(group.channelName, query)
            }
        } else {
            allSubscriptions
        }

        val showEmptyFilter = filterActive &&
            allSubscriptions.isNotEmpty() &&
            filteredSubscriptions.isEmpty()

        subscriptionsSection.setHideWhenEmpty(showEmptyFilter)
        subscriptionsSection.update(filteredSubscriptions)
        filterBarController?.updateEmptyState(showEmptyFilter)
    }

    private fun getFirstMatchingChannelPosition(): Int {
        val firstChannel = filteredSubscriptions.firstOrNull { it is ChannelItem }
        if (firstChannel != null) {
            val pos = groupAdapter.getAdapterPosition(firstChannel)
            if (pos >= 0) {
                return pos
            }
        }
        return 0
    }

    private fun handleFeedGroups(groups: List<Group>, listViewMode: Boolean) {
        if (feedGroupsCarouselState != null) {
            feedGroupsCarousel.onRestoreInstanceState(feedGroupsCarouselState)
            feedGroupsCarouselState = null
        }

        binding.itemsList.post {
            if (context == null) {
                // since this part was posted to the next UI cycle, the fragment might have been
                // removed in the meantime
                return@post
            }

            feedGroupsCarousel.listViewMode = listViewMode
            feedGroupsSortMenuItem.showSortButton = groups.size > 1
            feedGroupsSortMenuItem.listViewMode = listViewMode
            feedGroupsCarousel.notifyChanged(FeedGroupCarouselItem.PAYLOAD_UPDATE_LIST_VIEW_MODE)
            feedGroupsSortMenuItem.notifyChanged(GroupsHeader.PAYLOAD_UPDATE_ICONS)

            // update items here to prevent flickering
            carouselAdapter.apply {
                clear()
                if (listViewMode) {
                    add(FeedGroupAddNewItem())
                    add(FeedGroupCardItem(GROUP_ALL_ID, getString(R.string.all), FeedGroupIcon.WHATS_NEW))
                } else {
                    add(FeedGroupAddNewGridItem())
                    add(FeedGroupCardGridItem(GROUP_ALL_ID, getString(R.string.all), FeedGroupIcon.WHATS_NEW))
                }
                addAll(groups)
            }
        }
    }

    // /////////////////////////////////////////////////////////////////////////
    // Contract
    // /////////////////////////////////////////////////////////////////////////

    private fun focusEmptySubscriptionsPrimaryAction() {
        val list = _binding?.itemsList ?: return
        list.post {
            if (!isResumed || _binding == null) {
                return@post
            }
            val root = view
            if (root != null && root.findFocus() != null) {
                return@post
            }
            val primaryButton = list.findViewById<View>(R.id.empty_state_primary_action)
            if (primaryButton != null) {
                KeyHelper.focusViewIfUnfocused(activity, primaryButton)
            } else {
                KeyHelper.focusFirstItemIfUnfocused(activity, list)
            }
        }
    }

    override fun showLoading() {
        super.showLoading()
        binding.itemsList.animate(false, 100)
    }

    override fun hideLoading() {
        super.hideLoading()
        binding.itemsList.animate(true, 200)
    }

    companion object {
        private const val KEY_ITEMS_LIST_STATE = "items_list_state"
        private const val KEY_FEED_GROUPS_CAROUSEL_STATE = "feed_groups_carousel_state"

        val JSON_MIME_TYPE = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension("json") ?: "application/octet-stream"
    }
}

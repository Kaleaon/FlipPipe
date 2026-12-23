package org.schabi.newpipe.local.subscription.dialog

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.xwray.groupie.GroupieAdapter
import com.xwray.groupie.TouchCallback
import java.util.Collections
import org.schabi.newpipe.R
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.databinding.DialogFeedGroupReorderBinding
import org.schabi.newpipe.local.subscription.dialog.FeedGroupReorderDialogViewModel.DialogEvent.ProcessingEvent
import org.schabi.newpipe.local.subscription.dialog.FeedGroupReorderDialogViewModel.DialogEvent.SuccessEvent
import org.schabi.newpipe.local.subscription.item.FeedGroupReorderItem
import org.schabi.newpipe.util.KeyHelper
import org.schabi.newpipe.util.ThemeHelper

class FeedGroupReorderDialog : DialogFragment() {
    private var _binding: DialogFeedGroupReorderBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: FeedGroupReorderDialogViewModel

    @JvmField
    var groupOrderedIdList = ArrayList<Long>()
    private var groupEntities: List<FeedGroupEntity> = emptyList()
    private val groupAdapter = GroupieAdapter()
    private val itemTouchHelper = ItemTouchHelper(getItemTouchCallback())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getLongArray(KEY_GROUP_ORDERED_ID_LIST)?.let {
            groupOrderedIdList = ArrayList(it.toList())
        }

        setStyle(STYLE_NO_TITLE, ThemeHelper.getMinWidthDialogTheme(requireContext()))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.dialog_feed_group_reorder, container)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = DialogFeedGroupReorderBinding.bind(view)

        viewModel = ViewModelProvider(this).get(FeedGroupReorderDialogViewModel::class.java)
        viewModel.groupsLiveData.observe(viewLifecycleOwner, Observer(::handleGroups))
        viewModel.dialogEventLiveData.observe(viewLifecycleOwner) {
            when (it) {
                ProcessingEvent -> disableInput()
                SuccessEvent -> dismiss()
            }
        }

        binding.feedGroupsList.layoutManager = LinearLayoutManager(requireContext())
        binding.feedGroupsList.adapter = groupAdapter
        itemTouchHelper.attachToRecyclerView(binding.feedGroupsList)

        binding.confirmButton.setOnClickListener {
            viewModel.updateOrder(groupOrderedIdList)
        }
        binding.sortByNameButton.setOnClickListener {
            sortGroupsByName()
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLongArray(KEY_GROUP_ORDERED_ID_LIST, groupOrderedIdList.toLongArray())
    }

    private fun handleGroups(list: List<FeedGroupEntity>) {
        val groupList: List<FeedGroupEntity>

        if (groupOrderedIdList.isEmpty()) {
            groupList = list
            groupOrderedIdList.addAll(groupList.map { it.uid })
        } else {
            groupList = list.sortedBy { groupOrderedIdList.indexOf(it.uid) }
        }

        groupEntities = groupList
        updateAdapter(groupList)

        // FlipPipe: start D-pad focus on the first group instead of
        // nowhere; only when nothing in the list holds focus yet, so
        // a later re-emission never steals it mid-walk.
        if (_binding != null && binding.feedGroupsList.findFocus() == null) {
            KeyHelper.focusFirstItem(binding.feedGroupsList)
        }
    }

    private fun updateAdapter(groupList: List<FeedGroupEntity>) {
        groupAdapter.update(
            groupList.map {
                FeedGroupReorderItem(it, itemTouchHelper) { view, position ->
                    showReorderPopup(view, position)
                }
            }
        )
    }

    // FlipPipe: alphabetical order in one press instead of repeated
    // Move up/down walks. Nothing is saved until OK, so no
    // confirmation is needed; Back discards the sort.
    private fun sortGroupsByName() {
        if (groupEntities.size < 2) {
            return
        }
        val sorted = groupEntities.sortedWith(
            compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
        groupEntities = sorted
        groupOrderedIdList.clear()
        groupOrderedIdList.addAll(sorted.map { it.uid })
        updateAdapter(sorted)
    }

    // FlipPipe: Menu/* move up/down, the keypad equivalent of the
    // drag handle. Same swap + notify as the drag callback. Move to
    // start/end beside them, hidden where they would only repeat the
    // one-step move.
    private fun showReorderPopup(view: View, position: Int) {
        KeyHelper.showReorderPopup(
            view,
            position > 0,
            position < groupOrderedIdList.size - 1,
            { moveGroup(position, position - 1) },
            { moveGroup(position, position + 1) },
            if (position > 1) {
                { moveGroup(position, 0) }
            } else {
                null
            },
            if (position < groupOrderedIdList.size - 2) {
                { moveGroup(position, groupOrderedIdList.size - 1) }
            } else {
                null
            },
            null
        )
    }

    private fun moveGroup(fromPosition: Int, toPosition: Int) {
        if (fromPosition !in groupOrderedIdList.indices ||
            toPosition !in groupOrderedIdList.indices
        ) {
            return
        }
        if (kotlin.math.abs(toPosition - fromPosition) > 1) {
            // Move to start/end shifts the groups in between instead
            // of swapping the two ends.
            groupOrderedIdList.add(
                toPosition,
                groupOrderedIdList.removeAt(fromPosition)
            )
            if (groupEntities.size == groupOrderedIdList.size) {
                groupEntities = groupEntities.toMutableList().apply {
                    add(toPosition, removeAt(fromPosition))
                }
            }
        } else {
            Collections.swap(groupOrderedIdList, fromPosition, toPosition)
            if (groupEntities.size == groupOrderedIdList.size) {
                groupEntities = groupEntities.toMutableList().apply {
                    Collections.swap(this, fromPosition, toPosition)
                }
            }
        }
        groupAdapter.notifyItemMoved(fromPosition, toPosition)
        // Keep D-pad focus on the moved group after a jump.
        if (_binding != null) {
            binding.feedGroupsList.post {
                binding.feedGroupsList
                    .findViewHolderForAdapterPosition(toPosition)
                    ?.itemView?.requestFocus()
            }
        }
    }

    private fun disableInput() {
        _binding?.confirmButton?.isEnabled = false
        _binding?.sortByNameButton?.isEnabled = false
        isCancelable = false
    }

    private fun getItemTouchCallback(): SimpleCallback {
        return object : TouchCallback() {

            override fun onMove(
                recyclerView: RecyclerView,
                source: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val sourceIndex = source.bindingAdapterPosition
                val targetIndex = target.bindingAdapterPosition

                groupAdapter.notifyItemMoved(sourceIndex, targetIndex)
                Collections.swap(groupOrderedIdList, sourceIndex, targetIndex)

                return true
            }

            override fun isLongPressDragEnabled(): Boolean = false
            override fun isItemViewSwipeEnabled(): Boolean = false
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, swipeDir: Int) {}
        }
    }

    companion object {
        private const val KEY_GROUP_ORDERED_ID_LIST = "group_ordered_id_list"
    }
}

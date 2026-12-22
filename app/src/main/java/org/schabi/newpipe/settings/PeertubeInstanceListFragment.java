package org.schabi.newpipe.settings;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.grack.nanojson.JsonStringWriter;
import com.grack.nanojson.JsonWriter;

import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.DialogEditTextBinding;
import org.schabi.newpipe.databinding.FragmentInstanceListBinding;
import org.schabi.newpipe.databinding.ItemInstanceBinding;
import org.schabi.newpipe.extractor.services.peertube.PeertubeInstance;
import org.schabi.newpipe.util.Constants;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.ListFilterHelper;
import org.schabi.newpipe.util.PeertubeHelper;
import org.schabi.newpipe.util.ThemeHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class PeertubeInstanceListFragment extends Fragment {
    private PeertubeInstance selectedInstance;
    private String savedInstanceListKey;
    private InstanceListAdapter instanceListAdapter;

    private FragmentInstanceListBinding binding;
    private SharedPreferences sharedPreferences;

    // FlipPipe: inline filter bar state. allInstances is the full
    // instance list; the adapter only ever shows the matches for
    // filterQuery, so saving, adding, removing, and reordering all
    // act on allInstances and never drop filtered-out instances.
    private List<PeertubeInstance> allInstances = new ArrayList<>();
    private InlineFilterBarController filterBarController;
    private String filterQuery = "";

    private CompositeDisposable disposables = new CompositeDisposable();

    /*//////////////////////////////////////////////////////////////////////////
    // Lifecycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(requireContext());
        savedInstanceListKey = getString(R.string.peertube_instance_list_key);
        selectedInstance = PeertubeHelper.getCurrentInstance();
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater, final ViewGroup container,
                             final Bundle savedInstanceState) {
        binding = FragmentInstanceListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull final View rootView,
                              @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(rootView, savedInstanceState);

        binding.instanceHelpTV.setText(getString(R.string.peertube_instance_url_help,
                getString(R.string.peertube_instance_list_url)));
        binding.addInstanceButton.setOnClickListener(v -> showAddItemDialog(requireContext()));
        binding.instances.setLayoutManager(new LinearLayoutManager(requireContext()));

        final ItemTouchHelper itemTouchHelper = new ItemTouchHelper(getItemTouchCallback());
        itemTouchHelper.attachToRecyclerView(binding.instances);

        instanceListAdapter = new InstanceListAdapter(requireContext(), itemTouchHelper);
        binding.instances.setAdapter(instanceListAdapter);
        allInstances = new ArrayList<>(PeertubeHelper.getInstanceList(requireContext()));
        // FlipPipe: Options menu > Filter opens the shared inline
        // filter bar, narrowing the instances by name or URL as
        // you type.
        filterQuery = "";
        filterBarController = new InlineFilterBarController(
                rootView, binding.instances,
                query -> {
                    filterQuery = query;
                    applyFilter();
                },
                () -> 0);
        // FlipPipe: Back clears and closes an open filter bar
        // before leaving the screen.
        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(), new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (filterBarController == null
                                || !filterBarController.handleBackPressed()) {
                            setEnabled(false);
                            requireActivity().getOnBackPressedDispatcher()
                                    .onBackPressed();
                        }
                    }
                });
        // FlipPipe: once the instances are in, start D-pad focus on
        // the first one instead of nowhere.
        instanceListAdapter.submitList(filteredInstances(), () -> {
            if (binding != null) {
                KeyHelper.focusFirstItemIfUnfocused(getActivity(), binding.instances);
            }
        });

        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull final Menu menu,
                                     @NonNull final MenuInflater inflater) {
                inflater.inflate(R.menu.menu_chooser_fragment, menu);
                inflater.inflate(R.menu.menu_list_filter, menu);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull final MenuItem item) {
                if (item.getItemId() == R.id.menu_item_restore_default) {
                    restoreDefaults();
                    return true;
                }
                if (item.getItemId() == R.id.action_filter
                        && filterBarController != null) {
                    filterBarController.open();
                    return true;
                }
                return false;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    @Override
    public void onResume() {
        super.onResume();
        ThemeHelper.setTitleToAppCompatActivity(getActivity(),
                getString(R.string.peertube_instance_url_title));
    }

    @Override
    public void onPause() {
        super.onPause();
        saveChanges();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (disposables != null) {
            disposables.clear();
        }
        disposables = null;
    }

    @Override
    public void onDestroyView() {
        filterBarController = null;
        binding = null;
        super.onDestroyView();
    }

    // FlipPipe: the instances matching the active filter query, by
    // name or URL; the full list when no filter is active.
    private List<PeertubeInstance> filteredInstances() {
        if (filterQuery.isEmpty()) {
            return new ArrayList<>(allInstances);
        }
        final List<PeertubeInstance> matches = new ArrayList<>();
        for (final PeertubeInstance instance : allInstances) {
            if (ListFilterHelper.matchesText(instance.getName(), filterQuery)
                    || ListFilterHelper.matchesText(instance.getUrl(), filterQuery)) {
                matches.add(instance);
            }
        }
        return matches;
    }

    // FlipPipe: narrow the shown instances to the active query.
    private void applyFilter() {
        if (instanceListAdapter == null) {
            return;
        }
        final List<PeertubeInstance> matches = filteredInstances();
        instanceListAdapter.submitList(matches);
        if (filterBarController != null) {
            filterBarController.updateEmptyState(
                    !filterQuery.isEmpty() && !allInstances.isEmpty()
                            && matches.isEmpty());
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    private void selectInstance(final PeertubeInstance instance) {
        selectedInstance = PeertubeHelper.selectInstance(instance, requireContext());
        sharedPreferences.edit().putBoolean(Constants.KEY_MAIN_PAGE_CHANGE, true).apply();
    }

    private void saveChanges() {
        // FlipPipe: save the full list, never just the filtered
        // matches the adapter is showing.
        if (allInstances.isEmpty()) {
            return;
        }
        final JsonStringWriter jsonWriter = JsonWriter.string().object().array("instances");
        for (final PeertubeInstance instance : allInstances) {
            jsonWriter.object();
            jsonWriter.value("name", instance.getName());
            jsonWriter.value("url", instance.getUrl());
            jsonWriter.end();
        }
        final String jsonToSave = jsonWriter.end().end().done();
        sharedPreferences.edit().putString(savedInstanceListKey, jsonToSave).apply();
    }

    private void restoreDefaults() {
        final Context context = requireContext();
        // FlipPipe: focus Cancel, so Center cannot restore defaults
        // by accident.
        KeyHelper.focusDialogButton(new AlertDialog.Builder(context)
                .setTitle(R.string.restore_defaults)
                .setMessage(R.string.restore_defaults_confirmation)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, (dialog, which) -> {
                    sharedPreferences.edit().remove(savedInstanceListKey).apply();
                    selectInstance(PeertubeInstance.DEFAULT_INSTANCE);
                    allInstances = new ArrayList<>(
                            PeertubeHelper.getInstanceList(context));
                    applyFilter();
                })
                .show(), AlertDialog.BUTTON_NEGATIVE);
    }

    private void showAddItemDialog(final Context c) {
        final var dialogBinding = DialogEditTextBinding.inflate(getLayoutInflater());
        dialogBinding.dialogEditText.setInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        dialogBinding.dialogEditText.setHint(R.string.peertube_instance_add_help);
        // FlipPipe: force the keypad IME up so letters type, not digits.
        KeyHelper.showKeyboardForced(dialogBinding.dialogEditText);

        new AlertDialog.Builder(c)
                .setTitle(R.string.peertube_instance_add_title)
                .setIcon(R.drawable.ic_placeholder_peertube)
                .setView(dialogBinding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, (dialog1, which) -> {
                    final String url = dialogBinding.dialogEditText.getText().toString();
                    addInstance(url);
                })
                .show();
    }

    private void addInstance(final String url) {
        final String cleanUrl = cleanUrl(url);
        if (cleanUrl == null) {
            return;
        }
        binding.loadingProgressBar.setVisibility(View.VISIBLE);
        final Disposable disposable = Single.fromCallable(() -> {
            final PeertubeInstance instance = new PeertubeInstance(cleanUrl);
            instance.fetchInstanceMetaData();
            return instance;
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe((instance) -> {
                    binding.loadingProgressBar.setVisibility(View.GONE);
                    add(instance);
                }, e -> {
                    binding.loadingProgressBar.setVisibility(View.GONE);
                    Toast.makeText(getActivity(), R.string.peertube_instance_add_fail,
                            Toast.LENGTH_SHORT).show();
                });
        disposables.add(disposable);
    }

    @Nullable
    private String cleanUrl(final String url) {
        String cleanUrl = url.trim();
        // if protocol not present, add https
        if (!cleanUrl.startsWith("http")) {
            cleanUrl = "https://" + cleanUrl;
        }
        // remove trailing slash
        cleanUrl = cleanUrl.replaceAll("/$", "");
        // only allow https
        if (!cleanUrl.startsWith("https://")) {
            Toast.makeText(getActivity(), R.string.peertube_instance_add_https_only,
                    Toast.LENGTH_SHORT).show();
            return null;
        }
        // only allow if not already exists
        for (final PeertubeInstance instance : allInstances) {
            if (instance.getUrl().equals(cleanUrl)) {
                Toast.makeText(getActivity(), R.string.peertube_instance_add_exists,
                        Toast.LENGTH_SHORT).show();
                return null;
            }
        }
        return cleanUrl;
    }

    private void add(final PeertubeInstance instance) {
        allInstances.add(instance);
        applyFilter();
    }

    private ItemTouchHelper.SimpleCallback getItemTouchCallback() {
        return new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN,
                ItemTouchHelper.START | ItemTouchHelper.END) {
            @Override
            public int interpolateOutOfBoundsScroll(@NonNull final RecyclerView recyclerView,
                                                    final int viewSize,
                                                    final int viewSizeOutOfBounds,
                                                    final int totalSize,
                                                    final long msSinceStartScroll) {
                final int standardSpeed = super.interpolateOutOfBoundsScroll(recyclerView, viewSize,
                        viewSizeOutOfBounds, totalSize, msSinceStartScroll);
                final int minimumAbsVelocity = Math.max(12, Math.abs(standardSpeed));
                return minimumAbsVelocity * (int) Math.signum(viewSizeOutOfBounds);
            }

            @Override
            public boolean onMove(@NonNull final RecyclerView recyclerView,
                                  @NonNull final RecyclerView.ViewHolder source,
                                  @NonNull final RecyclerView.ViewHolder target) {
                if (source.getItemViewType() != target.getItemViewType()
                        || instanceListAdapter == null) {
                    return false;
                }

                final int sourceIndex = source.getBindingAdapterPosition();
                final int targetIndex = target.getBindingAdapterPosition();
                instanceListAdapter.swapItems(sourceIndex, targetIndex);
                return true;
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return true;
            }

            @Override
            public void onSwiped(@NonNull final RecyclerView.ViewHolder viewHolder,
                                 final int swipeDir) {
                final int position = viewHolder.getBindingAdapterPosition();
                // do not allow swiping the selected instance
                if (instanceListAdapter.getCurrentList().get(position).getUrl()
                        .equals(selectedInstance.getUrl())) {
                    instanceListAdapter.notifyItemChanged(position);
                    return;
                }
                instanceListAdapter.removeItem(position);
            }
        };
    }

    /*//////////////////////////////////////////////////////////////////////////
    // List Handling
    //////////////////////////////////////////////////////////////////////////*/

    private class InstanceListAdapter
            extends ListAdapter<PeertubeInstance, InstanceListAdapter.TabViewHolder> {
        private final LayoutInflater inflater;
        private final ItemTouchHelper itemTouchHelper;
        private RadioButton lastChecked;

        InstanceListAdapter(final Context context, final ItemTouchHelper itemTouchHelper) {
            super(new PeertubeInstanceCallback());
            this.itemTouchHelper = itemTouchHelper;
            this.inflater = LayoutInflater.from(context);
        }

        public void swapItems(final int fromPosition, final int toPosition) {
            // FlipPipe: positions are in the filtered view; swap
            // the two instances in the full list so filtered-out
            // instances keep their places.
            final int fromIndex = allInstances.indexOf(getItem(fromPosition));
            final int toIndex = allInstances.indexOf(getItem(toPosition));
            if (fromIndex < 0 || toIndex < 0) {
                return;
            }
            Collections.swap(allInstances, fromIndex, toIndex);
            applyFilter();
        }

        public void moveItemTo(final int position, final boolean toStart) {
            // FlipPipe: jump the instance to either end of the full
            // list in one step; only offered with no filter active,
            // so the shown position is the full-list position.
            final PeertubeInstance instance = getItem(position);
            if (!allInstances.remove(instance)) {
                return;
            }
            if (toStart) {
                allInstances.add(0, instance);
            } else {
                allInstances.add(instance);
            }
            applyFilter();
        }

        public void removeItem(final int position) {
            allInstances.remove(getItem(position));
            if (allInstances.isEmpty()) {
                allInstances.add(selectedInstance);
            }
            applyFilter();
        }

        @NonNull
        @Override
        public InstanceListAdapter.TabViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                                    final int viewType) {
            return new InstanceListAdapter.TabViewHolder(ItemInstanceBinding.inflate(inflater,
                    parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull final InstanceListAdapter.TabViewHolder holder,
                                     final int position) {
            holder.bind(position);
        }

        class TabViewHolder extends RecyclerView.ViewHolder {
            private final ItemInstanceBinding itemBinding;

            TabViewHolder(final ItemInstanceBinding binding) {
                super(binding.getRoot());
                this.itemBinding = binding;
            }

            @SuppressLint("ClickableViewAccessibility")
            void bind(final int position) {
                itemBinding.handle.setOnTouchListener((view, motionEvent) -> {
                    if (motionEvent.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        if (itemTouchHelper != null && allInstances.size() > 1) {
                            itemTouchHelper.startDrag(this);
                            return true;
                        }
                    }
                    return false;
                });

                final PeertubeInstance instance = getItem(position);
                itemBinding.instanceName.setText(instance.getName());
                itemBinding.instanceUrl.setText(instance.getUrl());
                itemBinding.selectInstanceRB.setOnCheckedChangeListener(null);
                if (selectedInstance.getUrl().equals(instance.getUrl())) {
                    if (lastChecked != null && lastChecked != itemBinding.selectInstanceRB) {
                        lastChecked.setChecked(false);
                    }
                    itemBinding.selectInstanceRB.setChecked(true);
                    lastChecked = itemBinding.selectInstanceRB;
                }
                itemBinding.selectInstanceRB.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (isChecked) {
                        selectInstance(instance);
                        if (lastChecked != null && lastChecked != itemBinding.selectInstanceRB) {
                            lastChecked.setChecked(false);
                        }
                        lastChecked = itemBinding.selectInstanceRB;
                    }
                });
                final boolean isCurrentlySelected =
                        selectedInstance.getUrl().equals(instance.getUrl());
                final boolean hasActions = allInstances.size() > 1 || !isCurrentlySelected;
                itemBinding.instanceActionsButton.setEnabled(hasActions);
                itemBinding.instanceActionsButton.setOnClickListener(view -> {
                    final int currentPosition = getBindingAdapterPosition();
                    if (currentPosition != RecyclerView.NO_POSITION) {
                        showReorderPopup(view, currentPosition);
                    }
                });
                // FlipPipe: the row itself is the D-pad target. Center
                // selects the instance; Menu/* offers the move/remove
                // actions that were drag-handle and swipe only, and
                // Del removes directly. The selected instance cannot
                // be removed, same as swipe.
                itemBinding.getRoot().setOnClickListener(view ->
                        itemBinding.selectInstanceRB.setChecked(true));
                itemBinding.getRoot().setOnKeyListener((view, keyCode, event) -> {
                    final boolean contextKey = KeyHelper.isContextKey(keyCode, event);
                    if (!contextKey && !KeyHelper.isDeleteKey(keyCode, event)) {
                        return false;
                    }
                    final int currentPosition = getBindingAdapterPosition();
                    if (currentPosition == RecyclerView.NO_POSITION) {
                        return false;
                    }
                    final boolean isSelected = selectedInstance.getUrl()
                            .equals(getItem(currentPosition).getUrl());
                    if (!contextKey) {
                        if (isSelected) {
                            return false;
                        }
                        removeItem(currentPosition);
                        return true;
                    }
                    showReorderPopup(view, currentPosition);
                    return true;
                });
                itemBinding.instanceIcon.setImageResource(R.drawable.ic_placeholder_peertube);
            }

            private void showReorderPopup(final View anchor, final int currentPosition) {
                final boolean isSelected = selectedInstance.getUrl()
                        .equals(getItem(currentPosition).getUrl());
                // FlipPipe: Move to start/end beside Move up/down, so
                // a long instance list needs no popup round-trip per
                // position. Hidden where they would only repeat Move
                // up/down and while a filter is active.
                final boolean unfiltered = filterQuery.isEmpty();
                KeyHelper.showReorderPopup(anchor,
                        currentPosition > 0,
                        currentPosition < getItemCount() - 1,
                        () -> swapItems(currentPosition, currentPosition - 1),
                        () -> swapItems(currentPosition, currentPosition + 1),
                        unfiltered && currentPosition > 1
                                ? () -> moveItemTo(currentPosition, true) : null,
                        unfiltered && currentPosition < getItemCount() - 2
                                ? () -> moveItemTo(currentPosition, false) : null,
                        isSelected ? null : () -> removeItem(currentPosition));
            }
        }
    }

    private static final class PeertubeInstanceCallback
            extends DiffUtil.ItemCallback<PeertubeInstance> {
        @Override
        public boolean areItemsTheSame(@NonNull final PeertubeInstance oldItem,
                                       @NonNull final PeertubeInstance newItem) {
            return oldItem.getUrl().equals(newItem.getUrl());
        }

        @Override
        public boolean areContentsTheSame(@NonNull final PeertubeInstance oldItem,
                                          @NonNull final PeertubeInstance newItem) {
            return oldItem.getName().equals(newItem.getName())
                    && oldItem.getUrl().equals(newItem.getUrl());
        }
    }
}
